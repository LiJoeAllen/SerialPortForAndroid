package serialport.android

import java.io.File
import java.io.FileDescriptor
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/**
 * 尝试对串口设备文件授予 666 权限。
 *
 * 依次尝试三种方式：
 *   1. `su -c chmod 666 <path>`
 *   2. `su 0 chmod 666 <path>`
 *   3. 直接 `chmod 666 <path>`（设备已 root 或无 su 时兜底）
 */
private fun grantFilePermission(path: String) {
    val commands = listOf(
        arrayOf("su", "-c", "chmod", "666", path),
        arrayOf("su", "0", "chmod", "666", path),
        arrayOf("chmod", "666", path)
    )
    for (cmd in commands) {
        try {
            val process = ProcessBuilder(*cmd)
                .redirectErrorStream(true)
                .start()
            val code = process.waitFor()
            if (code == 0) return
        } catch (_: Exception) {
            // 继续尝试下一种方式
        }
    }
}

/**
 * 串口操作入口类。
 *
 * 提供 Builder 模式构建串口参数，支持链式调用。
 * 使用方式：
 * ```
 * val port = SerialPort.builder("/dev/ttyS0", 115200)
 *     .dataBits(8)
 *     .stopBits(1)
 *     .parity(0)
 *     .flowControl(0)
 *     .build()
 * val fd = port.open()
 * // 读写串口…
 * port.close()
 * ```
 */
class SerialPort private constructor(
    private val path: String,        // 串口设备路径，例如 /dev/ttyS0
    private val baudrate: Int,       // 波特率，例如 9600、115200
    private val stopBits: Int,       // 停止位：1 或 2
    private val dataBits: Int,       // 数据位：5、6、7、8
    private val parity: Int,         // 校验位：0=无 1=奇 2=偶 3=空格 4=标记
    private val flowCon: Int,        // 流控制：0=无 1=硬件(RTS/CTS) 2=软件(XON/XOFF)
    private val flags: Int           // 打开标志，通常填 0
) {
    /** 原生层文件描述符 */
    private var mFd: FileDescriptor? = null

    /** 串口输入流 */
    private var mFileInputStream: FileInputStream? = null

    /** 串口输出流 */
    private var mFileOutputStream: FileOutputStream? = null

    /**
     * 打开串口设备。
     *
     * 会先校验设备文件是否存在且可读写，然后调用 JNI 打开底层设备，
     * 最后创建输入/输出流。
     *
     * @return 文件描述符
     * @throws IOException 设备不存在、不可读写或底层打开失败时抛出
     */
    @Throws(IOException::class)
    fun open(): FileDescriptor {
        val device = File(path)
        if (!device.exists()) {
            throw IOException("设备文件不存在: $path")
        }

        // 授予串口设备 666 读写权限（适合 su / root 环境）
        grantFilePermission(path)

        // 校验文件是否可读写
        if (!device.canRead() || !device.canWrite()) {
            throw IOException("设备文件不可读或不可写: $path")
        }

        // 调用 JNI 打开串口
        mFd = nativeOpen(path, baudrate, stopBits, dataBits, parity, flowCon, flags)

        // 封装输入输出流
        mFileInputStream = FileInputStream(mFd)
        mFileOutputStream = FileOutputStream(mFd)

        return mFd!!
    }

    /**
     * 获取串口输入流，用于读取设备发送的数据。
     */
    fun getInputStream(): InputStream? {
        return mFileInputStream
    }

    /**
     * 获取串口输出流，用于向设备发送数据。
     */
    fun getOutputStream(): OutputStream? {
        return mFileOutputStream
    }

    /**
     * 关闭串口。
     *
     * 依次关闭输入流、输出流和原生文件描述符。
     * 可重复调用，第二次及以后不再生效。
     */
    fun close() {
        // 关闭 Java 层流
        mFileInputStream?.close()
        mFileOutputStream?.close()

        // 关闭原生层文件描述符
        if (mFd != null) {
            nativeClose()
            mFd = null
            mFileInputStream = null
            mFileOutputStream = null
        }
    }

    /**
     * 检查串口设备是否在线。
     *
     * 通过原生层 select() 和 peek 读取判断文件描述符是否有效。
     *
     * @return true 表示设备在线可访问，false 表示已断开
     */
    fun isDeviceOnline(): Boolean {
        return if (mFd != null) {
            nativeIsDeviceOnline()
        } else {
            false
        }
    }

    companion object {
        /** 加载包含 JNI 实现的原生库 libsp.so */
        init {
            System.loadLibrary("sp")
        }

        /**
         * 创建 Builder 实例。
         *
         * @param path 串口设备路径，如 "/dev/ttyS0"
         * @param baudrate 波特率，如 9600、115200
         * @return Builder 实例
         */
        @JvmStatic
        fun builder(path: String, baudrate: Int): Builder {
            return Builder(path, baudrate)
        }
    }

    /**
     * SerialPort Builder —— 以链式调用构建串口参数。
     *
     * 必选参数在构造时传入，可选参数通过同名方法设置。
     * 最终调用 [build] 构建实例，或 [open] 构建并立刻打开。
     */
    class Builder(
        private val path: String,
        private val baudrate: Int
    ) {
        private var stopBits: Int = 1
        private var dataBits: Int = 8
        private var parity: Int = 0
        private var flowCon: Int = 0
        private var flags: Int = 0

        /**
         * 设置停止位。
         *
         * @param stopBits 1 或 2，默认 1
         * @return Builder 实例，支持链式调用
         */
        fun stopBits(stopBits: Int): Builder {
            require(stopBits == 1 || stopBits == 2) { "停止位必须是 1 或 2" }
            this.stopBits = stopBits
            return this
        }

        /**
         * 设置数据位。
         *
         * @param dataBits 5、6、7 或 8，默认 8
         * @return Builder 实例，支持链式调用
         */
        fun dataBits(dataBits: Int): Builder {
            require(dataBits in 5..8) { "数据位必须在 5-8 之间" }
            this.dataBits = dataBits
            return this
        }

        /**
         * 设置校验位。
         *
         * @param parity 0=无校验  1=奇校验  2=偶校验  3=空格校验  4=标记校验，默认 0
         * @return Builder 实例，支持链式调用
         */
        fun parity(parity: Int): Builder {
            require(parity in 0..4) { "校验位必须在 0-4 之间" }
            this.parity = parity
            return this
        }

        /**
         * 设置流控制。
         *
         * @param flowCon 0=无  1=硬件(RTS/CTS)  2=软件(XON/XOFF)，默认 0
         * @return Builder 实例，支持链式调用
         */
        fun flowControl(flowCon: Int): Builder {
            require(flowCon in 0..2) { "流控制必须在 0-2 之间" }
            this.flowCon = flowCon
            return this
        }

        /**
         * 设置打开标志。
         *
         * 通常不需要修改，填 0 即可。
         *
         * @param flags 打开标志，最终与 O_RDWR 按位或传入 open()
         * @return Builder 实例，支持链式调用
         */
        fun flags(flags: Int): Builder {
            this.flags = flags
            return this
        }

        /**
         * 构建 SerialPort 实例（不自动打开）。
         *
         * 需要手动调用 [SerialPort.open] 打开串口。
         *
         * @return SerialPort 实例
         */
        fun build(): SerialPort {
            return SerialPort(path, baudrate, stopBits, dataBits, parity, flowCon, flags)
        }

        /**
         * 构建 SerialPort 实例并立即打开串口。
         *
         * @return 包含已打开的 SerialPort 实例及其 FileDescriptor 的 Pair
         * @throws IOException 打开失败时抛出
         */
        @Throws(IOException::class)
        fun open(): Pair<SerialPort, FileDescriptor> {
            val serialPort = build()
            val fd = serialPort.open()
            return Pair(serialPort, fd)
        }
    }

    // ──────── JNI 原生方法（由 libsp.so 实现）────────

    /**
     * 打开串口设备（JNI 实现）。
     *
     * @return 文件描述符，失败时抛异常
     */
    private external fun nativeOpen(
        path: String,
        baudrate: Int,
        stopBits: Int,
        dataBits: Int,
        parity: Int,
        flowCon: Int,
        flags: Int
    ): FileDescriptor?

    /** 关闭串口设备（JNI 实现）。 */
    private external fun nativeClose()

    /** 检查设备是否在线（JNI 实现）。 */
    private external fun nativeIsDeviceOnline(): Boolean
}
