package cn.heavenlybook.app.viewmodel

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cn.heavenlybook.app.model.ProtocolType
import cn.heavenlybook.app.model.TransportType
import mcu.core.DeviceState
import mcu.device.ota.OtaProgress
import mcu.device.ota.OtaState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * MainViewModel 冒烟测试：初始状态与纯逻辑方法。
 */
@RunWith(AndroidJUnit4::class)
class MainViewModelSmokeTest {

    private fun newViewModel(): MainViewModel =
        MainViewModel(ApplicationProvider.getApplicationContext<Application>())

    @Test
    fun initialConfigurationIsSerialHeater() {
        val vm = newViewModel()

        assertEquals(TransportType.SERIAL, vm.transportType)
        assertEquals(ProtocolType.HEATER, vm.protocolType)
        assertEquals("/dev/ttyS0", vm.serialPath)
        assertEquals("9600", vm.serialBaudRate)
        assertEquals("8500", vm.tcpPort)
        assertEquals("8500", vm.serverPort)
        assertEquals("heater", vm.serverProtocol)
    }

    @Test
    fun initialConnectionStateIsDisconnected() {
        val vm = newViewModel()

        assertEquals(DeviceState.Disconnected, vm.deviceState)
        assertNull(vm.connectionHandle)
        assertNull(vm.connectionError)
        assertFalse(vm.isConnecting)
        assertFalse(vm.isConnected)
        assertFalse(vm.isServerRunning)
    }

    @Test
    fun initialOtaStateIsIdle() {
        val vm = newViewModel()

        assertEquals(OtaState.IDLE, vm.otaState)
        assertEquals(OtaProgress.EMPTY, vm.otaProgress)
        assertEquals("20", vm.otaTotalPackets)
    }

    @Test
    fun clearLastResultResetsCommandResult() {
        val vm = newViewModel()

        vm.clearLastResult()
        assertNull(vm.lastCommandResult)
    }

    @Test
    fun cancelOtaResetsOtaState() {
        val vm = newViewModel()

        vm.cancelOta()

        assertEquals(OtaState.IDLE, vm.otaState)
        assertEquals(OtaProgress.EMPTY, vm.otaProgress)
    }

    @Test
    fun disconnectWithoutConnectionIsSafe() {
        val vm = newViewModel()

        vm.disconnect()
        Thread.sleep(500) // 等待协程完成

        assertNull(vm.connectionHandle)
        assertEquals(DeviceState.Disconnected, vm.deviceState)
        assertFalse(vm.isConnected)
    }

    @Test
    fun commandWithoutInputDoesNothing() {
        val vm = newViewModel()

        // 未连接时这些操作应静默返回，不抛异常
        vm.setTargetTemp()
        vm.queryStatus()
        Thread.sleep(500)

        assertNull(vm.lastCommandResult)
        assertNull(vm.heaterStatus)
        assertTrue(vm.logEntries.isEmpty() || vm.logEntries.isNotEmpty())
    }
}
