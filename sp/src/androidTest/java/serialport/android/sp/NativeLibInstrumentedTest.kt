package serialport.android.sp

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import serialport.android.SerialPort
import java.io.IOException

/**
 * 串口 JNI 原生层仪器化测试（在模拟器/真机上运行，libsp.so 已加载）。
 */
@RunWith(AndroidJUnit4::class)
class NativeLibInstrumentedTest {

    @Test
    fun jniLibraryLoadsAndReturnsGreeting() {
        val lib = NativeLib()
        assertEquals("Hello from C++", lib.stringFromJNI())
    }

    @Test
    fun openNonexistentDeviceThrowsIOException() {
        val port = SerialPort.builder("/dev/nonexistent_mcu_tty", 9600).build()
        assertThrows(IOException::class.java) { port.open() }
        // 未打开时设备不在线
        assertFalse(port.isDeviceOnline())
    }

    @Test
    fun builderValidatesArguments() {
        assertThrows(IllegalArgumentException::class.java) {
            SerialPort.builder("/dev/ttyS0", 9600).stopBits(3)
        }
        assertThrows(IllegalArgumentException::class.java) {
            SerialPort.builder("/dev/ttyS0", 9600).dataBits(4)
        }
        assertThrows(IllegalArgumentException::class.java) {
            SerialPort.builder("/dev/ttyS0", 9600).parity(5)
        }
        assertThrows(IllegalArgumentException::class.java) {
            SerialPort.builder("/dev/ttyS0", 9600).flowControl(3)
        }
    }

    @Test
    fun builderBuildsWithValidArguments() {
        val port = SerialPort.builder("/dev/ttyS0", 115200)
            .stopBits(1)
            .dataBits(8)
            .parity(0)
            .flowControl(0)
            .flags(0)
            .build()
        assertFalse(port.isDeviceOnline())
    }
}
