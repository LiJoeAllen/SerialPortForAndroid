package cn.heavenlybook.app.viewmodel

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.heavenlybook.app.model.ProtocolType
import cn.heavenlybook.app.model.TransportType
import mcu.core.DeviceState
import mcu.device.annotation.HeaterProtocol
import mcu.server.HeaterSimulator
import mcu.server.TcpDeviceServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import java.net.ServerSocket

/**
 * 连接流程仪器化测试：在设备/模拟器上走完整链路
 * ViewModel.connect() → TCP 连接本机模拟器服务端 → 查询状态 → 断开。
 */
@RunWith(AndroidJUnit4::class)
class MainViewModelConnectionTest {

    private fun freePort(): Int {
        val probe = ServerSocket(0)
        val port = probe.localPort
        probe.close()
        return port
    }

    private fun onMain(block: () -> Unit) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(block)
    }

    private fun waitUntil(timeoutMs: Long = 10000, message: String = "condition", condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!condition()) {
            if (System.currentTimeMillis() > deadline) fail("waitUntil timeout: $message")
            Thread.sleep(50)
        }
    }

    @Test
    fun connectTcpToLocalSimulatorAndQueryStatus() {
        val port = freePort()
        val server = TcpDeviceServer<HeaterProtocol>(HeaterProtocol::class, port = port)
        server.useSimulator(HeaterSimulator(currentTemp = 30f, targetTemp = 40f))
        server.start()
        waitUntil(message = "server started") { server.isRunning }

        // 收集服务端监控事件（诊断：请求是否到达 / handler 是否命中 / 有无错误）
        val serverEvents = kotlinx.coroutines.flow.MutableStateFlow("")
        val evScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO)
        evScope.launch {
            server.events.collect { e ->
                serverEvents.value = serverEvents.value + "\n  " + e::class.simpleName + ": " + e.parsed
            }
        }

        val vm = MainViewModel(ApplicationProvider.getApplicationContext<Application>())
        try {
            onMain {
                vm.transportType = TransportType.TCP
                vm.protocolType = ProtocolType.HEATER
                vm.tcpHost = "127.0.0.1"
                vm.tcpPort = port.toString()
                vm.connect()
            }

            waitUntil(message = "connected") {
                var ok = false
                onMain { ok = vm.isConnected && vm.deviceState is DeviceState.Connected }
                ok
            }
            onMain {
                assertNull(vm.connectionError)
                assertTrue(vm.isConnected)
            }

            onMain { vm.queryStatus() }
            // 慢设备上 sendAndWait 含 3 次重试（约 18s），等待窗口放宽到 30s；
            // 超时后带诊断信息失败（state / lastResult / connectionError）
            val deadline = System.currentTimeMillis() + 30000
            var got = false
            while (System.currentTimeMillis() < deadline && !got) {
                onMain { got = vm.heaterStatus != null }
                if (!got) Thread.sleep(100)
            }
            onMain {
                val status = vm.heaterStatus
                if (status == null) {
                    val stats = vm.hexMonitor.stats.value
                    fail(
                        "heaterStatus 未收到: state=${vm.deviceState} " +
                            "isConnected=${vm.isConnected} lastResult=${vm.lastCommandResult} " +
                            "error=${vm.connectionError} clientCount=${server.clientCount} " +
                            "hexRx=${stats.rxCount}/${stats.rxBytes}B hexTx=${stats.txCount}/${stats.txBytes}B " +
                            "serverEvents=${serverEvents.value}"
                    )
                }
                assertEquals(30f, status!!.currentTemp, 0.01f)
                assertEquals(40f, status.targetTemp, 0.01f)
                assertTrue(status.isRunning)
            }

            onMain { vm.disconnect() }
            waitUntil(message = "disconnected") {
                var ok = false
                onMain { ok = !vm.isConnected }
                ok
            }
            onMain { assertEquals(DeviceState.Disconnected, vm.deviceState) }
        } finally {
            onMain { vm.disconnect() }
            server.stop()
            evScope.cancel()
        }
    }
}
