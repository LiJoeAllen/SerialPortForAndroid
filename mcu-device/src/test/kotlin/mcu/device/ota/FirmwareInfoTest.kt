package mcu.device.ota

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Test

class FirmwareInfoTest {

    @Test
    fun `totalPackets rounds up`() {
        val fw = FirmwareInfo(data = ByteArray(300), packetSize = 256)
        assertEquals(2, fw.totalPackets)

        val exact = FirmwareInfo(data = ByteArray(512), packetSize = 256)
        assertEquals(2, exact.totalPackets)
    }

    @Test
    fun `empty firmware has zero packets`() {
        val fw = FirmwareInfo(data = ByteArray(0), packetSize = 256)
        assertEquals(0, fw.totalPackets)
    }

    @Test
    fun `getPacket returns full packets except last`() {
        val data = ByteArray(300) { it.toByte() }
        val fw = FirmwareInfo(data = data, packetSize = 256)

        val p0 = fw.getPacket(0)
        val p1 = fw.getPacket(1)

        assertEquals(256, p0.size)
        assertEquals(44, p1.size)
        assertArrayEquals(data.copyOfRange(0, 256), p0)
        assertArrayEquals(data.copyOfRange(256, 300), p1)
    }

    @Test
    fun `size equals data size`() {
        assertEquals(300, FirmwareInfo(ByteArray(300)).size)
    }

    @Test
    fun `equality is by content not identity`() {
        val a = FirmwareInfo(data = byteArrayOf(1, 2, 3), version = "1.0")
        val b = FirmwareInfo(data = byteArrayOf(1, 2, 3), version = "1.0")
        val c = FirmwareInfo(data = byteArrayOf(1, 2, 4), version = "1.0")

        assertEquals(a, b)
        assertEquals(a.hashCode(), b.hashCode())
        assertNotEquals(a, c)
    }

    @Test
    fun `different version breaks equality`() {
        val a = FirmwareInfo(data = byteArrayOf(1), version = "1.0")
        val b = FirmwareInfo(data = byteArrayOf(1), version = "2.0")
        assertFalse(a == b)
    }
}
