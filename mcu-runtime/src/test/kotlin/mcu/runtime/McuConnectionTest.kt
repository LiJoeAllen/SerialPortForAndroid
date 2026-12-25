package mcu.runtime

import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mcu.annotation.Event
import mcu.annotation.Field
import mcu.annotation.LengthField
import mcu.annotation.McuProtocol
import mcu.annotation.McuCommand
import mcu.annotation.McuMessage
import mcu.annotation.Request
import mcu.annotation.Response
import mcu.core.Transport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class McuConnectionTest {

    @McuProtocol(
        header = [0xAA, 0x55],
        length = LengthField(size = 1, includesCommand = true),
        checksum = mcu.annotation.ChecksumField(type = mcu.annotation.ChecksumType.NONE),
    )
    sealed interface Proto {
        @Request(command = 0x01)
        @Response(command = 0x81)
        data class Ping(@Field(order = 0) val seq: UByte) : McuCommand, McuMessage

        @Response(command = 0x81)
        data class Pong(@Field(order = 0) val seq: UByte) : McuMessage

        @Request(command = 0x02, noResponse = true)
        data class Notify(@Field(order = 0) val value: UByte) : McuCommand

        /** 未标 @Response 的请求类（用于验证 send 显式指定响应类/matcher 的重载） */
        @Request(command = 0x03)
        data class PingBare(@Field(order = 0) val seq: UByte) : McuCommand, McuMessage

        @Event(command = 0x90)
        data object StudioEvent : McuMessage
    }

    private class FakeTransport : Transport {
        @Volatile override var isOpen: Boolean = false
        val written = mutableListOf<ByteArray>()
        private val _rx = MutableSharedFlow<ByteArray>(extraBufferCapacity = 64)

        override suspend fun open() { isOpen = true }
        override suspend fun close() { isOpen = false }
        override suspend fun send(data: ByteArray) { written.add(data) }
        override fun observe() = _rx.asSharedFlow()
        suspend fun feed(data: ByteArray) = _rx.emit(data)
    }

    private suspend fun awaitUntil(timeoutMs: Long = 5000, condition: () -> Boolean) {
        val start = System.currentTimeMillis()
        while (!condition()) {
            if (System.currentTimeMillis() - start > timeoutMs) {
                throw IllegalStateException("awaitUntil timeout after ${timeoutMs}ms")
            }
            delay(10)
        }
    }

    @Test
    fun `connect opens transport and disconnect closes it`() = runBlocking {
        withTimeout(5000) {
            val transport = FakeTransport()
            val conn = Mcu.connect(Proto::class, transport)

            assertTrue(transport.isOpen)
            assertTrue(conn.isConnected)

            conn.disconnect()
            assertFalse(transport.isOpen)
            assertFalse(conn.isConnected)
        }
    }

    @Test
    fun `send returns matching response message`() = runBlocking {
        withTimeout(5000) {
            val transport = FakeTransport()
            val conn = Mcu.connect(Proto::class, transport)
            val pending = async { conn.send(Proto.Ping(7u), timeoutMs = 2000) }

            awaitUntil { transport.written.isNotEmpty() }
            delay(100)
            transport.feed(conn.engine.encodeObject(Proto.Pong(7u)))

            val reply = pending.await()
            assertTrue("expected Pong but was $reply", reply is Proto.Pong)
            assertEquals(7u.toUByte(), (reply as Proto.Pong).seq)
            conn.disconnect()
        }
    }

    @Test
    fun `send on noResponse request just fires`() = runBlocking {
        withTimeout(5000) {
            val transport = FakeTransport()
            val conn = Mcu.connect(Proto::class, transport)

            val result = conn.send(Proto.Notify(5u), timeoutMs = 1000)

            assertNull(result)
            awaitUntil { transport.written.isNotEmpty() }
            conn.disconnect()
        }
    }

    @Test
    fun `fire sends encoded command`() = runBlocking {
        withTimeout(5000) {
            val transport = FakeTransport()
            val conn = Mcu.connect(Proto::class, transport)

            conn.fire(Proto.Notify(9u))

            awaitUntil { transport.written.isNotEmpty() }
            assertEquals(1, transport.written.size)
            conn.disconnect()
        }
    }

    @Test
    fun `observe collects only requested message type`() = runBlocking {
        withTimeout(5000) {
            val transport = FakeTransport()
            val conn = Mcu.connect(Proto::class, transport)
            val collected = async { conn.observe<Proto.Pong>().take(2).toList() }
            delay(200)
            transport.feed(conn.engine.encodeObject(Proto.Pong(1u)))
            transport.feed(conn.engine.encodeObject(Proto.Pong(2u)))

            val list = collected.await()
            assertEquals(listOf(1u.toUByte(), 2u.toUByte()), list.map { it.seq })
            conn.disconnect()
        }
    }

    @Test
    fun `await returns message within timeout and null after timeout`() = runBlocking {
        withTimeout(5000) {
            val transport = FakeTransport()
            val conn = Mcu.connect(Proto::class, transport)
            val waiting = async { conn.await<Proto.Pong>(timeoutMs = 2000) }
            delay(200)
            transport.feed(conn.engine.encodeObject(Proto.Pong(42u)))

            val got = waiting.await()
            assertNotNull(got)
            assertEquals(42u.toUByte(), got!!.seq)

            val none = conn.await<Proto.Pong>(timeoutMs = 200)
            assertNull(none)
            conn.disconnect()
        }
    }

    @Test
    fun `send rejects non-command argument`() = runBlocking {
        withTimeout(3000) {
            val transport = FakeTransport()
            val conn = Mcu.connect(Proto::class, transport)
            try {
                conn.send("not a command")
                fail("expected IllegalArgumentException")
            } catch (e: IllegalArgumentException) {
                assertTrue(e.message!!.contains("McuCommand"))
            }
            conn.disconnect()
        }
    }

    @Test
    fun `send without Response annotation gives actionable error`() = runBlocking {
        withTimeout(3000) {
            val transport = FakeTransport()
            val conn = Mcu.connect(Proto::class, transport)
            try {
                conn.send(Proto.PingBare(1u))
                fail("expected IllegalArgumentException")
            } catch (e: IllegalArgumentException) {
                val msg = e.message ?: ""
                assertTrue(msg.contains("@Response"))
                assertTrue(msg.contains("responseClass"))
            }
            conn.disconnect()
        }
    }

    @Test
    fun `send with explicit responseClass works without Response annotation`() = runBlocking {
        withTimeout(5000) {
            val transport = FakeTransport()
            val conn = Mcu.connect(Proto::class, transport)
            val pending = async { conn.send(Proto.PingBare(3u), Proto.Pong::class, timeoutMs = 2000) }

            awaitUntil { transport.written.isNotEmpty() }
            delay(100)
            transport.feed(conn.engine.encodeObject(Proto.Pong(3u)))

            val reply = pending.await()
            assertTrue("expected Pong but was $reply", reply is Proto.Pong)
            assertEquals(3u.toUByte(), (reply as Proto.Pong).seq)
            conn.disconnect()
        }
    }

    @Test
    fun `send with explicit ackMatcher works`() = runBlocking {
        withTimeout(5000) {
            val transport = FakeTransport()
            val conn = Mcu.connect(Proto::class, transport)
            val pending = async {
                conn.send(Proto.PingBare(5u), ackMatcher = { it is Proto.Pong }, timeoutMs = 2000)
            }

            awaitUntil { transport.written.isNotEmpty() }
            delay(100)
            transport.feed(conn.engine.encodeObject(Proto.Pong(5u)))

            val reply = pending.await()
            assertTrue(reply is Proto.Pong)
            assertEquals(5u.toUByte(), (reply as Proto.Pong).seq)
            conn.disconnect()
        }
    }
}
