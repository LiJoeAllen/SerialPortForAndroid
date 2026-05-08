package serialport.android.mcu.core

/**
 * 从设备上报的消息标记接口。
 * 具体消息由各设备模块定义，例如：
 * ```
 * sealed interface HeaterMessage : Message
 * data class TempReport(val current: Float) : HeaterMessage
 * data class DeviceError(val code: Int) : HeaterMessage
 * ```
 */
interface Message
