package mcu.device.annotation

import mcu.annotation.*

/**
 * 小冻柜驱动板 V101 协议（注解版）。
 *
 * 帧格式：`5A A5 LEN 02 ADR CMD PAYLOAD CRC16`
 * - 帧头 5A A5
 * - LEN: 1byte，含类型+地址+命令+数据+校验 (2+addr+1+payload+2) = 6+payload.size
 * - 02: 设备类型（固定）
 * - ADR: 地址（TX=01, RX=00）
 * - CMD: 指令。回复指令 = 请求指令 | 0x80
 * - PAYLOAD: 变长数据
 * - CRC16: Modbus CRC16，低字节在前
 */
@McuProtocol(
    header = [0x5A, 0xA5],
    length = LengthField(size = 1, includesHeader = false, includesCommand = true, extra = 4),  // 4 = prefix(2) + CRC(2)
    checksum = ChecksumField(type = ChecksumType.CRC16_MODBUS, target = ChecksumTarget.COMMAND_PAYLOAD),
    prefixBytes = [0x02, 0x01],
)
sealed interface FreezerV101Protocol {

    // ═════════════════════════════════════════════════════════
    //  锁控制 01H~04H
    // ═════════════════════════════════════════════════════════

    /** 锁状态查询 01H → 0x81 */
    @Request(command = 0x01)
    data class LockQuery(@Field(order = 0) val index: UByte) : McuCommand, McuMessage

    /** 锁状态回复 0x81 */
    @Response(command = 0x81)
    data class LockStatusReport(
        @Field(order = 0) val index: UByte,
        @Field(order = 1) val locked: Boolean,  // 0=弹开, 1=锁止
    ) : McuMessage

    /** 门状态查询 02H → 0x82 */
    @Request(command = 0x02)
    data class DoorQuery(@Field(order = 0) val index: UByte) : McuCommand, McuMessage

    /** 门状态回复 0x82 */
    @Response(command = 0x82)
    data class DoorStatusReport(
        @Field(order = 0) val index: UByte,
        @Field(order = 1) val open: Boolean,  // 0=关, 1=开
    ) : McuMessage

    /** 开锁 03H → 0x83 */
    @Request(command = 0x03)
    data class Unlock(@Field(order = 0) val index: UByte) : McuCommand, McuMessage

    /** 开锁结果 0x83 */
    @Response(command = 0x83)
    data class UnlockResult(
        @Field(order = 0) val index: UByte,
        @Field(order = 1) val unlocked: Boolean,
    ) : McuMessage

    /** 关锁 04H → 0x84 */
    @Request(command = 0x04)
    data class Lock(@Field(order = 0) val index: UByte) : McuCommand, McuMessage

    /** 关锁结果 0x84 */
    @Response(command = 0x84)
    data class LockResult(
        @Field(order = 0) val index: UByte,
        @Field(order = 1) val state: UByte,
    ) : McuMessage

    // ═════════════════════════════════════════════════════════
    //  灯光控制 05H~08H
    // ═════════════════════════════════════════════════════════

    /** 广告灯模式 05H */
    @Request(command = 0x05, noResponse = true)
    data class AdLightMode(
        @Field(order = 0) val mode: UByte,
        @Field(order = 1) val delaySec: UByte,
    ) : McuCommand

    /** 广告灯开关 06H */
    @Request(command = 0x06, noResponse = true)
    data class AdLightSwitch(@Field(order = 0) val on: Boolean) : McuCommand

    /** 柜体灯模式 07H */
    @Request(command = 0x07, noResponse = true)
    data class CabinetLightMode(
        @Field(order = 0) val mode: UByte,
        @Field(order = 1) val delaySec: UByte,
    ) : McuCommand

    /** 柜体灯开关 08H */
    @Request(command = 0x08, noResponse = true)
    data class CabinetLightSwitch(@Field(order = 0) val on: Boolean) : McuCommand

    // ═════════════════════════════════════════════════════════
    //  红外 09H
    // ═════════════════════════════════════════════════════════

    /** 红外模式设置 09H */
    @Request(command = 0x09, noResponse = true)
    data class IRMode(
        @Field(order = 0) val mode: UByte,
        @Field(order = 1) val delaySec: UByte,
    ) : McuCommand

    // ═════════════════════════════════════════════════════════
    //  温控器 20H~25H
    // ═════════════════════════════════════════════════════════

    /** 温控器开关 20H */
    @Request(command = 0x20, noResponse = true)
    data class ThermostatSwitch(@Field(order = 0) val on: Boolean) : McuCommand

    /** 温度设置 21H */
    @Request(command = 0x21, noResponse = true)
    data class SetTemp(@Field(order = 0, scaling = 10f) val tempCelsius: Float) : McuCommand, McuMessage

    /** 自动化霜 23H */
    @Request(command = 0x23, noResponse = true)
    data class AutoDefrost(
        @Field(order = 0) val intervalHours: UByte,
        @Field(order = 1) val durationMinutes: UByte,
    ) : McuCommand

    /** 手动化霜 24H */
    @Request(command = 0x24, noResponse = true)
    data class ManualDefrost(@Field(order = 0) val durationMinutes: UByte) : McuCommand

    /** 板卡状态查询 25H → 0xA5 */
    @Request(command = 0x25)
    data object BoardStatusQuery : McuCommand, McuMessage

    /** 板卡状态回复 0xA5 */
    @Response(command = 0xA5)
    data class BoardStatusReport(
        @Field(order = 0) val thermostatOn: Boolean,
        @Field(order = 1, scaling = 10f) val realTemp: Float,
        @Field(order = 2, scaling = 10f) val targetTemp: Float,
        @Field(order = 3) val compressorOn: Boolean,
        @Field(order = 4) val condenserOn: Boolean,
        @Field(order = 5) val irTriggered: Boolean,
        @Field(order = 6) val adLightOn: Boolean,
        @Field(order = 7) val cabinetLightOn: Boolean,
        @Field(order = 8) val irReportMode: UByte,
        @Field(order = 9) val adLightMode: UByte,
        @Field(order = 10) val cabinetLightMode: UByte,
    ) : McuMessage

    // ═════════════════════════════════════════════════════════
    //  主动上报事件
    // ═════════════════════════════════════════════════════════

    /** IR 触发上报 8AH（设备→主机，主动上报） */
    @Event(command = 0x8A)
    data object IRTriggerReport : McuMessage
}
