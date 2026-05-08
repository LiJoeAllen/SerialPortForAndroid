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
import serialport.android.mcu.core.DeviceState
import serialport.android.mcu.core.Protocol
import serialport.android.mcu.device.DeviceController
import serialport.android.mcu.device.DeviceFactory
import serialport.android.mcu.device.debug.HexMonitor
import serialport.android.mcu.device.debug.SerialLogger
import serialport.android.mcu.device.freezer.FreezerV101Device
import serialport.android.mcu.device.freezer.FreezerV101Protocol
import serialport.android.mcu.device.heater.HeaterDevice
import serialport.android.mcu.device.heater.QueryStatus
import serialport.android.mcu.device.heater.SetTemp
import serialport.android.mcu.device.heater.SimpleHeaterProtocol
import serialport.android.mcu.device.heater.TempReport
import serialport.android.mcu.device.jy_m401.JY_M401Device
import serialport.android.mcu.device.jy_m401.JY_M401Protocol
import serialport.android.mcu.device.m109e.M109EDevice
import serialport.android.mcu.device.m109e.M109EProtocol
import serialport.android.mcu.device.ota.OtaManager
import serialport.android.mcu.device.ota.SimpleHeaterOtaFrameProtocol
import serialport.android.mcu.device.ota.SimpleHeaterOtaProtocol
import serialport.android.mcu.device.wt24.WT24Device
import serialport.android.mcu.device.wt24.WT24Protocol
import serialport.android.mcu.protocol.Crc16Modbus
import serialport.android.mcu.protocol.DslCommandPayload
import serialport.android.mcu.protocol.FixedLengthFrameParser
import serialport.android.mcu.protocol.ModbusRtuProtocol
import serialport.android.mcu.protocol.defineProtocol
import serialport.android.mcu.transport.BleTransport
import serialport.android.mcu.transport.ReconnectingTransport
import serialport.android.mcu.transport.SerialTransport
import serialport.android.mcu.transport.TcpTransport
import serialport.android.mcu.transport.UsbTransport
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

fun deviceLabel(device: Any?): String = when (device) {
    null -> "未连接"
    is JY_M401Device -> "JY-M401 锁控板"
    is M109EDevice -> "M109E 售货机"
    is FreezerV101Device -> "小冻柜 V101"
    is WT24Device -> "WT24 格子柜"
    is HeaterDevice -> "加热器"
    else -> device::class.simpleName ?: "未知"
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
    // 1. Base Transport
    val base = when (transportType) {
        TransportType.SERIAL -> SerialTransport(path = serialPath, baudRate = serialBaudRate)
        TransportType.TCP -> TcpTransport(host = tcpHost, port = tcpPort)
        TransportType.BLE -> BleTransport(
            context = context,
            deviceAddress = bleAddress,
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

    // 2. Auto-reconnect wrapper
    val reconnectScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    val withReconnect = if (useAutoReconnect) {
        ReconnectingTransport(base, reconnectScope)
    } else {
        base
    }

    // 3. Monitoring wrapper
    val monitorScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    val monitored = LoggingTransport(withReconnect, hexMonitor, monitorScope)

    // 4. Protocol selection
    val protocol: Protocol = when (protocolType) {
        ProtocolType.HEATER -> SimpleHeaterProtocol()
        ProtocolType.MODBUS -> ModbusRtuProtocol(slaveId = modbusSlaveId)
        ProtocolType.DSL -> createDslProtocol()
        ProtocolType.JY_M401 -> JY_M401Protocol
        ProtocolType.M109E -> M109EProtocol(slaveId = modbusSlaveId.coerceIn(1, 8))
        ProtocolType.FREEZER -> FreezerV101Protocol
        ProtocolType.WT24 -> WT24Protocol
    }

    // 5. Controller
    val controller = when (protocolType) {
        ProtocolType.M109E -> DeviceFactory.create(
            transport = monitored,
            protocol = protocol,
            frameParser = FixedLengthFrameParser(frameLength = 20),
        )

        else -> DeviceFactory.create(transport = monitored, protocol = protocol)
    }

    // 6. Log collection
    val logScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    logScope.launch {
        controller.messages.collect { msg ->
            logger.logRx(data = byteArrayOf(), parsed = msg.toString())
        }
    }

    // 7. Device instance
    val device = when (protocolType) {
        ProtocolType.JY_M401 -> JY_M401Device(controller)
        ProtocolType.M109E -> M109EDevice(controller)
        ProtocolType.FREEZER -> FreezerV101Device(controller)
        ProtocolType.WT24 -> WT24Device(controller)
        else -> HeaterDevice(controller)
    }

    // 8. Heater for compatibility
    val heater = device as? HeaterDevice ?: HeaterDevice(controller)

    // 9. OTA
    val otaController = DeviceController(
        transport = monitored,
        protocol = SimpleHeaterOtaFrameProtocol(),
    )
    val otaManager = OtaManager(
        controller = otaController,
        otaProtocol = SimpleHeaterOtaProtocol(),
        parentContext = Dispatchers.IO,
    )

    return ConnectionHandle(
        controller = controller,
        device = device,
        heater = heater,
        otaManager = otaManager,
        monitorTransport = monitored,
        coroutineScope = logScope,
    )
}

fun createDslProtocol(): Protocol = defineProtocol {
    header(0xAA, 0x55)
    length(size = 1)
    command(size = 1)
    crc(Crc16Modbus())

    onEncode { command ->
        when (command) {
            is SetTemp -> DslCommandPayload(
                commandId = 0x01,
                payload = byteArrayOf(
                    ((command.value * 10).toInt() shr 8).toByte(),
                    ((command.value * 10).toInt() and 0xFF).toByte(),
                ),
            )

            is QueryStatus -> DslCommandPayload(commandId = 0x02)
            else -> throw IllegalArgumentException("Unsupported: $command")
        }
    }

    onDecode { cmd, payload ->
        when (cmd) {
            0x81 -> {
                if (payload.size < 5) null
                else TempReport(
                    currentTemp = (((payload[0].toInt() and 0xFF) shl 8) or (payload[1].toInt() and 0xFF)).toFloat() / 10f,
                    targetTemp = (((payload[2].toInt() and 0xFF) shl 8) or (payload[3].toInt() and 0xFF)).toFloat() / 10f,
                    isRunning = payload[4].toInt() != 0,
                )
            }

            else -> null
        }
    }
}
