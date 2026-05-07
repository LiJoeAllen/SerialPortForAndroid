package serialport.android

import java.io.File
import java.io.FileDescriptor
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

class SerialPort private constructor(
    private val path: String,
    private val baudrate: Int,
    private val stopBits: Int,
    private val dataBits: Int,
    private val parity: Int,
    private val flowCon: Int,
    private val flags: Int
) {
    private var mFd: FileDescriptor? = null
    private var mFileInputStream: FileInputStream? = null
    private var mFileOutputStream: FileOutputStream? = null

    /**
     * 打开串口设备（使用已配置的参数）
     *
     * @return FileDescriptor 文件描述符
     * @throws IOException 打开失败时抛出异常
     */
    @Throws(IOException::class)
    fun open(): FileDescriptor {
        // 检查设备文件是否存在且可读可写
        val device = File(path)
        if (!device.exists()) {
            throw IOException("设备文件不存在: $path")
        }
        if (!device.canRead() || !device.canWrite()) {
            throw IOException("设备文件不可读或不可写: $path")
        }

        // 调用 JNI 方法打开串口
        mFd = nativeOpen(path, baudrate, stopBits, dataBits, parity, flowCon, flags)

        // 创建输入输出流
        mFileInputStream = FileInputStream(mFd)
        mFileOutputStream = FileOutputStream(mFd)

        return mFd!!
    }

    /**
     * 获取输入流
     */
    fun getInputStream(): InputStream? {
        return mFileInputStream
    }

    /**
     * 获取输出流
     */
    fun getOutputStream(): OutputStream? {
        return mFileOutputStream
    }

    /**
     * 关闭串口
     */
    fun close() {
        // 先关闭流
        mFileInputStream?.close()
        mFileOutputStream?.close()

        // 再关闭原生文件描述符
        if (mFd != null) {
            nativeClose()
            mFd = null
            mFileInputStream = null
            mFileOutputStream = null
        }
    }

    /**
     * 检查设备是否在线
     */
    fun isDeviceOnline(): Boolean {
        return if (mFd != null) {
            nativeIsDeviceOnline()
        } else {
            false
        }
    }

    companion object {
        // 加载原生库
        init {
            System.loadLibrary("sp")
        }

        /**
         * 创建 Builder 实例
         *
         * @param path 串口设备路径，如 "/dev/ttyS0"
         * @param baudrate 波特率，如 9600, 115200 等
         * @return Builder 实例
         */
        @JvmStatic
        fun builder(path: String, baudrate: Int): Builder {
            return Builder(path, baudrate)
        }
    }

    /**
     * Builder 模式构建 SerialPort 实例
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
         * 设置停止位
         *
         * @param stopBits 停止位：1 或 2（默认 1）
         * @return Builder 实例，支持链式调用
         */
        fun stopBits(stopBits: Int): Builder {
            require(stopBits == 1 || stopBits == 2) { "停止位必须是 1 或 2" }
            this.stopBits = stopBits
            return this
        }

        /**
         * 设置数据位
         *
         * @param dataBits 数据位：5, 6, 7, 8（默认 8）
         * @return Builder 实例，支持链式调用
         */
        fun dataBits(dataBits: Int): Builder {
            require(dataBits in 5..8) { "数据位必须在 5-8 之间" }
            this.dataBits = dataBits
            return this
        }

        /**
         * 设置校验位
         *
         * @param parity 校验位：0=无校验, 1=奇校验, 2=偶校验, 3=空格校验, 4=标记校验（默认 0）
         * @return Builder 实例，支持链式调用
         */
        fun parity(parity: Int): Builder {
            require(parity in 0..4) { "校验位必须在 0-4 之间" }
            this.parity = parity
            return this
        }

        /**
         * 设置流控制
         *
         * @param flowCon 流控制：0=无, 1=硬件(RTS/CTS), 2=软件(XON/XOFF)（默认 0）
         * @return Builder 实例，支持链式调用
         */
        fun flowControl(flowCon: Int): Builder {
            require(flowCon in 0..2) { "流控制必须在 0-2 之间" }
            this.flowCon = flowCon
            return this
        }

        /**
         * 设置打开标志
         *
         * @param flags 打开标志，通常为 0（默认 0）
         * @return Builder 实例，支持链式调用
         */
        fun flags(flags: Int): Builder {
            this.flags = flags
            return this
        }

        /**
         * 构建并返回 SerialPort 实例（不自动打开）
         *
         * @return SerialPort 实例
         */
        fun build(): SerialPort {
            return SerialPort(path, baudrate, stopBits, dataBits, parity, flowCon, flags)
        }

        /**
         * 构建 SerialPort 实例并自动打开串口
         *
         * @return 已打开的 SerialPort 实例及其 FileDescriptor
         * @throws IOException 打开失败时抛出异常
         */
        @Throws(IOException::class)
        fun open(): Pair<SerialPort, FileDescriptor> {
            val serialPort = build()
            val fd = serialPort.open()
            return Pair(serialPort, fd)
        }
    }

    // JNI 原生方法（内部使用）
    private external fun nativeOpen(
        path: String,
        baudrate: Int,
        stopBits: Int,
        dataBits: Int,
        parity: Int,
        flowCon: Int,
        flags: Int
    ): FileDescriptor?

    private external fun nativeClose()
    private external fun nativeIsDeviceOnline(): Boolean
}