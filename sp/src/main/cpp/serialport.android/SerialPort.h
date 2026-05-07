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
#include <asm/termios.h>      // termios2, TCGETS2, TCSETS2
#include <linux/tty.h>        // TIOCM_*, TCFLSH
#include <jni.h>
#include <android/log.h>

#ifndef MY_APPLICATION_SERIALPORT_H
#define MY_APPLICATION_SERIALPORT_H

#endif //MY_APPLICATION_SERIALPORT_H

// ============================= JNI 入口点 =============================

/**
 * 由 SerialPort.nativeOpen() 调用的原生方法
 * 成功时返回 java.io.FileDescriptor，失败时抛出 IOException。
 */
extern "C" JNIEXPORT jobject

JNICALL
Java_serialport_android_SerialPort_nativeOpen(JNIEnv *env, jobject thiz,
                                              jstring path, jint baudrate, jint stopBits,
                                              jint dataBits,
                                              jint parity, jint flowCon, jint flags) {
    try {
        // 1. 转换 Java 字符串
        if (!path) throw std::runtime_error("路径为空");
        const char *path_utf = env->GetStringUTFChars(path, nullptr);
        if (!path_utf) throw std::runtime_error("获取路径字符串失败");
        std::string device{path_utf};
        env->ReleaseStringUTFChars(path, path_utf);

        // 2. 打开设备
        LOGD("打开 %s flags=0x%x", device.c_str(), O_RDWR | flags);
        ScopedFd fd{open(device.c_str(), O_RDWR | flags)};
        if (fd.get() < 0)
            throw std::runtime_error(std::string{"无法打开 "} + device + ": " + strerror(errno));

        // 3. 构建配置
        //    为了可读性，将负超时视为经典阻塞模式 (VMIN=1, VTIME=0)。
        //    Java 方法签名在此处不携带超时参数；如果添加，相应计算 vmin/vtime。
        SerialConfig cfg{
                .baudrate     = static_cast<speed_t>(baudrate),
                .data_bits    = dataBits,
                .stop_bits    = stopBits,
                .parity       = parity,
                .flow_control = flowCon,
                .vmin         = 0,   // 非阻塞（立即返回可用字节）
                .vtime        = 5    // 0.5 秒字节间超时（单位：十分之一秒）
        };
        configure_port(fd.get(), cfg);

        // 4. 冷启动可靠性调整
        port_flush(fd.get());
        port_pulse_dtr_rts(fd.get());
        port_flush(fd.get());

        // 5. 构建 FileDescriptor 对象并转移所有权
        jclass fdClass = env->FindClass("java/io/FileDescriptor");
        jmethodID init = env->GetMethodID(fdClass, "<init>", "()V");
        jfieldID descFld = env->GetFieldID(fdClass, "descriptor", "I");

        jobject jfd = env->NewObject(fdClass, init);
        env->SetIntField(jfd, descFld, static_cast<jint>(fd.release()));

        return jfd;

    } catch (const std::exception &e) {
        LOGE("open() 异常: %s", e.what());
        throw_io_exception(env, e.what());
        return nullptr;
    }
}

/**
 * 关闭与 Java SerialPort 对象关联的串口。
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
LOGD("关闭(fd=%d)", fd);
close(fd);
}
}

/**
 * 检查底层串行设备是否仍然可访问。
 * 如果文件描述符似乎有效，返回 JNI_TRUE (1)，否则返回 JNI_FALSE。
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

// 使用 select() 零超时检查 fd 是否有效
fd_set rfds;
FD_ZERO(&rfds);
FD_SET(fd, &rfds
);
timeval tv{0, 0};

int ret = select(fd + 1, &rfds, nullptr, nullptr, &tv);
if (ret < 0) {
LOGD("isDeviceOnline: select 错误 %d (%s)", errno,
strerror(errno)
);
return
JNI_FALSE;
}

// Peek 读取 — 尝试读取 0 字节以查看 fd 是否仍然存活
if (
read(fd,
nullptr, 0) < 0 && errno == EBADF) {
LOGD("isDeviceOnline: peek 读取遇到 EBADF");
return
JNI_FALSE;
}
return
JNI_TRUE;
}