/*
 * SerialPort.cpp —— 串口底层 JNI 实现
 *
 * 使用 termios2 + BOTHER 实现任意波特率支持（无需硬编码波特率表）。
 * 全部代码使用现代 C++ (C++20/26) 编写。
 *
 * 主要功能：
 * - 任意波特率（通过 termios2 + BOTHER 绕过标准波特率枚举限制）
 * - 完整校验位：无、奇校验、偶校验、标记校验、空格校验
 * - 硬件流控 (RTS/CTS) 和软件流控 (XON/XOFF)
 * - 可配置的读取超时（VMIN/VTIME）
 * - 冷启动可靠性：设备打开时刷新缓冲区 + DTR/RTS 电平脉冲
 * - RAII 文件描述符包装器（ScopedFd），异常安全，不会泄漏
 * - C++ 异常自动转换为 Java IOException
 * - 增强的 isDeviceOnline() 检查，使用 select() + 零字节读取
 *
 * 环境要求：NDK 支持 C++17 或更高版本，需启用异常。
 * 编译选项：-std=c++26 -fexceptions
 */

#include <cerrno>
#include <cstdio>
#include <cstring>
#include <string>
#include <string_view>
#include <memory>
#include <expected>

#include <unistd.h>
#include <fcntl.h>
#include <sys/ioctl.h>
#include <sys/select.h>
#include <asm/termios.h>      // termios2 结构体、TCGETS2、TCSETS2
#include <linux/tty.h>        // TIOCM_*、TCFLSH
#include <jni.h>
#include <android/log.h>

// ────────────────────────────── 日志宏 ──────────────────────────────────

/** 日志标签 */
static constexpr auto LOG_TAG = "SerialPort";

#define LOGI(...) __android_log_print(ANDROID_LOG_INFO,  LOG_TAG, __VA_ARGS__)
#define LOGD(...) __android_log_print(ANDROID_LOG_DEBUG, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

// ──────────────────── DTR/RTS 脉冲配置 ─────────────────────────────
// 将 SERIALPORT_TOGGLE_DTR_RTS 设为 1 以在打开串口后发送调制解调器控制脉冲。
// 某些 UART 模块在电源循环后需要此操作才能"唤醒"。

#ifndef SERIALPORT_TOGGLE_DTR_RTS
#  define SERIALPORT_TOGGLE_DTR_RTS 1
#endif

/** DTR/RTS 低电平持续时间（微秒） */
constexpr auto PULSE_LOW_US = 100'000;
/** DTR/RTS 高电平等待时间（微秒） */
constexpr auto PULSE_HIGH_US = 200'000;

// ──────────────────────── 工具函数 ──────────────────────────────────

/**
 * 向 Java 层抛出 java.io.IOException。
 * 仅在 JNI 函数上下文中调用（env 必须有效）。
 */
static void throw_io_exception(JNIEnv *env, const std::string_view msg) {
    jclass cls = env->FindClass("java/io/IOException");
    if (cls) env->ThrowNew(cls, msg.data());
}

/**
 * 刷新串口输入和输出缓冲区。
 */
static void port_flush(int fd) {
    if (ioctl(fd, TCFLSH, TCIOFLUSH) < 0) {
        LOGD("刷新缓冲区失败: %s", strerror(errno));
    }
}

/**
 * 将 DTR 和 RTS 引脚从低电平切换到高电平。
 * 用于在设备刚上电后"唤醒"串口模块。
 * 静默失败 —— 尽力而为即可。
 */
static void port_pulse_dtr_rts(int fd) {
#if SERIALPORT_TOGGLE_DTR_RTS
    int status = 0;
    if (ioctl(fd, TIOCMGET, &status) < 0) return;

    // 拉低 DTR 和 RTS
    status &= ~(TIOCM_DTR | TIOCM_RTS);
    ioctl(fd, TIOCMSET, &status);
    usleep(PULSE_LOW_US);

    // 拉高 DTR 和 RTS
    status |= (TIOCM_DTR | TIOCM_RTS);
    ioctl(fd, TIOCMSET, &status);
    usleep(PULSE_HIGH_US);
#endif
}

// ─────────────────────── RAII 文件描述符 ─────────────────────────────

/**
 * RAII 包装器，自动管理文件描述符生命周期。
 *
 * - 构造时接管 fd；析构时自动 close()
 * - 禁止拷贝（移动语义）
 * - release() 释放所有权不关闭
 */
class ScopedFd {
public:
    explicit ScopedFd(int fd) noexcept: fd_{fd} {}

    ~ScopedFd() { reset(); }

    // 禁止拷贝
    ScopedFd(const ScopedFd &) = delete;
    ScopedFd &operator=(const ScopedFd &) = delete;

    // 允许移动
    ScopedFd(ScopedFd &&other) noexcept: fd_{other.fd_} {
        other.fd_ = -1;
    }

    ScopedFd &operator=(ScopedFd &&other) noexcept {
        if (this != &other) {
            reset();
            fd_ = other.fd_;
            other.fd_ = -1;
        }
        return *this;
    }

    /** 获取原始文件描述符 */
    [[nodiscard]] int get() const noexcept { return fd_; }

    /** 释放文件描述符所有权，返回 fd 后内部置 -1 */
    [[nodiscard]] int release() noexcept {
        int fd = fd_;
        fd_ = -1;
        return fd;
    }

    /** 关闭文件描述符并重置 */
    void reset() noexcept {
        if (fd_ != -1) {
            close(fd_);
            fd_ = -1;
        }
    }

private:
    int fd_ = -1;   // -1 表示无效描述符
};

// ──────────────────────── 串口配置 ────────────────────────────────

/** 串口参数集合，由 Java 层 Builder 传递过来 */
struct SerialConfig {
    speed_t baudrate;        // 任意波特率
    int data_bits;           // 数据位：5、6、7、8
    int stop_bits;           // 停止位：1 或 2
    int parity;              // 校验位：0=无 1=奇 2=偶 3=空格 4=标记
    int flow_control;        // 流控制：0=无 1=硬件 2=软件
    unsigned char vmin;      // 最小读取字节数
    int vtime;               // 字节间超时（十分之一秒，0-255）
};

/**
 * 使用 termios2 将配置应用到已打开的串口文件描述符。
 *
 * 支持任意波特率（BOTHER 模式）、完整校验位、硬件/软件流控。
 *
 * @throws std::runtime_error 任何 ioctl 失败时抛出
 */
static void configure_port(int fd, const SerialConfig &cfg) {
    struct termios2 tio{};

    // 获取当前串口参数
    if (ioctl(fd, TCGETS2, &tio) < 0) {
        throw std::runtime_error(std::string{"获取串口参数失败: "} + strerror(errno));
    }

    // ──── (1) 原始模式 —— 关闭所有行处理 ────
    tio.c_iflag &= ~(IGNBRK | BRKINT | PARMRK | ISTRIP |
                     INLCR | IGNCR | ICRNL | IXON | IXOFF | IXANY);
    tio.c_oflag &= ~OPOST;
    tio.c_lflag &= ~(ECHO | ECHONL | ICANON | ISIG | IEXTEN);
    tio.c_cflag |= (CLOCAL | CREAD);

    // 设置读写超时/最小字节
    tio.c_cc[VMIN] = static_cast<cc_t>(cfg.vmin);
    tio.c_cc[VTIME] = static_cast<cc_t>(cfg.vtime);

    // ──── (2) 波特率 —— 使用 BOTHER 支持任意值 ────
    tio.c_cflag &= ~CBAUD;
    tio.c_cflag |= BOTHER;
    tio.c_ispeed = cfg.baudrate;
    tio.c_ospeed = cfg.baudrate;

    // ──── (3) 数据位 ────
    tio.c_cflag &= ~CSIZE;
    switch (cfg.data_bits) {
        case 5: tio.c_cflag |= CS5; break;
        case 6: tio.c_cflag |= CS6; break;
        case 7: tio.c_cflag |= CS7; break;
        case 8:
        default: tio.c_cflag |= CS8; break;
    }

    // ──── (4) 校验位 ────
    switch (cfg.parity) {
        case 0: // 无校验
            tio.c_cflag &= ~PARENB;
            break;
        case 1: // 奇校验
            tio.c_cflag |= (PARODD | PARENB);
            tio.c_iflag |= (PARMRK | INPCK);
            tio.c_iflag &= ~IGNPAR;
            break;
        case 2: // 偶校验
            tio.c_cflag |= PARENB;
            tio.c_cflag &= ~PARODD;
            tio.c_iflag |= INPCK;
            tio.c_iflag &= ~(IGNPAR | PARMRK);
            break;
        case 3: // 空格校验（Space，使用 CMSPAR）
            tio.c_cflag |= (PARENB | CMSPAR);
            tio.c_cflag &= ~PARODD;
            tio.c_iflag |= (PARMRK | INPCK);
            tio.c_iflag &= ~IGNPAR;
            break;
        case 4: // 标记校验（Mark）
            tio.c_cflag |= (PARENB | CMSPAR | PARODD);
            tio.c_iflag |= (PARMRK | INPCK);
            tio.c_iflag &= ~IGNPAR;
            break;
        default: // 兜底：无校验
            tio.c_cflag &= ~PARENB;
            break;
    }

    // ──── (5) 停止位 ────
    if (cfg.stop_bits == 2)
        tio.c_cflag |= CSTOPB;
    else
        tio.c_cflag &= ~CSTOPB;

    // ──── (6) 流控制 ────
    tio.c_cflag &= ~CRTSCTS;
    tio.c_iflag &= ~(IXON | IXOFF | IXANY);

    switch (cfg.flow_control) {
        case 1: // 硬件流控 RTS/CTS
            tio.c_cflag |= CRTSCTS;
            break;
        case 2: // 软件流控 XON/XOFF
            tio.c_iflag |= (IXON | IXOFF | IXANY);
            break;
        default: // 无流控
            break;
    }

    // ──── (7) 将配置写入串口 ────
    if (ioctl(fd, TCSETS2, &tio) < 0) {
        throw std::runtime_error(std::string{"设置串口参数失败: "} + strerror(errno));
    }

    LOGD("串口已配置: %d 波特, %d%c%d, 流控=%d, VMIN=%d, VTIME=%d",
         cfg.baudrate, cfg.data_bits,
         "NOEMS"[cfg.parity],   // 0→N 1→O 2→E 3→M 4→S（取首字母）
         cfg.stop_bits, cfg.flow_control, cfg.vmin, cfg.vtime);
}


// ═══════════════════════════════════════════════════════════════════
// JNI 桥接函数 —— 由 Java/Kotlin 层通过 native 方法调用
// ═══════════════════════════════════════════════════════════════════

/**
 * 打开串口设备 —— 由 SerialPort.nativeOpen() 调用。
 *
 * 流程：
 *   1. 将 Java 字符串路径转为 C++ 字符串
 *   2. open() 打开设备文件
 *   3. 用 termios2 配置波特率、数据位、停止位、校验、流控、超时
 *   4. 刷新缓冲区 + DTR/RTS 脉冲（冷启动可靠性）
 *   5. 构造 java.io.FileDescriptor 对象，将原生 fd 注入其中
 *
 * @return 包含原生 fd 的 java.io.FileDescriptor 对象
 * @throws IOException 任何错误时抛出
 */
extern "C" JNIEXPORT jobject JNICALL
Java_serialport_android_SerialPort_nativeOpen(JNIEnv *env, jobject thiz,
                                              jstring path, jint baudrate, jint stopBits,
                                              jint dataBits,
                                              jint parity, jint flowCon, jint flags) {
    try {
        // 1. 将 Java 字符串转为 C++ 字符串
        if (!path) throw std::runtime_error("串口路径为空");
        const char *path_utf = env->GetStringUTFChars(path, nullptr);
        if (!path_utf) throw std::runtime_error("获取路径字符串失败");
        std::string device{path_utf};
        env->ReleaseStringUTFChars(path, path_utf);

        // 2. 以读写模式打开设备
        LOGD("正在打开 %s flags=0x%x", device.c_str(), O_RDWR | flags);
        ScopedFd fd{open(device.c_str(), O_RDWR | flags)};
        if (fd.get() < 0)
            throw std::runtime_error(std::string{"无法打开 "} + device + ": " + strerror(errno));

        // 3. 构建串口配置参数
        //      VMIN=0   → 非阻塞，立即返回可用字节
        //      VTIME=5  → 字节间超时 0.5 秒（单位：十分之一秒）
        SerialConfig cfg{
                .baudrate     = static_cast<speed_t>(baudrate),
                .data_bits    = dataBits,
                .stop_bits    = stopBits,
                .parity       = parity,
                .flow_control = flowCon,
                .vmin         = 0,
                .vtime        = 5,
        };
        configure_port(fd.get(), cfg);

        // 4. 冷启动可靠性处理：刷新缓冲区 + 复位 DTR/RTS
        port_flush(fd.get());
        port_pulse_dtr_rts(fd.get());
        port_flush(fd.get());

        // 5. 构造 java.io.FileDescriptor 并将原生 fd 注入 descriptor 字段
        jclass fdClass = env->FindClass("java/io/FileDescriptor");
        jmethodID init = env->GetMethodID(fdClass, "<init>", "()V");
        jfieldID descFld = env->GetFieldID(fdClass, "descriptor", "I");

        jobject jfd = env->NewObject(fdClass, init);
        env->SetIntField(jfd, descFld, static_cast<jint>(fd.release()));

        return jfd;

    } catch (const std::exception &e) {
        LOGE("open() 出现异常: %s", e.what());
        throw_io_exception(env, e.what());
        return nullptr;
    }
}

/**
 * 关闭串口 —— 由 SerialPort.nativeClose() 调用。
 *
 * 从 Java 层的 SerialPort.mFd 中提取文件描述符并 close()。
 */
extern "C" JNIEXPORT void JNICALL
Java_serialport_android_SerialPort_nativeClose(JNIEnv *env, jobject thiz) {
    jclass serialClass = env->GetObjectClass(thiz);
    jfieldID mFdField = env->GetFieldID(serialClass, "mFd", "Ljava/io/FileDescriptor;");
    jclass fdClass = env->FindClass("java/io/FileDescriptor");
    jfieldID descField = env->GetFieldID(fdClass, "descriptor", "I");

    jobject mFd = env->GetObjectField(thiz, mFdField);
    if (!mFd) return;
    int fd = env->GetIntField(mFd, descField);
    if (fd >= 0) {
        LOGD("正在关闭串口(fd=%d)", fd);
        close(fd);
    }
}

/**
 * 检查串口设备是否在线 —— 由 SerialPort.nativeIsDeviceOnline() 调用。
 *
 * 通过 select() 零超时检测 + 零字节 peek 读取判断文件描述符是否仍然有效。
 *
 * @return JNI_TRUE 表示设备在线，JNI_FALSE 表示已断开
 */
extern "C" JNIEXPORT jboolean JNICALL
Java_serialport_android_SerialPort_nativeIsDeviceOnline(JNIEnv *env, jobject thiz) {
    jclass serialClass = env->GetObjectClass(thiz);
    jfieldID mFdField = env->GetFieldID(serialClass, "mFd", "Ljava/io/FileDescriptor;");
    jclass fdClass = env->FindClass("java/io/FileDescriptor");
    jfieldID descField = env->GetFieldID(fdClass, "descriptor", "I");

    jobject mFd = env->GetObjectField(thiz, mFdField);
    if (!mFd) return JNI_FALSE;
    int fd = env->GetIntField(mFd, descField);
    if (fd < 0) return JNI_FALSE;

    // 用 select() 零超时检查 fd 是否可读
    fd_set rfds;
    FD_ZERO(&rfds);
    FD_SET(fd, &rfds);
    timeval tv{0, 0};

    int ret = select(fd + 1, &rfds, nullptr, nullptr, &tv);
    if (ret < 0) {
        LOGD("设备在线检查: select 返回错误 %d (%s)", errno, strerror(errno));
        return JNI_FALSE;
    }

    // 尝试零字节读取 —— 如果返回 EBADF 说明 fd 已失效
    if (read(fd, nullptr, 0) < 0 && errno == EBADF) {
        LOGD("设备在线检查: 读取返回 EBADF，设备已断开");
        return JNI_FALSE;
    }
    return JNI_TRUE;
}
