package mcu.annotation

/**
 * 标记一个数据类为 MCU **响应消息**。
 *
 * 接收帧的命令字段匹配 [command] 时，反序列化为该类的实例。
 *
 * 可配合 [Request] 使用（同一个类同时是请求和响应），
 * 也可单独标注仅用于接收的响应类。
 *
 * ## 使用方式
 *
 * ```kotlin
 * // 与请求共用同一类
 * @Request(command = 0x01)
 * @Response(command = 0x81)
 * data class SetTemp(@Field(0) val temp: Float)
 *
 * // 独立的响应类
 * @Request(command = 0x25)
 * data object QueryBoardStatus
 *
 * @Response(command = 0xA5)
 * data class BoardStatusReport(
 *     @Field(0) val thermostatOn: Boolean,
 *     @Field(1) val realTemp: Float,
 * )
 * ```
 *
 * @param command 响应命令字节值（0..255）
 */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.RUNTIME)
annotation class Response(
    val command: Int,
)
