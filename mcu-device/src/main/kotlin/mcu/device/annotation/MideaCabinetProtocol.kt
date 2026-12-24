package mcu.device.annotation

import mcu.annotation.*

/**
 * 美的开门柜驱动板 V12 协议（注解版）。
 *
 * 帧格式：`5A A5 LEN 01/00 CMD PAYLOAD CRC16`
 * - 帧头 5A A5
 * - LEN: 1byte（含类型+命令+数据+校验）
 * - 类型: 01=发送(TX), 00=回复(RX)
 * - CMD: 指令。回复指令 = 请求指令 | 0x80
 * - PAYLOAD: 变长数据
 * - CRC16: Modbus CRC16
 *
 * > 注意：发送方类型为 0x01，接收方类型为 0x00。
 * > 框架前缀仅跳过不校验，故一收一发均可正常工作。
 */
@McuProtocol(
    header = [0x5A, 0xA5],
    length = LengthField(size = 1, includesCommand = true, extra = 3),  // extra=type(1)+CRC(2)
    checksum = ChecksumField(type = ChecksumType.CRC16_MODBUS, target = ChecksumTarget.COMMAND_PAYLOAD),
    prefixBytes = [0x01],
)
sealed interface MideaCabinetProtocol {

    // ═════════════════════════════════════════════════════════
    //  锁/门控制 01H~04H
    // ═════════════════════════════════════════════════════════

    /** 锁状态查询 01H → 0x81 */
    @Request(command = 0x01)
    data object LockQuery : McuCommand, McuMessage

    @Response(command = 0x81)
    data class LockStatus(@Field(order = 0) val locked: Boolean) : McuMessage

    /** 门状态查询 02H → 0x82 */
    @Request(command = 0x02)
    data object DoorQuery : McuCommand, McuMessage

    @Response(command = 0x82)
    data class DoorStatus(
        @Field(order = 0) val magnetic: Boolean,  // 磁簧: 0=关 1=开
        @Field(order = 1) val ir: Boolean,        // 红外: 0=关 1=开
    ) : McuMessage

    /** 开锁 03H → 0x83 */
    @Request(command = 0x03)
    data object Unlock : McuCommand, McuMessage

    @Response(command = 0x83)
    data class UnlockResult(@Field(order = 0) val success: Boolean) : McuMessage

    /** 关锁 04H → 0x84 */
    @Request(command = 0x04)
    data object Lock : McuCommand, McuMessage

    @Response(command = 0x84)
    data class LockResult(@Field(order = 0) val success: Boolean) : McuMessage

    // ═════════════════════════════════════════════════════════
    //  灯光 05H
    // ═════════════════════════════════════════════════════════

    /** 灯光控制 05H → 0x85 */
    @Request(command = 0x05)
    data class LightControl(@Field(order = 0) val on: Boolean) : McuCommand, McuMessage

    @Response(command = 0x85)
    data class LightStatus(@Field(order = 0) val on: Boolean) : McuMessage

    // ═════════════════════════════════════════════════════════
    //  温控器 20H~25H
    // ═════════════════════════════════════════════════════════

    /** 温度设置 21H → 0xA1 */
    @Request(command = 0x21)
    data class SetTemp(@Field(order = 0) val tempCelsius: Byte) : McuCommand, McuMessage

    @Response(command = 0xA1)
    data class SetTempResult(@Field(order = 0) val success: Boolean) : McuMessage

    /** 自动化霜 23H → 0xA3 */
    @Request(command = 0x23)
    data class AutoDefrost(
        @Field(order = 0) val intervalHours: UByte,
        @Field(order = 1) val durationMinutes: UByte,
    ) : McuCommand, McuMessage

    @Response(command = 0xA3)
    data class DefrostResult(@Field(order = 0) val success: Boolean) : McuMessage

    /** 手动化霜 24H → 0xA4 */
    @Request(command = 0x24)
    data class ManualDefrost(@Field(order = 0) val durationMinutes: UByte) : McuCommand, McuMessage

    @Response(command = 0xA4)
    data class ManualDefrostResult(@Field(order = 0) val success: Boolean) : McuMessage

    /** 温控状态查询 25H → 0xA5 */
    @Request(command = 0x25)
    data object ThermostatQuery : McuCommand, McuMessage

    @Response(command = 0xA5)
    data class ThermostatStatus(
        @Field(order = 0) val thermostatOn: Boolean,
        @Field(order = 1) val realTemp: Byte,
        @Field(order = 2) val targetTemp: Byte,
        @Field(order = 3) val compressorOn: Boolean,
        @Field(order = 4) val condenserOn: Boolean,
        @Field(order = 5) val fanOn: Boolean,
    ) : McuMessage
}
