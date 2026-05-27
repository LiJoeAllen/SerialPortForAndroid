package mcu.annotation

/**
 * 标记一个数据类为 MCU **主动上报事件**（unsolicited message）。
 *
 * 与 [Response] 不同，[Event] 不是对特定请求的回应，
 * 而是设备自发上报的消息（如红外触发、温度告警、门状态变化等）。
 *
 * ## 使用方式
 *
 * ```kotlin
 * @Event(command = 0x8A)
 * data object IRTriggered : McuMessage
 * ```
 *
 * @param command 事件命令字节值（0..255）
 */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.RUNTIME)
annotation class Event(
    val command: Int,
)
