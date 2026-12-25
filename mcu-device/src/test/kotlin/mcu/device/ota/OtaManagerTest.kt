package mcu.device.ota

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mcu.core.Command
import mcu.core.Message
import mcu.core.Protocol
import mcu.core.Transport
import mcu.device.DeviceController
import mcu.device.TestCommand
import mcu.device.TestMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * OTA 成功流程测试：自动应答的 Transport + 全通过的 OtaProtocol。
 */
class OtaManagerTest {

    /** 发送后自动回一帧 ACK 的 Transport。 */
    private class AutoAckTransport(private val delayMs: Long = 0) : Transport {
        @Volatile override var isOpen: Boolean = false
        val written = mutableListOf<ByteArray>()
        private val _rx = MutableSharedFlow<ByteArray>(extraBufferCapacity = 64)

        override suspend fun open() {
            isOpen = true
        }

        override suspend fun close() {
            isOpen = false
        }

        override suspend fun send(data: ByteArray) {
            if (delayMs > 0) delay(delayMs)
            written.add(data)
            _rx.emit(byteArrayOf(0x06)) // 模拟设备自动应答
        }

        override fun observe() = _rx.asSharedFlow()
    }

    /** 所有 ACK matcher 都通过的假 OTA 协议。 */
    private class AlwaysPassOtaProtocol : OtaProtocol {
        override val packetSize: Int = 128
        override fun encodeEnterUpdate(): Command = TestCommand("enter")
        override fun encodeFirmwarePacket(seq: Int, data: ByteArray, totalPackets: Int): Command =
            TestCommand("packet-$seq")

        override fun encodeVerify(): Command = TestCommand("verify")
        override fun encodeReboot(): Command = TestCommand("reboot")
        override val enterAckMatcher: (Message) -> Boolean = { true }
        override val packetAckMatcher: (Int) -> (Message) -> Boolean = { { true } }
        override val verifyMatcher: (Message) -> Boolean = { true }
    }

    private class PassthroughProtocol : Protocol {
        override fun encode(command: Command): ByteArray = byteArrayOf(0x01)
        override fun decode(frame: ByteArray): Message? = TestMessage(frame.copyOf())
    }

    @Test
    fun `full update flow reaches COMPLETED with 100 percent`() = runBlocking {
        withTimeout(30000) {
            val transport = AutoAckTransport()
            val controller = DeviceController(transport, PassthroughProtocol())
            controller.start()

            val manager = OtaManager(controller, AlwaysPassOtaProtocol())
            val firmware = FirmwareInfo(data = ByteArray(128) { it.toByte() }, packetSize = 128)

            manager.startUpdate(firmware)

            assertEquals(OtaState.COMPLETED, manager.state.value)
            assertEquals(100f, manager.progress.value.percent)
            // enter + 1 packet + verify + reboot = 4 次发送
            assertEquals(4, transport.written.size)

            controller.stop()
        }
    }

    @Test
    fun `multi packet firmware sends every packet`() = runBlocking {
        withTimeout(30000) {
            val transport = AutoAckTransport()
            val controller = DeviceController(transport, PassthroughProtocol())
            controller.start()

            val manager = OtaManager(controller, AlwaysPassOtaProtocol())
            val firmware = FirmwareInfo(data = ByteArray(256), packetSize = 128)

            assertEquals(2, firmware.totalPackets)

            manager.startUpdate(firmware)

            assertEquals(OtaState.COMPLETED, manager.state.value)
            assertEquals(100f, manager.progress.value.percent)
            // enter + 2 packets + verify + reboot = 5 次发送（证明两包都发了）
            assertEquals(5, transport.written.size)

            controller.stop()
        }
    }

    @Test
    fun `cancel returns state to IDLE`() = runBlocking {
        withTimeout(30000) {
            val controller = DeviceController(AutoAckTransport(), PassthroughProtocol())
            controller.start()

            val manager = OtaManager(controller, AlwaysPassOtaProtocol())
            manager.cancel()

            assertEquals(OtaState.IDLE, manager.state.value)
            controller.stop()
        }
    }

    @Test
    fun `cancel during transfer ends in IDLE not FAILED`() = runBlocking {
        withTimeout(30000) {
            // 每包 150ms 延迟，确保能在 TRANSFERRING 阶段取消
            val transport = AutoAckTransport(delayMs = 150)
            val controller = DeviceController(transport, PassthroughProtocol())
            controller.start()

            val manager = OtaManager(controller, AlwaysPassOtaProtocol())
            val firmware = FirmwareInfo(data = ByteArray(256), packetSize = 128)

            val running = launch { manager.startUpdate(firmware) }
            val deadline = System.currentTimeMillis() + 5000
            while (manager.state.value != OtaState.TRANSFERRING && System.currentTimeMillis() < deadline) {
                delay(10)
            }
            assertEquals(OtaState.TRANSFERRING, manager.state.value)

            manager.cancel()
            running.join()

            // cancel() 后状态必须是 IDLE，不能被取消协程的 catch 覆盖成 FAILED
            assertEquals(OtaState.IDLE, manager.state.value)
            controller.stop()
        }
    }

    @Test
    fun `initial state is IDLE`() {
        val controller = DeviceController(AutoAckTransport(), PassthroughProtocol())
        val manager = OtaManager(controller, AlwaysPassOtaProtocol())

        assertEquals(OtaState.IDLE, manager.state.value)
        assertEquals(OtaProgress.EMPTY, manager.progress.value)
    }

    @Test
    fun `progress tracks stage labels`() {
        // OtaProgress 携带阶段与百分比
        val p = OtaProgress(state = OtaState.TRANSFERRING, currentPacket = 3, totalPackets = 10, percent = 32f)
        assertTrue(p.percent in 0f..100f)
        assertEquals(3, p.currentPacket)
        assertEquals(10, p.totalPackets)
    }
}
