package serialport.android.mcu.transport

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import serialport.android.mcu.core.Transport
import java.io.IOException
import kotlin.coroutines.CoroutineContext

/**
 * 自动重连的传输层装饰器。
 *
 * 当底层 Transport 断开时自动尝试重连。
 * 支持指数退避，通过 [state] Flow 暴露连接状态。
 *
 * 使用方式：
 * ```
 * val transport = ReconnectingTransport(
 *     delegate = SerialTransport("/dev/ttyS0", 9600),
 *     scope = viewModelScope,
 * )
 * transport.open() // 自动持续重连直到成功
 * ```
 *
 * @param delegate       被装饰的传输层
 * @param scope          重连协程作用域
 * @param maxRetries     最大重连次数（-1 表示无限）
 * @param baseDelayMs    初始重连延迟（默认 1s）
 * @param maxDelayMs     最大重连延迟（默认 30s）
 */
class ReconnectingTransport(
    private val delegate: Transport,
    private val scope: CoroutineScope,
    private val maxRetries: Int = -1,
    private val baseDelayMs: Long = 1000L,
    private val maxDelayMs: Long = 30000L,
    parentCoroutineContext: CoroutineContext = Dispatchers.IO,
) : Transport {

    private val _data = MutableSharedFlow<ByteArray>(
        replay = 0,
        extraBufferCapacity = 64,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    private val _state = MutableStateFlow<ConnectionState>(ConnectionState.DISCONNECTED)
    val state: StateFlow<ConnectionState> = _state.asStateFlow()

    private var reconnectJob: Job? = null
    private var delegateDataJob: Job? = null
    private var retryCount = 0

    @Volatile
    override var isOpen: Boolean = false

    override suspend fun open() {
        if (isOpen) return
        _state.value = ConnectionState.CONNECTING
        doOpen()
        startForwarding()
        isOpen = true
    }

    private suspend fun doOpen() {
        retryCount = 0
        while (true) {
            try {
                delegate.open()
                _state.value = ConnectionState.CONNECTED
                retryCount = 0
                return
            } catch (e: Exception) {
                if (maxRetries >= 0 && retryCount >= maxRetries) {
                    _state.value = ConnectionState.FAILED
                    throw IOException("Max retries ($maxRetries) exceeded", e)
                }
                retryCount++
                val delay = calculateDelay()
                delay(delay)
            }
        }
    }

    /** 启动数据转发：从 delegate.observe() 转发到 _data。 */
    private fun startForwarding() {
        delegateDataJob?.cancel()
        delegateDataJob = scope.launch {
            try {
                delegate.observe().collect { chunk ->
                    _data.emit(chunk)
                }
            } catch (_: CancellationException) {
            } catch (_: Exception) {
                // 连接断开，触发重连
            }
        }
    }

    override suspend fun close() {
        isOpen = false
        reconnectJob?.cancel()
        delegateDataJob?.cancel()
        delegate.close()
        _state.value = ConnectionState.DISCONNECTED
    }

    override suspend fun send(data: ByteArray) {
        try {
            delegate.send(data)
        } catch (e: Exception) {
            // 发送失败，触发自动重连
            if (isOpen) {
                launchReconnect()
            }
            throw e
        }
    }

    override fun observe(): Flow<ByteArray> = _data.asSharedFlow()

    /** 后台重连任务。 */
    private fun launchReconnect() {
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            _state.value = ConnectionState.RECONNECTING
            retryCount = 0
            while (isActive && !delegate.isOpen) {
                try {
                    delegate.open()
                    _state.value = ConnectionState.CONNECTED
                    startForwarding()
                    retryCount = 0
                    return@launch
                } catch (_: CancellationException) {
                    return@launch
                } catch (_: Exception) {
                    if (maxRetries >= 0 && retryCount >= maxRetries) {
                        _state.value = ConnectionState.FAILED
                        return@launch
                    }
                    retryCount++
                    delay(calculateDelay())
                }
            }
        }
    }

    /** 指数退避 + 抖动。 */
    private fun calculateDelay(): Long {
        val exponential = baseDelayMs * (1L shl retryCount.coerceAtMost(30))
        val jitter = (Math.random() * exponential * 0.5).toLong()
        return (exponential + jitter).coerceAtMost(maxDelayMs)
    }

    sealed interface ConnectionState {
        data object DISCONNECTED : ConnectionState
        data object CONNECTING : ConnectionState
        data object CONNECTED : ConnectionState
        data object RECONNECTING : ConnectionState
        data object FAILED : ConnectionState
    }
}
