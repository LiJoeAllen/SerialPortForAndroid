package serialport.android.sp

/**
 * ByteArray 与 Hex 字符串互转
 */

fun ByteArray.toHexString(separator: String = ""): String =
    joinToString(separator) { String.format("%02X", it.toInt() and 0xFF) }

fun ByteArray.toHexStringLe(separator: String = ""): String =
    reversedArray().toHexString(separator)

fun ByteArray.toHexDump(columns: Int = 16): String =
    asList().chunked(columns).joinToString("\n") { row ->
        row.joinToString(" ") { String.format("%02X", it.toInt() and 0xFF) }
    }

fun String.hexToByteArray(): ByteArray {
    val clean = replace(" ", "").replace("-", "")
    require(clean.length % 2 == 0) { "Hex string length must be even" }
    return clean.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
}

fun String.hexToByteArrayLe(): ByteArray =
    hexToByteArray().reversedArray()

/**
 * ByteArray <-> 数值类型（支持大小端）
 */

enum class Endian { BIG, LITTLE }

fun ByteArray.toShort(endian: Endian = Endian.BIG): Short {
    require(size >= 2) { "Need at least 2 bytes" }
    val buf = if (endian == Endian.BIG) this else reversedArray()
    return (buf[0].toInt() shl 8 or (buf[1].toInt() and 0xFF)).toShort()
}

fun ByteArray.toInt(endian: Endian = Endian.BIG): Int {
    require(size >= 4) { "Need at least 4 bytes" }
    val buf = if (endian == Endian.BIG) this else reversedArray()
    return (buf[0].toInt() shl 24) or
            ((buf[1].toInt() and 0xFF) shl 16) or
            ((buf[2].toInt() and 0xFF) shl 8) or
            (buf[3].toInt() and 0xFF)
}

fun ByteArray.toLong(endian: Endian = Endian.BIG): Long {
    require(size >= 8) { "Need at least 8 bytes" }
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

fun ByteArray.toFloat(endian: Endian = Endian.BIG): Float =
    java.nio.ByteBuffer.wrap(take(4).toByteArray()).let { buf ->
        if (endian == Endian.LITTLE) buf.order(java.nio.ByteOrder.LITTLE_ENDIAN)
        buf.getFloat()
    }

fun ByteArray.toDouble(endian: Endian = Endian.BIG): Double =
    java.nio.ByteBuffer.wrap(take(8).toByteArray()).let { buf ->
        if (endian == Endian.LITTLE) buf.order(java.nio.ByteOrder.LITTLE_ENDIAN)
        buf.getDouble()
    }

fun Short.toByteArray(endian: Endian = Endian.BIG): ByteArray =
    byteArrayOf(
        ((this.toInt() shr 8) and 0xFF).toByte(),
        (this.toInt() and 0xFF).toByte()
    ).let { if (endian == Endian.LITTLE) it.reversedArray() else it }

fun Int.toByteArray(endian: Endian = Endian.BIG): ByteArray =
    byteArrayOf(
        ((this shr 24) and 0xFF).toByte(),
        ((this shr 16) and 0xFF).toByte(),
        ((this shr 8) and 0xFF).toByte(),
        (this and 0xFF).toByte()
    ).let { if (endian == Endian.LITTLE) it.reversedArray() else it }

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

fun Float.toByteArray(endian: Endian = Endian.BIG): ByteArray =
    java.nio.ByteBuffer.allocate(4).apply {
        if (endian == Endian.LITTLE) order(java.nio.ByteOrder.LITTLE_ENDIAN)
        putFloat(this@toByteArray)
    }.array()

fun Double.toByteArray(endian: Endian = Endian.BIG): ByteArray =
    java.nio.ByteBuffer.allocate(8).apply {
        if (endian == Endian.LITTLE) order(java.nio.ByteOrder.LITTLE_ENDIAN)
        putDouble(this@toByteArray)
    }.array()

/**
 * ByteArray 裁剪与拼接
 */

fun ByteArray.substring(offset: Int, length: Int): ByteArray {
    require(offset in indices) { "Offset out of bounds" }
    val actualLen = minOf(length, size - offset)
    return copyOfRange(offset, offset + actualLen)
}

infix fun ByteArray.concat(other: ByteArray): ByteArray = this + other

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

/**
 * Byte 位操作
 */

fun Byte.getBit(index: Int): Boolean =
    ((this.toInt() shr index) and 1) == 1

fun Byte.setBit(index: Int, value: Boolean): Byte =
    if (value) (this.toInt() or (1 shl index)).toByte()
    else (this.toInt() and (1 shl index).inv()).toByte()

fun ByteArray.setBit(byteIndex: Int, bitIndex: Int, value: Boolean): ByteArray {
    val copy = copyOf()
    copy[byteIndex] = copy[byteIndex].setBit(bitIndex, value)
    return copy
}

fun ByteArray.getBit(byteIndex: Int, bitIndex: Int): Boolean =
    this[byteIndex].getBit(bitIndex)

/**
 * 无符号数值转换
 */

fun Byte.toUnsigned(): Int = toInt() and 0xFF

fun ByteArray.toUnsignedList(): List<Int> = map { it.toUnsigned() }

fun ByteArray.toUShort(endian: Endian = Endian.BIG): Int =
    toShort(endian).toInt() and 0xFFFF

/**
 * ASCII / 字符串互转
 */

fun ByteArray.toAsciiString(): String = String(this, Charsets.US_ASCII)

fun ByteArray.toUtf8String(): String = String(this, Charsets.UTF_8)

fun String.toAsciiByteArray(): ByteArray = toByteArray(Charsets.US_ASCII)

fun String.toUtf8ByteArray(): ByteArray = toByteArray(Charsets.UTF_8)

/**
 * BCD 码转换 (8421)
 */

fun ByteArray.toBcdString(): String = joinToString("") { byte ->
    val high = (byte.toInt() shr 4) and 0x0F
    val low = byte.toInt() and 0x0F
    if (high in 0..9 && low in 0..9) "${high}${low}" else "??"
}

fun ByteArray.toBcdInt(): Int = toBcdString().takeWhile { it != '?' }.toIntOrNull() ?: 0

fun String.toBcdByteArray(): ByteArray {
    val digits = replace(" ", "").mapNotNull { it.digitToIntOrNull() }
    require(digits.size % 2 == 0) { "Digit count must be even for BCD encoding" }
    return digits.chunked(2).map { (hi, lo) ->
        ((hi shl 4) or lo).toByte()
    }.toByteArray()
}

fun Int.toBcdByteArray(): ByteArray = toString().toBcdByteArray()

/**
 * CRC 校验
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

/**
 * 累加和 / XOR 校验
 */

fun ByteArray.sumChecksum(): Byte {
    val sum = fold(0) { acc, byte -> acc + byte.toUnsigned() }
    return (sum and 0xFF).toByte()
}

fun ByteArray.xorChecksum(): Byte {
    return fold(0) { acc, byte -> acc xor byte.toInt() }.toByte()
}

/**
 * 填充
 */

fun ByteArray.padStart(length: Int, padding: Byte = 0x00): ByteArray {
    if (size >= length) return this
    return ByteArray(length - size) { padding } + this
}

fun ByteArray.padEnd(length: Int, padding: Byte = 0x00): ByteArray {
    if (size >= length) return this
    return this + ByteArray(length - size) { padding }
}
