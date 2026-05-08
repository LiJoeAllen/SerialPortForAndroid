package cn.heavenlybook.app.viewmodel

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import cn.heavenlybook.app.model.ConnectionHandle
import cn.heavenlybook.app.model.ProtocolType
import cn.heavenlybook.app.model.TransportType
import cn.heavenlybook.app.util.createConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import serialport.android.mcu.core.DeviceState
import serialport.android.mcu.core.HeaterStatus
import serialport.android.mcu.device.DeviceController
import serialport.android.mcu.device.RetryPolicy
import serialport.android.mcu.device.debug.FrameAnalyzer
import serialport.android.mcu.device.debug.HexMonitor
import serialport.android.mcu.device.debug.SerialLogger
import serialport.android.mcu.device.ota.FirmwareInfo
import serialport.android.mcu.device.ota.OtaManager
import serialport.android.mcu.device.ota.OtaProgress
import serialport.android.mcu.device.ota.OtaState
import serialport.android.mcu.device.ota.SimpleHeaterOtaFrameProtocol
import serialport.android.mcu.device.ota.SimpleHeaterOtaProtocol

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
    var tcpHost by mutableStateOf("192.168.1.100")
    var tcpPort by mutableStateOf("502")
    var bleAddress by mutableStateOf("00:11:22:33:44:55")
    var bleServiceUuid by mutableStateOf("0000FFE0-0000-1000-8000-00805F9B34FB")
    var bleWriteCharUuid by mutableStateOf("0000FFE1-0000-1000-8000-00805F9B34FB")
    var usbVendorId by mutableStateOf("0x1A86")
    var usbProductId by mutableStateOf("0x7523")
    var modbusSlaveId by mutableStateOf("1")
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

    init {
        viewModelScope.launch(Dispatchers.IO) {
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
                handle.heater.setTemp(temp)
                lastCommandResult = "✅ 设置温度 ${temp}°C 已发送"
            } catch (e: Exception) {
                lastCommandResult = "❌ ${e.message}"
            }
        }
    }

    fun queryStatus() {
        viewModelScope.launch {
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
    }

    fun clearLastResult() {
        lastCommandResult = null
    }

    // ═════════════════════════════════════════════════════════
    //  OTA 操作
    // ═════════════════════════════════════════════════════════

    fun startOta() {
        viewModelScope.launch {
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
