package serialport.android.mcu.device.m109e

import serialport.android.mcu.core.Command
import serialport.android.mcu.core.Message
import serialport.android.mcu.core.Protocol
import serialport.android.mcu.protocol.Crc16Modbus

/**
 * M109E 售货机控制卡协议。
 *
 * 帧格式：20 字节定长
 * ```
 * ADDR(1) CMD(1) DATA(16) CRC16(2)
 * ```
 * - ADDR: 从机地址 1~8（主机=0）
 * - CMD: 指令
 * - DATA: 16 字节，不足补 0
 * - CRC16: Modbus CRC16，低字节在前
 *
 * 通讯方式：一问一答，主机等待 50ms 后读取响应（超时 1s）
 */
class M109EProtocol(
    private val slaveId: Int = 1,
) : Protocol {

    private val crc16 = Crc16Modbus()

    init {
        require(slaveId in 1..8) { "slaveId must be 1..8" }
    }

    override fun encode(command: Command): ByteArray {
        val (cmdId, data) = encodeCommand(command)
        val d = data ?: byteArrayOf()
        val padded = if (d.size >= 16) d.take(16).toByteArray() else d + ByteArray(16 - d.size)
        val frame = byteArrayOf(slaveId.toByte(), cmdId.toByte()) + padded
        val crc = crc16.calculate(frame)
        return frame + crc
    }

    override fun decode(frame: ByteArray): Message? {
        if (frame.size != 20) return null

        val receivedCrc = frame.copyOfRange(18, 20)
        val expectedCrc = crc16.calculate(frame.copyOfRange(0, 18))
        if (!receivedCrc.contentEquals(expectedCrc)) return null

        val cmd = frame[1].toInt() and 0xFF
        val data = frame.copyOfRange(2, 18)

        if (cmd and 0x80 != 0) {
            val errorCode = data[0].toInt() and 0xFF
            return M109EMessage.M109EError(cmd and 0x7F, errorCode)
        }

        return decodeMessage(cmd, data)
    }

    private fun encodeCommand(command: Command): CmdPayload = when (command) {
        is M109ECommand.GetSerial -> CmdPayload(0x01)
        is M109ECommand.MotorPoll -> CmdPayload(0x03)
        is M109ECommand.MotorRun -> CmdPayload(
            0x05, byteArrayOf(
                command.motorIndex.toByte(),
                command.motorType.toByte(),
                command.lightCurtainMode.toByte(),
                command.debounceDelay.toByte(),
                0x00,
                command.timeoutDs.toByte(),
                command.lockTimeDs.toByte(),
            )
        )

        is M109ECommand.ReadTemp -> CmdPayload(0x07)
        is M109ECommand.LaserControl -> CmdPayload(
            0x0B,
            byteArrayOf((if (command.on) 1 else 0).toByte())
        )

        is M109ECommand.ReadLaser -> CmdPayload(0x0C)
        is M109ECommand.ReadLaserCount -> CmdPayload(0x0D)
        is M109ECommand.WriteDO -> CmdPayload(
            0x08,
            byteArrayOf(command.channel.toByte(), (if (command.on) 1 else 0).toByte())
        )

        is M109ECommand.ReadDI -> CmdPayload(0x09)
        is M109ECommand.ReadRHTemp -> CmdPayload(0x10)
        is M109ECommand.ReadSingleSwitch -> CmdPayload(
            0x2A,
            byteArrayOf(command.motorIndex.toByte())
        )

        is M109ECommand.ReadLayerSwitch -> CmdPayload(0x2B)
        is M109ECommand.SetAddress -> CmdPayload(0xFF, byteArrayOf(command.newAddress.toByte()))
        else -> throw IllegalArgumentException("Unsupported: $command")
    }

    private fun decodeMessage(cmd: Int, data: ByteArray): Message? = when (cmd) {
        0x01 -> {
            val id = data.take(12).toByteArray()
            M109EMessage.SerialNumberReport(id)
        }

        0x03 -> {
            M109EMessage.MotorStatusReport(
                status = data[0].toInt(),       // 0=idle, 1=running, 2=done
                runningMotor = data[1].toInt(), // 00~99
                result = data[2].toInt(),       // 0x00=ok, 0x01=overcurrent, etc.
                peakCurrent = ((data[3].toInt() and 0xFF) shl 8) or (data[4].toInt() and 0xFF),
                avgCurrent = ((data[5].toInt() and 0xFF) shl 8) or (data[6].toInt() and 0xFF),
                runTimeMs = ((data[7].toInt() and 0xFF) shl 8) or (data[8].toInt() and 0xFF),
                lightCurtainMs = data[9].toInt() and 0xFF,
            )
        }

        0x05 -> {
            M109EMessage.MotorRunResult(result = data[0].toInt())
        }

        0x07 -> {
            val raw = ((data[0].toInt() and 0xFF) shl 8) or (data[1].toInt() and 0xFF)
            M109EMessage.TempReport(raw.toFloat() / 10f)
        }

        0x0B -> M109EMessage.LaserControlResult(success = data[0].toInt() == 0)
        0x0C -> M109EMessage.ReadLaserReport(status = data[0].toInt())
        0x0D -> {
            val count = ((data[0].toInt() and 0xFF) shl 8) or (data[1].toInt() and 0xFF)
            M109EMessage.LaserCountReport(count)
        }

        0x08 -> M109EMessage.WriteDOResult(success = data[0].toInt() == 0)
        0x09 -> M109EMessage.ReadDIReport(
            di1 = data[0].toInt(), di2 = data[1].toInt(),
            di3 = data[2].toInt(), di4 = data[3].toInt(),
        )

        0x10 -> {
            val temp = ((data[0].toInt() and 0xFF) shl 8) or (data[1].toInt() and 0xFF)
            val hum = ((data[2].toInt() and 0xFF) shl 8) or (data[3].toInt() and 0xFF)
            M109EMessage.RHTempReport(temp.toFloat() / 10f, hum.toFloat() / 10f)
        }

        0x2A -> M109EMessage.ReadSwitchReport(motorIndex = data[0].toInt(), state = data[1].toInt())
        0x2B -> M109EMessage.ReadLayerSwitchReport(data.take(10).map { it.toInt() and 0xFF })
        else -> null
    }

    private data class CmdPayload(val commandId: Int, val data: ByteArray? = null)
}

// ─── Constants ────────────────────────────────────────

/** M109E 电机类型 */
object MotorTypes {
    const val NO_FEEDBACK_SOLENOID = 0x00
    const val TWO_WIRE_FEEDBACK_SOLENOID = 0x01
    const val TWO_WIRE_MOTOR = 0x02
    const val THREE_WIRE_MOTOR = 0x03
    const val ELECTRIC_STRIKE_12S = 0x04
    const val COMMON_POS_TWO_WIRE = 0x05
    const val BELT_SIGNAL_H_L_H = 0x06
    const val HOOK_TIMER_SOLENOID = 0x07
    const val TIMER_SOLENOID = 0x08
    const val THREE_WIRE_FEEDBACK_SOLENOID = 0x09
    const val TWO_WIRE_ALT = 0x0A
    const val THREE_WIRE_ALT = 0x0B
    const val NO_FEEDBACK_SOLENOID_L = 0x0C
    const val COMMON_POS_NO_FEEDBACK = 0x0D
    const val BELT_SIGNAL_H_L_H_ALT = 0x0E
}

/** M109E 电机运行结果码 */
object MotorResults {
    const val SUCCESS = 0x00
    const val OVERCURRENT = 0x01
    const val UNDERCURRENT = 0x02
    const val TIMEOUT = 0x03
    const val LASER_SELF_CHECK_FAILED = 0x04
    const val FEEDBACK_DOOR_NOT_OPEN = 0x05
    const val THREE_WIRE_SWITCH_NOT_PRESSED = 0x0A
}

/** M109E 光幕模式 */
object LightCurtainModes {
    const val DISABLED = 0
    const val STOP_ON_ARRIVAL = 1
    const val STOP_ON_DROP = 2
}

// ─── Commands ────────────────────────────────────────

sealed interface M109ECommand : Command {
    /** 获取序列号 01H */
    data object GetSerial : M109ECommand

    /** 查询电机运行状态 03H */
    data object MotorPoll : M109ECommand

    /** 启动电机 05H */
    data class MotorRun(
        val motorIndex: Int,
        val motorType: Int = MotorTypes.THREE_WIRE_MOTOR,
        val lightCurtainMode: Int = LightCurtainModes.DISABLED,
        val debounceDelay: Int = 15,       // 0.2~5.0秒, 单位0.1s
        val timeoutDs: Int = 0,            // 0=默认7秒, 单位0.1s
        val lockTimeDs: Int = 0,           // 时间锁动作时间, 单位0.1s
    ) : M109ECommand

    /** 读温度 07H */
    data object ReadTemp : M109ECommand

    /** 开关光幕 0BH */
    data class LaserControl(val on: Boolean) : M109ECommand

    /** 读光幕状态 0CH */
    data object ReadLaser : M109ECommand

    /** 读光幕遮挡计时 0DH */
    data object ReadLaserCount : M109ECommand

    /** 开关量输出 08H */
    data class WriteDO(val channel: Int, val on: Boolean) : M109ECommand

    /** 读开关量输入 09H */
    data object ReadDI : M109ECommand

    /** 读温湿度 10H */
    data object ReadRHTemp : M109ECommand

    /** 读单个电机开关 2AH */
    data class ReadSingleSwitch(val motorIndex: Int) : M109ECommand

    /** 读一层电机开关 2BH */
    data object ReadLayerSwitch : M109ECommand

    /** 设置板卡地址 FFH */
    data class SetAddress(val newAddress: Int) : M109ECommand
}

// ─── Messages ────────────────────────────────────────

sealed interface M109EMessage : Message {
    /** 序列号 01H */
    data class SerialNumberReport(val id: ByteArray) : M109EMessage {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is SerialNumberReport) return false
            return id.contentEquals(other.id)
        }

        override fun hashCode() = id.contentHashCode()
        override fun toString() =
            "SerialNumberReport(id=${id.joinToString("") { "%02x".format(it) }})"
    }

    /** 电机状态 03H */
    data class MotorStatusReport(
        val status: Int,          // 0=idle, 1=running, 2=done
        val runningMotor: Int,    // 00~99
        val result: Int,          // MotorResults
        val peakCurrent: Int,     // mA
        val avgCurrent: Int,      // mA
        val runTimeMs: Int,
        val lightCurtainMs: Int,
    ) : M109EMessage

    /** 电机运行启动结果 05H */
    data class MotorRunResult(val result: Int) : M109EMessage

    /** 温度 07H */
    data class TempReport(val celsius: Float) : M109EMessage

    /** 光幕控制结果 0BH */
    data class LaserControlResult(val success: Boolean) : M109EMessage

    /** 光幕状态 0CH */
    data class ReadLaserReport(val status: Int) : M109EMessage

    /** 光幕遮挡计数 0DH */
    data class LaserCountReport(val count: Int) : M109EMessage

    /** DO 结果 08H */
    data class WriteDOResult(val success: Boolean) : M109EMessage

    /** DI 状态 09H */
    data class ReadDIReport(val di1: Int, val di2: Int, val di3: Int, val di4: Int) : M109EMessage

    /** 温湿度 10H */
    data class RHTempReport(val celsius: Float, val humidity: Float) : M109EMessage

    /** 单电机开关 2AH */
    data class ReadSwitchReport(val motorIndex: Int, val state: Int) : M109EMessage

    /** 层电机开关 2BH */
    data class ReadLayerSwitchReport(val states: List<Int>) : M109EMessage

    /** 错误响应 */
    data class M109EError(val cmd: Int, val errorCode: Int) : M109EMessage
}
