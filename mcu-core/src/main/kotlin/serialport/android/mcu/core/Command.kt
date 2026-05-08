package serialport.android.mcu.core

/**
 * 业务层命令的标记接口。
 * 具体命令由各设备模块定义，例如：
 * ```
 * sealed interface HeaterCommand : Command
 * data class SetTemp(val value: Float) : HeaterCommand
 * data object QueryStatus : HeaterCommand
 * ```
 */
interface Command
