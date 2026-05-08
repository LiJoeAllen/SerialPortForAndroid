package serialport.android.mcu.core

import kotlinx.coroutines.flow.Flow
import java.io.IOException

/**
 * 传输层抽象。
 *
 * 职责：发送/接收字节流，不关心数据含义。
 * 支持任意物理层：UART、SPI、I2C、USB、BLE、TCP 等。
 *
 * 使用方式：
 * ```
 * val transport: Transport = SerialTransport(serialPort)
 * transport.open()
 * transport.send(byteArrayOf(0xAA, 0x01))
 * transport.observe().collect { bytes -> /* 处理接收到的字节 */ }
 * transport.close()
 * ```
 */
interface Transport {

    /**
     * 打开连接。
     * @throws IOException 打开失败时抛出
     */
    suspend fun open()

    /**
     * 关闭连接。幂等，可多次调用。
     */
    suspend fun close()

    /**
     * 发送数据。
     * @throws IOException 发送失败时抛出
     */
    suspend fun send(data: ByteArray)

    /**
     * 接收数据流。
     * 每次发射一个从物理层读取的字节块（可能有粘包/半包）。
     * 连接关闭时 Flow 正常结束，发生错误时抛出 IOException。
     */
    fun observe(): Flow<ByteArray>

    /** 当前是否已打开。 */
    val isOpen: Boolean
}
