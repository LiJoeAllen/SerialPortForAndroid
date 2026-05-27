package mcu.annotation

import kotlin.reflect.KClass
import kotlin.reflect.full.findAnnotation
import kotlin.reflect.full.memberProperties
import org.junit.Assert.*
import org.junit.Test

class AnnotationDefinitionTest {

    @Test
    fun `McuProtocol annotation exists and has defaults`() {
        val ann = McuProtocol::class.findAnnotation<Retention>()!!
        assertEquals(AnnotationRetention.RUNTIME, ann.value)
    }

    @Test
    fun `LengthField annotation defaults`() {
        // Test with default values via a dummy usage
        @McuProtocol
        data class Dummy(val x: Int)

        val p = Dummy::class.findAnnotation<McuProtocol>()
        assertNotNull(p)
        assertEquals(0, p!!.header.size)
        assertEquals(1, p.length.size)
        assertFalse(p.length.includesHeader)
        assertTrue(p.length.includesCommand)
        assertEquals(0, p.length.extra)
    }

    @Test
    fun `ChecksumField annotation defaults`() {
        val cf = ChecksumField()
        assertEquals(ChecksumType.CRC16_MODBUS, cf.type)
        assertEquals(ChecksumTarget.COMMAND_PAYLOAD, cf.target)
    }

    @Test
    fun `Request annotation`() {
        @Request(command = 0x25, noResponse = true)
        data class Req(val x: Int)

        val r = Req::class.findAnnotation<Request>()
        assertNotNull(r)
        assertEquals(0x25, r!!.command)
        assertTrue(r.noResponse)
    }

    @Test
    fun `Response annotation`() {
        @Response(command = 0xA5)
        data class Resp(val x: Int)

        val r = Resp::class.findAnnotation<Response>()
        assertNotNull(r)
        assertEquals(0xA5, r!!.command)
    }

    @Test
    fun `Event annotation`() {
        @Event(command = 0x8A)
        data class Evt(val x: Int)

        val e = Evt::class.findAnnotation<Event>()
        assertNotNull(e)
        assertEquals(0x8A, e!!.command)
    }

    @Test
    fun `Field annotation defaults`() {
        data class Foo(@Field(order = 0, scaling = 10f) val temp: Float)

        val prop = Foo::class.memberProperties.first()
        val f = prop.findAnnotation<Field>()
        assertNotNull(f)
        assertEquals(0, f!!.order)
        assertEquals(0, f.size)
        assertEquals(10f, f.scaling, 0.01f)
        assertEquals("", f.converter)
    }

    @Test
    fun `ChecksumType has all expected values`() {
        val expected = setOf("NONE", "CRC8", "CRC16_MODBUS", "CRC16_CCITT", "XOR", "SUM", "SUM_INVERTED")
        assertEquals(expected, ChecksumType.entries.map { it.name }.toSet())
    }

    @Test
    fun `ChecksumTarget has all expected values`() {
        val expected = setOf("ALL", "COMMAND_PAYLOAD", "PAYLOAD_ONLY")
        assertEquals(expected, ChecksumTarget.entries.map { it.name }.toSet())
    }

    @Test
    fun `FieldConverter interface`() {
        val converter = object : FieldConverter<Int> {
            override val byteSize: Int = 2
            override fun toBytes(value: Int) = byteArrayOf((value shr 8).toByte(), value.toByte())
            override fun fromBytes(bytes: ByteArray) = ((bytes[0].toInt() and 0xFF) shl 8) or (bytes[1].toInt() and 0xFF)
        }

        assertEquals(2, converter.byteSize)
        assertArrayEquals(byteArrayOf(0x01, 0x2C), converter.toBytes(300))
        assertEquals(300, converter.fromBytes(byteArrayOf(0x01, 0x2C)))
    }
}
