package serialport.android.sp

/**
 * =====================================================================
 * 串口数据转换工具集
 *
 * 提供串口通信中常用的数据格式转换，全部以 Kotlin 扩展函数形式实现。
 * 涵盖十六进制、数值类型（大小端）、位操作、BCD 码、CRC 校验等。
 *
 * 使用示例：
 * ```
 * // 十六进制字符串与字节数组互转
 * val bytes = "AABB".hexToByteArray()
 * val hex = bytes.toHexString("-")   // "AA-BB"
 *
 * // 整数 <-> 字节数组（支持大小端）
 * val data = 258.toByteArray(Endian.LITTLE)
 * val num = byteArrayOf(0x01, 0x00).toShort(Endian.LITTLE)
 *
 * // CRC 校验
 * val crc = "010300000001".hexToByteArray().crc16Modbus()
 * ```
 * =====================================================================
 */


// ════════════════════════════════════════════════════════════════
// 1. 十六进制字符串与 ByteArray 互转
// ════════════════════════════════════════════════════════════════

/**
 * 将字节数组转为十六进制字符串。
 *
 * @param separator 字节之间的分隔符，默认空字符串
 * @return 十六进制大写字符串，如 "AABBCC"
 */
fun ByteArray.toHexString(separator: String = ""): String =
    joinToString(separator) { String.format("%02X", it.toInt() and 0xFF) }

/**
 * 将字节数组按小端序转为十六进制字符串。
 * 等价于先反转数组再调用 [toHexString]。
 *
 * @param separator 字节之间的分隔符，默认空字符串
 * @return 十六进制大写字符串
 */
fun ByteArray.toHexStringLe(separator: String = ""): String =
    reversedArray().toHexString(separator)

/**
 * 将字节数组格式化为多行十六进制转储（类似 hexdump）。
 *
 * @param columns 每行显示的字节数，默认 16
 * @return 格式化的十六进制转储文本
 */
fun ByteArray.toHexDump(columns: Int = 16): String =
    asList().chunked(columns).joinToString("\n") { row ->
        row.joinToString(" ") { String.format("%02X", it.toInt() and 0xFF) }
    }

/**
 * 将十六进制字符串转为字节数组。
 *
 * 支持空格和连字符作为分隔符，分隔符会被自动忽略。
 *
 * @throws IllegalArgumentException 如果十六进制字符串长度为奇数
 * @return 字节数组
 */
fun String.hexToByteArray(): ByteArray {
    val clean = replace(" ", "").replace("-", "")
    require(clean.length % 2 == 0) { "十六进制字符串长度必须为偶数" }
    return clean.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
}

/**
 * 将十六进制字符串按小端序转为字节数组。
 * 等价于先转字节数组再反转。
 *
 * @return 字节数组
 */
fun String.hexToByteArrayLe(): ByteArray =
    hexToByteArray().reversedArray()


// ════════════════════════════════════════════════════════════════
// 2. ByteArray 与数值类型互转（支持大小端）
// ════════════════════════════════════════════════════════════════

/** 字节序枚举：BIG = 大端（网络序），LITTLE = 小端 */
enum class Endian { BIG, LITTLE }

/**
 * 将字节数组转为 Short（2 字节）。
 *
 * @param endian 字节序，默认大端
 * @throws IllegalArgumentException 如果数组长度小于 2
 */
fun ByteArray.toShort(endian: Endian = Endian.BIG): Short {
    require(size >= 2) { "至少需要 2 个字节" }
    val buf = if (endian == Endian.BIG) this else reversedArray()
    return (buf[0].toInt() shl 8 or (buf[1].toInt() and 0xFF)).toShort()
}

/**
 * 将字节数组转为 Int（4 字节）。
 *
 * @param endian 字节序，默认大端
 * @throws IllegalArgumentException 如果数组长度小于 4
 */
fun ByteArray.toInt(endian: Endian = Endian.BIG): Int {
    require(size >= 4) { "至少需要 4 个字节" }
    val buf = if (endian == Endian.BIG) this else reversedArray()
    return (buf[0].toInt() shl 24) or
            ((buf[1].toInt() and 0xFF) shl 16) or
            ((buf[2].toInt() and 0xFF) shl 8) or
            (buf[3].toInt() and 0xFF)
}

/**
 * 将字节数组转为 Long（8 字节）。
 *
 * @param endian 字节序，默认大端
 * @throws IllegalArgumentException 如果数组长度小于 8
 */
fun ByteArray.toLong(endian: Endian = Endian.BIG): Long {
    require(size >= 8) { "至少需要 8 个字节" }
    val buf = if (endian == Endian.BIG) this else reversedArray()
    return (buf[0].toLong() shl 56) or
            ((buf[1].toLong() and 0xFF) shl 48) or
            ((buf[2].toLong() and 0xFF) shl 40) or
            ((buf[3].toLong() and 0xFF) shl 32) or
            ((buf[4].toLong() and 0xFF) shl 24) or
            ((buf[5].toLong() and 0xFF) shl 16) or
            ((buf[6].toLong() and 0xFF) shl 8) or
            (buf[7].toLong() and 0xFF)
}

/**
 * 将字节数组转为 Float（4 字节 IEEE 754）。
 *
 * @param endian 字节序，默认大端
 */
fun ByteArray.toFloat(endian: Endian = Endian.BIG): Float =
    java.nio.ByteBuffer.wrap(take(4).toByteArray()).let { buf ->
        if (endian == Endian.LITTLE) buf.order(java.nio.ByteOrder.LITTLE_ENDIAN)
        buf.getFloat()
    }

/**
 * 将字节数组转为 Double（8 字节 IEEE 754）。
 *
 * @param endian 字节序，默认大端
 */
fun ByteArray.toDouble(endian: Endian = Endian.BIG): Double =
    java.nio.ByteBuffer.wrap(take(8).toByteArray()).let { buf ->
        if (endian == Endian.LITTLE) buf.order(java.nio.ByteOrder.LITTLE_ENDIAN)
        buf.getDouble()
    }

/**
 * 将 Short 转为 2 字节数组。
 *
 * @param endian 字节序，默认大端
 */
fun Short.toByteArray(endian: Endian = Endian.BIG): ByteArray =
    byteArrayOf(
        ((this.toInt() shr 8) and 0xFF).toByte(),
        (this.toInt() and 0xFF).toByte()
    ).let { if (endian == Endian.LITTLE) it.reversedArray() else it }

/**
 * 将 Int 转为 4 字节数组。
 *
 * @param endian 字节序，默认大端
 */
fun Int.toByteArray(endian: Endian = Endian.BIG): ByteArray =
    byteArrayOf(
        ((this shr 24) and 0xFF).toByte(),
        ((this shr 16) and 0xFF).toByte(),
        ((this shr 8) and 0xFF).toByte(),
        (this and 0xFF).toByte()
    ).let { if (endian == Endian.LITTLE) it.reversedArray() else it }

/**
 * 将 Long 转为 8 字节数组。
 *
 * @param endian 字节序，默认大端
 */
fun Long.toByteArray(endian: Endian = Endian.BIG): ByteArray =
    byteArrayOf(
        ((this shr 56) and 0xFF).toByte(),
        ((this shr 48) and 0xFF).toByte(),
        ((this shr 40) and 0xFF).toByte(),
        ((this shr 32) and 0xFF).toByte(),
        ((this shr 24) and 0xFF).toByte(),
        ((this shr 16) and 0xFF).toByte(),
        ((this shr 8) and 0xFF).toByte(),
        (this and 0xFF).toByte()
    ).let { if (endian == Endian.LITTLE) it.reversedArray() else it }

/**
 * 将 Float 转为 4 字节数组（IEEE 754）。
 *
 * @param endian 字节序，默认大端
 */
fun Float.toByteArray(endian: Endian = Endian.BIG): ByteArray =
    java.nio.ByteBuffer.allocate(4).apply {
        if (endian == Endian.LITTLE) order(java.nio.ByteOrder.LITTLE_ENDIAN)
        putFloat(this@toByteArray)
    }.array()

/**
 * 将 Double 转为 8 字节数组（IEEE 754）。
 *
 * @param endian 字节序，默认大端
 */
fun Double.toByteArray(endian: Endian = Endian.BIG): ByteArray =
    java.nio.ByteBuffer.allocate(8).apply {
        if (endian == Endian.LITTLE) order(java.nio.ByteOrder.LITTLE_ENDIAN)
        putDouble(this@toByteArray)
    }.array()


// ════════════════════════════════════════════════════════════════
// 3. ByteArray 的裁剪与拼接
// ════════════════════════════════════════════════════════════════

/**
 * 截取字节数组的子片段。
 *
 * @param offset 起始偏移量
 * @param length 截取长度，超出数组长度时自动截断
 * @throws IllegalArgumentException 如果 offset 越界
 */
fun ByteArray.substring(offset: Int, length: Int): ByteArray {
    require(offset in indices) { "偏移量越界" }
    val actualLen = minOf(length, size - offset)
    return copyOfRange(offset, offset + actualLen)
}

/**
 * 将两个字节数组拼接为一个。
 *
 * @param other 要拼接到末尾的字节数组
 * @return 拼接后的新字节数组
 */
infix fun ByteArray.concat(other: ByteArray): ByteArray = this + other

/**
 * 将多个字节数组依次拼接到当前数组末尾。
 *
 * @param others 要拼接的多个字节数组
 * @return 拼接后的新字节数组
 */
fun ByteArray.concat(vararg others: ByteArray): ByteArray {
    val totalLen = size + others.sumOf { it.size }
    val result = ByteArray(totalLen)
    var pos = 0
    this.copyInto(result, pos).also { pos += size }
    for (arr in others) {
        arr.copyInto(result, pos).also { pos += arr.size }
    }
    return result
}


// ════════════════════════════════════════════════════════════════
// 4. 位的读取与设置
// ════════════════════════════════════════════════════════════════

/**
 * 获取指定索引位的值。
 *
 * @param index 位索引（0 为最低位）
 * @return true 表示该位为 1，false 表示该位为 0
 */
fun Byte.getBit(index: Int): Boolean =
    ((this.toInt() shr index) and 1) == 1

/**
 * 设置指定索引位的值，返回新字节。
 *
 * @param index 位索引（0 为最低位）
 * @param value true 设为 1，false 设为 0
 * @return 修改后的新字节
 */
fun Byte.setBit(index: Int, value: Boolean): Byte =
    if (value) (this.toInt() or (1 shl index)).toByte()
    else (this.toInt() and (1 shl index).inv()).toByte()

/**
 * 设置字节数组中某一位的值，返回新数组（不修改原数组）。
 *
 * @param byteIndex 字节索引
 * @param bitIndex 位索引（0 为最低位）
 * @param value true 设为 1，false 设为 0
 * @return 修改后的新字节数组
 */
fun ByteArray.setBit(byteIndex: Int, bitIndex: Int, value: Boolean): ByteArray {
    val copy = copyOf()
    copy[byteIndex] = copy[byteIndex].setBit(bitIndex, value)
    return copy
}

/**
 * 获取字节数组中某一位的值。
 *
 * @param byteIndex 字节索引
 * @param bitIndex 位索引（0 为最低位）
 * @return true 表示该位为 1，false 表示该位为 0
 */
fun ByteArray.getBit(byteIndex: Int, bitIndex: Int): Boolean =
    this[byteIndex].getBit(bitIndex)


// ════════════════════════════════════════════════════════════════
// 5. 无符号数值转换
// ════════════════════════════════════════════════════════════════

/**
 * 将有符号 Byte（-128~127）转为无符号整型（0~255）。
 */
fun Byte.toUnsigned(): Int = toInt() and 0xFF

/**
 * 将字节数组中所有元素转为无符号整型列表。
 */
fun ByteArray.toUnsignedList(): List<Int> = map { it.toUnsigned() }

/**
 * 将字节数组作为无符号 Short 读取（返回 Int 范围 0~65535）。
 *
 * @param endian 字节序，默认大端
 */
fun ByteArray.toUShort(endian: Endian = Endian.BIG): Int =
    toShort(endian).toInt() and 0xFFFF


// ════════════════════════════════════════════════════════════════
// 6. 字符串与 ByteArray 互转
// ════════════════════════════════════════════════════════════════

/** 将字节数组按 ASCII 编码解码为字符串。 */
fun ByteArray.toAsciiString(): String = String(this, Charsets.US_ASCII)

/** 将字节数组按 UTF-8 编码解码为字符串。 */
fun ByteArray.toUtf8String(): String = String(this, Charsets.UTF_8)

/** 将字符串按 ASCII 编码编码为字节数组。 */
fun String.toAsciiByteArray(): ByteArray = toByteArray(Charsets.US_ASCII)

/** 将字符串按 UTF-8 编码编码为字节数组。 */
fun String.toUtf8ByteArray(): ByteArray = toByteArray(Charsets.UTF_8)


// ════════════════════════════════════════════════════════════════
// 7. BCD 码（8421 编码）转换
// ════════════════════════════════════════════════════════════════

/**
 * 将 BCD 编码的字节数组转为字符串。
 *
 * 每个字节的高 4 位和低 4 位分别代表一个十进制数字。
 * 如果某个半字节的值不在 0~9 范围内，则输出 "?"。
 *
 * 示例：`byteArrayOf(0x12, 0x34).toBcdString()` → "1234"
 */
fun ByteArray.toBcdString(): String = joinToString("") { byte ->
    val high = (byte.toInt() shr 4) and 0x0F
    val low = byte.toInt() and 0x0F
    if (high in 0..9 && low in 0..9) "${high}${low}" else "??"
}

/**
 * 将 BCD 编码的字节数组转为整数。
 *
 * 遇到非法 BCD 值时停止解析并返回已解析的部分。
 * 如果第一个字节就是非法值则返回 0。
 *
 * 示例：`byteArrayOf(0x12, 0x34).toBcdInt()` → 1234
 */
fun ByteArray.toBcdInt(): Int = toBcdString().takeWhile { it != '?' }.toIntOrNull() ?: 0

/**
 * 将十进制数字字符串按 BCD 编码为字节数组。
 *
 * @throws IllegalArgumentException 如果数字个数为奇数
 *
 * 示例：`"1234".toBcdByteArray()` → [0x12, 0x34]
 */
fun String.toBcdByteArray(): ByteArray {
    val digits = replace(" ", "").mapNotNull { it.digitToIntOrNull() }
    require(digits.size % 2 == 0) { "BCD 编码的位数必须为偶数" }
    return digits.chunked(2).map { (hi, lo) ->
        ((hi shl 4) or lo).toByte()
    }.toByteArray()
}

/**
 * 将整数按十进制字符串的 BCD 编码转为字节数组。
 *
 * 示例：`1234.toBcdByteArray()` → [0x12, 0x34]
 */
fun Int.toBcdByteArray(): ByteArray = toString().toBcdByteArray()


// ════════════════════════════════════════════════════════════════
// 8. CRC 校验
// ════════════════════════════════════════════════════════════════

/**
 * CRC-8 校验。
 *
 * 多项式：0x31（x⁸ + x⁵ + x⁴ + 1）
 * 初始值：0xFF，无最终异或，无反射。
 */
fun ByteArray.crc8(): Byte {
    var crc = 0xFF
    forEach { byte ->
        crc = crc xor byte.toUnsigned()
        repeat(8) {
            crc = if ((crc and 0x80) != 0) ((crc shl 1) xor 0x31) and 0xFF else (crc shl 1) and 0xFF
        }
    }
    return crc.toByte()
}

/**
 * CRC-16 Modbus 校验。
 *
 * 多项式：0x8005（反射后 0xA001），初始值 0xFFFF。
 * 返回值低字节在前、高字节在后（小端序）。
 */
fun ByteArray.crc16Modbus(): ByteArray {
    var crc = 0xFFFF
    forEach { byte ->
        crc = crc xor byte.toUnsigned()
        repeat(8) {
            crc = if ((crc and 1) != 0) (crc shr 1) xor 0xA001 else crc shr 1
        }
    }
    return byteArrayOf((crc and 0xFF).toByte(), ((crc shr 8) and 0xFF).toByte())
}

/**
 * CRC-16 CCITT 校验。
 *
 * 多项式：0x1021，初始值 0xFFFF。
 * 返回值高字节在前、低字节在后（大端序）。
 */
fun ByteArray.crc16Ccitt(): ByteArray {
    var crc = 0xFFFF
    forEach { byte ->
        crc = crc xor (byte.toUnsigned() shl 8)
        repeat(8) {
            crc = if ((crc and 0x8000) != 0) ((crc shl 1) xor 0x1021) and 0xFFFF else (crc shl 1) and 0xFFFF
        }
    }
    return byteArrayOf(((crc shr 8) and 0xFF).toByte(), (crc and 0xFF).toByte())
}


// ════════════════════════════════════════════════════════════════
// 9. 累加和 / 异或校验
// ════════════════════════════════════════════════════════════════

/**
 * 累加和校验。
 *
 * 将所有字节相加后取低 8 位。
 */
fun ByteArray.sumChecksum(): Byte {
    val sum = fold(0) { acc, byte -> acc + byte.toUnsigned() }
    return (sum and 0xFF).toByte()
}

/**
 * 异或校验。
 *
 * 将所有字节逐位异或后取低 8 位。
 * 常用于 Modbus 等串口协议的消息验证。
 */
fun ByteArray.xorChecksum(): Byte {
    return fold(0) { acc, byte -> acc xor byte.toInt() }.toByte()
}


// ════════════════════════════════════════════════════════════════
// 10. 字节数组填充
// ════════════════════════════════════════════════════════════════

/**
 * 在数组开头填充指定字节，使长度达到 [length]。
 *
 * @param length 目标长度，如果小于等于原长度则返回原数组
 * @param padding 填充字节，默认 0x00
 */
fun ByteArray.padStart(length: Int, padding: Byte = 0x00): ByteArray {
    if (size >= length) return this
    return ByteArray(length - size) { padding } + this
}

/**
 * 在数组末尾填充指定字节，使长度达到 [length]。
 *
 * @param length 目标长度，如果小于等于原长度则返回原数组
 * @param padding 填充字节，默认 0x00
 */
fun ByteArray.padEnd(length: Int, padding: Byte = 0x00): ByteArray {
    if (size >= length) return this
    return this + ByteArray(length - size) { padding }
}
