package mcu.device

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import mcu.core.Command
import mcu.core.Message
import mcu.core.Protocol
import mcu.core.Transport
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.CoroutineContext

/**
 * 命令队列 —— 所有命令在此排队、顺序发送、ACK 匹配、超时重试。
 *
 * ## 为什么必须有
 *
 * 串口是半双工，多个协程同时发送会互相干扰。
 * [CommandQueue] 用 Channel 将所有命令串行化，
 * 同时提供 ACK 等待、超时重试、优先级支持。
 *
 * ## 使用方式
 *
 * ```
 * val queue = CommandQueue(transport, protocol, scope)
 *
 * // 无需 ACK 的命令（fire-and-forget）
 * queue.submit(SetTemp(5f))
 *
 * // 需要 ACK 的命令
 * val result = queue.submit(QueryStatus, ackMatcher = { it is TempReport })
 * ```
 *
 * ## 数据流
 *
 * ```
 * submit(command, ackMatcher) → Channel → processor 协程
 *                                               ↓
 *                                        Protocol.encode
 *                                               ↓
 *                                        Transport.send
 *                                               ↓
 *                                 等待 onMessage() 匹配 ACK
 *                                               ↓
 *                                         返回结果
 * ```
 */
class CommandQueue(
    private val transport: Transport,
    private val protocol: Protocol,
    parentContext: CoroutineContext = Dispatchers.IO,
) {
    /** 命令通道——所有提交的命令在此排队 */
    private val commandChannel = Channel<EnqueuedCommand>(Channel.UNLIMITED)

    /** 待匹配的 ACK 注册表（按注册顺序 FIFO，由 [pendingLock] 保护） */
    private val pendingLock = Any()
    private val pendingAcks = LinkedHashMap<Int, PendingAck>()

    /** 序列号生成器 */
    private val seqCounter = AtomicInteger(0)

    /** 处理器协程——单线程从 Channel 消费 */
    private val processor: Job

    init {
        val scope = CoroutineScope(parentContext + SupervisorJob())
        processor = scope.launch {
            for (cmd in commandChannel) {
                execute(cmd)
            }
        }
    }

    /**
     * 提交命令并等待执行结果。
     *
     * @param command     业务命令
     * @param ackMatcher  可选：ACK 匹配函数，收到匹配消息时视为 ACK
     * @param timeoutMs   等待 ACK 的超时时间（毫秒）
     * @param retry      重试策略
     * @return ACK 消息（如果提供了 ackMatcher），否则 null
     */
    suspend fun submit(
        command: Command,
        ackMatcher: ((Message) -> Boolean)? = null,
        timeoutMs: Long = 5000,
        retry: RetryPolicy = RetryPolicy.none(),
    ): Message? {
        val deferred = CompletableDeferred<Message?>()
        var ackId: Int? = null

        if (ackMatcher != null) {
            val id = seqCounter.incrementAndGet()
            ackId = id
            synchronized(pendingLock) {
                pendingAcks[id] = PendingAck(ackMatcher, deferred)
            }
        }

        try {
            commandChannel.send(EnqueuedCommand(command, deferred, timeoutMs, retry, ackId))
            return deferred.await()
        } finally {
            ackId?.let { id -> synchronized(pendingLock) { pendingAcks.remove(id) } }
        }
    }

    /**
     * 通知 CommandQueue 收到了一条消息，用于 ACK 匹配。
     * 由外部（[DeviceController] 的读取循环）调用。
     *
     * 一条消息只完成 **最早注册且匹配** 的那一个 pending ACK（FIFO），
     * 避免多个同类并发请求被同一条响应同时完成。
     */
    fun onMessage(message: Message) {
        val matched = synchronized(pendingLock) {
            val entry = pendingAcks.entries.firstOrNull { it.value.matcher(message) }
            if (entry != null) pendingAcks.remove(entry.key)
            entry?.value
        } ?: return
        matched.deferred.complete(message)
    }

    /** 取消所有待处理的命令并停止处理器。 */
    fun cancelAll(error: Throwable = CancellationException("CommandQueue stopped")) {
        val pending = synchronized(pendingLock) {
            val list = pendingAcks.values.toList()
            pendingAcks.clear()
            list
        }
        pending.forEach { it.deferred.completeExceptionally(error) }
        processor.cancel()
    }

    // ─── 内部执行 ───────────────────────────────────────────────────

    private suspend fun execute(cmd: EnqueuedCommand) {
        val data = try {
            protocol.encode(cmd.command)
        } catch (e: Exception) {
            cmd.deferred.completeExceptionally(IOException("Encode failed", e))
            return
        }

        repeat(cmd.retry.maxRetries + 1) { attempt ->
            if (cmd.deferred.isCompleted) return

            // 发送
            try {
                transport.send(data)
            } catch (e: Exception) {
                cmd.deferred.completeExceptionally(IOException("Send failed", e))
                return
            }

            // 等待 ACK
            if (cmd.ackId != null) {
                try {
                    withTimeout(cmd.timeoutMs) {
                        cmd.deferred.await()
                    }
                    return // ACK 已收到
                } catch (_: TimeoutCancellationException) {
                    if (attempt >= cmd.retry.maxRetries) {
                        cmd.deferred.completeExceptionally(
                            IOException("No ACK after ${cmd.retry.maxRetries} retries")
                        )
                        return
                    }
                    // 指数退避后重试
                    val delayMs = cmd.retry.baseDelayMs * (1L shl attempt)
                    delay(delayMs.coerceAtMost(cmd.retry.maxDelayMs))
                }
            } else {
                // 无需 ACK：发送成功即视为完成，否则 submit() 的 await() 会永久挂起
                cmd.deferred.complete(null)
                return
            }
        }
    }

    // ─── 内部数据结构 ───────────────────────────────────────────────

    private data class EnqueuedCommand(
        val command: Command,
        val deferred: CompletableDeferred<Message?>,
        val timeoutMs: Long,
        val retry: RetryPolicy,
        val ackId: Int?,
    )

    private data class PendingAck(
        val matcher: (Message) -> Boolean,
        val deferred: CompletableDeferred<Message?>,
    )
}
