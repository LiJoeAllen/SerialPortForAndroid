package mcu.runtime

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import kotlin.reflect.KClass
import kotlin.reflect.full.findAnnotation
import mcu.annotation.*
import mcu.core.Command
import mcu.core.Message
import mcu.device.DeviceController
import mcu.device.RetryPolicy

/**
 * MCU 连接句柄 —— 提供类型安全的发送/接收/监听 API。
 *
 * 通过 [Mcu.connect] 创建。
 */
class McuConnection<T : Any>(
    val controller: DeviceController,
    val engine: AnnotationProtocol,
    val scope: CoroutineScope,
    val retryPolicy: RetryPolicy = RetryPolicy.few(2),
) {

    /** 当前是否已连接 */
    val isConnected: Boolean get() = controller.isConnected

    /** 原始消息流 */
    val messages: Flow<Message> get() = controller.messages

    // ═════════════════════════════════════════════════════════
    //  一应一答模式
    // ═════════════════════════════════════════════════════════

    /**
     * 发送请求并等待响应（一应一答）。
     *
     * 响应类通过请求类上的 `@Response(command = ...)` 注解定位；
     * 若请求类未标注 `@Response`，可使用 [send] 的 responseClass / ackMatcher 重载显式指定。
     */
    suspend fun send(
        request: Any,
        timeoutMs: Long = 5000,
    ): Message? {
        requireCommand(request)
        val requestAnn = request::class.findAnnotation<Request>()
            ?: throw IllegalArgumentException("${request::class.qualifiedName} 缺少 @Request 注解")

        if (requestAnn.noResponse) {
            controller.send(request as Command)
            return null
        }

        val responseClass = engine.getResponseClass(request::class)
            ?: throw IllegalArgumentException(
                "${request::class.qualifiedName} 缺少 @Response 注解；" +
                    "可在请求类上添加 @Response(command = ...)，或改用 send(request, responseClass) / send(request, ackMatcher)"
            )

        return sendWithMatcher(request as Command, timeoutMs) { msg -> msg::class == responseClass }
    }

    /**
     * 显式指定响应类发送请求并等待响应（无需请求类上的 `@Response` 注解）。
     */
    suspend fun send(
        request: Any,
        responseClass: KClass<*>,
        timeoutMs: Long = 5000,
    ): Message? {
        requireCommand(request)
        return sendWithMatcher(request as Command, timeoutMs) { msg -> msg::class == responseClass }
    }

    /**
     * 显式指定 ACK 匹配函数发送请求并等待响应（无需请求类上的 `@Response` 注解）。
     */
    suspend fun send(
        request: Any,
        ackMatcher: (Message) -> Boolean,
        timeoutMs: Long = 5000,
    ): Message? {
        requireCommand(request)
        return sendWithMatcher(request as Command, timeoutMs, ackMatcher)
    }

    private fun requireCommand(request: Any) {
        require(request is Command) {
            "${request::class.qualifiedName} 必须实现 McuCommand 接口"
        }
    }

    private suspend fun sendWithMatcher(
        command: Command,
        timeoutMs: Long,
        ackMatcher: (Message) -> Boolean,
    ): Message? = controller.sendAndWait(
        command = command,
        ackMatcher = ackMatcher,
        timeoutMs = timeoutMs,
        retry = retryPolicy,
    )

    // ═════════════════════════════════════════════════════════
    //  一应不答模式
    // ═════════════════════════════════════════════════════════

    /**
     * 发送命令，不等待响应（一应不答）。
     */
    suspend fun fire(request: Any) {
        require(request is Command) {
            "${request::class.qualifiedName} 必须实现 McuCommand 接口"
        }
        controller.send(request as Command)
    }

    // ═════════════════════════════════════════════════════════
    //  事件监听
    // ═════════════════════════════════════════════════════════

    /**
     * 监听特定类型的消息流。
     */
    inline fun <reified R : Any> observe(): Flow<R> {
        return controller.messages.filterIsInstance<R>()
    }

    /**
     * 等待指定类型的消息（带超时）。
     */
    suspend inline fun <reified R : Any> await(timeoutMs: Long = 5000): R? {
        return try {
            withTimeout(timeoutMs) {
                controller.messages.filterIsInstance<R>().first()
            }
        } catch (_: kotlinx.coroutines.TimeoutCancellationException) {
            null
        }
    }

    // ═════════════════════════════════════════════════════════
    //  连接管理
    // ═════════════════════════════════════════════════════════

    /** 断开连接。 */
    suspend fun disconnect() {
        controller.stop()
    }
}
