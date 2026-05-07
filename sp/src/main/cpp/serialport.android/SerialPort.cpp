#include <jni.h>
#include <string>
#include <termios.h>
#include <unistd.h>
#include <sys/types.h>
#include <sys/stat.h>
#include <fcntl.h>

/*
 * SerialPort.cpp — 优化的 JNI 串口实现
 *
 * 整合了多个版本的改进，使用现代 C++ (C++20/26) 重写。
 *
 * 主要特性：
 * - 使用 termios2 + BOTHER 支持任意波特率（不再需要硬编码列表）
 * - 完整的校验位支持：无、奇、偶、标记、空格
 * - 硬件 (RTS/CTS) 和软件 (XON/XOFF) 流控制
 * - 可配置的读取超时通过 VMIN/VTIME
 * - 冷启动鲁棒性：输入/输出缓冲区刷新 + DTR/RTS 切换
 * - RAII 文件描述符包装器 → 错误时不会泄漏
 * - C++ 异常自动转换为 Java IOException
 * - 增强的 isDeviceOnline() 检查，使用 select() + peek 读取
 *
 * 要求：NDK 支持 C++17（或更高版本）并启用异常。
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
#include <asm/termios.h>      // termios2, TCGETS2, TCSETS2
#include <linux/tty.h>        // TIOCM_*, TCFLSH
#include <jni.h>
#include <android/log.h>

// ------------------------------ 日志 --------------------------------------

static constexpr auto LOG_TAG = "SerialPort";

#define LOGI(...) __android_log_print(ANDROID_LOG_INFO,  LOG_TAG, __VA_ARGS__)
#define LOGD(...) __android_log_print(ANDROID_LOG_DEBUG, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

// ---------------------- DTR/RTS 脉冲配置 --------------------------
// 将 SERIALPORT_TOGGLE_DTR_RTS 设置为 1 以在打开后启用调制解调器控制脉冲。
// 这有助于在电源循环后"唤醒"某些 UART 模块。

#ifndef SERIALPORT_TOGGLE_DTR_RTS
#  define SERIALPORT_TOGGLE_DTR_RTS 1
#endif

constexpr auto PULSE_LOW_US = 100'000;   // 100 毫秒低电平
constexpr auto PULSE_HIGH_US = 200'000;   // 200 毫秒稳定时间

// ---------------------------- 工具函数 ------------------------------

/**
 * 抛出带有给定消息的 java.io.IOException。
 * 仅在 JNI 函数内调用（有效的 env）。
 */
static void throw_io_exception(JNIEnv *env, const std::string_view msg) {
    jclass cls = env->FindClass("java/io/IOException");
    if (cls) env->ThrowNew(cls, msg.data());
}

/**
 * 刷新输入和输出缓冲区。
 */
static void port_flush(int fd) {
    if (ioctl(fd, TCFLSH, TCIOFLUSH) < 0) {
        LOGD("TCFLSH 失败: %s", strerror(errno));
    }
}

/**
 * 脉冲 DTR 和 RTS：低 → 高。
 * 静默成功（或失败）– 尽力而为。
 */
static void port_pulse_dtr_rts(int fd) {
#if SERIALPORT_TOGGLE_DTR_RTS
    int status = 0;
    if (ioctl(fd, TIOCMGET, &status) < 0) return;

    // 驱动低电平
    status &= ~(TIOCM_DTR | TIOCM_RTS);
    ioctl(fd, TIOCMSET, &status);
    usleep(PULSE_LOW_US);

    // 驱动高电平
    status |= (TIOCM_DTR | TIOCM_RTS);
    ioctl(fd, TIOCMSET, &status);
    usleep(PULSE_HIGH_US);
#endif
}

// -------------------------- RAII 文件描述符 -----------------------------

class ScopedFd {
public:
    explicit ScopedFd(int fd) noexcept: fd_{fd} {}

    ~ScopedFd() { reset(); }

    ScopedFd(const ScopedFd &) = delete;

    ScopedFd &operator=(const ScopedFd &) = delete;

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

    [[nodiscard]] int get() const noexcept { return fd_; }

    [[nodiscard]] int release() noexcept {
        int fd = fd_;
        fd_ = -1;
        return fd;
    }

    void reset() noexcept {
        if (fd_ != -1) {
            close(fd_);
            fd_ = -1;
        }
    }

private:
    int fd_ = -1;
};

// -------------------------- 配置结构体 ----------------------------

struct SerialConfig {
    speed_t baudrate;
    int data_bits;
    int stop_bits;
    int parity;
    int flow_control;
    unsigned char vmin;
    int vtime;   // 十分之一秒 (0–255)
};

/**
 * 使用 termios2 将配置应用到打开的文件描述符。
 * 失败时抛出 std::runtime_error。
 */
static void configure_port(int fd, const SerialConfig &cfg) {
    struct termios2 tio{};

    // 获取当前设置
    if (ioctl(fd, TCGETS2, &tio) < 0) {
        throw std::runtime_error(std::string{"TCGETS2 失败: "} + strerror(errno));
    }

    // ---- (1) 原始模式和非阻塞行为 ----
    tio.c_iflag &= ~(IGNBRK | BRKINT | PARMRK | ISTRIP |
                     INLCR | IGNCR | ICRNL | IXON | IXOFF | IXANY);
    tio.c_oflag &= ~OPOST;
    tio.c_lflag &= ~(ECHO | ECHONL | ICANON | ISIG | IEXTEN);
    tio.c_cflag |= (CLOCAL | CREAD);

    tio.c_cc[VMIN] = static_cast<cc_t>(cfg.vmin);
    tio.c_cc[VTIME] = static_cast<cc_t>(cfg.vtime);

    // ---- (2) 波特率（通过 BOTHER 支持任意波特率）----
    tio.c_cflag &= ~CBAUD;
    tio.c_cflag |= BOTHER;
    tio.c_ispeed = cfg.baudrate;
    tio.c_ospeed = cfg.baudrate;

    // ---- (3) 数据位 ----
    tio.c_cflag &= ~CSIZE;
    switch (cfg.data_bits) {
        case 5:
            tio.c_cflag |= CS5;
            break;
        case 6:
            tio.c_cflag |= CS6;
            break;
        case 7:
            tio.c_cflag |= CS7;
            break;
        case 8:
        default:
            tio.c_cflag |= CS8;
            break;
    }

    // ---- (4) 校验位 ----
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
        case 3: // 空格（MARK/SPACE 校验使用 CMSPAR）
            tio.c_cflag |= (PARENB | CMSPAR);
            tio.c_cflag &= ~PARODD;
            tio.c_iflag |= (PARMRK | INPCK);
            tio.c_iflag &= ~IGNPAR;
            break;
        case 4: // 标记
            tio.c_cflag |= (PARENB | CMSPAR | PARODD);
            tio.c_iflag |= (PARMRK | INPCK);
            tio.c_iflag &= ~IGNPAR;
            break;
        default: // 视为无校验
            tio.c_cflag &= ~PARENB;
            break;
    }

    // ---- (5) 停止位 ----
    if (cfg.stop_bits == 2)
        tio.c_cflag |= CSTOPB;
    else
        tio.c_cflag &= ~CSTOPB;

    // ---- (6) 流控制 ----
    tio.c_cflag &= ~CRTSCTS;
    tio.c_iflag &= ~(IXON | IXOFF | IXANY);

    switch (cfg.flow_control) {
        case 1: // 硬件 RTS/CTS
            tio.c_cflag |= CRTSCTS;
            break;
        case 2: // 软件 XON/XOFF
            tio.c_iflag |= (IXON | IXOFF | IXANY);
            break;
        default: // 无
            break;
    }

    // ---- (7) 应用配置 ----
    if (ioctl(fd, TCSETS2, &tio) < 0) {
        throw std::runtime_error(std::string{"TCSETS2 失败: "} + strerror(errno));
    }

    LOGD("串口配置完成: %d 波特, %d%c%d, 流控=%d, VMIN=%d, VTIME=%d",
         cfg.baudrate, cfg.data_bits,
         "NOEMS"[cfg.parity],  // 粗略的可视化
         cfg.stop_bits, cfg.flow_control, cfg.vmin, cfg.vtime);
}
