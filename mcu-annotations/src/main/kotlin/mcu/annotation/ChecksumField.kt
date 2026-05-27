package mcu.annotation

/**
 * 校验字段配置注解，配合 [McuProtocol] 使用。
 *
 * @param type   校验算法类型
 * @param target 校验覆盖范围
 */
@Retention(AnnotationRetention.RUNTIME)
annotation class ChecksumField(
    val type: ChecksumType = ChecksumType.CRC16_MODBUS,
    val target: ChecksumTarget = ChecksumTarget.COMMAND_PAYLOAD,
)

/** 校验算法类型 */
enum class ChecksumType {
    /** 无校验 */
    NONE,

    /** CRC-8 (多项式 0x31，初始 0xFF) */
    CRC8,

    /** CRC-16/MODBUS (多项式 0x8005，初始 0xFFFF，输出异或 0x0000) */
    CRC16_MODBUS,

    /** CRC-16/CCITT (多项式 0x1021，初始 0xFFFF) */
    CRC16_CCITT,

    /** XOR 异或和（所有字节异或） */
    XOR,

    /** SUM 累加和（所有字节相加，保留低 8 位） */
    SUM,

    /** SUM_INVERTED（(~sum)+1，即累加和的补码，净水机协议使用） */
    SUM_INVERTED,
}

/** 校验覆盖范围 */
enum class ChecksumTarget {
    /** 整帧（含帧头、长度、命令、负载） */
    ALL,

    /** 命令 + 负载（最常见） */
    COMMAND_PAYLOAD,

    /** 仅负载字段 */
    PAYLOAD_ONLY,
}
