package serialport.android.sp

class NativeLib {

    /**
     * A native method that is implemented by the 'sp' native library,
     * which is packaged with this application.
     */
    external fun stringFromJNI(): String

    companion object {
        // Used to load the 'sp' library on application startup.
        init {
            System.loadLibrary("sp")
        }
    }
}