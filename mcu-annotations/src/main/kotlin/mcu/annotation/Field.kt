package mcu.annotation

/**
 * 字段级别注解 —— 标记数据类属性在帧负载中的位置和序列化方式。
 *
 * ## 自动类型映射
 *
 * | Kotlin 类型      | 字节数 | 说明                 |
 * |-----------------|--------|---------------------|
 * | Boolean         | 1      | 0x00=false, 0x01=true |
 * | Byte / UByte    | 1      | 大端                 |
 * | Short / UShort  | 2      | 大端                 |
 * | Int / UInt      | 4      | 大端                 |
 * | ByteArray       | size   | 需显式指定 size      |
 *
 * ## 值缩放（温度等浮点场景）
 *
 * ```kotlin
 * @Field(order = 0, scaling = 10f) val temp: Float  // 25.0f ↔ 0x00FA (250)
 * ```
 *
 * ## 自定义转换器
 *
 * ```kotlin
 * // 注册
 * FieldConverterRegistry.register("temp", TempCelsiusConverter)
 *
 * // 使用
 * @Field(order = 1, converter = "temp") val realTemp: Float
 * ```
 *
 * @param order     字段在负载中的顺序（从 0 开始）
 * @param size      字节数（0 = 自动检测，ByteArray 必须指定）
 * @param scaling   值缩放因子（仅 Float 有效，encode = value * scaling, decode = raw / scaling）
 * @param converter 自定义转换器注册名（注册到 [FieldConverterRegistry] 后使用）
 */
@Target(AnnotationTarget.PROPERTY)
@Retention(AnnotationRetention.RUNTIME)
annotation class Field(
    val order: Int,
    val size: Int = 0,
    val scaling: Float = 1f,
    val converter: String = "",
)
