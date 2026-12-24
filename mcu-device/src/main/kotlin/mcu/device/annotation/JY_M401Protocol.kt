package mcu.device.annotation

import mcu.annotation.*

/**
 * JY-M401 锁控板协议（注解版）。
 *
 * 帧格式：`DB 01 LEN 02 ADR CMD PAYLOAD CRC16`
 * - DB 01: 帧头（固定）
 * - LEN: 1byte
 * - 02: 类型（固定）
 * - ADR: 地址（TX=01, RX=00）
 * - CMD: 指令（回复不回传 0x80 标记，与 FreezerV101 不同）
 * - PAYLOAD: 变长数据
 * - CRC16: Modbus CRC16
 */
@McuProtocol(
    header = [0xDB, 0x01],
    length = LengthField(size = 1, includesHeader = false, includesCommand = true, extra = 4),  // 4 = prefix(2) + CRC(2)
    checksum = ChecksumField(type = ChecksumType.CRC16_MODBUS, target = ChecksumTarget.COMMAND_PAYLOAD),
    prefixBytes = [0x02, 0x01],
)
sealed interface JY_M401Protocol {

    // ═════════════════════════════════════════════════════════
    //  基本控制 01H~04H
    // ═════════════════════════════════════════════════════════

    /** 锁状态查询 01H */
    @Request(command = 0x01)
    data class LockQuery(@Field(order = 0) val index: UByte) : McuCommand, McuMessage

    @Response(command = 0x01)
    data class LockStatusReport(
        @Field(order = 0) val index: UByte,
        @Field(order = 1) val locked: Boolean,
    ) : McuMessage

    /** 门状态查询 02H */
    @Request(command = 0x02)
    data class DoorQuery(@Field(order = 0) val index: UByte) : McuCommand, McuMessage

    @Response(command = 0x02)
    data class DoorStatusReport(
        @Field(order = 0) val index: UByte,
        @Field(order = 1) val open: Boolean,
    ) : McuMessage

    /** 开锁 03H */
    @Request(command = 0x03)
    data class Unlock(@Field(order = 0) val index: UByte) : McuCommand, McuMessage

    @Response(command = 0x03)
    data class UnlockResult(
        @Field(order = 0) val index: UByte,
        @Field(order = 1) val unlocked: Boolean,
    ) : McuMessage

    /** 关锁 04H */
    @Request(command = 0x04)
    data class Lock(@Field(order = 0) val index: UByte) : McuCommand, McuMessage

    @Response(command = 0x04)
    data class LockResult(
        @Field(order = 0) val index: UByte,
        @Field(order = 1) val state: UByte,
    ) : McuMessage

    // ═════════════════════════════════════════════════════════
    //  温控器 20H~25H
    // ═════════════════════════════════════════════════════════

    /** 温控器开关 20H */
    @Request(command = 0x20, noResponse = true)
    data class ThermostatSwitch(@Field(order = 0) val on: Boolean) : McuCommand, McuMessage

    /** 温度设置 21H */
    @Request(command = 0x21, noResponse = true)
    data class SetTemp(@Field(order = 0, scaling = 10f) val tempCelsius: Float) : McuCommand, McuMessage

    /** 自动化霜 23H */
    @Request(command = 0x23, noResponse = true)
    data class AutoDefrost(
        @Field(order = 0) val intervalHours: UByte,
        @Field(order = 1) val durationMinutes: UByte,
    ) : McuCommand, McuMessage

    /** 手动化霜 24H */
    @Request(command = 0x24, noResponse = true)
    data class ManualDefrost(@Field(order = 0) val durationMinutes: UByte) : McuCommand, McuMessage

    /** 温控运行状态查询 25H */
    @Request(command = 0x25)
    data object ThermostatStatusQuery : McuCommand, McuMessage

    @Response(command = 0x25)
    data class ThermostatStatusReport(
        @Field(order = 0) val thermostatOn: Boolean,
        @Field(order = 1, scaling = 10f) val realTemp: Float,
        @Field(order = 2, scaling = 10f) val targetTemp: Float,
        @Field(order = 3) val compressorOn: Boolean,
        @Field(order = 4) val fanOn: Boolean,
    ) : McuMessage

    // ═════════════════════════════════════════════════════════
    //  电源查询 0AH
    // ═════════════════════════════════════════════════════════

    /** 断电查询 0AH */
    @Request(command = 0x0A)
    data object PowerQuery : McuCommand, McuMessage

    @Response(command = 0x0A)
    data class PowerReport(
        @Field(order = 0) val power: UByte,  // 0=市电, 1=电池
        @Field(order = 1, scaling = 10f) val batteryVoltage: Float = 0f,
    ) : McuMessage
}
