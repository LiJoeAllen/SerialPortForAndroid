package mcu.device.debug

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FrameAnalyzerTest {

    // 帧: AA 55 | 03 | 01 | 00 | FA  (header, length, command, payload, checksum)
    private val frame = byteArrayOf(0xAA.toByte(), 0x55, 0x03, 0x01, 0x00, 0xFA.toByte())

    @Test
    fun `analyzes all frame fields`() {
        val result = FrameAnalyzer().analyze(
            frame,
            headerSize = 2,
            lengthSize = 1,
            commandSize = 1,
            checksumSize = 1,
        )

        assertTrue(result.contains("Total: 6 bytes"))
        assertTrue(result.contains("Header [2B]: AA 55"))
        assertTrue(result.contains("Length [1B]: 03 = 3"))
        assertTrue(result.contains("Command [1B]: 0x01 (1)"))
        assertTrue(result.contains("Payload [1B]: 00"))
        assertTrue(result.contains("Checksum [1B]: FA"))
    }

    @Test
    fun `no fields shows whole frame as payload`() {
        val result = FrameAnalyzer().analyze(frame)

        assertTrue(result.contains("Payload [6B]: AA 55 03 01 00 FA"))
    }

    @Test
    fun `header and checksum only`() {
        val result = FrameAnalyzer().analyze(frame, headerSize = 2, checksumSize = 1)

        assertTrue(result.contains("Header [2B]: AA 55"))
        assertTrue(result.contains("Payload [3B]: 03 01 00"))
        assertTrue(result.contains("Checksum [1B]: FA"))
    }

    @Test
    fun `two byte length field is big endian`() {
        val frame2 = byteArrayOf(0x00, 0x03, 0x01)
        val result = FrameAnalyzer().analyze(frame2, headerSize = 0, lengthSize = 2)

        assertTrue(result.contains("Length [2B]: 00 03 = 3"))
    }

    @Test
    fun `oversized fields are ignored gracefully`() {
        // headerSize 超出帧长度时不应抛异常
        val result = FrameAnalyzer().analyze(byteArrayOf(0x01), headerSize = 4)

        assertTrue(result.contains("Total: 1 bytes"))
    }

    @Test
    fun `raw hex always present`() {
        val result = FrameAnalyzer().analyze(frame)

        assertTrue(result.contains("Raw HEX: AA 55 03 01 00 FA"))
    }

    @Test
    fun `command byte formatting`() {
        val result = FrameAnalyzer().analyze(byteArrayOf(0x1F), commandSize = 1)

        // 主代码 toString(16) 为小写
        assertEquals("0x1f", result.lineSequence().first { it.startsWith("Command") }.substringAfter(": ").substringBefore(" "))
    }
}
