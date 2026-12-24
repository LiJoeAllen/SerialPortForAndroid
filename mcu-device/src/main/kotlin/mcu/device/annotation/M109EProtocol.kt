package mcu.device.annotation

import mcu.annotation.*

/**
 * M109E 售货机控制卡协议（注解版）。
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
 * 注意：M109E 自带从机地址（无帧头），使用 fixedFrameSize=20，
 * 从机地址通过每个命令/响应的 prefix 附加。
 *
 * 当前注解版本将从机地址作为 prefixBytes 处理，简化实现。
 */
@McuProtocol(
    header = [],
    length = LengthField(size = 0),
    checksum = ChecksumField(type = ChecksumType.CRC16_MODBUS),
    fixedFrameSize = 20,
    prefixBytes = [],  // 从机地址在 sendAndWait 时由外部传入
)
sealed interface M109EProtocol {

    /** 获取序列号 01H */
    @Request(command = 0x01)
    data object GetSerial : McuCommand, McuMessage

    @Response(command = 0x01)
    data class SerialNumberReport(
        @Field(order = 0, size = 12) val id: ByteArray,
    ) : McuMessage {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is SerialNumberReport) return false
            return id.contentEquals(other.id)
        }
        override fun hashCode() = id.contentHashCode()
    }

    /** 查询电机状态 03H */
    @Request(command = 0x03)
    data object MotorPoll : McuCommand, McuMessage

    @Response(command = 0x03)
    data class MotorStatusReport(
        @Field(order = 0) val status: UByte,
        @Field(order = 1) val runningMotor: UByte,
        @Field(order = 2) val result: UByte,
        @Field(order = 3) val peakCurrent: UShort,
        @Field(order = 5) val avgCurrent: UShort,
        @Field(order = 7) val runTimeMs: UShort,
        @Field(order = 9) val lightCurtainMs: UByte,
    ) : McuMessage

    /** 启动电机 05H */
    @Request(command = 0x05)
    data class MotorRun(
        @Field(order = 0) val motorIndex: UByte,
        @Field(order = 1) val motorType: UByte,
        @Field(order = 2) val lightCurtainMode: UByte,
        @Field(order = 3) val debounceDelay: UByte,
        @Field(order = 4) val reserved: UByte = 0u,
        @Field(order = 5) val timeoutDs: UByte,
        @Field(order = 6) val lockTimeDs: UByte,
    ) : McuCommand, McuMessage

    @Response(command = 0x05)
    data class MotorRunResult(@Field(order = 0) val result: UByte) : McuMessage

    /** 读温度 07H */
    @Request(command = 0x07)
    data object ReadTemp : McuCommand, McuMessage

    @Response(command = 0x07)
    data class TempReport(@Field(order = 0, scaling = 10f) val celsius: Float) : McuMessage

    /** 开关光幕 0BH */
    @Request(command = 0x0B)
    data class LaserControl(@Field(order = 0) val on: Boolean) : McuCommand, McuMessage

    @Response(command = 0x0B)
    data class LaserControlResult(@Field(order = 0) val success: Boolean) : McuMessage

    /** 读光幕状态 0CH */
    @Request(command = 0x0C)
    data object ReadLaser : McuCommand, McuMessage

    @Response(command = 0x0C)
    data class ReadLaserReport(@Field(order = 0) val status: UByte) : McuMessage

    /** 读光幕遮挡计数 0DH */
    @Request(command = 0x0D)
    data object ReadLaserCount : McuCommand, McuMessage

    @Response(command = 0x0D)
    data class LaserCountReport(@Field(order = 0) val count: UShort) : McuMessage

    /** 开关量输出 08H */
    @Request(command = 0x08)
    data class WriteDO(
        @Field(order = 0) val channel: UByte,
        @Field(order = 1) val on: Boolean,
    ) : McuCommand, McuMessage

    @Response(command = 0x08)
    data class WriteDOResult(@Field(order = 0) val success: Boolean) : McuMessage

    /** 读开关量输入 09H */
    @Request(command = 0x09)
    data object ReadDI : McuCommand, McuMessage

    @Response(command = 0x09)
    data class ReadDIReport(
        @Field(order = 0) val di1: UByte,
        @Field(order = 1) val di2: UByte,
        @Field(order = 2) val di3: UByte,
        @Field(order = 3) val di4: UByte,
    ) : McuMessage

    /** 读温湿度 10H */
    @Request(command = 0x10)
    data object ReadRHTemp : McuCommand, McuMessage

    @Response(command = 0x10)
    data class RHTempReport(
        @Field(order = 0, scaling = 10f) val celsius: Float,
        @Field(order = 2, scaling = 10f) val humidity: Float,
    ) : McuMessage

    /** 读单个电机开关 2AH */
    @Request(command = 0x2A)
    data class ReadSingleSwitch(@Field(order = 0) val motorIndex: UByte) : McuCommand, McuMessage

    @Response(command = 0x2A)
    data class ReadSwitchReport(
        @Field(order = 0) val motorIndex: UByte,
        @Field(order = 1) val state: UByte,
    ) : McuMessage

    /** 读一层电机开关 2BH */
    @Request(command = 0x2B)
    data object ReadLayerSwitch : McuCommand, McuMessage

    @Response(command = 0x2B)
    data class ReadLayerSwitchReport(@Field(order = 0, size = 10) val states: ByteArray) : McuMessage {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is ReadLayerSwitchReport) return false
            return states.contentEquals(other.states)
        }
        override fun hashCode() = states.contentHashCode()
    }

    /** 设置板卡地址 FFH */
    @Request(command = 0xFF, noResponse = true)
    data class SetAddress(@Field(order = 0) val newAddress: UByte) : McuCommand, McuMessage
}
