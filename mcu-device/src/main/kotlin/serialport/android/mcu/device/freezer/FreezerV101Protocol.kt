package serialport.android.mcu.device.freezer

import serialport.android.mcu.core.Command
import serialport.android.mcu.core.Message
import serialport.android.mcu.core.Protocol
import serialport.android.mcu.protocol.Crc16Modbus

/**
 * 小冻柜驱动板 V101 协议。
 *
 * 帧格式：
 * ```
 * TX: 5A A5 LEN 02 ADR CMD PAYLOAD CRC16
 * RX: 5A A5 LEN 02 00 (CMD|0x80) PAYLOAD CRC16
 * ```
 * - 5A A5: 帧头
 * - LEN: 1byte，含类型+地址+命令+数据+校验
 * - 02: 设备类型（固定）
 * - ADR: 地址（TX=01, RX=00）
 * - CMD: 指令。回复指令 = 请求指令 | 0x80
 * - PAYLOAD: 变长数据
 * - CRC16: Modbus CRC16，低字节在前
 */
object FreezerV101Protocol : Protocol {

    private val crc16 = Crc16Modbus()

    override fun encode(command: Command): ByteArray {
        val (cmdId, payload) = encodeCommand(command)
        val p = payload ?: byteArrayOf()
        val body = byteArrayOf(0x02.toByte(), 0x01.toByte(), cmdId.toByte()) + p
        val frame = byteArrayOf(0x5A.toByte(), 0xA5.toByte(), (body.size + 2).toByte()) + body
        val crc = crc16.calculate(frame)
        return frame + crc
    }

    override fun decode(frame: ByteArray): Message? {
        if (frame.size < 8) return null
        if (frame[0] != 0x5A.toByte() || frame[1] != 0xA5.toByte()) return null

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
        is FreezerCommand.LockQuery -> CmdPayload(0x01, byteArrayOf(command.index.toByte()))
        is FreezerCommand.DoorQuery -> CmdPayload(0x02, byteArrayOf(command.index.toByte()))
        is FreezerCommand.Unlock -> CmdPayload(0x03, byteArrayOf(command.index.toByte()))
        is FreezerCommand.Lock -> CmdPayload(0x04, byteArrayOf(command.index.toByte()))
        is FreezerCommand.AdLightMode -> CmdPayload(
            0x05,
            byteArrayOf(command.mode.toByte(), command.delaySec.toByte())
        )

        is FreezerCommand.AdLightSwitch -> CmdPayload(
            0x06,
            byteArrayOf((if (command.on) 1 else 0).toByte())
        )

        is FreezerCommand.CabinetLightMode -> CmdPayload(
            0x07,
            byteArrayOf(command.mode.toByte(), command.delaySec.toByte())
        )

        is FreezerCommand.CabinetLightSwitch -> CmdPayload(
            0x08,
            byteArrayOf((if (command.on) 1 else 0).toByte())
        )

        is FreezerCommand.IRMode -> CmdPayload(
            0x09,
            byteArrayOf(command.mode.toByte(), command.delaySec.toByte())
        )

        is FreezerCommand.ThermostatSwitch -> CmdPayload(
            0x20,
            byteArrayOf((if (command.on) 1 else 0).toByte())
        )

        is FreezerCommand.SetTemp -> CmdPayload(0x21, byteArrayOf(encodeTemp(command.tempCelsius)))
        is FreezerCommand.AutoDefrost -> CmdPayload(
            0x23,
            byteArrayOf(command.intervalHours.toByte(), command.durationMinutes.toByte())
        )

        is FreezerCommand.ManualDefrost -> CmdPayload(
            0x24,
            byteArrayOf(command.durationMinutes.toByte())
        )

        is FreezerCommand.BoardStatusQuery -> CmdPayload(0x25)
        else -> throw IllegalArgumentException("Unsupported: $command")
    }

    private fun decodeMessage(cmd: Int, payload: ByteArray): Message? = when (cmd) {
        // IR trigger is an unsolicited message from device
        0x8A -> FreezerMessage.IRTriggerReport
        // Reply to 0x09 (IR mode set)
        0x89 -> {
            if (payload.isEmpty()) return null
            ActionResult(cmd = 0x09, success = payload[0].toInt() == 0)
        }
        // Replies to 0x01-0x08 follow pattern (cmd | 0x80)
        0x81 -> {
            if (payload.size < 2) return null
            FreezerMessage.LockStatusReport(
                index = payload[0].toInt(),
                locked = payload[1].toInt() != 0, // 0=latched, 1=open (doc says 锁舌状态)
            )
        }

        0x82 -> {
            if (payload.size < 2) return null
            FreezerMessage.DoorStatusReport(
                index = payload[0].toInt(),
                open = payload[1].toInt() == 1, // 0=closed, 1=open
            )
        }

        0x83 -> {
            if (payload.size < 2) return null
            FreezerMessage.UnlockResult(
                index = payload[0].toInt(),
                unlocked = payload[1].toInt() == 1,
            )
        }

        0x84 -> {
            if (payload.size < 2) return null
            FreezerMessage.LockResult(
                index = payload[0].toInt(),
                state = payload[1].toInt(),
            )
        }

        0x85, 0x86, 0x87, 0x88 -> {
            // Generic success/failure replies for 05H~08H
            val reqCmd = cmd xor 0x80
            if (payload.isEmpty()) return null
            ActionResult(cmd = reqCmd, success = payload[0].toInt() == 0)
        }

        0xA0 -> { // reply to 20H
            if (payload.isEmpty()) return null
            ActionResult(cmd = 0x20, success = payload[0].toInt() == 0)
        }

        0xA1 -> { // reply to 21H
            if (payload.isEmpty()) return null
            ActionResult(cmd = 0x21, success = payload[0].toInt() == 0)
        }

        0xA3 -> { // reply to 23H
            if (payload.isEmpty()) return null
            ActionResult(cmd = 0x23, success = payload[0].toInt() == 0)
        }

        0xA4 -> { // reply to 24H
            if (payload.isEmpty()) return null
            ActionResult(cmd = 0x24, success = payload[0].toInt() == 0)
        }

        0xA5 -> { // reply to 25H (board status)
            if (payload.size < 11) return null
            FreezerMessage.BoardStatusReport(
                thermostatOn = payload[0].toInt() == 1,
                realTemp = decodeTemp(payload[1].toInt() and 0xFF),
                targetTemp = decodeTemp(payload[2].toInt() and 0xFF),
                compressorOn = payload[3].toInt() == 1,
                condenserOn = payload[4].toInt() == 1,
                irTriggered = payload[5].toInt() == 1,
                adLightOn = payload[6].toInt() == 1,
                cabinetLightOn = payload[7].toInt() == 1,
                irReportMode = payload[8].toInt(),   // 0=auto, 1=poll
                adLightMode = payload[9].toInt(),    // 0=IR auto, 1=manual
                cabinetLightMode = payload[10].toInt(), // 0=IR auto, 1=manual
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

sealed interface FreezerCommand : Command {
    /** 锁状态查询 01H */
    data class LockQuery(val index: Int) : FreezerCommand

    /** 门状态查询 02H */
    data class DoorQuery(val index: Int) : FreezerCommand

    /** 开锁 03H */
    data class Unlock(val index: Int) : FreezerCommand

    /** 关锁 04H */
    data class Lock(val index: Int) : FreezerCommand

    /** 广告灯控模式 05H */
    data class AdLightMode(val mode: Int, val delaySec: Int) : FreezerCommand

    /** 广告灯手动开关 06H */
    data class AdLightSwitch(val on: Boolean) : FreezerCommand

    /** 柜体灯模式 07H */
    data class CabinetLightMode(val mode: Int, val delaySec: Int) : FreezerCommand

    /** 柜体灯手动开关 08H */
    data class CabinetLightSwitch(val on: Boolean) : FreezerCommand

    /** 红外请求模式 09H */
    data class IRMode(val mode: Int, val delaySec: Int) : FreezerCommand

    /** 温控器开关 20H */
    data class ThermostatSwitch(val on: Boolean) : FreezerCommand

    /** 温度设置 21H 范围 -20℃~50℃ */
    data class SetTemp(val tempCelsius: Float) : FreezerCommand

    /** 自动化霜 23H */
    data class AutoDefrost(val intervalHours: Int, val durationMinutes: Int) : FreezerCommand

    /** 手动强制化霜 24H */
    data class ManualDefrost(val durationMinutes: Int) : FreezerCommand

    /** 板卡运行状态查询 25H */
    data object BoardStatusQuery : FreezerCommand
}

// ─── Messages ────────────────────────────────────────

sealed interface FreezerMessage : Message {
    /** 锁状态 01H reply (0x81) */
    data class LockStatusReport(val index: Int, val locked: Boolean) : FreezerMessage

    /** 门状态 02H reply (0x82) */
    data class DoorStatusReport(val index: Int, val open: Boolean) : FreezerMessage

    /** 开锁结果 03H reply (0x83) */
    data class UnlockResult(val index: Int, val unlocked: Boolean) : FreezerMessage

    /** 关锁结果 04H reply (0x84) */
    data class LockResult(val index: Int, val state: Int) : FreezerMessage

    /** 板卡综合状态 25H reply (0xA5) */
    data class BoardStatusReport(
        val thermostatOn: Boolean,
        val realTemp: Float,
        val targetTemp: Float,
        val compressorOn: Boolean,
        val condenserOn: Boolean,
        val irTriggered: Boolean,
        val adLightOn: Boolean,
        val cabinetLightOn: Boolean,
        val irReportMode: Int,
        val adLightMode: Int,
        val cabinetLightMode: Int,
    ) : FreezerMessage

    /** IR 触发上报 8AH (设备→主机) */
    data object IRTriggerReport : FreezerMessage
}

/** 通用操作结果（中继原始指令 cmd） */
data class ActionResult(val cmd: Int, val success: Boolean) : FreezerMessage
