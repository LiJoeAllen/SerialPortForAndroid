package mcu.transport

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbManager
import android.os.Build
import kotlinx.coroutines.CancellationException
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
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import mcu.core.Transport
import java.io.IOException
import kotlin.coroutines.CoroutineContext

/**
 * USB HID/CDC 传输层实现。
 *
 * 通过 Android USB Host API 与 USB MCU 通信。
 * 适用于 USB 转串口(CDC)、USB HID 等设备。
 *
 * 使用方式：
 * ```
 * val transport = UsbTransport(
 *     context = applicationContext,
 *     vendorId = 0x1A86,   // 例如 CH340
 *     productId = 0x7523,
 * )
 * transport.open()
 * transport.send(byteArrayOf(...))
 * transport.observe().collect { bytes -> ... }
 * transport.close()
 * ```
 *
 * @param context    Android Context
 * @param vendorId   USB 厂商 ID
 * @param productId  USB 产品 ID（填 0 时匹配任意 productId）
 * @param readBufferSize  读取缓冲区大小
 * @param readIntervalMs   轮询间隔（毫秒，用于批量传输模式）
 */
class UsbTransport(
    private val context: Context,
    private val vendorId: Int,
    private val productId: Int = 0,
    private val readBufferSize: Int = 1024,
    private val readIntervalMs: Long = 20L,
    parentContext: CoroutineContext = Dispatchers.IO,
) : Transport {

    private var connection: UsbDeviceConnection? = null
    private var readerJob: Job? = null
    private val scope = CoroutineScope(parentContext + SupervisorJob())

    private var outEndpoint: android.hardware.usb.UsbEndpoint? = null
    private var inEndpoint: android.hardware.usb.UsbEndpoint? = null
    private var usbInterface: android.hardware.usb.UsbInterface? = null

    private val _data = MutableSharedFlow<ByteArray>(
        replay = 0,
        extraBufferCapacity = 64,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    @Volatile
    override var isOpen: Boolean = false
        private set

    override suspend fun open() {
        if (isOpen) return
        try {
            val (device, mgr) = findDevice()
            if (!ensurePermission(device, mgr)) {
                throw IOException("USB permission denied: vendor=0x${vendorId.toString(16)}")
            }
            val conn = mgr.openDevice(device)
                ?: throw IOException("Failed to open USB device")

            // 声明接口
            val iface = device.getInterface(0)
            usbInterface = iface
            if (!conn.claimInterface(iface, true)) {
                conn.close()
                throw IOException("Failed to claim USB interface")
            }

            // 查找批量端点
            for (i in 0 until iface.endpointCount) {
                val ep = iface.getEndpoint(i)
                when (ep.type) {
                    UsbConstants.USB_ENDPOINT_XFER_BULK,
                    UsbConstants.USB_ENDPOINT_XFER_INT -> {
                        when (ep.direction) {
                            UsbConstants.USB_DIR_OUT -> outEndpoint = ep
                            UsbConstants.USB_DIR_IN -> inEndpoint = ep
                        }
                    }
                }
            }

            if (outEndpoint == null) throw IOException("No OUT endpoint found")
            if (inEndpoint == null) throw IOException("No IN endpoint found")

            connection = conn
            isOpen = true
            startReader()
        } catch (e: Exception) {
            throw IOException("USB open failed: vendor=0x${vendorId.toString(16)}", e)
        }
    }

    override suspend fun close() {
        if (!isOpen) return
        isOpen = false
        readerJob?.cancel()
        readerJob = null
        try {
            connection?.releaseInterface(usbInterface)
            connection?.close()
        } catch (_: Exception) {
        } finally {
            connection = null
            usbInterface = null
            outEndpoint = null
            inEndpoint = null
        }
    }

    override suspend fun send(data: ByteArray) {
        val conn = connection ?: throw IOException("USB not connected")
        val ep = outEndpoint ?: throw IOException("OUT endpoint not available")
        try {
            withContext(Dispatchers.IO) {
                conn.bulkTransfer(ep, data, data.size, 1000)
            }
        } catch (e: Exception) {
            throw IOException("USB write failed", e)
        }
    }

    override fun observe(): Flow<ByteArray> = _data.asSharedFlow()

    // ─── 内部方法 ───────────────────────────────────────────────

    /**
     * 确认已获得 USB 设备访问授权；没有授权时弹出系统授权对话框并等待用户选择（最多 10s）。
     */
    private suspend fun ensurePermission(device: UsbDevice, mgr: UsbManager): Boolean {
        if (mgr.hasPermission(device)) return true
        val deferred = CompletableDeferred<Boolean>()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, intent: Intent) {
                if (intent.action != ACTION_USB_PERMISSION) return
                val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
                if (deferred.isActive) deferred.complete(granted)
            }
        }
        val filter = IntentFilter(ACTION_USB_PERMISSION)
        val registered = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                context.registerReceiver(receiver, filter)
            }
            true
        } catch (e: Exception) {
            false
        }
        if (!registered) return false
        try {
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0)
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                0,
                Intent(ACTION_USB_PERMISSION).setPackage(context.packageName),
                flags,
            )
            mgr.requestPermission(device, pendingIntent)
            return withTimeoutOrNull(10_000) { deferred.await() } ?: false
        } finally {
            try {
                context.unregisterReceiver(receiver)
            } catch (_: Exception) {
            }
        }
    }

    private fun findDevice(): Pair<UsbDevice, UsbManager> {
        val mgr = context.getSystemService(Context.USB_SERVICE) as UsbManager
        val devices = mgr.deviceList ?: throw IOException("No USB devices found")

        for ((_, device) in devices) {
            if (device.vendorId == vendorId) {
                if (productId == 0 || device.productId == productId) {
                    return Pair(device, mgr)
                }
            }
        }
        throw IOException(
            "USB device not found: vendor=0x${vendorId.toString(16)}, product=0x${
                productId.toString(
                    16
                )
            }"
        )
    }

    private fun startReader() {
        readerJob = scope.launch {
            val conn = connection ?: return@launch
            val ep = inEndpoint ?: return@launch
            val buffer = ByteArray(readBufferSize)

            try {
                while (isActive && isOpen) {
                    val len = conn.bulkTransfer(ep, buffer, buffer.size, 100)
                    if (len > 0) {
                        _data.emit(buffer.copyOf(len))
                    }
                    if (readIntervalMs > 0) {
                        delay(readIntervalMs)
                    }
                }
            } catch (_: CancellationException) {
            } catch (e: Exception) {
                if (isActive && isOpen) {
                    isOpen = false
                }
            }
        }
    }

    private companion object {
        const val ACTION_USB_PERMISSION = "mcu.transport.USB_PERMISSION"
    }
}
