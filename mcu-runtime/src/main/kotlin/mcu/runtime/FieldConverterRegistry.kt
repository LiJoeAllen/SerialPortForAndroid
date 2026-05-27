package mcu.runtime

import mcu.annotation.FieldConverter

/**
 * 字段转换器注册表 —— 注册自定义序列化/反序列化逻辑。
 *
 * 使用方式：
 * ```kotlin
 * // 1. 定义转换器
 * object TempCelsiusConverter : FieldConverter<Float> {
 *     override val byteSize: Int = 2
 *     override fun toBytes(value: Float) = byteArrayOf(...)
 *     override fun fromBytes(bytes: ByteArray): Float = ...
 * }
 *
 * // 2. 注册
 * FieldConverterRegistry.register("temp", TempCelsiusConverter)
 *
 * // 3. 在 @Field 中使用
 * @Field(order = 1, converter = "temp")
 * val temp: Float
 * ```
 */
object FieldConverterRegistry {

    private val converters = mutableMapOf<String, FieldConverter<*>>()

    /**
     * 注册自定义转换器。
     * @param name 引用名称（在 @Field(converter = "...") 中使用）
     * @param converter 转换器实例
     */
    fun register(name: String, converter: FieldConverter<*>) {
        converters[name] = converter
    }

    /** 获取已注册的转换器。 */
    fun get(name: String): FieldConverter<*>? = converters[name]

    /** 注销转换器。 */
    fun unregister(name: String) {
        converters.remove(name)
    }

    /** 清空全部。 */
    fun clear() {
        converters.clear()
    }
}
