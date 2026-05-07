package serialport.android.sp

/**
 * 原生库的示例类。
 *
 * 用于验证 JNI 集成是否正常工作。
 * 实际使用时可由 [SerialPort] 代替，此处仅作为入口占位。
 */
class NativeLib {

    /**
     * 调用原生 C++ 方法返回一个字符串。
     *
     * @return 来自 C++ 层的问候字符串
     */
    external fun stringFromJNI(): String

    companion object {
        /** 加载原生库 libsp.so */
        init {
            System.loadLibrary("sp")
        }
    }
}
