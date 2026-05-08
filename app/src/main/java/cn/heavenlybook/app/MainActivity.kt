package cn.heavenlybook.app

import android.content.Context
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.heavenlybook.app.ui.theme.SerialPortForAndroidTheme
import com.hjq.permissions.XXPermissions
import com.hjq.permissions.permission.PermissionLists
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import serialport.android.mcu.core.DeviceState
import serialport.android.mcu.core.HeaterStatus
import serialport.android.mcu.core.Protocol
import serialport.android.mcu.core.Transport
import serialport.android.mcu.device.DeviceController
import serialport.android.mcu.device.DeviceFactory
import serialport.android.mcu.device.DeviceManager
import serialport.android.mcu.device.RetryPolicy
import serialport.android.mcu.device.debug.FrameAnalyzer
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
import serialport.android.mcu.device.ota.FirmwareInfo
import serialport.android.mcu.device.ota.OtaManager
import serialport.android.mcu.device.ota.OtaProgress
import serialport.android.mcu.device.ota.OtaState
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

// ═══════════════════════════════════════════════════════════════
//  Transport 类型枚举
// ═══════════════════════════════════════════════════════════════

private enum class TransportType(val label: String) {
    SERIAL("串口 Serial"),
    TCP("网络 TCP"),
    BLE("蓝牙 BLE"),
    USB("USB"),
}

private enum class ProtocolType(val label: String) {
    HEATER("加热器协议"),
    MODBUS("ModBus RTU"),
    DSL("DSL 自定义"),
    JY_M401("JY-M401 锁控板"),
    M109E("M109E 售货机"),
    FREEZER("小冻柜 V101"),
    WT24("WT24 格子柜"),
}

// ═══════════════════════════════════════════════════════════════
//  LoggingTransport —— 拦截字节流注入 HexMonitor
// ═══════════════════════════════════════════════════════════════

private class LoggingTransport(
    private val delegate: Transport,
    private val monitor: HexMonitor,
    private val scope: CoroutineScope,
) : Transport {
    override val isOpen: Boolean get() = delegate.isOpen
    override suspend fun open() {
        delegate.open()
    }

    override suspend fun close() {
        delegate.close()
    }

    override suspend fun send(data: ByteArray) {
        scope.launch { monitor.recordTx(data) }
        delegate.send(data)
    }

    override fun observe(): Flow<ByteArray> =
        delegate.observe().onEach { scope.launch { monitor.recordRx(it) } }
}

// ═══════════════════════════════════════════════════════════════
//  ConnectionHandle —— 连接生命周期句柄
// ═══════════════════════════════════════════════════════════════

private class ConnectionHandle(
    val controller: DeviceController,
    val device: Any,
    val heater: HeaterDevice,
    val otaManager: OtaManager,
    val monitorTransport: LoggingTransport,
    val coroutineScope: CoroutineScope,
) {
    val deviceManager = DeviceManager().apply {
        register("main", controller, device)
    }

    suspend fun disconnect() {
        coroutineScope.cancel()
        controller.stop()
        deviceManager.unregister("main")
    }
}

// ═══════════════════════════════════════════════════════════════
//  MainActivity
// ═══════════════════════════════════════════════════════════════

class MainActivity : ComponentActivity() {

    private val logger = SerialLogger()
    private val hexMonitor = HexMonitor()
    private val frameAnalyzer = FrameAnalyzer()
    private val activityScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestPermissions()
        setContent {
            SerialPortForAndroidTheme {
                McuDemoApp(
                    logger = logger,
                    hexMonitor = hexMonitor,
                    frameAnalyzer = frameAnalyzer,
                )
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        activityScope.cancel()
    }

    private fun requestPermissions() {
        val permissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            listOf(PermissionLists.getReadMediaImagesPermission())
        } else {
            listOf(PermissionLists.getManageExternalStoragePermission())
        }
        XXPermissions.with(this)
            .permissions(permissions)
            .request { _, _ -> }
    }
}

// ═══════════════════════════════════════════════════════════════
//  Root Composable
// ═══════════════════════════════════════════════════════════════

private enum class DemoPage(val label: String, val icon: String) {
    CONNECTION("连接", "⚙️"),
    HEATER("加热器", "🔥"),
    MONITOR("监控", "📊"),
    DEBUG("调试", "🔍"),
    OTA("升级", "⬆️"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun McuDemoApp(
    logger: SerialLogger,
    hexMonitor: HexMonitor,
    frameAnalyzer: FrameAnalyzer,
) {
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    var currentPage by remember { mutableStateOf(DemoPage.CONNECTION) }

    // ── 连接配置 ───────────────────────────────────────────
    var transportType by remember { mutableStateOf(TransportType.SERIAL) }
    var protocolType by remember { mutableStateOf(ProtocolType.HEATER) }
    var serialPath by remember { mutableStateOf("/dev/ttyS0") }
    var serialBaudRate by remember { mutableStateOf("9600") }
    var tcpHost by remember { mutableStateOf("192.168.1.100") }
    var tcpPort by remember { mutableStateOf("502") }
    var bleAddress by remember { mutableStateOf("00:11:22:33:44:55") }
    var bleServiceUuid by remember { mutableStateOf("0000FFE0-0000-1000-8000-00805F9B34FB") }
    var bleWriteCharUuid by remember { mutableStateOf("0000FFE1-0000-1000-8000-00805F9B34FB") }
    var usbVendorId by remember { mutableStateOf("0x1A86") }
    var usbProductId by remember { mutableStateOf("0x7523") }
    var modbusSlaveId by remember { mutableStateOf("1") }
    var useAutoReconnect by remember { mutableStateOf(false) }

    // ── 运行状态 ───────────────────────────────────────────
    var deviceState by remember { mutableStateOf<DeviceState>(DeviceState.Disconnected) }
    var connectionHandle by remember { mutableStateOf<ConnectionHandle?>(null) }
    var connectionError by remember { mutableStateOf<String?>(null) }
    var isConnecting by remember { mutableStateOf(false) }

    // ── 加热器状态 ─────────────────────────────────────────
    var targetTemp by remember { mutableStateOf("5") }
    var currentTemp by remember { mutableStateOf(0f) }
    var heaterStatus by remember { mutableStateOf<HeaterStatus?>(null) }
    var lastCommandResult by remember { mutableStateOf<String?>(null) }

    // ── OTA 状态 ───────────────────────────────────────────
    var otaState by remember { mutableStateOf(OtaState.IDLE) }
    var otaProgress by remember { mutableStateOf(OtaProgress.EMPTY) }
    var otaTotalPackets by remember { mutableStateOf("20") }

    // ── 日志 / 监控 ──────────────────────────────────────
    val logEntries = remember { mutableStateListOf<SerialLogger.LogEntry>() }
    LaunchedEffect(Unit) {
        logger.observe().collect { logEntries.add(it) }
    }
    val hexStats by hexMonitor.stats.collectAsState()

    LaunchedEffect(currentPage) {
        if (currentPage != DemoPage.HEATER) lastCommandResult = null
    }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text("MCU 调试平台", fontWeight = FontWeight.Bold) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                ),
            )
        },
        bottomBar = {
            NavigationBar {
                DemoPage.entries.forEach { page ->
                    NavigationBarItem(
                        selected = currentPage == page,
                        onClick = { currentPage = page },
                        icon = { Text(page.icon, fontSize = 18.sp) },
                        label = { Text(page.label, fontSize = 11.sp) },
                    )
                }
            }
        },
    ) { innerPadding ->
        Box(modifier = Modifier
            .fillMaxSize()
            .padding(innerPadding)) {
            when (currentPage) {
                DemoPage.CONNECTION -> ConnectionPanel(
                    transportType = transportType,
                    onTransportTypeChange = { transportType = it },
                    protocolType = protocolType,
                    onProtocolTypeChange = { protocolType = it },
                    serialPath = serialPath,
                    onSerialPathChange = { serialPath = it },
                    serialBaudRate = serialBaudRate,
                    onSerialBaudRateChange = { serialBaudRate = it },
                    tcpHost = tcpHost,
                    onTcpHostChange = { tcpHost = it },
                    tcpPort = tcpPort,
                    onTcpPortChange = { tcpPort = it },
                    bleAddress = bleAddress,
                    onBleAddressChange = { bleAddress = it },
                    bleServiceUuid = bleServiceUuid,
                    onBleServiceUuidChange = { bleServiceUuid = it },
                    bleWriteCharUuid = bleWriteCharUuid,
                    onBleWriteCharUuidChange = { bleWriteCharUuid = it },
                    usbVendorId = usbVendorId,
                    onUsbVendorIdChange = { usbVendorId = it },
                    usbProductId = usbProductId,
                    onUsbProductIdChange = { usbProductId = it },
                    modbusSlaveId = modbusSlaveId,
                    onModbusSlaveIdChange = { modbusSlaveId = it },
                    useAutoReconnect = useAutoReconnect,
                    onUseAutoReconnectChange = { useAutoReconnect = it },
                    isConnecting = isConnecting,
                    connectionError = connectionError,
                    deviceState = deviceState,
                    isConnected = connectionHandle != null,
                    connectionHandle = connectionHandle,
                    onConnect = {
                        scope.launch {
                            isConnecting = true
                            connectionError = null
                            try {
                                val handle = createConnection(
                                    context = ctx,
                                    transportType = transportType,
                                    protocolType = protocolType,
                                    serialPath = serialPath,
                                    serialBaudRate = serialBaudRate.toIntOrNull() ?: 9600,
                                    tcpHost = tcpHost,
                                    tcpPort = tcpPort.toIntOrNull() ?: 502,
                                    bleAddress = bleAddress,
                                    bleServiceUuid = bleServiceUuid,
                                    bleWriteCharUuid = bleWriteCharUuid,
                                    usbVendorId = usbVendorId,
                                    usbProductId = usbProductId,
                                    modbusSlaveId = modbusSlaveId.toIntOrNull() ?: 1,
                                    useAutoReconnect = useAutoReconnect,
                                    logger = logger,
                                    hexMonitor = hexMonitor,
                                )
                                connectionHandle = handle
                                launch {
                                    handle.controller.state.collect { s ->
                                        deviceState = s
                                    }
                                }
                            } catch (e: Exception) {
                                connectionError = e.message ?: e.javaClass.simpleName
                            } finally {
                                isConnecting = false
                            }
                        }
                    },
                    onDisconnect = {
                        scope.launch {
                            connectionHandle?.disconnect()
                            connectionHandle = null
                            deviceState = DeviceState.Disconnected
                            heaterStatus = null
                            currentTemp = 0f
                            otaState = OtaState.IDLE
                            otaProgress = OtaProgress.EMPTY
                        }
                    },
                )

                DemoPage.HEATER -> HeaterPanel(
                    connectionHandle = connectionHandle,
                    targetTemp = targetTemp,
                    onTargetTempChange = { targetTemp = it },
                    currentTemp = currentTemp,
                    heaterStatus = heaterStatus,
                    lastCommandResult = lastCommandResult,
                    onSetTemp = {
                        scope.launch {
                            val handle = connectionHandle ?: return@launch
                            try {
                                val temp = targetTemp.toFloatOrNull() ?: return@launch
                                handle.heater.setTemp(temp)
                                lastCommandResult = "✅ 设置温度 ${temp}°C 已发送"
                            } catch (e: Exception) {
                                lastCommandResult = "❌ ${e.message}"
                            }
                        }
                    },
                    onQueryStatus = {
                        scope.launch {
                            val handle = connectionHandle ?: return@launch
                            try {
                                lastCommandResult = "⏳ 查询中…"
                                val status = handle.heater.queryStatus()
                                heaterStatus = status
                                currentTemp = status.currentTemp
                                lastCommandResult =
                                    "✅ 当前=${status.currentTemp}°C 目标=${status.targetTemp}°C 运行=${status.isRunning}"
                            } catch (e: Exception) {
                                lastCommandResult = "❌ ${e.message}"
                            }
                        }
                    },
                    onClearResult = { lastCommandResult = null },
                )

                DemoPage.MONITOR -> MonitorPanel(hexStats = hexStats, hexMonitor = hexMonitor)

                DemoPage.DEBUG -> DebugPanel(logEntries = logEntries, frameAnalyzer = frameAnalyzer)

                DemoPage.OTA -> OtaPanel(
                    connectionHandle = connectionHandle,
                    otaState = otaState,
                    otaProgress = otaProgress,
                    otaTotalPackets = otaTotalPackets,
                    onOtaTotalPacketsChange = { otaTotalPackets = it },
                    onStartOta = {
                        scope.launch {
                            val handle = connectionHandle ?: return@launch
                            try {
                                val otaProtocol = SimpleHeaterOtaProtocol()
                                val otaCtrl = DeviceController(
                                    transport = handle.monitorTransport,
                                    protocol = SimpleHeaterOtaFrameProtocol(),
                                )
                                otaCtrl.start()
                                val otaMgr = OtaManager(
                                    controller = otaCtrl,
                                    otaProtocol = otaProtocol,
                                    parentContext = Dispatchers.IO,
                                )
                                launch { otaMgr.state.collect { s -> otaState = s } }
                                launch { otaMgr.progress.collect { p -> otaProgress = p } }
                                val packetCount = (otaTotalPackets.toIntOrNull() ?: 20)
                                    .coerceIn(1, 200)
                                val fakeFirmware = FirmwareInfo(
                                    data = ByteArray(packetCount * 128) { it.toByte() },
                                    version = "2.0.0",
                                    packetSize = 128,
                                )
                                otaMgr.startUpdate(fakeFirmware, RetryPolicy.few(1))
                                otaCtrl.stop()
                            } catch (e: Exception) {
                                otaState = OtaState.FAILED
                                otaProgress = OtaProgress(
                                    state = OtaState.FAILED,
                                    percent = otaProgress.percent,
                                    error = e,
                                )
                            }
                        }
                    },
                    onCancelOta = {
                        otaState = OtaState.IDLE
                        otaProgress = OtaProgress.EMPTY
                    },
                )
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════
//  连接创建逻辑
// ═══════════════════════════════════════════════════════════════

private fun createConnection(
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
    // 1. 基础 Transport
    val base: Transport = when (transportType) {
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

    // 2. 自动重连装饰
    val reconnectScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    val withReconnect: Transport = if (useAutoReconnect) {
        ReconnectingTransport(base, reconnectScope)
    } else {
        base
    }

    // 3. 日志监控装饰
    val monitorScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    val monitored = LoggingTransport(withReconnect, hexMonitor, monitorScope)

    // 4. 协议
    val protocol: Protocol = when (protocolType) {
        ProtocolType.HEATER -> SimpleHeaterProtocol()
        ProtocolType.MODBUS -> ModbusRtuProtocol(slaveId = modbusSlaveId)
        ProtocolType.DSL -> createDslProtocol()
        ProtocolType.JY_M401 -> JY_M401Protocol
        ProtocolType.M109E -> M109EProtocol(slaveId = modbusSlaveId.coerceIn(1, 8))
        ProtocolType.FREEZER -> FreezerV101Protocol
        ProtocolType.WT24 -> WT24Protocol
    }

    // 5. 控制器（通过 DeviceFactory 构建）
    val controller: DeviceController = when (protocolType) {
        ProtocolType.M109E -> DeviceFactory.create(
            transport = monitored,
            protocol = protocol,
            frameParser = FixedLengthFrameParser(frameLength = 20),
        )

        else -> DeviceFactory.create(transport = monitored, protocol = protocol)
    }

    // 6. 挂载日志
    val logScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    logScope.launch {
        controller.messages.collect { msg ->
            logger.logRx(data = byteArrayOf(), parsed = msg.toString())
        }
    }

    // 7. 设备能力（根据协议类型创建对应的设备实例）
    val device: Any = when (protocolType) {
        ProtocolType.JY_M401 -> JY_M401Device(controller)
        ProtocolType.M109E -> M109EDevice(controller)
        ProtocolType.FREEZER -> FreezerV101Device(controller)
        ProtocolType.WT24 -> WT24Device(controller)
        else -> HeaterDevice(controller) // 默认加热器
    }

    // 8. 加热设备（兼容遗留面板）
    val heater = device as? HeaterDevice ?: HeaterDevice(controller)

    // 9. OTA（使用单独的 OTA 协议）
    val otaController = DeviceController(
        transport = monitored,
        protocol = SimpleHeaterOtaFrameProtocol(),
    )
    val otaManager = OtaManager(
        controller = otaController,
        otaProtocol = SimpleHeaterOtaProtocol(),
        parentContext = Dispatchers.IO,
    )

    // 9. 启动
    runBlocking { controller.start() }

    return ConnectionHandle(
        controller = controller,
        device = device,
        heater = heater,
        otaManager = otaManager,
        monitorTransport = monitored,
        coroutineScope = logScope,
    )
}

private fun createDslProtocol(): Protocol = defineProtocol {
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

// ═══════════════════════════════════════════════════════════════
//  Connection Panel
// ═══════════════════════════════════════════════════════════════

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ConnectionPanel(
    transportType: TransportType,
    onTransportTypeChange: (TransportType) -> Unit,
    protocolType: ProtocolType,
    onProtocolTypeChange: (ProtocolType) -> Unit,
    serialPath: String,
    onSerialPathChange: (String) -> Unit,
    serialBaudRate: String,
    onSerialBaudRateChange: (String) -> Unit,
    tcpHost: String,
    onTcpHostChange: (String) -> Unit,
    tcpPort: String,
    onTcpPortChange: (String) -> Unit,
    bleAddress: String,
    onBleAddressChange: (String) -> Unit,
    bleServiceUuid: String,
    onBleServiceUuidChange: (String) -> Unit,
    bleWriteCharUuid: String,
    onBleWriteCharUuidChange: (String) -> Unit,
    usbVendorId: String,
    onUsbVendorIdChange: (String) -> Unit,
    usbProductId: String,
    onUsbProductIdChange: (String) -> Unit,
    modbusSlaveId: String,
    onModbusSlaveIdChange: (String) -> Unit,
    useAutoReconnect: Boolean,
    onUseAutoReconnectChange: (Boolean) -> Unit,
    isConnecting: Boolean,
    connectionError: String?,
    deviceState: DeviceState,
    isConnected: Boolean,
    connectionHandle: ConnectionHandle?,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // ── 设备状态卡片 ────────────────────────────────
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        "设备状态 · ${deviceLabel(connectionHandle?.device)}",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stateLabel(deviceState),
                        style = MaterialTheme.typography.headlineSmall,
                        color = stateColor(deviceState),
                        fontWeight = FontWeight.Bold,
                    )
                    if (deviceState is DeviceState.Error) {
                        Text(
                            text = deviceState.reason.message ?: "未知错误",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }

        // ── 传输层配置 ──────────────────────────────────
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("传输层", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(8.dp))
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        TransportType.entries.forEach { t ->
                            SegmentedButton(
                                selected = transportType == t,
                                onClick = { onTransportTypeChange(t) },
                                shape = SegmentedButtonDefaults.itemShape(
                                    index = t.ordinal,
                                    count = TransportType.entries.size,
                                ),
                            ) { Text(t.label, fontSize = 12.sp) }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    when (transportType) {
                        TransportType.SERIAL -> {
                            OutlinedTextField(
                                value = serialPath,
                                onValueChange = onSerialPathChange,
                                label = { Text("串口路径") },
                                modifier = Modifier.fillMaxWidth(),
                                placeholder = { Text("/dev/ttyS0") })
                            OutlinedTextField(
                                value = serialBaudRate,
                                onValueChange = onSerialBaudRateChange,
                                label = { Text("波特率") },
                                modifier = Modifier.fillMaxWidth(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                placeholder = { Text("9600") })
                        }

                        TransportType.TCP -> {
                            OutlinedTextField(
                                value = tcpHost,
                                onValueChange = onTcpHostChange,
                                label = { Text("主机地址") },
                                modifier = Modifier.fillMaxWidth(),
                                placeholder = { Text("192.168.1.100") })
                            OutlinedTextField(
                                value = tcpPort,
                                onValueChange = onTcpPortChange,
                                label = { Text("端口") },
                                modifier = Modifier.fillMaxWidth(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                placeholder = { Text("502") })
                        }

                        TransportType.BLE -> {
                            OutlinedTextField(
                                value = bleAddress,
                                onValueChange = onBleAddressChange,
                                label = { Text("MAC 地址") },
                                modifier = Modifier.fillMaxWidth(),
                                placeholder = { Text("00:11:22:33:44:55") })
                            OutlinedTextField(
                                value = bleServiceUuid,
                                onValueChange = onBleServiceUuidChange,
                                label = { Text("Service UUID") },
                                modifier = Modifier.fillMaxWidth(),
                                placeholder = { Text("0000FFE0-...") })
                            OutlinedTextField(
                                value = bleWriteCharUuid,
                                onValueChange = onBleWriteCharUuidChange,
                                label = { Text("Write/Notify UUID") },
                                modifier = Modifier.fillMaxWidth(),
                                placeholder = { Text("0000FFE1-...") })
                        }

                        TransportType.USB -> {
                            OutlinedTextField(
                                value = usbVendorId,
                                onValueChange = onUsbVendorIdChange,
                                label = { Text("Vendor ID (HEX)") },
                                modifier = Modifier.fillMaxWidth(),
                                placeholder = { Text("0x1A86") })
                            OutlinedTextField(
                                value = usbProductId,
                                onValueChange = onUsbProductIdChange,
                                label = { Text("Product ID (HEX)") },
                                modifier = Modifier.fillMaxWidth(),
                                placeholder = { Text("0x7523") })
                        }
                    }
                }
            }
        }

        // ── 协议配置 ────────────────────────────────────
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("协议层", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(8.dp))
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        ProtocolType.entries.forEach { p ->
                            SegmentedButton(
                                selected = protocolType == p,
                                onClick = { onProtocolTypeChange(p) },
                                shape = SegmentedButtonDefaults.itemShape(
                                    index = p.ordinal,
                                    count = ProtocolType.entries.size,
                                ),
                            ) { Text(p.label, fontSize = 12.sp) }
                        }
                    }
                    if (protocolType == ProtocolType.MODBUS) {
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = modbusSlaveId,
                            onValueChange = onModbusSlaveIdChange,
                            label = { Text("ModBus Slave ID (1-247)") },
                            modifier = Modifier.fillMaxWidth(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                        )
                    }
                }
            }
        }

        // ── 高级选项 ────────────────────────────────────
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("高级", style = MaterialTheme.typography.titleSmall)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = useAutoReconnect,
                            onCheckedChange = onUseAutoReconnectChange
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "自动重连 (ReconnectingTransport)",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        }

        // ── 操作按钮 ────────────────────────────────────
        item {
            if (connectionError != null) {
                Text(
                    text = "连接失败: $connectionError",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(8.dp))
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Button(
                    onClick = onConnect,
                    enabled = !isConnecting && !isConnected,
                    modifier = Modifier.weight(1f)
                ) {
                    if (isConnecting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(if (isConnecting) "连接中…" else "连接")
                }
                OutlinedButton(
                    onClick = onDisconnect,
                    enabled = isConnected,
                    modifier = Modifier.weight(1f)
                ) { Text("断开") }
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════
//  Heater Panel
// ═══════════════════════════════════════════════════════════════

@Composable
private fun HeaterPanel(
    connectionHandle: ConnectionHandle?,
    targetTemp: String,
    onTargetTempChange: (String) -> Unit,
    currentTemp: Float,
    heaterStatus: HeaterStatus?,
    lastCommandResult: String?,
    onSetTemp: () -> Unit,
    onQueryStatus: () -> Unit,
    onClearResult: () -> Unit,
) {
    val connected = connectionHandle != null

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // ── 能力说明 ────────────────────────────────────
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("加热器控制", style = MaterialTheme.typography.titleSmall)
                Text(
                    "基于 HeaterCapability 接口，通过 CommandQueue 发送命令 + ACK 匹配获取结果",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // ── 实时温度 ────────────────────────────────────
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("当前温度", style = MaterialTheme.typography.labelLarge)
                Text(
                    "%.1f °C".format(currentTemp),
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        // ── 设置温度 ────────────────────────────────────
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("设置温度", style = MaterialTheme.typography.titleSmall)
                Text(
                    "HeaterDevice.setTemp() → controller.send() → CommandQueue.submit(ackMatcher=null)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = targetTemp,
                        onValueChange = onTargetTempChange,
                        label = { Text("°C") },
                        modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                    )
                    Button(onClick = onSetTemp, enabled = connected) { Text("发送设置\n(无 ACK)") }
                }
            }
        }

        // ── 查询状态 ────────────────────────────────────
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("查询状态（含 ACK 等待 + 重试）", style = MaterialTheme.typography.titleSmall)
                Text(
                    "HeaterDevice.queryStatus() → controller.sendAndWait(ack=TempReport, RetryPolicy.few(2))",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Button(onClick = onQueryStatus, enabled = connected) { Text("查询状态") }
                heaterStatus?.let { s ->
                    Spacer(Modifier.height(12.dp)); HorizontalDivider(); Spacer(Modifier.height(8.dp))
                    Text("当前: ${s.currentTemp}°C"); Text("目标: ${s.targetTemp}°C")
                    Text("运行中: ${if (s.isRunning) "✅" else "❌"}"); Text("错误码: ${s.errorCode}")
                }
            }
        }

        // ── 实时温度观测 ────────────────────────────────
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("实时温度观测（Flow 自动订阅）", style = MaterialTheme.typography.titleSmall)
                Text(
                    "controller.messages.filterIsInstance<TempReport>().map { it.currentTemp }",
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // ── 命令结果 ────────────────────────────────────
        lastCommandResult?.let { result ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .padding(16.dp)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(result, style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = onClearResult) { Text("清除") }
                }
            }
        }

        if (!connected) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Text(
                    "⚠️ 请先在「连接」页连接设备",
                    modifier = Modifier.padding(16.dp),
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════
//  Monitor Panel
// ═══════════════════════════════════════════════════════════════

@Composable
private fun MonitorPanel(
    hexStats: HexMonitor.MonitorStats,
    hexMonitor: HexMonitor,
) {
    val hexEntries = remember { mutableStateListOf<HexMonitor.HexEntry>() }
    LaunchedEffect(Unit) {
        hexMonitor.recentEntries.collect { hexEntries.add(it) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // ── 速率统计 ────────────────────────────────────
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("实时速率 (HexMonitor)", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    StatItem("→ TX", "${String.format("%.1f", hexStats.txBps)} B/s")
                    StatItem("← RX", "${String.format("%.1f", hexStats.rxBps)} B/s")
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    StatItem("TX 总量", "${hexStats.txBytes} B")
                    StatItem("RX 总量", "${hexStats.rxBytes} B")
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    StatItem("TX 包", "${hexStats.txCount}")
                    StatItem("RX 包", "${hexStats.rxCount}")
                    StatItem("错误", "${hexStats.errorCount}")
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    StatItem("TX 速率(K)", "${String.format("%.2f", hexStats.txKbps)} Kbps")
                    StatItem("RX 速率(K)", "${String.format("%.2f", hexStats.rxKbps)} Kbps")
                }
            }
        }

        // ── HEX 数据流 ──────────────────────────────────
        Card(modifier = Modifier
            .fillMaxWidth()
            .weight(1f)) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("实时 HEX 流 (replay=128)", style = MaterialTheme.typography.titleSmall)
                    TextButton(onClick = { kotlinx.coroutines.runBlocking { hexMonitor.reset() } }) {
                        Text(
                            "重置"
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                if (hexEntries.isEmpty()) {
                    Text(
                        "暂无数据，收发数据后自动显示",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    val listState = rememberLazyListState()
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        items(hexEntries.reversed().take(64)) { entry ->
                            val tag =
                                if (entry.direction == HexMonitor.Direction.TX) "→ TX" else "← RX"
                            val color =
                                if (entry.direction == HexMonitor.Direction.TX) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary
                            Column {
                                Text(
                                    "$tag  [${entry.length}B]  ${entry.hex}",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    color = color
                                )
                                if (entry.parsed != null) {
                                    Text(
                                        "     // ${entry.parsed}",
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatItem(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
    }
}

// ═══════════════════════════════════════════════════════════════
//  Debug Panel
// ═══════════════════════════════════════════════════════════════

@Composable
private fun DebugPanel(
    logEntries: List<SerialLogger.LogEntry>,
    frameAnalyzer: FrameAnalyzer,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // ── SerialLogger ────────────────────────────────
        Card(modifier = Modifier
            .fillMaxWidth()
            .weight(1f)) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("SerialLogger 日志流", style = MaterialTheme.typography.titleSmall)
                Text(
                    "格式: [HH:mm:ss.SSS]  →/← TX/RX  HEX  // 解析",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                if (logEntries.isEmpty()) {
                    Text(
                        "暂无日志",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        items(logEntries.reversed().take(200)) { entry ->
                            Text(
                                text = entry.formatted,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                lineHeight = 14.sp,
                                color = when (entry.direction) {
                                    SerialLogger.Direction.TX -> MaterialTheme.colorScheme.primary; SerialLogger.Direction.RX -> MaterialTheme.colorScheme.tertiary
                                }
                            )
                        }
                    }
                }
            }
        }

        // ── FrameAnalyzer ───────────────────────────────
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("FrameAnalyzer 帧分析", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(8.dp))
                var analyzeHex by remember { mutableStateOf("") }
                var analyzeResult by remember { mutableStateOf<String?>(null) }
                OutlinedTextField(
                    value = analyzeHex,
                    onValueChange = { analyzeHex = it },
                    label = { Text("输入 HEX 字节 (空格分隔)") },
                    modifier = Modifier.fillMaxWidth(),
                    textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp),
                    maxLines = 1
                )
                Spacer(Modifier.height(8.dp))
                Button(onClick = {
                    val bytes = analyzeHex.trim().split(Regex("\\s+"))
                        .mapNotNull { it.toIntOrNull(16)?.toByte() }.toByteArray()
                    if (bytes.isNotEmpty()) {
                        val hasHeader =
                            bytes.size >= 2 && bytes[0] == 0xAA.toByte() && bytes[1] == 0x55.toByte()
                        analyzeResult = frameAnalyzer.analyze(
                            frame = bytes,
                            headerSize = if (hasHeader) 2 else 0,
                            lengthSize = 1,
                            commandSize = 1,
                            checksumSize = 2
                        )
                    } else {
                        analyzeResult = "⚠️ 请输入有效的 HEX 字节"
                    }
                }, enabled = analyzeHex.isNotBlank()) { Text("分析帧结构") }
                analyzeResult?.let { result ->
                    Spacer(Modifier.height(8.dp)); HorizontalDivider(); Spacer(Modifier.height(8.dp))
                    Text(
                        text = result,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        lineHeight = 16.sp
                    )
                }
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════
//  OTA Panel
// ═══════════════════════════════════════════════════════════════

@Composable
private fun OtaPanel(
    connectionHandle: ConnectionHandle?,
    otaState: OtaState,
    otaProgress: OtaProgress,
    otaTotalPackets: String,
    onOtaTotalPacketsChange: (String) -> Unit,
    onStartOta: () -> Unit,
    onCancelOta: () -> Unit,
) {
    val connected = connectionHandle != null
    val isRunning = otaState == OtaState.TRANSFERRING || otaState == OtaState.ENTERING

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // ── 说明 ────────────────────────────────────────
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("OTA 固件升级", style = MaterialTheme.typography.titleSmall)
                Text(
                    "流程: Enter → Transfer(分包) → Verify → Reboot",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    "OtaManager + OtaProtocol + SimpleHeaterOtaFrameProtocol + RetryPolicy",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // ── 配置 ────────────────────────────────────────
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("升级配置", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = otaTotalPackets,
                    onValueChange = onOtaTotalPacketsChange,
                    label = { Text("模拟分包数") },
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    enabled = !isRunning
                )
            }
        }

        // ── 进度 ────────────────────────────────────────
        Card(modifier = Modifier.fillMaxWidth()) {
            val (stateText, stateColor2) = when (otaState) {
                OtaState.IDLE -> "空闲" to MaterialTheme.colorScheme.onSurface
                OtaState.ENTERING -> "进入升级模式…" to MaterialTheme.colorScheme.tertiary
                OtaState.TRANSFERRING -> "传输固件中…" to MaterialTheme.colorScheme.secondary
                OtaState.VERIFYING -> "校验中…" to MaterialTheme.colorScheme.secondary
                OtaState.REBOOTING -> "重启中…" to MaterialTheme.colorScheme.secondary
                OtaState.COMPLETED -> "✅ 升级完成" to MaterialTheme.colorScheme.primary
                OtaState.FAILED -> "❌ 失败: ${otaProgress.error?.message ?: "未知"}" to MaterialTheme.colorScheme.error
            }
            Column(modifier = Modifier.padding(16.dp)) {
                Text("升级进度", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(8.dp))
                Text(
                    stateText,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = stateColor2
                )
                if (otaState != OtaState.IDLE) {
                    Spacer(Modifier.height(12.dp))
                    LinearProgressIndicator(
                        progress = { otaProgress.percent / 100f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(12.dp)
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "%.1f%%".format(otaProgress.percent),
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (otaProgress.totalPackets > 0) {
                        Text(
                            "包: ${otaProgress.currentPacket}/${otaProgress.totalPackets}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // ── 操作 ────────────────────────────────────────
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Button(
                onClick = onStartOta,
                enabled = connected && !isRunning,
                modifier = Modifier.weight(1f)
            ) { Text("开始升级") }
            OutlinedButton(
                onClick = onCancelOta,
                enabled = isRunning,
                modifier = Modifier.weight(1f)
            ) { Text("取消") }
        }

        if (!connected) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Text(
                    "⚠️ 请先在「连接」页连接设备",
                    modifier = Modifier.padding(16.dp),
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════
//  工具函数
// ═══════════════════════════════════════════════════════════════

private fun stateLabel(state: DeviceState): String = when (state) {
    is DeviceState.Disconnected -> "未连接"
    is DeviceState.Connecting -> "连接中…"
    is DeviceState.Handshaking -> "协议握手…"
    is DeviceState.Connected -> "已连接"
    is DeviceState.Updating -> "固件升级中…"
    is DeviceState.Reconnecting -> "重新连接…"
    is DeviceState.Error -> "错误"
}

@Composable
private fun stateColor(state: DeviceState) = when (state) {
    is DeviceState.Disconnected -> MaterialTheme.colorScheme.outline
    is DeviceState.Connecting -> MaterialTheme.colorScheme.tertiary
    is DeviceState.Handshaking -> MaterialTheme.colorScheme.tertiary
    is DeviceState.Connected -> MaterialTheme.colorScheme.primary
    is DeviceState.Updating -> MaterialTheme.colorScheme.secondary
    is DeviceState.Reconnecting -> MaterialTheme.colorScheme.error
    is DeviceState.Error -> MaterialTheme.colorScheme.error
}

private fun deviceLabel(device: Any?): String = when (device) {
    null -> "未连接"
    is serialport.android.mcu.device.jy_m401.JY_M401Device -> "JY-M401 锁控板"
    is serialport.android.mcu.device.m109e.M109EDevice -> "M109E 售货机"
    is serialport.android.mcu.device.freezer.FreezerV101Device -> "小冻柜 V101"
    is serialport.android.mcu.device.wt24.WT24Device -> "WT24 格子柜"
    is serialport.android.mcu.device.heater.HeaterDevice -> "加热器"
    else -> device::class.simpleName ?: "未知"
}
