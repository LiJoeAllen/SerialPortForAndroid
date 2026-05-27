package mcu.core

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class DeviceStateTest {

    @Test
    fun `state transitions`() {
        val states = listOf(
            DeviceState.Disconnected,
            DeviceState.Connecting,
            DeviceState.Handshaking,
            DeviceState.Connected,
            DeviceState.Updating,
            DeviceState.Reconnecting,
            DeviceState.Error(RuntimeException("test")),
        )
        assertEquals(7, states.size)
        assertTrue(DeviceState.Disconnected !is DeviceState.Error)
        assertTrue(DeviceState.Error(RuntimeException()) is DeviceState.Error)
        val e = DeviceState.Error(RuntimeException("test"))
        assertEquals("test", (e as DeviceState.Error).reason.message)
    }

    @Test
    fun `HeaterCapability interface compiles`() {
        // Verify the interface compiles by using its types
        val status = HeaterStatus(25.0f, 5.0f, true, 0)
        assertEquals(25.0f, status.currentTemp, 0.01f)
        assertEquals(5.0f, status.targetTemp, 0.01f)
        assertTrue(status.isRunning)
        assertEquals(0, status.errorCode)
    }
}

class TransportContractTest {

    @Test
    fun `transport with flow`() = runBlocking {
        val transport = object : Transport {
            override var isOpen: Boolean = false
            override suspend fun open() { isOpen = true }
            override suspend fun close() { isOpen = false }
            override suspend fun send(data: ByteArray) {}
            override fun observe() = flow { emit(byteArrayOf(0x01.toByte(), 0x02.toByte())) }
        }

        transport.open()
        assertTrue(transport.isOpen)
        val data = transport.observe().first()
        assertArrayEquals(byteArrayOf(0x01.toByte(), 0x02.toByte()), data)
        transport.close()
        assertFalse(transport.isOpen)
    }
}

class ProtocolContractTest {

    @Test
    fun `protocol encode-decode roundtrip`() {
        val protocol = object : Protocol {
            override fun encode(command: Command): ByteArray =
                byteArrayOf(0xAA.toByte(), 0x55.toByte(), (command as TestCmd).v.toByte())
            override fun decode(frame: ByteArray): Message? =
                if (frame.size >= 3 && frame[0] == 0xAA.toByte() && frame[1] == 0x55.toByte())
                    TestMsg(frame[2].toInt() and 0xFF) else null
        }

        val cmd = TestCmd(42)
        val bytes = protocol.encode(cmd)
        assertArrayEquals(byteArrayOf(0xAA.toByte(), 0x55.toByte(), 42.toByte()), bytes)

        val msg = protocol.decode(bytes)
        assertTrue(msg is TestMsg)
        assertEquals(42, (msg as TestMsg).v)
    }

    private class TestCmd(val v: Int) : Command
    private class TestMsg(val v: Int) : Message
}

class FrameParserTest {

    @Test
    fun `fixed length parser`() {
        var parser = object : FrameParser {
            private val buf = mutableListOf<Byte>()
            override fun feed(data: ByteArray): List<ByteArray> {
                buf.addAll(data.toList())
                return if (buf.size >= 3) {
                    val f = buf.take(3).toByteArray()
                    repeat(3) { buf.removeFirst() }
                    listOf(f)
                } else emptyList()
            }
            override fun reset() { buf.clear() }
        }

        assertTrue(parser.feed(byteArrayOf(0x01.toByte(), 0x02.toByte())).isEmpty())
        val frames = parser.feed(byteArrayOf(0x03.toByte()))
        assertEquals(1, frames.size)
        assertArrayEquals(byteArrayOf(0x01.toByte(), 0x02.toByte(), 0x03.toByte()), frames[0])
        parser.reset()
        assertTrue(parser.feed(byteArrayOf(0x01.toByte(), 0x02.toByte(), 0x03.toByte())).isNotEmpty())
    }
}

class ChecksumContractTest {

    @Test
    fun `checksum interface works`() {
        val cs = Checksum { data -> byteArrayOf(data.fold(0) { a, b -> a xor b.toInt() }.toByte()) }
        val result = cs.calculate(byteArrayOf(0x01.toByte(), 0x02.toByte(), 0x03.toByte()))
        assertEquals(1, result.size)
        assertEquals(0x01 xor 0x02 xor 0x03, result[0].toInt() and 0xFF)
    }
}
