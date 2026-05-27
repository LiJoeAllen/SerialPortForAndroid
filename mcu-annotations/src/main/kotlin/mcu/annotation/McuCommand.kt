package mcu.annotation

import mcu.core.Command

/**
 * 标记接口 —— 让注解定义的数据类同时成为 [Command]。
 *
 * ```kotlin
 * @Request(command = 0x01)
 * data class SetTemp(@Field(0) val temp: Float) : McuCommand
 * ```
 */
interface McuCommand : Command
