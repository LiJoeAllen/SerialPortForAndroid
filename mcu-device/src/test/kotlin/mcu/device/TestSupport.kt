package mcu.device

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import mcu.core.Command
import mcu.core.Message
import mcu.core.Protocol
import mcu.core.Transport

/** 测试用命令。 */
data class TestCommand(val name: String = "cmd") : Command

/** 测试用消息。 */
data class TestMessage(val payload: ByteArray) : Message

/** 从 Int 变参构造 ByteArray，免去逐个 toByte() 的噪音。 */
fun ba(vararg ints: Int): ByteArray = ints.map { it.toByte() }.toByteArray()

/**
 * 测试用 Transport：记录所有写入，支持手动注入接收数据。
 */
class FakeTransport(
    var failOpen: Boolean = false,
    var failSend: Boolean = false,
) : Transport {
    @Volatile override var isOpen: Boolean = false
    val written = mutableListOf<ByteArray>()

    private val _rx = MutableSharedFlow<ByteArray>(extraBufferCapacity = 64)

    override suspend fun open() {
        if (failOpen) throw java.io.IOException("open failed (fake)")
        isOpen = true
    }

    override suspend fun close() {
        isOpen = false
    }

    override suspend fun send(data: ByteArray) {
        if (failSend) throw java.io.IOException("send failed (fake)")
        written.add(data)
    }

    override fun observe() = _rx.asSharedFlow()

    /** 注入一帧接收数据（模拟设备上报）。 */
    suspend fun feed(data: ByteArray) = _rx.emit(data)
}

/**
 * 测试用 Protocol：固定编码一字节，解码原样包装为 [TestMessage]。
 */
class FakeProtocol(
    var failEncode: Boolean = false,
) : Protocol {
    override fun encode(command: Command): ByteArray {
        if (failEncode) throw IllegalArgumentException("unsupported command (fake)")
        return byteArrayOf(0x01)
    }

    override fun decode(frame: ByteArray): Message? = TestMessage(frame.copyOf())
}

/** 轮询等待条件成立，超时抛 [IllegalStateException]。 */
suspend fun awaitUntil(timeoutMs: Long = 5000, condition: () -> Boolean) {
    val start = System.currentTimeMillis()
    while (!condition()) {
        if (System.currentTimeMillis() - start > timeoutMs) {
            throw IllegalStateException("awaitUntil timeout after ${timeoutMs}ms")
        }
        delay(10)
    }
}
