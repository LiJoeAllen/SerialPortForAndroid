package mcu.annotation

/**
 * 自定义字段转换器接口。
 *
 * 当 [Field] 的自动类型映射（Boolean / Byte / Short / Int / Float(scaling)）
 * 无法满足编码需求时（如 BCD 码、位编码），通过 [FieldConverterRegistry] 注册后使用。
 */
interface FieldConverter<T> {

    /** 该类型的字节数 */
    val byteSize: Int

    /** 将值编码为字节数组 */
    fun toBytes(value: T): ByteArray

    /** 从字节数组解码为值 */
    fun fromBytes(bytes: ByteArray): T
}
