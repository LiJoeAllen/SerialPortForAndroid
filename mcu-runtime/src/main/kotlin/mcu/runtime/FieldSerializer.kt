package mcu.runtime

import kotlin.reflect.KClass
import kotlin.reflect.KProperty
import kotlin.reflect.full.findAnnotation
import kotlin.reflect.full.memberProperties
import mcu.annotation.FieldConverter

/**
 * 字段序列化/反序列化工具。
 *
 * 自动处理布尔、字节、短整型、整型、浮点数（缩放）、字符串、字节数组，
 * 支持通过 [FieldConverterRegistry] 注册自定义转换器。
 */
internal object FieldSerializer {

    fun serializeFields(instance: Any): ByteArray {
        val props = getAnnotatedFields(instance::class)
        return props.flatMap { prop ->
            val ann = prop.findAnnotation<mcu.annotation.Field>()!!
            serializeValue(prop.call(instance), prop, ann)
        }.toByteArray()
    }

    @Suppress("UNCHECKED_CAST")
    fun <T : Any> deserializeFields(kClass: KClass<T>, data: ByteArray): T {
        val props = getAnnotatedFields(kClass)
        val values = mutableMapOf<String, Any?>()
        var offset = 0
        for (prop in props) {
            val ann = prop.findAnnotation<mcu.annotation.Field>()!!
            values[prop.name] = deserializeValue(prop, ann, data, offset)
            offset += fieldByteSize(prop, ann)
        }
        val ctor = kClass.constructors.first()
        val args = ctor.parameters.map { p ->
            values[p.name] ?: if (p.type.toString().contains("?")) null
            else error("缺少字段 ${p.name}")
        }
        return ctor.call(*args.toTypedArray())
    }

    fun fieldByteSize(prop: KProperty<*>, ann: mcu.annotation.Field): Int {
        if (ann.size > 0) return ann.size
        val kc = prop.returnType.classifier as? KClass<*> ?: error("无法确定类型 ${prop.name}")
        // 非缩放 Float 用 4 字节 IEEE754 原始位；带 scaling 的 Float 默认 2 字节定点数
        if (kc == Float::class) return if (ann.scaling != 1f) 2 else 4
        return typeSize(kc)
    }

    private fun typeSize(kc: KClass<*>): Int = when (kc) {
        Boolean::class, Byte::class, UByte::class -> 1
        Short::class, UShort::class -> 2
        Int::class, UInt::class -> 4
        Float::class -> 2
        String::class -> error("字符串字段 ${kc.simpleName} 需要显式指定 @Field(size = N)")
        else -> error("无法确定 $kc 的字节数，请使用 @Field(size = N)")
    }

    private fun getAnnotatedFields(kc: KClass<*>): List<KProperty<*>> =
        kc.memberProperties
            .filter { it.findAnnotation<mcu.annotation.Field>() != null }
            .sortedBy { it.findAnnotation<mcu.annotation.Field>()!!.order }

    private fun serializeValue(v: Any?, prop: KProperty<*>, ann: mcu.annotation.Field): List<Byte> {
        if (v == null) return emptyList()
        if (ann.converter.isNotBlank()) {
            val c = FieldConverterRegistry.get(ann.converter)
                ?: error("字段转换器未注册: ${ann.converter}")
            @Suppress("UNCHECKED_CAST")
            return (c as FieldConverter<Any>).toBytes(v).toList()
        }
        val size = fieldByteSize(prop, ann)
        return when (v) {
            is Boolean -> listOf(if (v) 1 else 0)
            is Byte -> listOf(v)
            is UByte -> listOf(v.toByte())
            is Short -> be(v.toLong(), size)
            is UShort -> be(v.toLong(), size)
            is Int -> be(v.toLong(), size)
            is UInt -> be(v.toLong(), size)
            is Float -> {
                if (ann.scaling != 1f) be((v * ann.scaling).toLong(), size)
                else be(v.toRawBits().toLong(), size)
            }
            is String -> {
                val bytes = v.toByteArray(Charsets.US_ASCII)
                if (bytes.size >= size) bytes.take(size).toList()
                else (bytes.toList() + ByteArray(size - bytes.size).toList())
            }
            is ByteArray -> {
                if (v.size >= size) v.take(size).toList()
                else (v.toList() + ByteArray(size - v.size).toList())
            }
            else -> error("不支持的字段类型: ${v::class}")
        }
    }

    private fun deserializeValue(
        prop: KProperty<*>, ann: mcu.annotation.Field,
        data: ByteArray, offset: Int,
    ): Any? {
        val size = fieldByteSize(prop, ann)
        if (offset + size > data.size) error("数据不足，无法解析字段 ${prop.name}")
        val bytes = data.copyOfRange(offset, offset + size)
        val kc = prop.returnType.classifier as? KClass<*> ?: error("无法确定类型 ${prop.name}")

        if (ann.converter.isNotBlank()) {
            val c = FieldConverterRegistry.get(ann.converter)
                ?: error("字段转换器未注册: ${ann.converter}")
            return c.fromBytes(bytes)
        }
        return when (kc) {
            Boolean::class -> bytes[0].toInt() != 0
            Byte::class -> bytes[0]
            UByte::class -> bytes[0].toUByte()
            Short::class -> rb(bytes).toShort()
            UShort::class -> rb(bytes).toUShort()
            Int::class -> rb(bytes).toInt()
            UInt::class -> rb(bytes).toUInt()
            Float::class -> {
                if (ann.scaling != 1f) {
                    val raw = rb(bytes).toInt()
                    val signed = if (raw > 32767 && size == 2) raw - 65536 else raw
                    signed.toFloat() / ann.scaling
                } else Float.fromBits(rb(bytes).toInt())
            }
            String::class -> bytes.toString(Charsets.US_ASCII).trimEnd('\u0000', ' ')
            ByteArray::class -> bytes
            else -> error("不支持的字段类型: $kc")
        }
    }

    private fun be(v: Long, n: Int): List<Byte> =
        (n - 1 downTo 0).map { ((v shr (it * 8)) and 0xFF).toByte() }
    private fun rb(b: ByteArray): Long = b.fold(0L) { a, v -> (a shl 8) or (v.toLong() and 0xFF) }
}
