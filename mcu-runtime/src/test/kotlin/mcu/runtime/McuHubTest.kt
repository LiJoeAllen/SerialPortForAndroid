package mcu.runtime

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import mcu.annotation.*
import mcu.core.Transport

class McuHubTest {

    @McuProtocol(header = [0xAA, 0x55], length = LengthField(size = 1),
        checksum = ChecksumField(type = ChecksumType.CRC16_MODBUS, target = ChecksumTarget.COMMAND_PAYLOAD))
    sealed interface P {
        @Request(command = 0x01) @Response(command = 0x81)
        data class C(@Field(0) val v: UByte) : McuCommand, McuMessage
        @Request(command = 0x02) data object A : McuCommand
    }

    @Test
    fun `hub register and retrieve`() = runBlocking {
        withTimeout(3000) {
            val hub = McuHub()
            val t = FakeTransport()
            hub.connect("dev", P::class, t)
            assertEquals(1, hub.size)
            assertNotNull(hub.get<P>("dev"))
            hub.shutdown()
        }
    }

    @Test
    fun `hub remove disconnects transport`() = runBlocking {
        withTimeout(3000) {
            val hub = McuHub()
            val t = FakeTransport()
            hub.connect("dev", P::class, t)
            assertTrue(t.isOpen)
            hub.remove("dev")
            assertEquals(0, hub.size)
            assertFalse(t.isOpen)
        }
    }

    @Test
    fun `hub register without connect`() {
        val hub = McuHub()
        val engine = AnnotationProtocol(P::class)
        val t = FakeTransport()
        @Suppress("UNCHECKED_CAST")
        val ctrl = mcu.device.DeviceController(t as mcu.core.Transport, engine, null)
        val conn = McuConnection<P>(ctrl, engine, kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO), mcu.device.RetryPolicy.few(2))
        hub.register("dev", conn)
        assertEquals(1, hub.size)
        assertNotNull(hub.get<P>("dev"))
    }

    @Test
    fun `hub duplicate id throws`() {
        val hub = McuHub()
        val engine1 = AnnotationProtocol(P::class)
        val engine2 = AnnotationProtocol(P::class)
        val t1 = FakeTransport()
        val t2 = FakeTransport()
        @Suppress("UNCHECKED_CAST")
        val c1 = McuConnection<P>(mcu.device.DeviceController(t1 as mcu.core.Transport, engine1), engine1, kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO), mcu.device.RetryPolicy.few(2))
        @Suppress("UNCHECKED_CAST")
        val c2 = McuConnection<P>(mcu.device.DeviceController(t2 as mcu.core.Transport, engine2), engine2, kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO), mcu.device.RetryPolicy.few(2))
        hub.register("same", c1)
        assertThrows(IllegalArgumentException::class.java) { hub.register("same", c2) }
    }
}

class FakeTransport : Transport {
    @Volatile override var isOpen: Boolean = false
    val written = mutableListOf<ByteArray>()
    private val _rx = MutableSharedFlow<ByteArray>(extraBufferCapacity = 64)

    override suspend fun open() { isOpen = true }
    override suspend fun close() { isOpen = false }
    override suspend fun send(data: ByteArray) { written.add(data) }
    override fun observe() = _rx.asSharedFlow()
}
