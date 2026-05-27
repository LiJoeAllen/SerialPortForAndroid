package mcu.annotation

import mcu.core.Message

/**
 * 标记接口 —— 让注解定义的数据类同时成为 [Message]。
 *
 * ```kotlin
 * @Response(command = 0x81)
 * data class TempReport(@Field(0) val temp: Float) : McuMessage
 * ```
 */
interface McuMessage : Message
