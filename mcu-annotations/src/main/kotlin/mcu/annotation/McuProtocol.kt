package mcu.annotation

/**
 * 协议帧级注解 —— 标记一个 sealed interface 为 MCU 协议定义。
 *
 * 该 sealed interface 内部应包含用 [Request], [Response], [Event] 注解的数据类。
 *
 * ## 使用方式
 *
 * ```kotlin
 * @McuProtocol(
 *     header = [0xAA, 0x55],
 *     length = LengthField(size = 1),
 *     checksum = ChecksumField(type = ChecksumType.CRC16_MODBUS)
 * )
 * sealed interface Heater {
 *
 *     @Request(command = 0x01)
 *     @Response(command = 0x81)
 *     data class SetTemp(@Field(0) val temp: Float) : McuCommand, McuMessage
 *
 *     @Request(command = 0x03, noResponse = true)
 *     data class Unlock(@Field(0) val index: UByte) : McuCommand
 *
 *     @Event(command = 0x8A)
 *     data object IRTriggered : McuMessage
 * }
 * ```
 *
 * ## 帧结构示意
 *
 * 基础帧格式（各段由注解参数控制是否出现）：
 * ```
 * [HEADER] [LENGTH] [PREFIX_BYTES] [COMMAND] [PAYLOAD...] [CHECKSUM]
 * ```
 *
 * @param header         帧头字节序列（如 [0xAA, 0x55]），空数组 = 无帧头
 * @param length         长度字段配置，[LengthField(size=0)] = 无长度字段
 * @param checksum       校验字段配置，[ChecksumField(type=NONE)] = 无校验
 * @param fixedFrameSize 定长帧模式（非零时帧大小固定，忽略 length 字段）
 * @param prefixBytes    命令字节前的固定字节（如 FreezerV101 的 [0x02, 0x01]）
 */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.RUNTIME)
annotation class McuProtocol(
    val header: IntArray = [],
    val length: LengthField = LengthField(),
    val checksum: ChecksumField = ChecksumField(type = ChecksumType.NONE),
    val fixedFrameSize: Int = 0,
    val prefixBytes: IntArray = [],
)
