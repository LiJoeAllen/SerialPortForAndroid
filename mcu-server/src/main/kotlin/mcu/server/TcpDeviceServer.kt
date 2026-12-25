package mcu.server

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import mcu.core.Message
import mcu.runtime.AnnotationProtocol
import mcu.runtime.MonitorEvent
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean
import android.util.Log

class TcpDeviceServer<T : Any>(
    private val protocol: kotlin.reflect.KClass<T>,
    private val port: Int = 8500,
    val scope: CoroutineScope = CoroutineScope(Dispatchers.IO + SupervisorJob()),
    /** 从机地址（-1 = 不使用；M109E 等协议需要前缀从机地址） */
    private val slaveId: Int = -1,
) {
    private val engine = AnnotationProtocol(protocol, slaveId)
    private val serverSocket = ServerSocket()
    private var serverJob: Job? = null
    private val activeConnections = mutableListOf<ConnectionHandler>()
    private val scheduledJobs = mutableListOf<Job>()

    private val _events = MutableSharedFlow<MonitorEvent>(extraBufferCapacity = 128)
    @PublishedApi internal val responseHandlers = mutableMapOf<kotlin.reflect.KClass<*>, suspend (Any) -> Any?>()
    @PublishedApi internal val eventHandlers = mutableListOf<suspend () -> Any?>()

    var responseDelayMs: Long = 0

    @Volatile var isRunning: Boolean = false; private set
    @Volatile var clientCount: Int = 0; private set
    val events: Flow<MonitorEvent> = _events.asSharedFlow()

    @Suppress("UNCHECKED_CAST")
    fun <R : Any> on(clazz: kotlin.reflect.KClass<R>, handler: suspend (R) -> Any?) {
        responseHandlers[clazz] = { req -> handler(req as R) }
    }

    fun useSimulator(simulator: DeviceSimulator) {
        val self = this
        scope.launch { simulator.register(self) }
    }

    suspend fun push(event: Any) {
        try {
            val encoded = engine.encodeObject(event)
            broadcastToAll(encoded, "push event: ${event::class.simpleName}")
        } catch (e: Exception) {
            _events.emit(MonitorEvent.Error(parsed = "push error: ${e.message}", error = e))
        }
    }

    fun every(intervalMs: Long, event: suspend () -> Any?) {
        val job = scope.launch {
            while (isActive) {
                delay(intervalMs)
                val evt = event()
                if (evt != null && activeConnections.isNotEmpty()) {
                    pushEventToAll(evt)
                }
            }
        }
        scheduledJobs.add(job)
    }

    fun start() {
        if (isRunning) return
        serverJob = scope.launch {
            try {
                serverSocket.bind(InetSocketAddress(port))
                isRunning = true
                _events.emit(MonitorEvent.Tx(hex = "SERVER", parsed = "server started, port=$port"))
                while (isActive) {
                    val client = serverSocket.accept()
                    clientCount++
                    _events.emit(MonitorEvent.Tx(hex = "CLIENT+", parsed = "client: ${client.remoteSocketAddress}"))
                    ConnectionHandler(client).also { activeConnections.add(it) }.handle()
                }
            } catch (_: CancellationException) {
            } catch (e: Exception) {
                Log.e("TcpDeviceServer", "start failed: ${e.message}", e)
                _events.emit(MonitorEvent.Error(parsed = "server error: ${e.message}", error = e))
            } finally {
                isRunning = false
            }
        }
    }

    fun stop() {
        scheduledJobs.forEach { it.cancel() }; scheduledJobs.clear()
        // close() 会从 activeConnections 移除自身，需在副本上遍历避免 ConcurrentModificationException
        activeConnections.toList().forEach { it.close() }
        activeConnections.clear()
        try { serverSocket.close() } catch (_: Exception) {}
        serverJob?.cancel()
        isRunning = false; clientCount = 0
    }

    private suspend fun pushEventToAll(event: Any) {
        try {
            val encoded = engine.encodeObject(event)
            broadcastToAll(encoded, "scheduled: ${event::class.simpleName}")
        } catch (_: Exception) {}
    }

    private suspend fun broadcastToAll(data: ByteArray, label: String) {
        val msg = MonitorEvent.Tx(hex = data.toHex(), parsed = "$label [${data.size}B]")
        _events.emit(msg)
        // 并发连接可能随时增删，遍历副本
        activeConnections.toList().forEach { conn ->
            try { conn.send(data) } catch (_: Exception) {}
        }
    }

    private inner class ConnectionHandler(private val socket: Socket) {
        private var input: InputStream? = null
        private var output: OutputStream? = null
        private var handlerJob: Job? = null
        private val closed = AtomicBoolean(false)

        // 每连接独立的帧解析器：处理 TCP 粘包/半包（无长度字段的协议为 null，退化为整块解码）
        private val frameParser = engine.createFrameParser()

        fun handle() {
            handlerJob = scope.launch {
                try {
                    input = socket.getInputStream()
                    output = socket.getOutputStream()
                    val buf = ByteArray(4096)
                    while (isActive && !closed.get()) {
                        val len = input?.read(buf) ?: -1
                        if (len < 0) break
                        val received = buf.copyOf(len)
                        _events.emit(MonitorEvent.Rx(hex = received.toHex(), message = null, parsed = "rx ${len}B"))

                        val frames = try {
                            if (frameParser != null) frameParser.feed(received) else listOf(received)
                        } catch (_: Exception) {
                            emptyList()
                        }
                        for (frame in frames) {
                            // 服务端解码请求帧：优先按 @Request 映射（兼容收发同命令号的协议如 JY-M401）
                            val request = try {
                                engine.decodeRequest(frame)
                            } catch (_: Exception) {
                                null
                            }
                            if (request != null) handleRequest(request)
                        }
                    }
                } catch (_: CancellationException) {
                } catch (e: Exception) {
                    if (!closed.get()) _events.emit(MonitorEvent.Error(parsed = "conn error: ${e.message}", error = e))
                } finally { close() }
            }
        }

        private suspend fun handleRequest(request: Message) {
            val handler = responseHandlers[request::class] ?: run {
                _events.emit(MonitorEvent.Tx(hex = "", parsed = "no handler: ${request::class.simpleName}"))
                return
            }
            if (responseDelayMs > 0) delay(responseDelayMs)
            val response = handler(request) ?: run {
                _events.emit(MonitorEvent.Tx(hex = "", parsed = "handler returned null"))
                return
            }
            try {
                val encoded = engine.encodeObject(response)
                output?.let { it.write(encoded); it.flush() }
                _events.emit(MonitorEvent.Tx(hex = encoded.toHex(), parsed = "reply: ${response::class.simpleName}"))
            } catch (e: Exception) {
                _events.emit(MonitorEvent.Error(parsed = "send failed: ${e.message}", error = e))
            }
        }

        fun send(data: ByteArray) {
            try { output?.let { it.write(data); it.flush() } } catch (_: Exception) {}
        }

        fun close() {
            if (!closed.compareAndSet(false, true)) return
            clientCount--
            handlerJob?.cancel()
            try { socket.close() } catch (_: Exception) {}
            activeConnections.remove(this)
        }
    }

    companion object {
        private fun ByteArray.toHex(): String = joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }
    }
}
