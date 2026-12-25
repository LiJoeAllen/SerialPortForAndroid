package mcu.device

import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mcu.core.Command
import mcu.core.DeviceState
import mcu.core.FrameParser
import mcu.core.Message
import mcu.core.Protocol
import mcu.core.Transport
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class DeviceControllerTest {

    @Test
    fun `start and stop transitions state`() = runBlocking {
        withTimeout(3000) {
            val transport = FakeTransport()
            val controller = DeviceController(transport, FakeProtocol())

            assertEquals(DeviceState.Disconnected, controller.state.value)
            controller.start()
            assertEquals(DeviceState.Connected, controller.state.value)
            assertTrue(controller.isConnected)
            assertTrue(transport.isOpen)

            controller.stop()
            assertEquals(DeviceState.Disconnected, controller.state.value)
            assertFalse(controller.isConnected)
            assertFalse(transport.isOpen)
        }
    }

    @Test
    fun `start failure sets error state and throws`() = runBlocking {
        withTimeout(3000) {
            val transport = FakeTransport(failOpen = true)
            val controller = DeviceController(transport, FakeProtocol())

            assertThrows(IOException::class.java) { runBlocking { controller.start() } }
            assertTrue(controller.state.value is DeviceState.Error)
        }
    }

    @Test
    fun `send without connection throws`() {
        runBlocking {
            withTimeout(3000) {
                val controller = DeviceController(FakeTransport(), FakeProtocol())
                assertThrows(IOException::class.java) { runBlocking { controller.send(TestCommand("x")) } }
            }
        }
    }

    @Test
    fun `sendAndWait receives matching ack from transport`() = runBlocking {
        withTimeout(5000) {
            val transport = FakeTransport()
            val controller = DeviceController(transport, FakeProtocol())
            controller.start()

            val job = async {
                controller.sendAndWait(TestCommand("query"), ackMatcher = { it is TestMessage })
            }
            awaitUntil { transport.written.isNotEmpty() }
            transport.feed(ba(0x81))

            val result = job.await()
            assertTrue(result is TestMessage)
            controller.stop()
        }
    }

    @Test
    fun `decoded messages flow to messages stream`() = runBlocking {
        withTimeout(5000) {
            val transport = FakeTransport()
            val controller = DeviceController(transport, FakeProtocol())
            controller.start()

            val collected = async { controller.messages.take(2).toList() }
            delay(200) // 等读循环订阅生效
            transport.feed(byteArrayOf(1, 2, 3))
            transport.feed(byteArrayOf(4, 5, 6))

            val messages = collected.await()
            assertEquals(2, messages.size)
            assertArrayEquals(byteArrayOf(1, 2, 3), (messages[0] as TestMessage).payload)
            assertArrayEquals(byteArrayOf(4, 5, 6), (messages[1] as TestMessage).payload)
            controller.stop()
        }
    }

    @Test
    fun `frameParser splits chunks into frames`() = runBlocking {
        withTimeout(5000) {
            val transport = FakeTransport()
            val parser = object : FrameParser {
                override fun feed(data: ByteArray): List<ByteArray> =
                    data.toList().chunked(4).map { it.toByteArray() }

                override fun reset() {}
            }
            val controller = DeviceController(transport, FakeProtocol(), frameParser = parser)
            controller.start()

            val collected = async { controller.messages.take(2).toList() }
            delay(200) // 等读循环订阅生效
            transport.feed(byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8))

            val messages = collected.await()
            assertEquals(2, messages.size)
            assertArrayEquals(byteArrayOf(1, 2, 3, 4), (messages[0] as TestMessage).payload)
            assertArrayEquals(byteArrayOf(5, 6, 7, 8), (messages[1] as TestMessage).payload)
            controller.stop()
        }
    }

    @Test
    fun `stop cancels pending sendAndWait`() {
        runBlocking {
            withTimeout(5000) {
                val transport = FakeTransport()
                val controller = DeviceController(transport, FakeProtocol())
                controller.start()

                val job = async {
                    controller.sendAndWait(TestCommand("query"), ackMatcher = { true }, timeoutMs = 5000)
                }
                awaitUntil { transport.written.isNotEmpty() }
                controller.stop()

                assertThrows(Exception::class.java) { runBlocking { job.await() } }
            }
        }
    }

    @Test
    fun `decode exception on one frame does not kill read loop`() = runBlocking {
        withTimeout(5000) {
            val transport = FakeTransport()
            val protocol = object : Protocol {
                override fun encode(command: Command): ByteArray = byteArrayOf(0x01)
                override fun decode(frame: ByteArray): Message? {
                    // 0xEE 帧模拟畸形负载导致解码抛异常
                    if (frame.contentEquals(byteArrayOf(0xEE.toByte()))) {
                        throw IllegalStateException("boom: malformed frame")
                    }
                    return TestMessage(frame.copyOf())
                }
            }
            val controller = DeviceController(transport, protocol)
            controller.start()
            val collected = async { controller.messages.take(2).toList() }
            delay(200)

            transport.feed(byteArrayOf(0xEE.toByte())) // 坏帧
            transport.feed(byteArrayOf(1, 2))          // 后续好帧仍应到达
            transport.feed(byteArrayOf(3, 4))

            val messages = collected.await()
            assertEquals(2, messages.size)
            assertArrayEquals(byteArrayOf(1, 2), (messages[0] as TestMessage).payload)
            assertArrayEquals(byteArrayOf(3, 4), (messages[1] as TestMessage).payload)
            assertTrue(controller.state.value is DeviceState.Connected)
            controller.stop()
        }
    }

    @Test
    fun `transport read error propagates to Error state`() = runBlocking {
        withTimeout(5000) {
            val failing = object : Transport {
                @Volatile override var isOpen: Boolean = false
                override suspend fun open() { isOpen = true }
                override suspend fun close() { isOpen = false }
                override suspend fun send(data: ByteArray) {}
                override fun observe(): Flow<ByteArray> = flow { throw IOException("read failed") }
            }
            val controller = DeviceController(failing, FakeProtocol())
            controller.start()

            awaitUntil { controller.state.value is DeviceState.Error }
            val err = controller.state.value as DeviceState.Error
            assertTrue(err.reason.message!!.contains("read failed"))
            controller.stop()
        }
    }
}
