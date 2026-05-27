package mcu.runtime

import org.junit.Assert.*
import org.junit.Test
import mcu.annotation.*
import mcu.core.Command

class AnnotationProtocolTest {

    // ═════════════════════════════════════════════════════════
    //  Heater: AA 55 + LEN + CMD + PAYLOAD + CRC16
    // ═════════════════════════════════════════════════════════

    @McuProtocol(header = [0xAA, 0x55], length = LengthField(size = 1, includesCommand = true),
        checksum = ChecksumField(type = ChecksumType.CRC16_MODBUS, target = ChecksumTarget.COMMAND_PAYLOAD))
    sealed interface Heater {
        @Request(command = 0x01) @Response(command = 0x81)
        data class SetTemp(@Field(0, scaling = 10f) val temp: Float, @Field(1) val success: Boolean = true) : McuCommand, McuMessage
        @Request(command = 0x02) data object QueryStatus : McuCommand
        @Response(command = 0x81) data class TempReport(
            @Field(0, scaling = 10f) val currentTemp: Float,
            @Field(1, scaling = 10f) val targetTemp: Float,
            @Field(2) val isRunning: Boolean) : McuMessage
    }

    private val he = AnnotationProtocol(Heater::class)

    @Test
    fun `heater SetTemp encode`() {
        val b = he.encode(Heater.SetTemp(25.0f))
        // AA 55 04 01 00 FA 01 CRC16
        assertEquals(0xAA, b[0].toInt() and 0xFF)
        assertEquals(0x55, b[1].toInt() and 0xFF)
        assertEquals(4, b[2].toInt()) // LEN = CMD(1) + temp(2) + success(1) = 4
        assertEquals(0x01, b[3].toInt() and 0xFF) // CMD
        assertEquals(0x00, b[4].toInt() and 0xFF) // temp high
        assertEquals(250, b[5].toInt() and 0xFF) // temp low = 25*10=250 = 0xFA
        assertEquals(1, b[6].toInt()) // success=true
        assertEquals(9, b.size) // + CRC16(2) = 9
    }

    @Test
    fun `heater TempReport decode`() {
        // current=30.0(0x012C), target=3.0(0x001E), running=true(0x01)
        val payload = ba(0x01, 0x2C, 0x00, 0x1E, 0x01)
        val frame = heaterFrame(0x81, payload)
        val msg = he.decode(frame)
        assertTrue(msg is Heater.TempReport)
        val r = msg as Heater.TempReport
        assertEquals(30.0f, r.currentTemp, 0.01f)
        assertEquals(3.0f, r.targetTemp, 0.01f)
        assertTrue(r.isRunning)
    }

    @Test
    fun `heater QueryStatus no payload`() {
        val b = he.encode(Heater.QueryStatus)
        assertEquals(6, b.size) // AA 55 01 02 CRC16
        assertEquals(0x02, b[3].toInt() and 0xFF) // CMD
    }

    // ═════════════════════════════════════════════════════════
    //  Freezer: 5A A5 + LEN + prefix[02,01] + CMD + PAYLOAD + CRC16
    // ═════════════════════════════════════════════════════════

    @McuProtocol(header = [0x5A, 0xA5], length = LengthField(size = 1, includesCommand = true, extra = 4),
        checksum = ChecksumField(type = ChecksumType.CRC16_MODBUS, target = ChecksumTarget.COMMAND_PAYLOAD),
        prefixBytes = [0x02, 0x01])
    sealed interface Freezer {
        @Request(command = 0x03) data class Unlock(@Field(0) val index: UByte) : McuCommand
        @Response(command = 0x83) data class UnlockResult(@Field(0) val index: UByte, @Field(1) val success: Boolean) : McuMessage
    }

    private val fe = AnnotationProtocol(Freezer::class)

    @Test
    fun `freezer Unlock encode`() {
        val b = fe.encode(Freezer.Unlock(3u))
        assertEquals(0x5A, b[0].toInt() and 0xFF)
        assertEquals(0xA5, b[1].toInt() and 0xFF)
        assertEquals(6, b[2].toInt()) // LEN = body(2) + extra(4)
        assertEquals(0x02, b[3].toInt() and 0xFF) // type
        assertEquals(0x01, b[4].toInt() and 0xFF) // addr
        assertEquals(0x03, b[5].toInt() and 0xFF) // CMD
        assertEquals(3, b[6].toInt()) // index=3
        assertEquals(9, b.size) // +CRC16 = 9
    }

    @Test
    fun `freezer decode with different RX prefix`() {
        // Engine checksum target = COMMAND_PAYLOAD, so CRC covers [CMD] + [PAYLOAD]
        // For response 0x83 with payload [0x03, 0x01]: CRC covers [0x83, 0x03, 0x01]
        val body = ba(0x83, 0x03, 0x01) // cmd + payload
        val payload = ba(0x03, 0x01)
        val frame = buildFrame(ba(0x5A, 0xA5), ba(6), ba(0x02, 0x00), 0x83, payload, crc16(body))
        val msg = fe.decode(frame)
        assertTrue("decode returned null for frame: ${frame.joinToString { "%02x".format(it) }}", msg is Freezer.UnlockResult)
        val r = msg as Freezer.UnlockResult
        assertEquals(3u.toUByte(), r.index)
        assertTrue(r.success)
    }

    // ═════════════════════════════════════════════════════════
    //  Lock: CMD + ADDR + DATA + XOR（无帧头/长度）
    // ═════════════════════════════════════════════════════════

    @McuProtocol(header = [], length = LengthField(size = 0),
        checksum = ChecksumField(type = ChecksumType.XOR, target = ChecksumTarget.ALL))
    sealed interface Lock {
        @Request(command = 0x80) data class Read(@Field(0) val addr: UByte, @Field(1) val lock: UByte) : McuCommand
        @Response(command = 0x80) data class Status(@Field(0) val addr: UByte, @Field(1) val lock: UByte, @Field(2) val st: UByte) : McuMessage
    }

    private val le = AnnotationProtocol(Lock::class)

    @Test
    fun `xor encode and decode roundtrip`() {
        val b = le.encode(Lock.Read(0x01u, 0x03u))
        assertEquals(4, b.size)
        assertEquals(0x80, b[0].toInt() and 0xFF)
        assertEquals(0x01, b[1].toInt() and 0xFF)
        assertEquals(0x03, b[2].toInt() and 0xFF)
        assertEquals(0x80 xor 0x01 xor 0x03, b[3].toInt() and 0xFF)

        // Decode response: 80 01 03 00 XOR(80,01,03,00)=0x82
        val rx = ba(0x80, 0x01, 0x03, 0x00, 0x80 xor 0x01 xor 0x03 xor 0x00)
        val msg = le.decode(rx)
        assertTrue(msg is Lock.Status)
        val s = msg as Lock.Status
        assertEquals(0x01u.toUByte(), s.addr)
        assertEquals(0x03u.toUByte(), s.lock)
        assertEquals(0x00u.toUByte(), s.st)
    }

    // ═════════════════════════════════════════════════════════
    //  Edge cases
    // ═════════════════════════════════════════════════════════

    @Test(expected = IllegalArgumentException::class)
    fun `unknown command throws`() { he.encode(object : McuCommand {}) }

    @Test
    fun `no response decode returns null`() {
        val frame = heaterFrame(0xFF, byteArrayOf())
        assertNull(he.decode(frame))
    }

    // ═════════════════════════════════════════════════════════
    //  Helpers
    // ═════════════════════════════════════════════════════════

    private fun ba(vararg ints: Int): ByteArray = ints.map { it.toByte() }.toByteArray()
    private fun heaterFrame(cmd: Int, payload: ByteArray): ByteArray =
        buildFrame(ba(0xAA, 0x55), ba(1 + payload.size), cmd, payload, crc16(ba(cmd) + payload))

    private fun buildFrame(header: ByteArray, length: ByteArray, cmd: Int, payload: ByteArray, cs: ByteArray): ByteArray =
        header + length + ba(cmd) + payload + cs

    private fun buildFrame(header: ByteArray, length: ByteArray, prefix: ByteArray, cmd: Int, payload: ByteArray, cs: ByteArray): ByteArray =
        header + length + prefix + ba(cmd) + payload + cs

    private fun crc16(data: ByteArray): ByteArray {
        var c = 0xFFFF
        for (b in data) { c = (c xor (b.toInt() and 0xFF)); repeat(8) { c = if ((c and 1) != 0) (c shr 1) xor 0xA001 else c shr 1 } }
        return ba(c and 0xFF, (c shr 8) and 0xFF)
    }
}
