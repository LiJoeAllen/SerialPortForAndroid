package serialport.android.mcu.core

/**
 * MCU 设备通信状态。
 *
 * 完整状态转换：
 * ```
 * Disconnected → Connecting → Handshaking → Connected
 * Connected → Disconnected (主动断开)
 * Connected → Error → Reconnecting → Handshaking → Connected
 * Connected → Updating → Connected/Error
 * ```
 */
sealed interface DeviceState {

    /** 未连接（初始状态） */
    data object Disconnected : DeviceState

    /** 正在连接（Transport 层握手） */
    data object Connecting : DeviceState

    /** 协议握手/初始化（发送初始化指令、等待应答） */
    data object Handshaking : DeviceState

    /** 已连接，通信正常 */
    data object Connected : DeviceState

    /** 固件升级中 */
    data object Updating : DeviceState

    /** 自动重连中 */
    data object Reconnecting : DeviceState

    /** 通信异常 */
    data class Error(val reason: Throwable) : DeviceState
}
