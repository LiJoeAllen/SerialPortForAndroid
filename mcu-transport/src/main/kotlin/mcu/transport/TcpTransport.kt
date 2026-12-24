package mcu.transport

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import mcu.core.Transport
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import kotlin.coroutines.CoroutineContext

/**
 * TCP 传输层实现。
 *
 * 通过 TCP Socket 与 MCU 通信，适用于网络连接的 MCU 设备。
 *
 * 使用方式：
 * ```
 * val transport = TcpTransport(host = "192.168.1.100", port = 502)
 * transport.open()
 * transport.send(byteArrayOf(...))
 * transport.observe().collect { bytes -> ... }
 * transport.close()
 * ```
 *
 * @param host          设备 IP 地址
 * @param port          端口
 * @param readBufferSize  读取缓冲区大小
 * @param connectTimeoutMs 连接超时（毫秒）
 * @param keepAlive     是否启用 TCP keep-alive
 */
class TcpTransport(
    private val host: String,
    private val port: Int,
    private val readBufferSize: Int = 4096,
    private val connectTimeoutMs: Long = 5000L,
    private val keepAlive: Boolean = true,
    /** 本地绑定端口（0 = 由系统自动分配）。部分环境下自动分配可能命中系统保留段，需显式指定。 */
    private val localPort: Int = 0,
    parentContext: CoroutineContext = Dispatchers.IO,
) : Transport {

    private var socket: Socket? = null
    private var inputStream: InputStream? = null
    private var outputStream: OutputStream? = null
    private var readerJob: Job? = null
    private val scope = CoroutineScope(parentContext + SupervisorJob())

    private val _data = MutableSharedFlow<ByteArray>(
        replay = 0,
        extraBufferCapacity = 64,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    @Volatile
    override var isOpen: Boolean = false
        private set

    override suspend fun open() {
        if (isOpen) return
        try {
            val s = withContext(Dispatchers.IO) {
                Socket().apply {
                    // 注意：apply 内 port/localPort 会被 Socket 自身的同名属性遮蔽
                    // （未连接时 getPort()=0、getLocalPort()=-1），必须显式限定外层属性
                    if (this@TcpTransport.localPort != 0) {
                        bind(InetSocketAddress(this@TcpTransport.localPort))
                    }
                    connect(
                        InetSocketAddress(this@TcpTransport.host, this@TcpTransport.port),
                        connectTimeoutMs.toInt(),
                    )
                    soTimeout = 0
                    keepAlive = this@TcpTransport.keepAlive
                    tcpNoDelay = true
                }
            }
            socket = s
            inputStream = s.getInputStream()
            outputStream = s.getOutputStream()
            isOpen = true
            startReader()
        } catch (e: Exception) {
            throw IOException("TCP connect failed: $host:$port", e)
        }
    }

    override suspend fun close() {
        if (!isOpen) return
        isOpen = false
        readerJob?.cancel()
        readerJob = null
        try {
            socket?.close()
        } catch (_: Exception) {
        } finally {
            socket = null
            inputStream = null
            outputStream = null
        }
    }

    override suspend fun send(data: ByteArray) {
        val os = outputStream ?: throw IOException("TCP not connected")
        try {
            withContext(Dispatchers.IO) {
                os.write(data)
                os.flush()
            }
        } catch (e: Exception) {
            throw IOException("TCP write failed", e)
        }
    }

    override fun observe(): Flow<ByteArray> = _data.asSharedFlow()

    private fun startReader() {
        readerJob = scope.launch {
            val input = inputStream ?: return@launch
            val buffer = ByteArray(readBufferSize)
            try {
                while (isActive && isOpen) {
                    val len = input.read(buffer)
                    if (len < 0) break
                    if (len > 0) {
                        _data.emit(buffer.copyOf(len))
                    }
                }
            } catch (_: CancellationException) {
            } catch (e: Exception) {
                if (isActive && isOpen) {
                    isOpen = false
                }
            }
        }
    }
}
