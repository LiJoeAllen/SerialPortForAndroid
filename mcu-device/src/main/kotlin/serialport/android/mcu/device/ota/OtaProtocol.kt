package serialport.android.mcu.device.ota

import serialport.android.mcu.core.Command
import serialport.android.mcu.core.Message

/**
 * OTA 协议抽象 —— 不同 MCU 的升级协议各不相同，都实现此接口。
 *
 * ## 需要子类定义
 *
 * - 进入升级模式的命令和 ACK matcher
 * - 固件数据包命令和 ACK matcher
 * - 校验命令和结果解析
 * - 重启命令
 * - 每包最大数据大小
 */
interface OtaProtocol {
    /** 每个数据包的最大负载字节数。 */
    val packetSize: Int

    /** 进入升级模式的命令。 */
    fun encodeEnterUpdate(): Command

    /** 固件数据包命令。 */
    fun encodeFirmwarePacket(seq: Int, data: ByteArray, totalPackets: Int): Command

    /** 校验固件命令。 */
    fun encodeVerify(): Command

    /** 重启设备命令。 */
    fun encodeReboot(): Command

    /** 进入升级模式的 ACK matcher。 */
    val enterAckMatcher: (Message) -> Boolean

    /** 数据包 ACK matcher（需匹配序列号）。 */
    val packetAckMatcher: (seq: Int) -> (Message) -> Boolean

    /** 校验结果 matcher，返回 true 表示校验通过。 */
    val verifyMatcher: (Message) -> Boolean
}
