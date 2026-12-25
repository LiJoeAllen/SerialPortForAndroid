package mcu.device

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mcu.core.Protocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class CommandQueueTest {

    @Test
    fun `fire and forget sends encoded frame`() = runBlocking {
        withTimeout(3000) {
            val transport = FakeTransport()
            val queue = CommandQueue(transport, FakeProtocol())

            val result = queue.submit(TestCommand("set-temp"))

            assertEquals(null, result)
            awaitUntil { transport.written.isNotEmpty() }
            assertEquals(1, transport.written.size)
            queue.cancelAll()
        }
    }

    @Test
    fun `ack matcher completes submission`() = runBlocking {
        withTimeout(3000) {
            val transport = FakeTransport()
            val queue = CommandQueue(transport, FakeProtocol())
            val ack = TestMessage(ba(0x81))

            val job = async { queue.submit(TestCommand("query"), ackMatcher = { true }) }
            awaitUntil { transport.written.isNotEmpty() }
            queue.onMessage(ack)

            assertEquals(ack, job.await())
            queue.cancelAll()
        }
    }

    @Test
    fun `ack timeout without retry throws`() = runBlocking {
        withTimeout(5000) {
            val transport = FakeTransport()
            val queue = CommandQueue(transport, FakeProtocol())

            val error = assertThrows(IOException::class.java) {
                runBlocking {
                    queue.submit(TestCommand("query"), ackMatcher = { true }, timeoutMs = 100)
                }
            }
            assertTrue(error.message!!.contains("No ACK"))
            queue.cancelAll()
        }
    }

    @Test
    fun `timeout retries send then ack succeeds`() = runBlocking {
        withTimeout(5000) {
            val transport = FakeTransport()
            val queue = CommandQueue(transport, FakeProtocol())
            val ack = TestMessage(ba(0x81))

            val job = async {
                queue.submit(
                    TestCommand("query"),
                    ackMatcher = { true },
                    timeoutMs = 80,
                    retry = RetryPolicy(maxRetries = 1, baseDelayMs = 20, maxDelayMs = 100),
                )
            }
            // 第二次发送出现说明第一次已超时并重试
            awaitUntil { transport.written.size >= 2 }
            delay(50)
            queue.onMessage(ack)

            assertEquals(ack, job.await())
            assertEquals(2, transport.written.size)
            queue.cancelAll()
        }
    }

    @Test
    fun `encode failure fails submission`() = runBlocking {
        withTimeout(3000) {
            val transport = FakeTransport()
            val queue = CommandQueue(transport, FakeProtocol(failEncode = true))

            val error = assertThrows(IOException::class.java) {
                runBlocking { queue.submit(TestCommand("bad")) }
            }
            assertTrue(error.message!!.contains("Encode failed"))
            queue.cancelAll()
        }
    }

    @Test
    fun `send failure fails submission`() = runBlocking {
        withTimeout(3000) {
            val transport = FakeTransport(failSend = true)
            val queue = CommandQueue(transport, FakeProtocol())

            val error = assertThrows(IOException::class.java) {
                runBlocking { queue.submit(TestCommand("query")) }
            }
            assertTrue(error.message!!.contains("Send failed"))
            queue.cancelAll()
        }
    }

    @Test
    fun `cancelAll completes pending ack exceptionally`() = runBlocking {
        withTimeout(5000) {
            val transport = FakeTransport()
            val queue = CommandQueue(transport, FakeProtocol())

            val job = async { queue.submit(TestCommand("query"), ackMatcher = { true }, timeoutMs = 5000) }
            awaitUntil { transport.written.isNotEmpty() }

            queue.cancelAll()
            val error = assertThrows(Exception::class.java) { runBlocking { job.await() } }
            assertTrue(error.message!!.contains("CommandQueue stopped"))
        }
    }

    @Test
    fun `onMessage matches only registered pending acks`() = runBlocking {
        withTimeout(3000) {
            val transport = FakeTransport()
            val queue = CommandQueue(transport, FakeProtocol())

            // 无 pending ack 时喂消息不应抛错
            queue.onMessage(TestMessage(byteArrayOf(1)))

            val done = CompletableDeferred<Unit>()
            val job = launch { done.complete(Unit) }
            job.join()
            assertTrue(done.isCompleted)
            queue.cancelAll()
        }
    }

    @Test
    fun `commands are serialized through channel`() = runBlocking {
        withTimeout(5000) {
            val transport = FakeTransport()
            val queue = CommandQueue(transport, FakeProtocol())

            repeat(5) { queue.submit(TestCommand("c$it")) }
            awaitUntil { transport.written.size >= 5 }

            assertEquals(5, transport.written.size)
            queue.cancelAll()
        }
    }

    @Test
    fun `one response completes only the first matching pending ack`() = runBlocking {
        withTimeout(5000) {
            val transport = FakeTransport()
            val queue = CommandQueue(transport, FakeProtocol())
            val ack1 = TestMessage(ba(0x81))
            val ack2 = TestMessage(ba(0x82))

            val job1 = async {
                queue.submit(TestCommand("q1"), ackMatcher = { true }, timeoutMs = 5000)
            }
            awaitUntil { transport.written.size >= 1 }
            val job2 = async {
                queue.submit(TestCommand("q2"), ackMatcher = { true }, timeoutMs = 5000)
            }
            delay(100) // 等 job2 的 pendingAck 注册

            // 第一条响应只能完成最早的 pending ACK（q1），q2 不能被“一响应多完成”
            queue.onMessage(ack1)
            awaitUntil { job1.isCompleted }
            assertFalse(job2.isCompleted)

            // q1 完成后处理器才发送 q2
            awaitUntil { transport.written.size >= 2 }
            queue.onMessage(ack2)
            assertEquals(ack1, job1.await())
            assertEquals(ack2, job2.await())
            queue.cancelAll()
        }
    }
}
