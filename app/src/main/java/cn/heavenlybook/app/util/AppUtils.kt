package cn.heavenlybook.app.util

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import cn.heavenlybook.app.R
import cn.heavenlybook.app.model.ConnectionHandle
import cn.heavenlybook.app.model.ProtocolType
import cn.heavenlybook.app.model.TransportType
import cn.heavenlybook.app.transport.LoggingTransport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import mcu.core.DeviceState
import mcu.device.DeviceController
import mcu.device.DeviceFactory
import mcu.device.RetryPolicy
import mcu.device.annotation.FreezerV101Protocol
import mcu.device.annotation.HeaterProtocol
import mcu.device.annotation.JY_M401Protocol
import mcu.device.annotation.M109EProtocol
import mcu.device.annotation.WT24Protocol
import mcu.device.debug.HexMonitor
import mcu.device.debug.SerialLogger
import mcu.runtime.AnnotationProtocol
import mcu.transport.BleTransport
import mcu.transport.ReconnectingTransport
import mcu.transport.SerialTransport
import mcu.transport.TcpTransport
import mcu.transport.UsbTransport
import java.util.UUID

/** 设备状态对应的字符串资源 id（纯函数，JVM 可直接测试）。 */
fun stateLabelRes(state: DeviceState): Int = when (state) {
    is DeviceState.Disconnected -> R.string.state_disconnected
    is DeviceState.Connecting -> R.string.state_connecting
    is DeviceState.Handshaking -> R.string.state_handshaking
    is DeviceState.Connected -> R.string.state_connected
    is DeviceState.Updating -> R.string.state_updating
    is DeviceState.Reconnecting -> R.string.state_reconnecting
    is DeviceState.Error -> R.string.state_error
}

@Composable
fun stateLabel(state: DeviceState): String = stringResource(stateLabelRes(state))

@Composable
fun stateColor(state: DeviceState) = when (state) {
    is DeviceState.Disconnected -> MaterialTheme.colorScheme.outline
    is DeviceState.Connecting -> MaterialTheme.colorScheme.tertiary
    is DeviceState.Handshaking -> MaterialTheme.colorScheme.tertiary
    is DeviceState.Connected -> MaterialTheme.colorScheme.primary
    is DeviceState.Updating -> MaterialTheme.colorScheme.secondary
    is DeviceState.Reconnecting -> MaterialTheme.colorScheme.error
    is DeviceState.Error -> MaterialTheme.colorScheme.error
}

fun createConnection(
    context: Context,
    transportType: TransportType,
    protocolType: ProtocolType,
    serialPath: String,
    serialBaudRate: Int,
    tcpHost: String,
    tcpPort: Int,
    bleAddress: String,
    bleServiceUuid: String,
    bleWriteCharUuid: String,
    usbVendorId: String,
    usbProductId: String,
    slaveId: Int,
    useAutoReconnect: Boolean,
    logger: SerialLogger,
    hexMonitor: HexMonitor,
): ConnectionHandle {
    // 1. 传输层
    val base = when (transportType) {
        TransportType.SERIAL -> SerialTransport(path = serialPath, baudRate = serialBaudRate)
        TransportType.TCP -> TcpTransport(host = tcpHost, port = tcpPort)
        TransportType.BLE -> BleTransport(
            context = context, deviceAddress = bleAddress,
            serviceUuid = UUID.fromString(bleServiceUuid),
            writeCharUuid = UUID.fromString(bleWriteCharUuid),
            notifyCharUuid = UUID.fromString(bleWriteCharUuid),
        )
        TransportType.USB -> {
            val vid = usbVendorId.removePrefix("0x").toIntOrNull(16) ?: 0x1A86
            val pid = usbProductId.removePrefix("0x").toIntOrNull(16) ?: 0
            UsbTransport(context = context, vendorId = vid, productId = pid)
        }
    }

    // 2. 自动重连
    val reconnectScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    val withReconnect = if (useAutoReconnect) ReconnectingTransport(base, reconnectScope) else base

    // 3. 监控
    val monitorScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    val monitored = LoggingTransport(withReconnect, hexMonitor, monitorScope)

    // 4. 注解协议引擎
    val protocol = when (protocolType) {
        ProtocolType.HEATER -> AnnotationProtocol(HeaterProtocol::class)
        ProtocolType.JY_M401 -> AnnotationProtocol(JY_M401Protocol::class)
        ProtocolType.M109E -> AnnotationProtocol(M109EProtocol::class, slaveId = slaveId.coerceIn(1, 8))
        ProtocolType.FREEZER -> AnnotationProtocol(FreezerV101Protocol::class)
        ProtocolType.WT24 -> AnnotationProtocol(WT24Protocol::class)
    }

    // 5. 控制器（按协议自动选择帧解析器：定长 / 长度前缀，处理分包粘包）
    val frameParser = (protocol as? AnnotationProtocol)?.createFrameParser()
    val controller = DeviceFactory.create(transport = monitored, protocol = protocol, frameParser = frameParser)

    // 6. 日志
    val logScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    logScope.launch {
        controller.messages.collect { msg -> logger.logRx(data = byteArrayOf(), parsed = msg.toString()) }
    }

    return ConnectionHandle(controller = controller, monitorTransport = monitored, coroutineScope = logScope)
}
