package serialport.android.mcu.device.heater

import serialport.android.mcu.core.Command
import serialport.android.mcu.core.Message
import serialport.android.mcu.protocol.Crc16Modbus
import serialport.android.mcu.protocol.SimpleFrameProtocol

/**
 * 加热设备协议示例。
 *
 * 协议格式：
 * ```
 * AA 55 LEN CMD PAYLOAD CRC16
 * ```
 *
 * 命令定义：
 * - 0x01: 设置温度 [温度值 2字节]
 * - 0x02: 查询状态 [无负载]
 *
 * 消息定义：
 * - 0x81: 温度上报 [当前温度 2字节, 目标温度 2字节, 运行状态 1字节]
 * - 0x82: 错误码 [错误码 1字节]
 */

// ---- 业务命令 ----
sealed interface HeaterCommand : Command
data class SetTemp(val value: Float) : HeaterCommand
data object QueryStatus : HeaterCommand

// ---- 业务消息 ----
sealed interface HeaterMessage : Message
data class TempReport(
    val currentTemp: Float,
    val targetTemp: Float,
    val isRunning: Boolean,
) : HeaterMessage

data class HeaterError(val code: Int) : HeaterMessage

/** 温度值缩放因子：发送时 float × 10 → int16 */
private const val TEMP_SCALE = 10

/**
 * 加热设备协议实现。
 *
 * 使用方式：
 * ```
 * val protocol = SimpleHeaterProtocol()
 * val cmd = SetTemp(5f)
 * val bytes = protocol.encode(cmd) // → AA 55 04 01 00 32 CRC16
 * ```
 */
class SimpleHeaterProtocol : SimpleFrameProtocol(
    header = byteArrayOf(0xAA.toByte(), 0x55.toByte()),
    lengthSize = 1,
    lengthIncludesHeader = false,
    checksum = Crc16Modbus(),
    checksumCoverage = serialport.android.mcu.protocol.ChecksumCoverage.PAYLOAD_COMMAND,
) {
    override fun encodeCommand(command: Command): ProtocolPayload = when (command) {
        is SetTemp -> {
            val tempInt = (command.value * TEMP_SCALE).toInt().coerceIn(0, 1000)
            ProtocolPayload(
                commandId = 0x01,
                payload = byteArrayOf(
                    ((tempInt shr 8) and 0xFF).toByte(),
                    (tempInt and 0xFF).toByte(),
                ),
            )
        }

        is QueryStatus -> ProtocolPayload(commandId = 0x02)
        else -> throw IllegalArgumentException("Unsupported command: $command")
    }

    override fun decodeMessage(cmd: Int, payload: ByteArray): Message? = when (cmd) {
        0x81 -> {
            // 温度上报：currentTemp(2byte) + targetTemp(2byte) + isRunning(1byte)
            if (payload.size < 5) return null
            val currentRaw = ((payload[0].toInt() and 0xFF) shl 8) or (payload[1].toInt() and 0xFF)
            val targetRaw = ((payload[2].toInt() and 0xFF) shl 8) or (payload[3].toInt() and 0xFF)
            TempReport(
                currentTemp = currentRaw.toFloat() / TEMP_SCALE,
                targetTemp = targetRaw.toFloat() / TEMP_SCALE,
                isRunning = payload[4].toInt() != 0,
            )
        }

        0x82 -> {
            if (payload.isEmpty()) return null
            HeaterError(code = payload[0].toInt() and 0xFF)
        }

        else -> null
    }
}
