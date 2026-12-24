package mcu.protocol

import org.junit.Assert.*
import org.junit.Test
import mcu.core.Command
import mcu.core.Protocol
import mcu.core.Message

/** Helper: create ByteArray from ints without .toByte() noise */
private fun ba(vararg ints: Int): ByteArray = ints.map { it.toByte() }.toByteArray()

class CrcChecksumTest {

    @Test
    fun `CRC16 Modbus symmetry`() {
        val cs = Crc16Modbus()
        assertArrayEquals(cs.calculate(ba(0x01, 0x02, 0x03)), cs.calculate(ba(0x01, 0x02, 0x03)))
    }

    @Test
    fun `CRC16 Modbus different from CCITT`() {
        val d = ba(0x01, 0x02, 0x03)
        assertFalse(Crc16Modbus().calculate(d).contentEquals(Crc16Ccitt().calculate(d)))
    }

    @Test
    fun `CRC8 output is 1 byte`() {
        assertEquals(1, Crc8().calculate(ba(0x01, 0x02, 0x03)).size)
    }

    @Test
    fun `XOR checksum`() {
        val r = XorChecksum().calculate(ba(0x80, 0x01, 0x03))
        assertEquals(0x80 xor 0x01 xor 0x03, r[0].toInt() and 0xFF)
    }

    @Test
    fun `SUM checksum`() {
        val r = SumChecksum().calculate(ba(0x01, 0x02, 0x03))
        assertEquals((1 + 2 + 3) and 0xFF, r[0].toInt() and 0xFF)
    }
}

class FixedLengthFrameParserTest {

    @Test
    fun `parse complete frames`() {
        val p = FixedLengthFrameParser(4)
        val frames = p.feed(ba(0x01, 0x02, 0x03, 0x04, 0x05, 0x06, 0x07, 0x08))
        assertEquals(2, frames.size)
        assertArrayEquals(ba(0x01, 0x02, 0x03, 0x04), frames[0])
        assertArrayEquals(ba(0x05, 0x06, 0x07, 0x08), frames[1])
    }

    @Test
    fun `handles partial frame`() {
        val p = FixedLengthFrameParser(4)
        assertTrue(p.feed(ba(0x01, 0x02)).isEmpty())
        assertEquals(1, p.feed(ba(0x03, 0x04)).size)
    }

    @Test
    fun `reset clears buffer`() {
        val p = FixedLengthFrameParser(4)
        p.feed(ba(0x01, 0x02))
        p.reset()
        assertTrue(p.feed(ba(0x01, 0x02)).isEmpty())
    }
}

class LengthFrameParserTest {

    @Test
    fun `parse length-prefixed frames`() {
        val p = LengthFrameParser(lengthFieldOffset = 0, lengthFieldSize = 1, minFrameSize = 3)
        // length=2, then 2 payload bytes: [AA, BB] — total frame = 3 bytes (len+payload)
        val frames = p.feed(ba(0x02, 0xAA, 0xBB))
        assertEquals(1, frames.size)
        assertArrayEquals(ba(0x02, 0xAA, 0xBB), frames[0])
    }

    @Test
    fun `incomplete frame waits`() {
        val p = LengthFrameParser(lengthFieldSize = 1, minFrameSize = 3)
        assertTrue(p.feed(ba(0x03, 0x01)).isEmpty()) // claims 3B payload but only 1 provided
    }

    @Test
    fun `multiple frames in one chunk`() {
        val p = LengthFrameParser(lengthFieldOffset = 0, lengthFieldSize = 1, minFrameSize = 3)
        // frame1: len=1, payload=[01], frame2: len=2, payload=[AA, BB]
        val frames = p.feed(ba(0x01, 0x01, 0x02, 0xAA, 0xBB))
        assertEquals(2, frames.size)
        assertArrayEquals(ba(0x01, 0x01), frames[0])
        assertArrayEquals(ba(0x02, 0xAA, 0xBB), frames[1])
    }

    @Test
    fun `trailingBytes count toward total frame length`() {
        // HeaterProtocol 样式：AA 55 LEN CMD PAYLOAD CRC，LEN 不含帧头/长度/CRC
        // TempReport 帧 11 字节：AA 55 06 81 01 2C 01 28 01 + CRC(2)
        val frame = ba(
            0xAA, 0x55, 0x06, 0x81, 0x01, 0x2C, 0x01, 0x28, 0x01, 0x12, 0x34,
        )
        val p = LengthFrameParser(
            lengthFieldOffset = 2, lengthFieldSize = 1,
            lengthIncludesSelf = false, minFrameSize = 3,
            trailingBytes = 2, // CRC(2) 未计入 LEN
        )
        // 分两段喂入，模拟串口分包
        assertTrue(p.feed(frame.copyOfRange(0, 5)).isEmpty())
        val frames = p.feed(frame.copyOfRange(5, frame.size))
        assertEquals(1, frames.size)
        assertArrayEquals(frame, frames[0])
    }

    @Test
    fun `multiple frames with trailingBytes`() {
        val p = LengthFrameParser(
            lengthFieldOffset = 2, lengthFieldSize = 1,
            lengthIncludesSelf = false, minFrameSize = 3,
            trailingBytes = 2,
        )
        // 两个连续帧（LEN=2 → 各 7 字节：AA 55 02 CMD PAYLOAD CRC）
        val f1 = ba(0xAA, 0x55, 0x02, 0x81, 0x01, 0x2C, 0xAB)
        val f2 = ba(0xAA, 0x55, 0x02, 0x81, 0x03, 0x2C, 0xCD)
        val frames = p.feed(f1 + f2)
        assertEquals(2, frames.size)
        assertArrayEquals(f1, frames[0])
        assertArrayEquals(f2, frames[1])
    }
}

class HeaderTailFrameParserTest {

    @Test
    fun `parse header-tail frames`() {
        val p = HeaderTailFrameParser(header = ba(0xAA, 0x55), tail = ba(0x0D, 0x0A))
        val frames = p.feed(ba(0xAA, 0x55, 0x01, 0x02, 0x0D, 0x0A, 0xAA, 0x55, 0x03, 0x0D, 0x0A))
        assertEquals(2, frames.size)
        assertArrayEquals(ba(0xAA, 0x55, 0x01, 0x02, 0x0D, 0x0A), frames[0])
        assertArrayEquals(ba(0xAA, 0x55, 0x03, 0x0D, 0x0A), frames[1])
    }

    @Test
    fun `discards data before header`() {
        val p = HeaderTailFrameParser(header = ba(0xAA), tail = ba(0xBB))
        assertEquals(1, p.feed(ba(0x00, 0x00, 0xAA, 0x01, 0xBB)).size)
    }
}

class ModbusRtuProtocolTest {

    @Test
    fun `encode sets slaveId and function`() {
        val proto = object : ModbusRtuProtocol(slaveId = 0x01) {
            override fun encodeCommand(c: Command) = ModbusPayload(0x03, ba(0x00, 0x00, 0x00, 0x0A))
            override fun decodeMessage(f: Int, d: ByteArray) = null
        }
        val bytes = proto.encode(object : Command {})
        assertEquals(0x01, bytes[0].toInt() and 0xFF)
        assertEquals(0x03, bytes[1].toInt() and 0xFF)
    }
}

class ProtocolFactoryTest {

    @Test
    fun `register and create`() {
        ProtocolFactory.register("test") { object : Protocol {
            override fun encode(c: Command) = byteArrayOf()
            override fun decode(f: ByteArray) = null
        }}
        assertTrue(ProtocolFactory.isRegistered("test"))
        assertNotNull(ProtocolFactory.create("test"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `unknown key throws`() {
        ProtocolFactory.create("nonexistent")
    }
}
