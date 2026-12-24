package cn.heavenlybook.app

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import mcu.transport.BleTransport
import mcu.transport.UsbTransport
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException
import java.util.UUID

/**
 * 传输层权限/错误路径仪器化测试（模拟器上无 BLE 授权、无 USB 设备）。
 */
@RunWith(AndroidJUnit4::class)
class TransportPermissionTest {

    private val app: Application
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun bleTransportWithoutPermissionThrowsClearError() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            app.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        ) {
            return // 已授权时行为由真实 BLE 设备验证
        }
        val transport = BleTransport(
            context = app,
            deviceAddress = "00:11:22:33:44:55",
            serviceUuid = UUID.fromString("0000FFE0-0000-1000-8000-00805F9B34FB"),
            writeCharUuid = UUID.fromString("0000FFE1-0000-1000-8000-00805F9B34FB"),
            notifyCharUuid = UUID.fromString("0000FFE1-0000-1000-8000-00805F9B34FB"),
        )
        val error = try {
            runBlocking { transport.open() }
            null
        } catch (e: IOException) {
            e
        }
        assertNotNull("open() 应抛出 IOException", error)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            assertTrue(
                "错误信息应指明缺少权限，实际: ${error!!.message}",
                error.message!!.contains("BLUETOOTH_CONNECT"),
            )
        } else {
            // Android 11 及以下无 BLUETOOTH_CONNECT 运行时权限，失败于蓝牙不可用/连接失败
            assertTrue(
                "错误信息应包含 BLE/Bluetooth 上下文，实际: ${error!!.message}",
                error.message!!.contains("BLE") || error.message!!.contains("Bluetooth"),
            )
        }
    }

    @Test
    fun usbTransportWithoutDeviceFailsFast() {
        val transport = UsbTransport(context = app, vendorId = 0x1A86, productId = 0x7523)
        val error = try {
            runBlocking { transport.open() }
            null
        } catch (e: IOException) {
            e
        }
        assertNotNull("没有 USB 设备时 open() 应抛出 IOException", error)
        assertTrue("错误信息应包含 USB 上下文，实际: ${error!!.message}", error.message!!.contains("USB"))
        assertFalse(transport.isOpen)
    }
}
