package serialport.android.mcu.device.ota

import serialport.android.mcu.core.Command
import serialport.android.mcu.core.Message
import serialport.android.mcu.protocol.Crc16Modbus
import serialport.android.mcu.protocol.SimpleFrameProtocol

/**
 * 加热设备的 OTA 协议实现（示例）。
 *
 * 帧格式（与 SimpleHeaterProtocol 一致）：
 * ```
 * AA 55 LEN CMD PAYLOAD CRC16
 * ```
 *
 * OTA 命令定义：
 * - 0xF0: 进入升级模式（负载 = 固件总大小 4字节 + 分包数 2字节）
 * - 0xF1: 固件数据包（负载 = 序列号 2字节 + 数据 N字节）
 * - 0xF2: 校验固件（无负载）
 * - 0xF3: 重启设备（无负载）
 *
 * OTA 消息定义：
 * - 0xF0: 升级模式已进入
 * - 0xF1: 数据包 ACK（序列号 2字节 + 状态 1字节，0=成功）
 * - 0xF2: 校验结果（状态 1字节，0=成功）
 */
class SimpleHeaterOtaProtocol(
    override val packetSize: Int = 128,
) : OtaProtocol {

    override fun encodeEnterUpdate(): Command = OtaCommand.FirmwareSize(0)

    override fun encodeFirmwarePacket(seq: Int, data: ByteArray, totalPackets: Int): Command =
        OtaCommand.FirmwarePacket(seq, data)

    override fun encodeVerify(): Command = OtaCommand.Verify

    override fun encodeReboot(): Command = OtaCommand.Reboot

    override val enterAckMatcher: (Message) -> Boolean =
        { it is OtaMessage.EnterUpdateAck && it.success }

    override val packetAckMatcher: (seq: Int) -> (Message) -> Boolean = { expectedSeq ->
        { msg -> msg is OtaMessage.PacketAck && msg.seq == expectedSeq && msg.success }
    }

    override val verifyMatcher: (Message) -> Boolean =
        { it is OtaMessage.VerifyResult && it.success }

    // ─── OTA 命令定义 ───────────────────────────────────────────

    sealed interface OtaCommand : Command {
        data class FirmwareSize(val totalSize: Int) : OtaCommand
        data class FirmwarePacket(val seq: Int, val data: ByteArray) : OtaCommand
        data object Verify : OtaCommand
        data object Reboot : OtaCommand
    }

    // ─── OTA 消息定义 ───────────────────────────────────────────

    sealed interface OtaMessage : Message {
        data class EnterUpdateAck(val success: Boolean) : OtaMessage
        data class PacketAck(val seq: Int, val success: Boolean) : OtaMessage
        data class VerifyResult(val success: Boolean) : OtaMessage
    }
}

/**
 * 将 SimpleHeaterOtaProtocol 的 OTA 命令编码为线缆协议帧。
 *
 * 需要与 [SimpleFrameProtocol] 配合，
 * 将 OTA 命令编码为 AA55 + LEN + CMD + PAYLOAD + CRC16 格式。
 */
class SimpleHeaterOtaFrameProtocol : SimpleFrameProtocol(
    header = byteArrayOf(0xAA.toByte(), 0x55.toByte()),
    lengthSize = 1,
    lengthIncludesHeader = false,
    checksum = Crc16Modbus(),
    checksumCoverage = serialport.android.mcu.protocol.ChecksumCoverage.PAYLOAD_COMMAND,
) {
    override fun encodeCommand(command: Command): ProtocolPayload = when (command) {
        is SimpleHeaterOtaProtocol.OtaCommand.FirmwareSize -> {
            ProtocolPayload(commandId = 0xF0) // no payload in this simplified example
        }

        is SimpleHeaterOtaProtocol.OtaCommand.FirmwarePacket -> {
            val seqBytes = byteArrayOf(
                ((command.seq shr 8) and 0xFF).toByte(),
                (command.seq and 0xFF).toByte(),
            )
            ProtocolPayload(commandId = 0xF1, payload = seqBytes + command.data)
        }

        is SimpleHeaterOtaProtocol.OtaCommand.Verify -> {
            ProtocolPayload(commandId = 0xF2)
        }

        is SimpleHeaterOtaProtocol.OtaCommand.Reboot -> {
            ProtocolPayload(commandId = 0xF3)
        }

        else -> throw IllegalArgumentException("Unsupported OTA command: $command")
    }

    override fun decodeMessage(cmd: Int, payload: ByteArray): Message? = when (cmd) {
        0xF0 -> SimpleHeaterOtaProtocol.OtaMessage.EnterUpdateAck(success = true)
        0xF1 -> {
            if (payload.size < 3) return null
            val seq = ((payload[0].toInt() and 0xFF) shl 8) or (payload[1].toInt() and 0xFF)
            val success = payload[2].toInt() == 0
            SimpleHeaterOtaProtocol.OtaMessage.PacketAck(seq, success)
        }

        0xF2 -> {
            if (payload.isEmpty()) return null
            SimpleHeaterOtaProtocol.OtaMessage.VerifyResult(success = payload[0].toInt() == 0)
        }

        else -> null
    }
}
