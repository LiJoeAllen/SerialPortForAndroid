package cn.heavenlybook.app.util

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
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
import mcu.protocol.FixedLengthFrameParser
import mcu.protocol.ModbusRtuProtocol
import mcu.transport.BleTransport
import mcu.transport.ReconnectingTransport
import mcu.transport.SerialTransport
import mcu.transport.TcpTransport
import mcu.transport.UsbTransport
import java.util.UUID

fun stateLabel(state: DeviceState): String = when (state) {
    is DeviceState.Disconnected -> "未连接"
    is DeviceState.Connecting -> "连接中…"
    is DeviceState.Handshaking -> "协议握手…"
    is DeviceState.Connected -> "已连接"
    is DeviceState.Updating -> "固件升级中…"
    is DeviceState.Reconnecting -> "重新连接…"
    is DeviceState.Error -> "错误"
}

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
    modbusSlaveId: Int,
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
        ProtocolType.MODBUS -> ModbusRtuProtocol(slaveId = modbusSlaveId)
        ProtocolType.DSL -> AnnotationProtocol(HeaterProtocol::class)
        ProtocolType.JY_M401 -> AnnotationProtocol(JY_M401Protocol::class)
        ProtocolType.M109E -> AnnotationProtocol(M109EProtocol::class, slaveId = modbusSlaveId.coerceIn(1, 8))
        ProtocolType.FREEZER -> AnnotationProtocol(FreezerV101Protocol::class)
        ProtocolType.WT24 -> AnnotationProtocol(WT24Protocol::class)
    }

    // 5. 控制器
    val controller = when (protocolType) {
        ProtocolType.M109E -> DeviceFactory.create(transport = monitored, protocol = protocol, frameParser = FixedLengthFrameParser(20))
        else -> DeviceFactory.create(transport = monitored, protocol = protocol)
    }

    // 6. 日志
    val logScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    logScope.launch {
        controller.messages.collect { msg -> logger.logRx(data = byteArrayOf(), parsed = msg.toString()) }
    }

    return ConnectionHandle(controller = controller, monitorTransport = monitored, coroutineScope = logScope)
}
