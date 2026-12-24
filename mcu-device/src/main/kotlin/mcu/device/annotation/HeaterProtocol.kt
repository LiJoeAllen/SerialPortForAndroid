package mcu.device.annotation

import mcu.annotation.*

/**
 * 加热设备协议（注解版）。
 *
 * 帧格式：`AA 55 LEN CMD PAYLOAD CRC16`
 *
 * | 命令 | 方向 | CMD | PAYLOAD |
 * |------|------|-----|---------|
 * | 设置温度 | 主机→设备 | 0x01 | temp(2byte, int16×10) |
 * | 查询状态 | 主机→设备 | 0x02 | (无) |
 * | 温度上报 | 设备→主机 | 0x81 | current(2) target(2) running(1) |
 * | 错误码 | 设备→主机 | 0x82 | code(1) |
 */
@McuProtocol(
    header = [0xAA, 0x55],
    length = LengthField(size = 1, includesCommand = true),
    checksum = ChecksumField(type = ChecksumType.CRC16_MODBUS, target = ChecksumTarget.COMMAND_PAYLOAD),
)
sealed interface HeaterProtocol {

    /** 设置温度 → 0x81 响应 */
    @Request(command = 0x01)
    @Response(command = 0x81)
    data class SetTemp(
        @Field(order = 0, scaling = 10f) val temp: Float,
        @Field(order = 1) val success: Boolean = true,
    ) : McuCommand, McuMessage

    /** 查询状态 → 0x81 响应（实现 McuMessage：模拟器服务端需要解码请求帧） */
    @Request(command = 0x02)
    data object QueryStatus : McuCommand, McuMessage

    /** 温度上报（响应/主动上报共用） */
    @Response(command = 0x81)
    data class TempReport(
        @Field(order = 0, scaling = 10f) val currentTemp: Float,
        @Field(order = 1, scaling = 10f) val targetTemp: Float,
        @Field(order = 2) val isRunning: Boolean,
    ) : McuMessage

    /** 错误码 */
    @Response(command = 0x82)
    data class HeaterError(@Field(order = 0) val code: UByte) : McuMessage
}
