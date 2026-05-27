package mcu.annotation

/**
 * 标记一个数据类为 MCU **请求命令**。
 *
 * - 发送时，[command] 值写入帧的命令字段
 * - [Field] 注解的字段按 order 序列化为负载
 * - 如果 [noResponse] = false，发送后等待匹配的响应
 *
 * ## 使用方式
 *
 * ```kotlin
 * // 一应一答
 * @Request(command = 0x01)
 * @Response(command = 0x81)
 * data class SetTemp(@Field(0, scaling = 10f) val temp: Float)
 *
 * // 一应不答
 * @Request(command = 0x03, noResponse = true)
 * data class Unlock(@Field(0) val index: UByte)
 * ```
 *
 * @param command    命令字节值（0..255）
 * @param noResponse 是否不需要响应（true = fire-and-forget）
 */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.RUNTIME)
annotation class Request(
    val command: Int,
    val noResponse: Boolean = false,
)
