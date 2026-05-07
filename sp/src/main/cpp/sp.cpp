#include <jni.h>
#include <string>

/**
 * NativeLib.stringFromJNI() 的 JNI 实现。
 *
 * 仅作为 JNI 集成验证的占位示例使用。
 * 生产环境中串口功能由 SerialPort.cpp / SerialPort.h 实现。
 */
extern "C" JNIEXPORT jstring

JNICALL
Java_serialport_android_sp_NativeLib_stringFromJNI(
        JNIEnv *env,
        jobject /* this */) {
    std::string hello = "Hello from C++";
    return env->NewStringUTF(hello.c_str());
}
