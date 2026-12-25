package mcu.runtime

import mcu.annotation.Field
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class FieldSerializerTest {

    data class Sample(
        @Field(order = 0) val flag: Boolean,
        @Field(order = 1) val b: Byte,
        @Field(order = 2) val ub: UByte,
        @Field(order = 3) val s: Short,
        @Field(order = 4) val us: UShort,
        @Field(order = 5) val i: Int,
        @Field(order = 6, size = 4) val f: Float,
        @Field(order = 7, scaling = 10f) val temp: Float,
        @Field(order = 8, size = 4) val tag: String,
        @Field(order = 9, size = 3) val raw: ByteArray,
    )

    private val sample = Sample(
        flag = true,
        b = 0x7F,
        ub = 200u,
        s = -2,
        us = 0x1234u,
        i = 0x01020304,
        f = 1.5f,
        temp = 25.5f,
        tag = "AB",
        raw = byteArrayOf(1, 2, 3),
    )

    private val expectedBytes = byteArrayOf(
        0x01,                                           // Boolean
        0x7F,                                           // Byte
        0xC8.toByte(),                                  // UByte 200
        0xFF.toByte(), 0xFE.toByte(),                   // Short -2
        0x12, 0x34,                                     // UShort big-endian
        0x01, 0x02, 0x03, 0x04,                         // Int big-endian
        0x3F, 0xC0.toByte(), 0x00, 0x00,                // Float raw bits (1.5f)
        0x00, 0xFF.toByte(),                            // Float scaled×10 = 255
        'A'.code.toByte(), 'B'.code.toByte(), 0, 0,     // String padded to 4
        1, 2, 3,                                        // ByteArray
    )

    @Test
    fun `serialize writes fields in order big endian`() {
        assertArrayEquals(expectedBytes, FieldSerializer.serializeFields(sample))
    }

    @Test
    fun `deserialize restores every field`() {
        val out = FieldSerializer.deserializeFields(Sample::class, expectedBytes)

        assertTrue(out.flag)
        assertEquals(0x7F.toByte(), out.b)
        assertEquals(200u.toUByte(), out.ub)
        assertEquals(-2, out.s.toInt())
        assertEquals(0x1234u.toUShort(), out.us)
        assertEquals(0x01020304, out.i)
        assertEquals(1.5f, out.f, 0.0001f)
        assertEquals(25.5f, out.temp, 0.01f)
        assertEquals("AB", out.tag)
        assertArrayEquals(byteArrayOf(1, 2, 3), out.raw)
    }

    data class TempOnly(@Field(order = 0, scaling = 10f) val temp: Float)

    @Test
    fun `scaled float supports negative values`() {
        val bytes = FieldSerializer.serializeFields(TempOnly(-5.0f))
        assertArrayEquals(byteArrayOf(0xFF.toByte(), 0xCE.toByte()), bytes)

        val out = FieldSerializer.deserializeFields(TempOnly::class, bytes)
        assertEquals(-5.0f, out.temp, 0.01f)
    }

    data class BoolOnly(@Field(order = 0) val flag: Boolean)

    @Test
    fun `boolean false roundtrip`() {
        val bytes = FieldSerializer.serializeFields(BoolOnly(false))
        assertArrayEquals(byteArrayOf(0x00), bytes)
        assertFalse(FieldSerializer.deserializeFields(BoolOnly::class, bytes).flag)
    }

    @Test
    fun `deserialize throws on insufficient data`() {
        try {
            FieldSerializer.deserializeFields(Sample::class, byteArrayOf(1))
            fail("expected IllegalStateException")
        } catch (e: IllegalStateException) {
            assertTrue(e.message!!.contains("数据不足"))
        }
    }

    data class PlainFloat(@Field(order = 0) val value: Float)

    @Test
    fun `unscaled float defaults to 4 bytes and roundtrips`() {
        // 非缩放 Float 未指定 size 时默认 4 字节 IEEE754 原始位（与反序列化对齐）
        val bytes = FieldSerializer.serializeFields(PlainFloat(1.5f))
        assertEquals(4, bytes.size)
        assertArrayEquals(byteArrayOf(0x3F, 0xC0.toByte(), 0x00, 0x00), bytes)

        val out = FieldSerializer.deserializeFields(PlainFloat::class, bytes)
        assertEquals(1.5f, out.value, 0.0001f)
    }

    data class ExplicitSizeFloat(@Field(order = 0, size = 4) val value: Float)

    @Test
    fun `explicit size float also roundtrips`() {
        val bytes = FieldSerializer.serializeFields(ExplicitSizeFloat(-2.25f))
        assertEquals(4, bytes.size)
        assertEquals(-2.25f, FieldSerializer.deserializeFields(ExplicitSizeFloat::class, bytes).value, 0.0001f)
    }
}
