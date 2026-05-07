//
// Created by JoeAllen on 2026/5/2.
//
#include <jni.h>
#include <string>
#include <termios.h>
#include <unistd.h>
#include <sys/types.h>
#include <sys/stat.h>
#include <fcntl.h>


#include <cerrno>
#include <cstdio>
#include <cstring>
#include <string>
#include <string_view>
#include <memory>
#include <expected>

#include <unistd.h>
#include "SerialPort.cpp"
#include <fcntl.h>
#include <sys/ioctl.h>
#include <sys/select.h>
#include <asm/termios.h>      // termios2、TCGETS2、TCSETS2
#include <linux/tty.h>        // TIOCM_*、TCFLSH
#include <jni.h>
#include <android/log.h>

#ifndef MY_APPLICATION_SERIALPORT_H
#define MY_APPLICATION_SERIALPORT_H

#endif //MY_APPLICATION_SERIALPORT_H

// ======================== JNI 桥接函数 ============================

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
extern "C" JNIEXPORT jobject

JNICALL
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
Java_serialport_android_SerialPort_nativeClose(JNIEnv
*env,
jobject thiz
) {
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
extern "C" JNIEXPORT jboolean
JNICALL
Java_serialport_android_SerialPort_nativeIsDeviceOnline(JNIEnv * env, jobject
thiz) {
jclass serialClass = env->GetObjectClass(thiz);
jfieldID mFdField = env->GetFieldID(serialClass, "mFd", "Ljava/io/FileDescriptor;");
jclass fdClass = env->FindClass("java/io/FileDescriptor");
jfieldID descField = env->GetFieldID(fdClass, "descriptor", "I");

jobject mFd = env->GetObjectField(thiz, mFdField);
if (!mFd) return
JNI_FALSE;
int fd = env->GetIntField(mFd, descField);
if (fd < 0) return
JNI_FALSE;

// 用 select() 零超时检查 fd 是否可读
fd_set rfds;
FD_ZERO(&rfds);
FD_SET(fd, &rfds
);
timeval tv{0, 0};

int ret = select(fd + 1, &rfds, nullptr, nullptr, &tv);
if (ret < 0) {
LOGD("设备在线检查: select 返回错误 %d (%s)", errno,
strerror(errno)
);
return
JNI_FALSE;
}

// 尝试零字节读取 —— 如果返回 EBADF 说明 fd 已失效
if (
read(fd,
nullptr, 0) < 0 && errno == EBADF) {
LOGD("设备在线检查: 读取返回 EBADF，设备已断开");
return
JNI_FALSE;
}
return
JNI_TRUE;
}
