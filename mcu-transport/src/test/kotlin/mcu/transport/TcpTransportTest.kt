package mcu.transport

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.net.BindException
import java.net.ServerSocket

/**
 * TcpTransport 与本地 ServerSocket 的真 TCP 集成测试。
 *
 * 开发机上 Hyper-V/模拟器保留了大量临时端口段，connect 自动分配的本地端口
 * 可能撞上保留范围（BindException），因此用 freeLocalPort() 显式指定本地端口。
 */
class TcpTransportTest {

    private lateinit var server: ServerSocket

    @Before
    fun setUp() {
        server = ServerSocket(0)
    }

    @After
    fun tearDown() {
        server.close()
    }

    /** 找一个空闲本地端口：bind(0) 后释放。 */
    private fun freeLocalPort(): Int {
        val s = ServerSocket(0)
        val p = s.localPort
        s.close()
        return p
    }

    /** 带重试的连接：显式绑定探测到的空闲本地端口，绕开系统保留段。 */
    private suspend fun connectTransport(port: Int, timeoutMs: Long = 5000): TcpTransport {
        var last: IOException? = null
        repeat(10) {
            val t = TcpTransport("127.0.0.1", port, connectTimeoutMs = timeoutMs, localPort = freeLocalPort())
            try {
                t.open()
                return t
            } catch (e: IOException) {
                if (e.cause !is BindException) throw e
                last = e
                delay(50)
            }
        }
        throw last ?: IOException("connectTransport exhausted")
    }

    @Test
    fun `open connects to listening server`() = runBlocking {
        withTimeout(5000) {
            val transport = connectTransport(server.localPort)
            assertTrue(transport.isOpen)

            val accepted = withContext(Dispatchers.IO) { server.accept() }
            assertTrue(accepted.isConnected)

            transport.close()
            accepted.close()
        }
    }

    @Test
    fun `open is idempotent`() = runBlocking {
        withTimeout(5000) {
            val transport = connectTransport(server.localPort)
            transport.open() // 第二次 open 不应抛错

            assertTrue(transport.isOpen)
            transport.close()
        }
    }

    @Test
    fun `send delivers bytes to server`() = runBlocking {
        withTimeout(5000) {
            val transport = connectTransport(server.localPort)

            transport.send(byteArrayOf(0x5A, 0xA5.toByte(), 0x01))

            val buf = ByteArray(16)
            val len = withContext(Dispatchers.IO) {
                server.accept().getInputStream().read(buf)
            }
            assertEquals(3, len)
            assertArrayEquals(byteArrayOf(0x5A, 0xA5.toByte(), 0x01), buf.copyOf(len))

            transport.close()
        }
    }

    @Test
    fun `server reply arrives through observe`() = runBlocking {
        withTimeout(5000) {
            val transport = connectTransport(server.localPort)

            // TCP 握手在 connect 时由内核完成，accept 立即返回
            val conn = withContext(Dispatchers.IO) { server.accept() }

            // 先订阅再回写（SharedFlow replay=0，先写后订阅会丢数据）
            val received = async { transport.observe().first() }
            delay(200)
            withContext(Dispatchers.IO) {
                conn.getOutputStream().write(byteArrayOf(0x06, 0x07))
                conn.getOutputStream().flush()
            }

            val data = received.await()
            assertArrayEquals(byteArrayOf(0x06, 0x07), data)

            transport.close()
            conn.close()
        }
    }

    @Test
    fun `close shuts down connection`() {
        runBlocking {
            withTimeout(5000) {
                val transport = connectTransport(server.localPort)
                transport.close()

                assertFalse(transport.isOpen)
                // close 后再 send 抛 IOException
                assertThrows(IOException::class.java) { runBlocking { transport.send(byteArrayOf(1)) } }
            }
        }
    }

    @Test
    fun `connect refused throws IOException`() {
        runBlocking {
            withTimeout(10000) {
                // 找一个确认无监听的端口
                val probe = ServerSocket(0)
                val deadPort = probe.localPort
                probe.close()

                val transport = TcpTransport(
                    "127.0.0.1", deadPort,
                    connectTimeoutMs = 2000,
                    localPort = freeLocalPort(),
                )
                assertThrows(IOException::class.java) { runBlocking { transport.open() } }
                assertFalse(transport.isOpen)
            }
        }
    }

    @Test
    fun `close is idempotent`() = runBlocking {
        withTimeout(5000) {
            val transport = connectTransport(server.localPort)
            transport.close()
            transport.close() // 第二次 close 不抛错
            assertFalse(transport.isOpen)
        }
    }
}
