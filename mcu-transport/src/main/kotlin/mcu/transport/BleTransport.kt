package mcu.transport

import android.Manifest
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.withContext
import mcu.core.Transport
import java.io.IOException
import java.util.UUID
import kotlin.coroutines.CoroutineContext

/**
 * BLE 传输层实现。
 *
 * 通过 Bluetooth LE GATT 与 MCU 通信，适用于 BLE 低功耗 MCU 设备。
 *
 * 使用方式：
 * ```
 * val transport = BleTransport(
 *     context = applicationContext,
 *     deviceAddress = "00:11:22:33:44:55",
 *     serviceUuid = UUID.fromString("0000FFE0-0000-1000-8000-00805F9B34FB"),
 *     writeCharUuid = UUID.fromString("0000FFE1-0000-1000-8000-00805F9B34FB"),
 *     notifyCharUuid = UUID.fromString("0000FFE1-0000-1000-8000-00805F9B34FB"),
 * )
 * transport.open()
 * transport.send(byteArrayOf(...))
 * transport.observe().collect { bytes -> ... }
 * transport.close()
 * ```
 *
 * @param context       Android Context
 * @param deviceAddress BLE 设备 MAC 地址
 * @param serviceUuid   服务 UUID
 * @param writeCharUuid 写特征 UUID
 * @param notifyCharUuid 通知特征 UUID（可与 writeCharUuid 相同）
 * @param mtu           最大传输单元（默认 20 字节）
 */
class BleTransport(
    private val context: Context,
    private val deviceAddress: String,
    private val serviceUuid: UUID,
    private val writeCharUuid: UUID,
    private val notifyCharUuid: UUID,
    private val mtu: Int = 20,
    parentContext: CoroutineContext = Dispatchers.IO,
) : Transport {

    private var bluetoothGatt: BluetoothGatt? = null
    private var readerJob: Job? = null
    private val scope = CoroutineScope(parentContext + SupervisorJob())

    private val _data = MutableSharedFlow<ByteArray>(
        replay = 0,
        extraBufferCapacity = 64,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    // GATT 操作同步原语
    private var connectResult: CompletableDeferred<Unit>? = null
    private var mtuResult: CompletableDeferred<Unit>? = null
    private var writeResult: CompletableDeferred<Unit>? = null

    @Volatile
    override var isOpen: Boolean = false
        private set

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            when (newState) {
                BluetoothProfile.STATE_CONNECTED -> {
                    if (mtu > 20) gatt.requestMtu(mtu)
                    else gatt.discoverServices()
                }

                BluetoothProfile.STATE_DISCONNECTED -> {
                    isOpen = false
                    connectResult?.completeExceptionally(IOException("BLE disconnected"))
                }
            }
        }

        override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                gatt.discoverServices()
            } else {
                gatt.discoverServices() // 继续使用默认 MTU
            }
        }

        @Deprecated("Deprecated in API 33+")
        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                connectResult?.completeExceptionally(IOException("Service discovery failed"))
                return
            }
            enableNotification(gatt)
        }

        override fun onDescriptorWrite(
            gatt: BluetoothGatt,
            descriptor: BluetoothGattDescriptor,
            status: Int,
        ) {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                connectResult?.complete(Unit)
            } else {
                connectResult?.completeExceptionally(IOException("Notification enable failed"))
            }
        }

        @Suppress("DEPRECATION")
        override fun onCharacteristicWrite(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int,
        ) {
            writeResult?.complete(Unit)
        }

        /** Android 13（API 33）以下系统调用此回调，通知数据在 characteristic.value 中 */
        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
        ) {
            characteristic.value?.let { _data.tryEmit(it) }
        }

        /** Android 13（API 33）及以上系统调用此回调；注意不要调用 super（会再次触发旧回调导致重复） */
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
        ) {
            _data.tryEmit(value)
        }
    }

    override suspend fun open() {
        if (isOpen) return
        requireBluetoothConnectPermission()
        try {
            connectToDevice()
            isOpen = true
        } catch (e: Exception) {
            throw IOException("BLE connect failed: $deviceAddress", e)
        }
    }

    /** Android 12+ 连接 GATT 需要 BLUETOOTH_CONNECT 运行时权限。 */
    private fun requireBluetoothConnectPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) {
            throw IOException(
                "Missing BLUETOOTH_CONNECT permission (Android 12+ 需要在应用层申请蓝牙权限)"
            )
        }
    }

    override suspend fun close() {
        if (!isOpen) return
        isOpen = false
        readerJob?.cancel()
        try {
            withContext(Dispatchers.IO) {
                bluetoothGatt?.disconnect()
                bluetoothGatt?.close()
            }
        } catch (_: Exception) {
        } finally {
            bluetoothGatt = null
        }
    }

    override suspend fun send(data: ByteArray) {
        val gatt = bluetoothGatt ?: throw IOException("BLE not connected")
        val service = gatt.getService(serviceUuid)
            ?: throw IOException("Service not found: $serviceUuid")
        val characteristic = service.getCharacteristic(writeCharUuid)
            ?: throw IOException("Characteristic not found: $writeCharUuid")

        var offset = 0
        while (offset < data.size) {
            val end = (offset + mtu).coerceAtMost(data.size)
            val chunk = data.copyOfRange(offset, end)
            writeCharacteristic(gatt, characteristic, chunk)
            offset += mtu
            delay(30) // BLE 写间隔
        }
    }

    override fun observe(): Flow<ByteArray> = _data.asSharedFlow()

    // ─── 内部方法 ───────────────────────────────────────────────

    private suspend fun connectToDevice() {
        val result = CompletableDeferred<Unit>()
        connectResult = result

        val bluetoothManager =
            context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
                ?: throw IOException("Bluetooth not supported on this device")
        val adapter = bluetoothManager.adapter
            ?: throw IOException("Bluetooth not supported on this device")
        if (!adapter.isEnabled) {
            throw IOException("Bluetooth is disabled")
        }
        val device = adapter.getRemoteDevice(deviceAddress)

        withContext(Dispatchers.IO) {
            bluetoothGatt = device.connectGatt(context, false, gattCallback)
        }

        result.await()
    }

    @Suppress("DEPRECATION")
    private fun enableNotification(gatt: BluetoothGatt) {
        val service = gatt.getService(serviceUuid) ?: run {
            connectResult?.completeExceptionally(IOException("Service $serviceUuid not found"))
            return
        }
        val characteristic = service.getCharacteristic(notifyCharUuid) ?: run {
            connectResult?.completeExceptionally(IOException("Char $notifyCharUuid not found"))
            return
        }

        gatt.setCharacteristicNotification(characteristic, true)
        val descriptor = characteristic.getDescriptor(
            UUID.fromString("00002902-0000-1000-8000-00805F9B34FB")
        ) ?: run {
            connectResult?.complete(Unit) // 不支持通知也无所谓
            return
        }
        descriptor.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
        gatt.writeDescriptor(descriptor)
    }

    @Suppress("DEPRECATION")
    private suspend fun writeCharacteristic(
        gatt: BluetoothGatt,
        characteristic: BluetoothGattCharacteristic,
        data: ByteArray,
    ) {
        val result = CompletableDeferred<Unit>()
        writeResult = result
        characteristic.value = data
        gatt.writeCharacteristic(characteristic)
        result.await()
    }
}
