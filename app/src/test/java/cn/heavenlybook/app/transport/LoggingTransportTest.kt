package cn.heavenlybook.app.transport

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mcu.core.Transport
import mcu.device.debug.HexMonitor
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class LoggingTransportTest {

    private lateinit var scope: CoroutineScope

    /** 记录写入、可注入接收数据的假 Transport。 */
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

    @Before
    fun setUp() {
        scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    }

    @After
    fun tearDown() {
        scope.cancel()
    }

    @Test
    fun `send forwards to delegate and records tx`() = runBlocking {
        withTimeout(5000) {
            val delegate = FakeTransport()
            val monitor = HexMonitor()
            val transport = LoggingTransport(delegate, monitor, scope)

            transport.send(byteArrayOf(0x5A, 0xA5.toByte()))

            assertArrayEquals(byteArrayOf(0x5A, 0xA5.toByte()), delegate.written[0])
            awaitUntil { monitor.stats.value.txCount == 1L }
            assertEquals(2L, monitor.stats.value.txBytes)
        }
    }

    @Test
    fun `observe forwards to subscriber and records rx`() = runBlocking {
        withTimeout(5000) {
            val delegate = FakeTransport()
            val monitor = HexMonitor()
            val transport = LoggingTransport(delegate, monitor, scope)

            val received = async { transport.observe().first() }
            delay(200) // 等订阅生效
            delegate.feed(byteArrayOf(0x01, 0x02, 0x03))

            assertArrayEquals(byteArrayOf(0x01, 0x02, 0x03), received.await())
            awaitUntil { monitor.stats.value.rxCount == 1L }
            assertEquals(3L, monitor.stats.value.rxBytes)
        }
    }

    @Test
    fun `open and close delegate to underlying transport`() = runBlocking {
        withTimeout(5000) {
            val delegate = FakeTransport()
            val transport = LoggingTransport(delegate, HexMonitor(), scope)

            transport.open()
            assertEquals(true, delegate.isOpen)
            assertEquals(true, transport.isOpen)

            transport.close()
            assertEquals(false, delegate.isOpen)
            assertEquals(false, transport.isOpen)
        }
    }

    @Test
    fun `multiple sends accumulate tx stats`() = runBlocking {
        withTimeout(5000) {
            val delegate = FakeTransport()
            val monitor = HexMonitor()
            val transport = LoggingTransport(delegate, monitor, scope)

            repeat(4) { transport.send(byteArrayOf(1)) }
            awaitUntil { monitor.stats.value.txCount == 4L }
            assertEquals(4, delegate.written.size)
        }
    }
}

/** 测试辅助：轮询等待条件成立。 */
private suspend fun awaitUntil(timeoutMs: Long = 5000, condition: () -> Boolean) {
    val start = System.currentTimeMillis()
    while (!condition()) {
        if (System.currentTimeMillis() - start > timeoutMs) {
            throw IllegalStateException("awaitUntil timeout after ${timeoutMs}ms")
        }
        kotlinx.coroutines.delay(10)
    }
}
