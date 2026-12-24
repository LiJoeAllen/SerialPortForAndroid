package mcu.transport

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mcu.core.Transport
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException

class ReconnectingTransportTest {

    private lateinit var scope: CoroutineScope

    @Before
    fun setUp() {
        scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    }

    @After
    fun tearDown() {
        scope.cancel()
    }

    /** 可控的假 Transport：前 N 次 open 失败，可选单次 send 失败。 */
    private class StubTransport(
        private val failOpenTimes: Int = 0,
    ) : Transport {
        @Volatile override var isOpen: Boolean = false
        var openAttempts: Int = 0
        var failNextSend: Boolean = false
        val sent = mutableListOf<ByteArray>()
        private val _rx = MutableSharedFlow<ByteArray>(extraBufferCapacity = 64)

        override suspend fun open() {
            openAttempts++
            if (openAttempts <= failOpenTimes) throw IOException("open failed (stub #$openAttempts)")
            isOpen = true
        }

        override suspend fun close() {
            isOpen = false
        }

        override suspend fun send(data: ByteArray) {
            if (failNextSend) {
                failNextSend = false
                throw IOException("send failed (stub)")
            }
            sent.add(data)
        }

        override fun observe() = _rx.asSharedFlow()

        suspend fun feed(data: ByteArray) = _rx.emit(data)
    }

    @Test
    fun `open succeeds immediately when delegate healthy`() = runBlocking {
        withTimeout(5000) {
            val stub = StubTransport()
            val rt = ReconnectingTransport(stub, scope, baseDelayMs = 10)

            rt.open()

            assertTrue(rt.isOpen)
            assertTrue(rt.state.value is ReconnectingTransport.ConnectionState.CONNECTED)
            rt.close()
        }
    }

    @Test
    fun `open retries with backoff until success`() = runBlocking {
        withTimeout(10000) {
            val stub = StubTransport(failOpenTimes = 2)
            val rt = ReconnectingTransport(stub, scope, baseDelayMs = 10, maxDelayMs = 50)

            rt.open() // 前两次失败后第三次成功

            assertTrue(rt.isOpen)
            assertEquals(3, stub.openAttempts)
            assertTrue(rt.state.value is ReconnectingTransport.ConnectionState.CONNECTED)
            rt.close()
        }
    }

    @Test
    fun `open gives up after maxRetries and reports FAILED`() = runBlocking {
        withTimeout(10000) {
            val stub = StubTransport(failOpenTimes = 99)
            val rt = ReconnectingTransport(stub, scope, maxRetries = 1, baseDelayMs = 10, maxDelayMs = 30)

            assertThrows(IOException::class.java) { runBlocking { rt.open() } }
            assertFalse(rt.isOpen)
            assertTrue(rt.state.value is ReconnectingTransport.ConnectionState.FAILED)
        }
    }

    @Test
    fun `data is forwarded from delegate`() = runBlocking {
        withTimeout(5000) {
            val stub = StubTransport()
            val rt = ReconnectingTransport(stub, scope)
            rt.open()

            val received = async { rt.observe().first() }
            delay(200) // 等订阅生效
            stub.feed(byteArrayOf(0xAB.toByte(), 0xCD.toByte()))

            assertArrayEquals(byteArrayOf(0xAB.toByte(), 0xCD.toByte()), received.await())
            rt.close()
        }
    }

    @Test
    fun `send delegates to underlying transport`() = runBlocking {
        withTimeout(5000) {
            val stub = StubTransport()
            val rt = ReconnectingTransport(stub, scope)
            rt.open()

            rt.send(byteArrayOf(1, 2, 3))

            assertArrayEquals(byteArrayOf(1, 2, 3), stub.sent[0])
            rt.close()
        }
    }

    @Test
    fun `send failure triggers automatic reconnect`() = runBlocking {
        withTimeout(10000) {
            val stub = StubTransport()
            val rt = ReconnectingTransport(stub, scope, baseDelayMs = 10, maxDelayMs = 50)
            rt.open()
            assertTrue(stub.isOpen)

            // 模拟连接已断开 + 下一次 send 失败
            stub.close()
            stub.failNextSend = true
            assertThrows(IOException::class.java) { runBlocking { rt.send(byteArrayOf(1)) } }

            // 后台重连循环应自动恢复
            awaitUntil { rt.state.value is ReconnectingTransport.ConnectionState.CONNECTED }
            assertTrue(stub.isOpen)
            assertEquals(2, stub.openAttempts)
            rt.close()
        }
    }

    @Test
    fun `close disconnects delegate and resets state`() = runBlocking {
        withTimeout(5000) {
            val stub = StubTransport()
            val rt = ReconnectingTransport(stub, scope)
            rt.open()

            rt.close()

            assertFalse(rt.isOpen)
            assertFalse(stub.isOpen)
            assertTrue(rt.state.value is ReconnectingTransport.ConnectionState.DISCONNECTED)
        }
    }
}

/** 测试辅助：轮询等待条件成立。 */
suspend fun awaitUntil(timeoutMs: Long = 5000, condition: () -> Boolean) {
    val start = System.currentTimeMillis()
    while (!condition()) {
        if (System.currentTimeMillis() - start > timeoutMs) {
            throw IllegalStateException("awaitUntil timeout after ${timeoutMs}ms")
        }
        kotlinx.coroutines.delay(10)
    }
}
