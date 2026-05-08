package serialport.android.mcu.device.jy_m401

import serialport.android.mcu.core.Command
import serialport.android.mcu.core.Message
import serialport.android.mcu.core.Protocol
import serialport.android.mcu.protocol.Crc16Modbus

/**
 * JY-M401 锁控板协议。
 *
 * 帧格式：
 * ```
 * DB 01 LEN 02 ADR CMD PAYLOAD CRC16
 * ```
 * - DB 01: 帧头+帧序（固定）
 * - LEN: 1byte，含类型+地址+命令+数据+校验
 * - 02: 类型（固定）
 * - ADR: 地址（TX=01, RX=00）
 * - CMD: 指令
 * - PAYLOAD: 变长数据
 * - CRC16: Modbus CRC16，低字节在前
 */
object JY_M401Protocol : Protocol {

    private val crc16 = Crc16Modbus()

    override fun encode(command: Command): ByteArray {
        val (cmdId, payload) = encodeCommand(command)
        val p = payload ?: byteArrayOf()
        val body = byteArrayOf(0x02.toByte(), 0x01.toByte(), cmdId.toByte()) + p
        val frame = byteArrayOf(0xDB.toByte(), 0x01.toByte(), (body.size + 2).toByte()) + body
        val crc = crc16.calculate(frame)
        return frame + crc
    }

    override fun decode(frame: ByteArray): Message? {
        if (frame.size < 8) return null
        if (frame[0] != 0xDB.toByte() || frame[1] != 0x01.toByte()) return null

        val len = frame[2].toInt() and 0xFF
        if (frame.size < len + 3) return null

        if (frame[3].toInt() != 0x02) return null

        val receivedCrc = frame.copyOfRange(frame.size - 2, frame.size)
        val expectedCrc = crc16.calculate(frame.copyOfRange(0, frame.size - 2))
        if (!receivedCrc.contentEquals(expectedCrc)) return null

        val cmd = frame[5].toInt() and 0xFF
        val payload = frame.copyOfRange(6, frame.size - 2)

        return decodeMessage(cmd, payload)
    }

    private fun encodeCommand(command: Command): CmdPayload = when (command) {
        is JY_M401Command.LockQuery -> CmdPayload(0x01, byteArrayOf(command.index.toByte()))
        is JY_M401Command.DoorQuery -> CmdPayload(0x02, byteArrayOf(command.index.toByte()))
        is JY_M401Command.Unlock -> CmdPayload(0x03, byteArrayOf(command.index.toByte()))
        is JY_M401Command.Lock -> CmdPayload(0x04, byteArrayOf(command.index.toByte()))
        is JY_M401Command.ThermostatSwitch -> CmdPayload(
            0x20,
            byteArrayOf((if (command.on) 1 else 0).toByte())
        )

        is JY_M401Command.SetTemp -> CmdPayload(0x21, byteArrayOf(encodeTemp(command.tempCelsius)))
        is JY_M401Command.AutoDefrost -> CmdPayload(
            0x23,
            byteArrayOf(command.intervalHours.toByte(), command.durationMinutes.toByte())
        )

        is JY_M401Command.ManualDefrost -> CmdPayload(
            0x24,
            byteArrayOf(command.durationMinutes.toByte())
        )

        is JY_M401Command.ThermostatStatusQuery -> CmdPayload(0x25)
        is JY_M401Command.PowerQuery -> CmdPayload(0x0A)
        else -> throw IllegalArgumentException("Unsupported: $command")
    }

    private fun decodeMessage(cmd: Int, payload: ByteArray): Message? = when (cmd) {
        0x0A -> {
            if (payload.size < 2) return null
            val power = payload[0].toInt()
            val batteryV = if (power == 1) {
                (payload[1].toInt() and 0xFF) * 0.1f
            } else null
            JY_M401Message.PowerReport(power = power, batteryVoltage = batteryV)
        }

        0x01 -> {
            if (payload.size < 2) return null
            JY_M401Message.LockStatusReport(
                index = payload[0].toInt(),
                locked = payload[1].toInt() == 0,
            )
        }

        0x02 -> {
            if (payload.size < 2) return null
            JY_M401Message.DoorStatusReport(
                index = payload[0].toInt(),
                open = payload[1].toInt() == 1,
            )
        }

        0x03 -> {
            if (payload.size < 2) return null
            JY_M401Message.UnlockResult(
                index = payload[0].toInt(),
                unlocked = payload[1].toInt() == 1,
            )
        }

        0x04 -> {
            if (payload.size < 2) return null
            JY_M401Message.LockResult(
                index = payload[0].toInt(),
                state = payload[1].toInt(),
            )
        }

        0x25 -> {
            if (payload.size < 5) return null
            JY_M401Message.ThermostatStatusReport(
                thermostatOn = payload[0].toInt() == 1,
                realTemp = decodeTemp(payload[1].toInt() and 0xFF),
                targetTemp = decodeTemp(payload[2].toInt() and 0xFF),
                compressorOn = payload[3].toInt() == 1,
                fanOn = payload[4].toInt() == 1,
            )
        }

        0x23, 0x21, 0x24, 0x20 -> {
            if (payload.isEmpty()) return null
            JY_M401Message.ThermostatActionResult(
                cmd = cmd,
                success = payload[0].toInt() == 0,
            )
        }

        else -> null
    }

    private fun encodeTemp(celsius: Float): Byte {
        val intVal = (celsius * 10).toInt().coerceIn(-100, 500)
        val encoded = if (intVal >= 0) intVal else 256 + intVal
        return encoded.toByte()
    }

    private fun decodeTemp(raw: Int): Float {
        val value = if (raw > 127) raw - 256 else raw
        return value / 10f
    }

    private data class CmdPayload(val commandId: Int, val payload: ByteArray? = null)
}

// ─── Commands ────────────────────────────────────────

sealed interface JY_M401Command : Command {
    /** 锁状态查询 01H */
    data class LockQuery(val index: Int) : JY_M401Command

    /** 门状态查询 02H */
    data class DoorQuery(val index: Int) : JY_M401Command

    /** 开锁 03H */
    data class Unlock(val index: Int) : JY_M401Command

    /** 关锁 04H */
    data class Lock(val index: Int) : JY_M401Command

    /** 温控器开关 20H */
    data class ThermostatSwitch(val on: Boolean) : JY_M401Command

    /** 温度设置 21H */
    data class SetTemp(val tempCelsius: Float) : JY_M401Command

    /** 自动化霜设置 23H */
    data class AutoDefrost(val intervalHours: Int, val durationMinutes: Int) : JY_M401Command

    /** 手动化霜 24H */
    data class ManualDefrost(val durationMinutes: Int) : JY_M401Command

    /** 温控器运行状态查询 25H */
    data object ThermostatStatusQuery : JY_M401Command

    /** 断电查询 0AH */
    data object PowerQuery : JY_M401Command
}

// ─── Messages ────────────────────────────────────────

sealed interface JY_M401Message : Message {
    /** 断电查询回复 0AH */
    data class PowerReport(
        val power: Int,          // 0=市电, 1=电池
        val batteryVoltage: Float?, // null when on mains
    ) : JY_M401Message

    /** 锁状态回复 01H */
    data class LockStatusReport(
        val index: Int,
        val locked: Boolean,
    ) : JY_M401Message

    /** 门状态回复 02H */
    data class DoorStatusReport(
        val index: Int,
        val open: Boolean,
    ) : JY_M401Message

    /** 开锁结果 03H */
    data class UnlockResult(
        val index: Int,
        val unlocked: Boolean,
    ) : JY_M401Message

    /** 关锁结果 04H */
    data class LockResult(
        val index: Int,
        val state: Int, // 0=locking, 1=locked, 2=not executed
    ) : JY_M401Message

    /** 温控器状态回复 25H */
    data class ThermostatStatusReport(
        val thermostatOn: Boolean,
        val realTemp: Float,
        val targetTemp: Float,
        val compressorOn: Boolean,
        val fanOn: Boolean,
    ) : JY_M401Message

    /** 温控操作通用结果 (20H~24H) */
    data class ThermostatActionResult(
        val cmd: Int,
        val success: Boolean,
    ) : JY_M401Message
}
