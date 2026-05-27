package mcu.annotation

/**
 * 协议长度字段配置注解，配合 [McuProtocol] 使用。
 *
 * ## 变长帧（size = 1 或 2）
 * 帧中包含长度字段，表示从某偏移开始的字节数：
 * ```
 * [HEADER] [LENGTH] [PREFIX] [CMD] [PAYLOAD...] [CHECKSUM]
 * ```
 *
 * 长度值的计算公式为：
 * ```
 * lengthValue =
 *     (includesHeader ? header.size : 0) +
 *     (includesCommand ? 1 + payload.size : payload.size) +
 *     extra
 * ```
 *
 * ## 常见协议示例
 *
 * | 协议 | size | extra | 说明 |
 * |------|------|-------|------|
 * | 加热器 AA55 | 1 | 0 | 长度 = CMD + PAYLOAD |
 * | FreezerV101 | 1 | 4 | 长度 = PREFIX(2) + CMD + PAYLOAD + CRC(2) |
 * | JY-M401 | 1 | 4 | 同上 |
 *
 * ## 无长度字段（size = 0）
 * 帧中无长度字段，帧大小由 [McuProtocol.fixedFrameSize] 或隐式决定。
 *
 * @param size            长度字段字节数：0=无长度, 1=单字节, 2=双字节大端
 * @param includesHeader  长度值是否包含帧头字节数
 * @param includesCommand 长度值是否包含命令字节（false = 仅计算负载）
 * @param extra           额外字节数，当长度包含 prefix 或 checksum 时使用
 */
@Retention(AnnotationRetention.RUNTIME)
annotation class LengthField(
    val size: Int = 1,
    val includesHeader: Boolean = false,
    val includesCommand: Boolean = true,
    val extra: Int = 0,
)
