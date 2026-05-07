package serialport.android.sp

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DataConversionTest {

    // ── Hex 互转 ─────────────────────────────────────────────

    @Test
    fun toHexString_default() {
        assertEquals("ABCDEF", byteArrayOf(0xAB.toByte(), 0xCD.toByte(), 0xEF.toByte()).toHexString())
    }

    @Test
    fun toHexString_withSeparator() {
        assertEquals("AB-CD-EF", byteArrayOf(0xAB.toByte(), 0xCD.toByte(), 0xEF.toByte()).toHexString("-"))
    }

    @Test
    fun toHexStringLe() {
        assertEquals("EF-CD-AB", byteArrayOf(0xAB.toByte(), 0xCD.toByte(), 0xEF.toByte()).toHexStringLe("-"))
    }

    @Test
    fun toHexDump() {
        val data = ByteArray(20) { it.toByte() }
        val dump = data.toHexDump(16)
        val lines = dump.lines()
        assertEquals(2, lines.size)
        assertTrue(lines[0].contains("00 01 02 03"))
    }

    @Test
    fun hexToByteArray() {
        assertArrayEquals(byteArrayOf(0xAB.toByte(), 0xCD.toByte()), "ABCD".hexToByteArray())
    }

    @Test
    fun hexToByteArray_withSpaces() {
        assertArrayEquals(byteArrayOf(1, 2, 3), "01 02 03".hexToByteArray())
    }

    @Test
    fun hexToByteArrayLe() {
        assertArrayEquals(byteArrayOf(0xCD.toByte(), 0xAB.toByte()), "ABCD".hexToByteArrayLe())
    }

    // ── 数值类型互转（大小端）──────────────────────────────────

    @Test
    fun intToByteArray_bigEndian() {
        assertArrayEquals(byteArrayOf(0, 0, 0, 1), 1.toByteArray(Endian.BIG))
        assertArrayEquals(byteArrayOf(0x12, 0x34, 0x56, 0x78), 0x12345678.toByteArray(Endian.BIG))
    }

    @Test
    fun intToByteArray_littleEndian() {
        assertArrayEquals(byteArrayOf(1, 0, 0, 0), 1.toByteArray(Endian.LITTLE))
        assertArrayEquals(byteArrayOf(0x78, 0x56, 0x34, 0x12), 0x12345678.toByteArray(Endian.LITTLE))
    }

    @Test
    fun byteArrayToInt_bigEndian() {
        assertEquals(1, byteArrayOf(0, 0, 0, 1).toInt(Endian.BIG))
        assertEquals(0x12345678, byteArrayOf(0x12, 0x34, 0x56, 0x78).toInt(Endian.BIG))
    }

    @Test
    fun byteArrayToInt_littleEndian() {
        assertEquals(1, byteArrayOf(1, 0, 0, 0).toInt(Endian.LITTLE))
        assertEquals(0x12345678, byteArrayOf(0x78, 0x56, 0x34, 0x12).toInt(Endian.LITTLE))
    }

    @Test
    fun shortToByteArray_bigEndian() {
        assertArrayEquals(byteArrayOf(0x12, 0x34), 0x1234.toShort().toByteArray(Endian.BIG))
    }

    @Test
    fun shortToByteArray_littleEndian() {
        assertArrayEquals(byteArrayOf(0x34, 0x12), 0x1234.toShort().toByteArray(Endian.LITTLE))
    }

    @Test
    fun byteArrayToShort_bigEndian() {
        assertEquals(0x1234, byteArrayOf(0x12, 0x34).toShort(Endian.BIG).toInt() and 0xFFFF)
    }

    @Test
    fun byteArrayToShort_littleEndian() {
        assertEquals(0x1234, byteArrayOf(0x34, 0x12).toShort(Endian.LITTLE).toInt() and 0xFFFF)
    }

    @Test
    fun longToByteArray_bigEndian() {
        val expected = byteArrayOf(0, 0, 0, 0, 0x12, 0x34, 0x56, 0x78)
        assertArrayEquals(expected, 0x12345678L.toByteArray(Endian.BIG))
    }

    @Test
    fun longToByteArray_littleEndian() {
        val expected = byteArrayOf(0x78, 0x56, 0x34, 0x12, 0, 0, 0, 0)
        assertArrayEquals(expected, 0x12345678L.toByteArray(Endian.LITTLE))
    }

    @Test
    fun byteArrayToLong() {
        val bytes = byteArrayOf(0x01, 0x02, 0x03, 0x04, 0x05, 0x06, 0x07, 0x08)
        assertEquals(0x0102030405060708L, bytes.toLong(Endian.BIG))
        assertEquals(0x0807060504030201L, bytes.toLong(Endian.LITTLE))
    }

    @Test
    fun floatRoundtrip() {
        val original = 3.14159265f
        val bytes = original.toByteArray(Endian.BIG)
        val restored = bytes.toFloat(Endian.BIG)
        assertEquals(original, restored, 0.0001f)
    }

    @Test
    fun floatRoundtrip_littleEndian() {
        val original = -2.5f
        val bytes = original.toByteArray(Endian.LITTLE)
        val restored = bytes.toFloat(Endian.LITTLE)
        assertEquals(original, restored, 0.0001f)
    }

    @Test
    fun doubleRoundtrip() {
        val original = 3.14159265358979
        val bytes = original.toByteArray(Endian.BIG)
        val restored = bytes.toDouble(Endian.BIG)
        assertEquals(original, restored, 1e-12)
    }

    @Test
    fun doubleRoundtrip_littleEndian() {
        val original = -1024.5
        val bytes = original.toByteArray(Endian.LITTLE)
        val restored = bytes.toDouble(Endian.LITTLE)
        assertEquals(original, restored, 1e-12)
    }

    // ── 裁剪与拼接 ──────────────────────────────────────────

    @Test
    fun substring() {
        val data = byteArrayOf(0, 1, 2, 3, 4, 5)
        assertArrayEquals(byteArrayOf(2, 3, 4), data.substring(2, 3))
    }

    @Test
    fun substring_clamp() {
        val data = byteArrayOf(0, 1, 2)
        assertArrayEquals(byteArrayOf(1, 2), data.substring(1, 10))
    }

    @Test
    fun concat_infix() {
        val result = byteArrayOf(1, 2) concat byteArrayOf(3, 4)
        assertArrayEquals(byteArrayOf(1, 2, 3, 4), result)
    }

    @Test
    fun concat_vararg() {
        val result = byteArrayOf(1).concat(byteArrayOf(2), byteArrayOf(3, 4))
        assertArrayEquals(byteArrayOf(1, 2, 3, 4), result)
    }

    // ── 位操作 ──────────────────────────────────────────────

    @Test
    fun getBit() {
        val byte = 0b0100_0010.toByte()
        assertTrue(byte.getBit(1))
        assertTrue(byte.getBit(6))
        assertFalse(byte.getBit(0))
        assertFalse(byte.getBit(2))
    }

    @Test
    fun setBit_true() {
        assertEquals(0b0000_0100.toByte(), 0b0000_0000.toByte().setBit(2, true))
    }

    @Test
    fun setBit_false() {
        assertEquals(0b0000_0000.toByte(), 0b0000_0100.toByte().setBit(2, false))
    }

    @Test
    fun byteArraySetBit() {
        val data = byteArrayOf(0, 0)
        val result = data.setBit(1, 3, true)
        assertEquals(0, result[0].toInt())
        assertEquals(0b0000_1000.toByte(), result[1])
        // original unchanged
        assertEquals(0, data[1].toInt())
    }

    @Test
    fun byteArrayGetBit() {
        val data = byteArrayOf(0b0000_0001.toByte(), 0b1000_0000.toByte())
        assertTrue(data.getBit(0, 0))
        assertTrue(data.getBit(1, 7))
        assertFalse(data.getBit(0, 1))
    }

    // ── 无符号 ──────────────────────────────────────────────

    @Test
    fun toUnsigned() {
        assertEquals(255, (-1).toByte().toUnsigned())
        assertEquals(128, (-128).toByte().toUnsigned())
        assertEquals(0, 0.toByte().toUnsigned())
    }

    @Test
    fun toUnsignedList() {
        val data = byteArrayOf(0, (-1).toByte(), 127)
        assertEquals(listOf(0, 255, 127), data.toUnsignedList())
    }

    @Test
    fun toUShort() {
        assertEquals(0xFFFF, byteArrayOf(0xFF.toByte(), 0xFF.toByte()).toUShort(Endian.BIG))
        assertEquals(0xFEFF, byteArrayOf(0xFF.toByte(), 0xFE.toByte()).toUShort(Endian.LITTLE))
    }

    // ── 字符串 ──────────────────────────────────────────────

    @Test
    fun toAsciiString() {
        assertEquals("Hello", byteArrayOf(72, 101, 108, 108, 111).toAsciiString())
    }

    @Test
    fun toUtf8String() {
        val utf8 = byteArrayOf(0xE4.toByte(), 0xB8.toByte(), 0xAD.toByte(), 0xE6.toByte(), 0x96.toByte(), 0x87.toByte()) // "中文"
        assertEquals("中文", utf8.toUtf8String())
    }

    @Test
    fun stringToAsciiByteArray() {
        assertArrayEquals(byteArrayOf(65, 66, 67), "ABC".toAsciiByteArray())
    }

    @Test
    fun stringToUtf8ByteArray() {
        val expected = byteArrayOf(0xE4.toByte(), 0xB8.toByte(), 0xAD.toByte(), 0xE6.toByte(), 0x96.toByte(), 0x87.toByte())
        assertArrayEquals(expected, "中文".toUtf8ByteArray())
    }

    // ── BCD ─────────────────────────────────────────────────

    @Test
    fun toBcdString() {
        assertEquals("1234", byteArrayOf(0x12, 0x34).toBcdString())
    }

    @Test
    fun toBcdInt() {
        assertEquals(1234, byteArrayOf(0x12, 0x34).toBcdInt())
    }

    @Test
    fun stringToBcdByteArray() {
        assertArrayEquals(byteArrayOf(0x12, 0x34), "1234".toBcdByteArray())
    }

    @Test
    fun intToBcdByteArray() {
        assertArrayEquals(byteArrayOf(0x12, 0x34), 1234.toBcdByteArray())
    }

    // ── CRC ─────────────────────────────────────────────────

    @Test
    fun crc8() {
        // CRC-8 0x31 poly, known test vector
        val data = "010300000001".hexToByteArray()
        assertEquals(0x48.toByte(), data.crc8())
    }

    @Test
    fun crc8_empty() {
        assertEquals(0xFF.toByte(), ByteArray(0).crc8())
    }

    @Test
    fun crc16Modbus() {
        // Modbus CRC16 for 01 03 00 00 00 01
        val data = "010300000001".hexToByteArray()
        assertArrayEquals(byteArrayOf(0x84.toByte(), 0x0A), data.crc16Modbus())
    }

    @Test
    fun crc16Ccitt() {
        // CRC-CCITT for "123456789" = 0x29B1
        val data = "123456789".toAsciiByteArray()
        val crc = data.crc16Ccitt()
        assertEquals(0x29, crc[0].toInt() and 0xFF)
        assertEquals(0xB1, crc[1].toInt() and 0xFF)
    }

    // ── 累加和 / XOR ────────────────────────────────────────

    @Test
    fun sumChecksum() {
        // 0x01 + 0x02 + 0x03 = 6
        assertEquals(6.toByte(), byteArrayOf(1, 2, 3).sumChecksum())
    }

    @Test
    fun sumChecksum_wrap() {
        // 0xFF + 0x01 = 0x100 -> 0x00
        assertEquals(0.toByte(), byteArrayOf(0xFF.toByte(), 1).sumChecksum())
    }

    @Test
    fun xorChecksum() {
        assertEquals(0.toByte(), byteArrayOf(0x12, 0x34, 0x12, 0x34).xorChecksum())
    }

    @Test
    fun xorChecksum_single() {
        assertEquals(0xAB.toByte(), byteArrayOf(0xAB.toByte()).xorChecksum())
    }

    // ── 填充 ────────────────────────────────────────────────

    @Test
    fun padStart_noop() {
        val data = byteArrayOf(1, 2, 3)
        assertArrayEquals(data, data.padStart(2))
    }

    @Test
    fun padStart_addsZeros() {
        val data = byteArrayOf(1, 2)
        assertArrayEquals(byteArrayOf(0, 0, 1, 2), data.padStart(4))
    }

    @Test
    fun padStart_customPad() {
        val data = byteArrayOf(1, 2)
        assertArrayEquals(byteArrayOf(0xFF.toByte(), 0xFF.toByte(), 1, 2), data.padStart(4, 0xFF.toByte()))
    }

    @Test
    fun padEnd_noop() {
        val data = byteArrayOf(1, 2, 3)
        assertArrayEquals(data, data.padEnd(2))
    }

    @Test
    fun padEnd_addsZeros() {
        val data = byteArrayOf(1, 2)
        assertArrayEquals(byteArrayOf(1, 2, 0, 0), data.padEnd(4))
    }

    @Test
    fun padEnd_customPad() {
        val data = byteArrayOf(1, 2)
        assertArrayEquals(byteArrayOf(1, 2, 0xFF.toByte(), 0xFF.toByte()), data.padEnd(4, 0xFF.toByte()))
    }

    // ── 往返集成测试 ─────────────────────────────────────────

    @Test
    fun hexIntHex_roundtrip() {
        val original = "DEADBEEF"
        val bytes = original.hexToByteArray()
        val hex = bytes.toHexString()
        assertEquals(original, hex)
    }

    @Test
    fun intHexInt_roundtrip() {
        val original = 0x12345678
        val bytes = original.toByteArray(Endian.BIG)
        val restored = bytes.toInt(Endian.BIG)
        assertEquals(original, restored)
    }

    @Test
    fun shortHexShort_roundtrip() {
        val original = 0x1234.toShort()
        val bytes = original.toByteArray(Endian.BIG)
        val restored = bytes.toShort(Endian.BIG)
        assertEquals(original, restored)
    }
}
