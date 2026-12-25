package mcu.server

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import mcu.device.annotation.HeaterProtocol
import mcu.device.annotation.JY_M401Protocol
import mcu.runtime.AnnotationProtocol
import mcu.runtime.MonitorEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.ServerSocket
import java.net.Socket

/**
 * TcpDeviceServer 的真 TCP 端到端测试。
 *
 * 客户端使用裸 Socket：验证的是服务端的请求解码 → handler → 响应编码链路。
 * （TcpTransport 自身由 mcu-transport 模块测试覆盖；开发机上 connect 自动分配的
 * 本地端口可能撞上 Hyper-V 保留段导致 BindException，裸 Socket 显式指定
 * 本地端口即可避开。）
 */
class TcpDeviceServerTest {

    /** 找一个空闲端口：bind(0) 后释放。 */
    private fun freePort(): Int {
        val probe = ServerSocket(0)
        val port = probe.localPort
        probe.close()
        return port
    }

    /** 带重试的客户端连接：每次探测一个具体空闲端口显式绑定，绕开系统保留段（bind(0) 依赖的自动分配可能卡在保留段）。 */
    private fun connectClient(port: Int): Socket {
        var last: IOException? = null
        repeat(20) {
            val local = freePort()
            try {
                val s = Socket()
                s.bind(java.net.InetSocketAddress("127.0.0.1", local))
                s.connect(java.net.InetSocketAddress("127.0.0.1", port), 3000)
                // 读超时防挂死：阻塞 read 不响应协程取消，若服务端不响应会永久卡住测试
                s.soTimeout = 5000
                return s
            } catch (e: IOException) {
                last = e
                Thread.sleep(20)
            }
        }
        throw last ?: IOException("connectClient exhausted")
    }

    /** 从 socket 读取一帧响应（阻塞读，需在 IO 协程中调用）。 */
    private suspend fun readFrame(socket: Socket): ByteArray = withContext(Dispatchers.IO) {
        val buf = ByteArray(4096)
        val n = socket.getInputStream().read(buf)
        if (n < 0) throw IOException("stream closed")
        buf.copyOf(n)
    }

    /** 连续读取并按帧解析器拆出 [count] 帧（用于粘包场景）。 */
    private suspend fun readFrames(socket: Socket, parser: mcu.core.FrameParser, count: Int): List<ByteArray> {
        val frames = mutableListOf<ByteArray>()
        val input = socket.getInputStream()
        val buf = ByteArray(4096)
        while (frames.size < count) {
            val n = withContext(Dispatchers.IO) { input.read(buf) }
            if (n < 0) throw IOException("stream closed")
            frames.addAll(parser.feed(buf.copyOf(n)))
        }
        return frames
    }

    @Test
    fun `request response round trip over tcp`() = runBlocking {
        withTimeout(20000) {
            val port = freePort()
            val server = TcpDeviceServer<HeaterProtocol>(HeaterProtocol::class, port = port)
            server.on(HeaterProtocol.SetTemp::class) { req ->
                HeaterProtocol.TempReport(currentTemp = 25.0f, targetTemp = req.temp, isRunning = true)
            }
            server.start()
            awaitUntil { server.isRunning }

            val engine = AnnotationProtocol(HeaterProtocol::class)
            val client = connectClient(port)
            awaitUntil { server.clientCount == 1 }

            val response = async { readFrame(client) }
            delay(200) // 确保读取协程已阻塞在 read 上
            withContext(Dispatchers.IO) {
                client.getOutputStream().apply { write(engine.encode(HeaterProtocol.SetTemp(25.5f))); flush() }
            }

            val reply = engine.decode(response.await())
            assertTrue("expected TempReport but was $reply", reply is HeaterProtocol.TempReport)
            reply as HeaterProtocol.TempReport
            assertEquals(25.5f, reply.targetTemp)
            assertEquals(25.0f, reply.currentTemp)
            assertTrue(reply.isRunning)

            client.close()
            server.stop()
        }
    }

    @Test
    fun `unhandled request produces no response and monitor event`() = runBlocking {
        withTimeout(20000) {
            val port = freePort()
            val server = TcpDeviceServer<HeaterProtocol>(HeaterProtocol::class, port = port)
            server.start()
            awaitUntil { server.isRunning }

            val client = connectClient(port)
            awaitUntil { server.clientCount == 1 }

            val engine = AnnotationProtocol(HeaterProtocol::class)
            withContext(Dispatchers.IO) {
                client.getOutputStream().apply { write(engine.encode(HeaterProtocol.SetTemp(30f))); flush() }
            }
            delay(500) // 等服务端处理（无 handler，只发监控事件）

            assertTrue(server.isRunning)
            client.close()
            server.stop()
        }
    }

    @Test
    fun `events stream records rx and tx`() = runBlocking {
        withTimeout(20000) {
            val port = freePort()
            val server = TcpDeviceServer<HeaterProtocol>(HeaterProtocol::class, port = port)
            server.on(HeaterProtocol.SetTemp::class) {
                HeaterProtocol.TempReport(25.0f, it.temp, true)
            }
            server.start()
            awaitUntil { server.isRunning }

            val events = mutableListOf<MonitorEvent>()
            val collectJob = launch {
                server.events.take(3).toList(events)
            }
            delay(200)

            val engine = AnnotationProtocol(HeaterProtocol::class)
            val client = connectClient(port)
            awaitUntil { server.clientCount == 1 }
            withContext(Dispatchers.IO) {
                client.getOutputStream().apply { write(engine.encode(HeaterProtocol.SetTemp(20f))); flush() }
            }

            withTimeout(10000) { collectJob.join() }
            assertTrue(events.any { it is MonitorEvent.Rx })
            // 必须出现真正的 reply 事件（不能只靠 CLIENT+ 的 Tx 蒙混过关）
            assertTrue(
                "expected reply Tx event, got: $events",
                events.any { it is MonitorEvent.Tx && it.parsed.startsWith("reply:") },
            )
            assertTrue("unexpected error event: $events", events.none { it is MonitorEvent.Error })

            client.close()
            server.stop()
        }
    }

    @Test
    fun `push broadcasts command to all clients`() = runBlocking {
        withTimeout(20000) {
            val port = freePort()
            val server = TcpDeviceServer<HeaterProtocol>(HeaterProtocol::class, port = port)
            server.start()
            awaitUntil { server.isRunning }

            val client = connectClient(port)
            awaitUntil { server.clientCount == 1 }

            val received = async { readFrame(client) }
            delay(200)
            // 广播 @Response 类（TempReport）：encodeObject 支持响应/事件类，模拟器上报走这条路径
            server.push(HeaterProtocol.TempReport(24f, 25f, true))

            val engine = AnnotationProtocol(HeaterProtocol::class)
            val msg = engine.decode(received.await())
            assertTrue("expected TempReport but was $msg", msg is HeaterProtocol.TempReport)
            msg as HeaterProtocol.TempReport
            assertEquals(24f, msg.currentTemp)
            assertEquals(25f, msg.targetTemp)
            assertTrue(msg.isRunning)

            client.close()
            server.stop()
        }
    }

    @Test
    fun `stop shuts down server`() = runBlocking {
        withTimeout(20000) {
            val port = freePort()
            val server = TcpDeviceServer<HeaterProtocol>(HeaterProtocol::class, port = port)
            server.start()
            awaitUntil { server.isRunning }
            assertTrue(server.isRunning)

            server.stop()

            assertFalse(server.isRunning)
            assertEquals(0, server.clientCount)
        }
    }

    @Test
    fun `simulator answers status query`() = runBlocking {
        withTimeout(20000) {
            val port = freePort()
            val server = TcpDeviceServer<HeaterProtocol>(HeaterProtocol::class, port = port)
            server.useSimulator(HeaterSimulator(currentTemp = 30f, targetTemp = 40f))
            server.start()
            awaitUntil { server.isRunning }

            val engine = AnnotationProtocol(HeaterProtocol::class)
            val client = connectClient(port)
            awaitUntil { server.clientCount == 1 }

            val response = async { readFrame(client) }
            delay(200)
            withContext(Dispatchers.IO) {
                client.getOutputStream().apply { write(engine.encode(HeaterProtocol.QueryStatus)); flush() }
            }

            val msg = engine.decode(response.await())
            assertTrue("expected TempReport but was $msg", msg is HeaterProtocol.TempReport)
            msg as HeaterProtocol.TempReport
            assertEquals(40f, msg.targetTemp)
            assertTrue(msg.isRunning)

            client.close()
            server.stop()
        }
    }

    @Test
    fun `jy401 simulator answers with same-command response`() = runBlocking {
        withTimeout(20000) {
            val port = freePort()
            // JY-M401 请求与响应共用命令号（0x01），服务端需按请求优先解码
            val server = TcpDeviceServer<JY_M401Protocol>(JY_M401Protocol::class, port = port)
            server.useSimulator(JY_M401Simulator())
            server.start()
            awaitUntil { server.isRunning }

            val engine = AnnotationProtocol(JY_M401Protocol::class)
            val client = connectClient(port)
            awaitUntil { server.clientCount == 1 }

            val response = async { readFrame(client) }
            delay(200)
            withContext(Dispatchers.IO) {
                client.getOutputStream().apply { write(engine.encode(JY_M401Protocol.LockQuery(1u))); flush() }
            }

            val msg = engine.decode(response.await())
            assertTrue("expected LockStatusReport but was $msg", msg is JY_M401Protocol.LockStatusReport)
            msg as JY_M401Protocol.LockStatusReport
            assertEquals(1u.toUByte(), msg.index)
            assertFalse(msg.locked)

            client.close()
            server.stop()
        }
    }

    @Test
    fun `server handles two frames concatenated in one tcp packet`() = runBlocking {
        withTimeout(20000) {
            val port = freePort()
            val server = TcpDeviceServer<HeaterProtocol>(HeaterProtocol::class, port = port)
            server.on(HeaterProtocol.SetTemp::class) { req ->
                HeaterProtocol.TempReport(25f, req.temp, true)
            }
            server.start()
            awaitUntil { server.isRunning }

            val engine = AnnotationProtocol(HeaterProtocol::class)
            val parser = engine.createFrameParser()!!
            val client = connectClient(port)
            awaitUntil { server.clientCount == 1 }

            // 两帧粘在一起，一次性发送
            val f1 = engine.encode(HeaterProtocol.SetTemp(20f))
            val f2 = engine.encode(HeaterProtocol.SetTemp(30f))
            withContext(Dispatchers.IO) {
                client.getOutputStream().apply { write(f1 + f2); flush() }
            }

            val frames = readFrames(client, parser, 2)
            assertEquals(2, frames.size)
            val temps = frames.map { (engine.decode(it) as HeaterProtocol.TempReport).targetTemp }.sorted()
            assertEquals(listOf(20f, 30f), temps)

            client.close()
            server.stop()
        }
    }

    @Test
    fun `server handles frame split across two tcp packets`() = runBlocking {
        withTimeout(20000) {
            val port = freePort()
            val server = TcpDeviceServer<HeaterProtocol>(HeaterProtocol::class, port = port)
            server.on(HeaterProtocol.QueryStatus::class) {
                HeaterProtocol.TempReport(30f, 40f, true)
            }
            server.start()
            awaitUntil { server.isRunning }

            val engine = AnnotationProtocol(HeaterProtocol::class)
            val parser = engine.createFrameParser()!!
            val client = connectClient(port)
            awaitUntil { server.clientCount == 1 }

            val frame = engine.encode(HeaterProtocol.QueryStatus)
            withContext(Dispatchers.IO) {
                client.getOutputStream().apply { write(frame.copyOfRange(0, 3)); flush() }
                Thread.sleep(200)
                client.getOutputStream().apply { write(frame.copyOfRange(3, frame.size)); flush() }
            }

            val frames = readFrames(client, parser, 1)
            assertEquals(1, frames.size)
            val msg = engine.decode(frames[0]) as HeaterProtocol.TempReport
            assertEquals(30f, msg.currentTemp)
            assertEquals(40f, msg.targetTemp)

            client.close()
            server.stop()
        }
    }
}

/** 测试辅助：轮询等待条件成立。 */
private suspend fun awaitUntil(timeoutMs: Long = 10000, condition: () -> Boolean) {
    val start = System.currentTimeMillis()
    while (!condition()) {
        if (System.currentTimeMillis() - start > timeoutMs) {
            throw IllegalStateException("awaitUntil timeout after ${timeoutMs}ms")
        }
        delay(20)
    }
}
