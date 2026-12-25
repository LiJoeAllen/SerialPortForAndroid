package mcu.transport

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import serialport.android.SerialPort
import mcu.core.Transport
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import kotlin.coroutines.CoroutineContext

/**
 * 基于 [SerialPort] 的传输层实现。
 *
 * 职责：
 * 1. 打开/关闭串口
 * 2. 后台协程持续读取 [InputStream]，通过 Flow 发射字节块
 * 3. 提供挂起式的 [send] 写入 [OutputStream]
 *
 * 使用方式：
 * ```
 * val transport = SerialTransport(
 *     path = "/dev/ttyS0",
 *     baudRate = 9600,
 * )
 * transport.open()
 * transport.send(byteArrayOf(0xAA, 0x55))
 * transport.observe().collect { bytes -> /* 处理 */ }
 * // ...
 * transport.close()
 * ```
 *
 * @param readBufferSize  单次 read 的缓冲区大小（默认 1024）
 * @param readIntervalMs   读取间隔（默认 10ms，用于合并小包降低帧解析压力）
 * @param parentCoroutineContext 协程上下文，默认 [Dispatchers.IO]
 */
class SerialTransport(
    private val path: String,
    private val baudRate: Int,
    private val dataBits: Int = 8,
    private val stopBits: Int = 1,
    private val parity: Int = 0,
    private val flowControl: Int = 0,
    private val flags: Int = 0,
    private val readBufferSize: Int = 1024,
    private val readIntervalMs: Long = 10L,
    parentCoroutineContext: CoroutineContext = Dispatchers.IO,
) : Transport {

    private var serialPort: SerialPort? = null
    private var inputStream: InputStream? = null
    private var outputStream: OutputStream? = null
    private var readerJob: Job? = null
    private val scope = CoroutineScope(parentCoroutineContext + SupervisorJob())

    private val _data = MutableSharedFlow<ByteArray>(
        replay = 0,
        extraBufferCapacity = 64,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    /** 读线程异常信号：通过 [observe] 的 Flow 抛出，让收集者（如 DeviceController）感知 */
    private val _error = MutableSharedFlow<Throwable>(extraBufferCapacity = 1)

    @Volatile
    override var isOpen: Boolean = false
        private set

    override suspend fun open() {
        if (isOpen) return
        try {
            val port = SerialPort.builder(path, baudRate)
                .dataBits(dataBits)
                .stopBits(stopBits)
                .parity(parity)
                .flowControl(flowControl)
                .flags(flags)
                .build()
            port.open()
            serialPort = port
            inputStream = port.getInputStream()
            outputStream = port.getOutputStream()
            isOpen = true
            startReader()
        } catch (e: Exception) {
            throw IOException("Failed to open serial port: $path", e)
        }
    }

    override suspend fun close() {
        if (!isOpen && serialPort == null) return
        isOpen = false
        readerJob?.cancel()
        readerJob = null
        try {
            serialPort?.close()
        } catch (_: Exception) {
        } finally {
            serialPort = null
            inputStream = null
            outputStream = null
        }
    }

    override suspend fun send(data: ByteArray) {
        val os = outputStream ?: throw IOException("Serial port not open")
        try {
            os.write(data)
            os.flush()
        } catch (e: Exception) {
            throw IOException("Failed to write to serial port", e)
        }
    }

    override fun observe(): Flow<ByteArray> = merge(
        _data.asSharedFlow(),
        _error.map { throw it },
    )

    /** 启动后台读协程。 */
    private fun startReader() {
        readerJob = scope.launch {
            val input = inputStream ?: return@launch
            val buffer = ByteArray(readBufferSize)

            try {
                while (isActive && isOpen) {
                    val len = input.read(buffer)
                    if (len < 0) {
                        // 流已关闭
                        break
                    }
                    if (len > 0) {
                        val chunk = buffer.copyOf(len)
                        _data.emit(chunk)
                    }
                    if (readIntervalMs > 0) {
                        delay(readIntervalMs)
                    }
                }
            } catch (e: CancellationException) {
                // 正常取消
            } catch (e: Exception) {
                if (isActive && isOpen) {
                    isOpen = false
                    _error.tryEmit(IOException("Serial port read error", e))
                }
            }
        }
    }
}
