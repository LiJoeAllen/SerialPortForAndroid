package mcu.device

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import mcu.core.Command
import mcu.core.DeviceState
import mcu.core.FrameParser
import mcu.core.Message
import mcu.core.Protocol
import mcu.core.Transport
import java.io.IOException

/**
 * 设备控制器 —— 串联所有层的核心枢纽。
 *
 * ## 职责
 * 1. 管理设备生命周期（start/stop）
 * 2. 处理粘包/半包（[FrameParser]）
 * 3. 协议编解码（[Protocol]）
 * 4. [CommandQueue] 命令排队、ACK 匹配、超时重试
 * 5. 暴露统一的消息流和状态流
 *
 * ## 数据流
 * ```
 * Transport.observe()
 *   → FrameParser.feed()
 *   → Protocol.decode()
 *   → CommandQueue.onMessage()  // ACK 匹配
 *   → Flow<Message>            // 业务
 * ```
 *
 * ## 使用方式
 * ```
 * val controller = DeviceController(transport, protocol)
 * controller.start()
 *
 * // 无需 ACK
 * controller.send(SetTemp(5f))
 *
 * // 需 ACK + 超时重试
 * val result = controller.sendAndWait(QueryStatus, ackMatcher = { it is TempReport })
 *
 * controller.stop()
 * ```
 */
class DeviceController(
    private val transport: Transport,
    private val protocol: Protocol,
    private val frameParser: FrameParser? = null,
    private val scope: CoroutineScope? = null,
) {
    private val activeScope: CoroutineScope =
        scope ?: CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val commandQueue = CommandQueue(transport, protocol, activeScope.coroutineContext)

    private val _messages = MutableSharedFlow<Message>(replay = 0, extraBufferCapacity = 64)
    private val _state = MutableStateFlow<DeviceState>(DeviceState.Disconnected)
    private var readJob: Job? = null

    /** 设备上报消息流。 */
    val messages: Flow<Message> = _messages.asSharedFlow()

    /** 设备状态流。 */
    val state: StateFlow<DeviceState> = _state.asStateFlow()

    /** 当前是否已连接。 */
    val isConnected: Boolean get() = _state.value is DeviceState.Connected

    /**
     * 启动设备连接和数据读取。
     */
    suspend fun start() {
        if (isConnected) return
        _state.value = DeviceState.Connecting
        try {
            transport.open()
            _state.value = DeviceState.Connected
            startReading()
        } catch (e: Exception) {
            _state.value = DeviceState.Error(e)
            throw IOException("Failed to start device", e)
        }
    }

    /**
     * 停止设备，关闭连接。
     */
    suspend fun stop() {
        readJob?.cancel()
        readJob = null
        commandQueue.cancelAll()
        try {
            transport.close()
        } finally {
            _state.value = DeviceState.Disconnected
        }
    }

    /**
     * 发送命令（无需 ACK，fire-and-forget）。
     *
     * @param command 业务命令
     * @throws IOException 设备未连接或编码/发送失败
     */
    suspend fun send(command: Command) {
        if (!isConnected) {
            throw IOException("Device not connected, current state: ${_state.value}")
        }
        commandQueue.submit(command, ackMatcher = null)
    }

    /**
     * 发送命令并等待 ACK 匹配响应。
     *
     * @param command     业务命令
     * @param ackMatcher  ACK 匹配函数（收到匹配消息时视为 ACK）
     * @param timeoutMs   等待 ACK 超时（毫秒）
     * @param retry       重试策略
     * @return ACK 消息，超时返回 null
     * @throws IOException 设备未连接
     */
    suspend fun sendAndWait(
        command: Command,
        ackMatcher: (Message) -> Boolean,
        timeoutMs: Long = 5000,
        retry: RetryPolicy = RetryPolicy.none(),
    ): Message? {
        if (!isConnected) {
            throw IOException("Device not connected, current state: ${_state.value}")
        }
        return commandQueue.submit(command, ackMatcher, timeoutMs, retry)
    }

    /** 后台读取循环。 */
    private fun startReading() {
        readJob = activeScope.launch {
            try {
                transport.observe().collect { chunk ->
                    val frames = try {
                        if (frameParser != null) {
                            frameParser.feed(chunk)
                        } else {
                            listOf(chunk)
                        }
                    } catch (_: Exception) {
                        emptyList() // 解析器异常：丢弃该块，不终止读循环
                    }

                    for (frame in frames) {
                        // 单帧解码失败（畸形负载/字段不足等）不应终止整个读循环
                        val message = try {
                            protocol.decode(frame)
                        } catch (_: Exception) {
                            null
                        }
                        if (message != null) {
                            commandQueue.onMessage(message) // ACK 匹配
                            _messages.emit(message)        // 业务
                        }
                    }
                }
            } catch (_: CancellationException) {
                // 正常停止
            } catch (e: Exception) {
                _state.value = DeviceState.Error(e)
            }
        }
    }
}
