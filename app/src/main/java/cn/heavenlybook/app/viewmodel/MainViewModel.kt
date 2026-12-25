package cn.heavenlybook.app.viewmodel

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import cn.heavenlybook.app.R
import cn.heavenlybook.app.model.ConnectionHandle
import cn.heavenlybook.app.model.ProtocolType
import cn.heavenlybook.app.model.TransportType
import cn.heavenlybook.app.util.createConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import android.content.Intent
import android.os.Build
import mcu.core.DeviceState
import mcu.core.HeaterStatus
import mcu.server.DeviceSimulatorService
import mcu.device.DeviceController
import mcu.device.RetryPolicy
import mcu.device.debug.FrameAnalyzer
import mcu.device.debug.HexMonitor
import mcu.device.debug.SerialLogger
import mcu.device.ota.FirmwareInfo
import mcu.device.ota.OtaManager
import mcu.device.ota.OtaProgress
import mcu.device.ota.OtaState
import mcu.device.ota.SimpleHeaterOtaFrameProtocol
import mcu.device.ota.SimpleHeaterOtaProtocol

class MainViewModel(application: Application) : AndroidViewModel(application) {

    // ── 核心工具 ────────────────────────────────────────────
    val logger = SerialLogger()
    val hexMonitor = HexMonitor()
    val frameAnalyzer = FrameAnalyzer()

    // ── 连接配置 ────────────────────────────────────────────
    var transportType by mutableStateOf(TransportType.SERIAL)
    var protocolType by mutableStateOf(ProtocolType.HEATER)
    var serialPath by mutableStateOf("/dev/ttyS0")
    var serialBaudRate by mutableStateOf("9600")
    var tcpHost by mutableStateOf("127.0.0.1")
    var tcpPort by mutableStateOf("8500")
    var bleAddress by mutableStateOf("00:11:22:33:44:55")
    var bleServiceUuid by mutableStateOf("0000FFE0-0000-1000-8000-00805F9B34FB")
    var bleWriteCharUuid by mutableStateOf("0000FFE1-0000-1000-8000-00805F9B34FB")
    var usbVendorId by mutableStateOf("0x1A86")
    var usbProductId by mutableStateOf("0x7523")
    var slaveId by mutableStateOf("1")
    var useAutoReconnect by mutableStateOf(false)

    // ── 运行状态 ────────────────────────────────────────────
    var deviceState by mutableStateOf<DeviceState>(DeviceState.Disconnected)
        private set
    var connectionHandle by mutableStateOf<ConnectionHandle?>(null)
        private set
    var connectionError by mutableStateOf<String?>(null)
        private set
    var isConnecting by mutableStateOf(false)
        private set
    val isConnected: Boolean get() = connectionHandle != null

    // ── 模拟器服务端 ────────────────────────────────────────
    var serverPort by mutableStateOf("8500")
    var serverProtocol by mutableStateOf("heater")
    var isServerRunning by mutableStateOf(false)
        private set

    fun toggleServer() {
        val ctx = getApplication<Application>()
        if (isServerRunning) {
            ctx.stopService(Intent(ctx, DeviceSimulatorService::class.java))
            isServerRunning = false
        } else {
            val port = serverPort.toIntOrNull() ?: 8500
            val intent = Intent(ctx, DeviceSimulatorService::class.java).apply {
                putExtra(DeviceSimulatorService.EXTRA_PORT, port)
                putExtra(DeviceSimulatorService.EXTRA_PROTOCOL, serverProtocol)
            }
            safeStartForegroundService(ctx, intent)
            isServerRunning = true
        }
    }

    // ── 加热器状态 ──────────────────────────────────────────
    var targetTemp by mutableStateOf("5")
    var currentTemp by mutableStateOf(0f)
    var heaterStatus by mutableStateOf<HeaterStatus?>(null)
    var lastCommandResult by mutableStateOf<String?>(null)

    // ── OTA 状态 ────────────────────────────────────────────
    var otaState by mutableStateOf(OtaState.IDLE)
    var otaProgress by mutableStateOf(OtaProgress.EMPTY)
    var otaTotalPackets by mutableStateOf("20")

    // ── 日志 / 监控 ─────────────────────────────────────────
    val logEntries = mutableStateListOf<SerialLogger.LogEntry>()

    /** 连接状态收集协程（disconnect/重连时取消） */
    private var stateJob: Job? = null

    init {
        // 在主线程收集并写入 Compose SnapshotStateList
        viewModelScope.launch {
            logger.observe().collect { logEntries.add(it) }
        }
    }

    // ═════════════════════════════════════════════════════════
    //  连接管理
    // ═════════════════════════════════════════════════════════

    fun connect() {
        viewModelScope.launch {
            isConnecting = true
            connectionError = null
            try {
                val ctx = getApplication<Application>()
                val handle = createConnection(
                    context = ctx,
                    transportType = transportType,
                    protocolType = protocolType,
                    serialPath = serialPath,
                    serialBaudRate = serialBaudRate.toIntOrNull() ?: 9600,
                    tcpHost = tcpHost,
                    tcpPort = tcpPort.toIntOrNull() ?: 8500,
                    bleAddress = bleAddress,
                    bleServiceUuid = bleServiceUuid,
                    bleWriteCharUuid = bleWriteCharUuid,
                    usbVendorId = usbVendorId,
                    usbProductId = usbProductId,
                    slaveId = slaveId.toIntOrNull() ?: 1,
                    useAutoReconnect = useAutoReconnect,
                    logger = logger,
                    hexMonitor = hexMonitor,
                )
                // 先打开传输层并启动读循环，失败时不会残留 connectionHandle 被误判为已连接
                handle.controller.start()
                connectionHandle = handle
                stateJob?.cancel()
                stateJob = launch {
                    handle.controller.state.collect { s -> deviceState = s }
                }
            } catch (e: Exception) {
                connectionError = e.message ?: e.javaClass.simpleName
            } finally {
                isConnecting = false
            }
        }
    }

    fun disconnect() {
        viewModelScope.launch {
            stateJob?.cancel()
            stateJob = null
            connectionHandle?.disconnect()
            connectionHandle = null
            deviceState = DeviceState.Disconnected
            heaterStatus = null
            currentTemp = 0f
            otaState = OtaState.IDLE
            otaProgress = OtaProgress.EMPTY
        }
    }

    // ═════════════════════════════════════════════════════════
    //  加热器操作
    // ═════════════════════════════════════════════════════════

    fun setTargetTemp() {
        viewModelScope.launch {
            val handle = connectionHandle ?: return@launch
            try {
                val temp = targetTemp.toFloatOrNull() ?: return@launch
                handle.controller.send(mcu.device.annotation.HeaterProtocol.SetTemp(temp))
                lastCommandResult = getApplication<Application>().getString(R.string.msg_set_temp_sent, temp)
            } catch (e: Exception) {
                lastCommandResult = getApplication<Application>().getString(R.string.msg_error, e.message ?: e.javaClass.simpleName)
            }
        }
    }

    fun queryStatus() {
        viewModelScope.launch {
            val handle = connectionHandle ?: return@launch
            try {
                lastCommandResult = getApplication<Application>().getString(R.string.msg_querying)
                val msg = handle.controller.sendAndWait(
                    command = mcu.device.annotation.HeaterProtocol.QueryStatus,
                    ackMatcher = { it is mcu.device.annotation.HeaterProtocol.TempReport },
                    timeoutMs = 5000,
                    retry = RetryPolicy.few(2),
                )
                if (msg is mcu.device.annotation.HeaterProtocol.TempReport) {
                    heaterStatus = HeaterStatus(msg.currentTemp, msg.targetTemp, msg.isRunning)
                    currentTemp = msg.currentTemp
                    lastCommandResult = getApplication<Application>().getString(R.string.msg_query_result, msg.currentTemp, msg.targetTemp, msg.isRunning)
                }
            } catch (e: Exception) {
                lastCommandResult = getApplication<Application>().getString(R.string.msg_error, e.message ?: e.javaClass.simpleName)
            }
        }
    }

    // ═════════════════════════════════════════════════════════
    //  工具方法
    // ═════════════════════════════════════════════════════════

    /** 安全启动前台服务，兼容 API < 26（此时 Context 没有 startForegroundService） */
    private fun safeStartForegroundService(context: android.content.Context, intent: android.content.Intent) {
        try {
            @Suppress("DEPRECATION")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        } catch (_: NoSuchMethodError) {
            context.startService(intent)
        }
    }

    fun clearLastResult() {
        lastCommandResult = null
    }

    /** 由 UI 层上报连接前置检查失败（如权限被拒绝）。 */
    fun reportConnectionError(message: String) {
        connectionError = message
    }

    // ═════════════════════════════════════════════════════════
    //  OTA 操作
    // ═════════════════════════════════════════════════════════

    fun startOta() {
        viewModelScope.launch {
            val handle = connectionHandle ?: return@launch
            try {
                val otaProtocol = SimpleHeaterOtaProtocol()
                val transport = handle.monitorTransport
                    ?: error(getApplication<Application>().getString(R.string.msg_ota_needs_transport))
                val otaCtrl = DeviceController(
                    transport = transport,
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
                val packetCount = (otaTotalPackets.toIntOrNull() ?: 20).coerceIn(1, 200)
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
    }

    fun cancelOta() {
        otaState = OtaState.IDLE
        otaProgress = OtaProgress.EMPTY
    }
}
