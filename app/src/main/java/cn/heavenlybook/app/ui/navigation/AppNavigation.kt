package cn.heavenlybook.app.ui.navigation

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import cn.heavenlybook.app.R
import cn.heavenlybook.app.model.DemoPage
import cn.heavenlybook.app.model.TransportType
import cn.heavenlybook.app.ui.screen.ConnectionPanel
import cn.heavenlybook.app.ui.screen.DebugPanel
import cn.heavenlybook.app.ui.screen.HeaterPanel
import cn.heavenlybook.app.ui.screen.MonitorPanel
import cn.heavenlybook.app.ui.screen.OtaPanel
import cn.heavenlybook.app.util.BlePermissions
import cn.heavenlybook.app.viewmodel.MainViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppNavigation(viewModel: MainViewModel = viewModel()) {
    var currentPage by remember { mutableStateOf(DemoPage.CONNECTION) }

    val hexStats by viewModel.hexMonitor.stats.collectAsState()

    val context = LocalContext.current
    // BLE 连接前申请 BLUETOOTH_CONNECT（Android 12+），授权后再发起连接
    val blePermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        if (grants.values.all { it }) {
            viewModel.connect()
        } else {
            viewModel.reportConnectionError(context.getString(R.string.msg_ble_permission_required))
        }
    }

    LaunchedEffect(currentPage) {
        if (currentPage != DemoPage.HEATER) viewModel.clearLastResult()
    }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(stringResource(R.string.app_title), fontWeight = FontWeight.Bold) },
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
                        label = { Text(stringResource(page.labelRes), fontSize = 11.sp) },
                    )
                }
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (currentPage) {
                DemoPage.CONNECTION -> ConnectionPanel(
                    transportType = viewModel.transportType,
                    onTransportTypeChange = { viewModel.transportType = it },
                    protocolType = viewModel.protocolType,
                    onProtocolTypeChange = { viewModel.protocolType = it },
                    serialPath = viewModel.serialPath,
                    onSerialPathChange = { viewModel.serialPath = it },
                    serialBaudRate = viewModel.serialBaudRate,
                    onSerialBaudRateChange = { viewModel.serialBaudRate = it },
                    tcpHost = viewModel.tcpHost,
                    onTcpHostChange = { viewModel.tcpHost = it },
                    tcpPort = viewModel.tcpPort,
                    onTcpPortChange = { viewModel.tcpPort = it },
                    bleAddress = viewModel.bleAddress,
                    onBleAddressChange = { viewModel.bleAddress = it },
                    bleServiceUuid = viewModel.bleServiceUuid,
                    onBleServiceUuidChange = { viewModel.bleServiceUuid = it },
                    bleWriteCharUuid = viewModel.bleWriteCharUuid,
                    onBleWriteCharUuidChange = { viewModel.bleWriteCharUuid = it },
                    usbVendorId = viewModel.usbVendorId,
                    onUsbVendorIdChange = { viewModel.usbVendorId = it },
                    usbProductId = viewModel.usbProductId,
                    onUsbProductIdChange = { viewModel.usbProductId = it },
                    slaveId = viewModel.slaveId,
                    onSlaveIdChange = { viewModel.slaveId = it },
                    useAutoReconnect = viewModel.useAutoReconnect,
                    onUseAutoReconnectChange = { viewModel.useAutoReconnect = it },
                    isConnecting = viewModel.isConnecting,
                    connectionError = viewModel.connectionError,
                    deviceState = viewModel.deviceState,
                    isConnected = viewModel.isConnected,
                    connectionHandle = viewModel.connectionHandle,
                    serverPort = viewModel.serverPort,
                    onServerPortChange = { viewModel.serverPort = it },
                    serverProtocol = viewModel.serverProtocol,
                    onServerProtocolChange = { viewModel.serverProtocol = it },
                    isServerRunning = viewModel.isServerRunning,
                    onToggleServer = { viewModel.toggleServer() },
                    onConnect = {
                        if (viewModel.transportType == TransportType.BLE &&
                            !BlePermissions.allGranted(context)
                        ) {
                            blePermissionLauncher.launch(BlePermissions.required())
                        } else {
                            viewModel.connect()
                        }
                    },
                    onDisconnect = { viewModel.disconnect() },
                )

                DemoPage.HEATER -> HeaterPanel(
                    connectionHandle = viewModel.connectionHandle,
                    targetTemp = viewModel.targetTemp,
                    onTargetTempChange = { viewModel.targetTemp = it },
                    currentTemp = viewModel.currentTemp,
                    heaterStatus = viewModel.heaterStatus,
                    lastCommandResult = viewModel.lastCommandResult,
                    onSetTemp = { viewModel.setTargetTemp() },
                    onQueryStatus = { viewModel.queryStatus() },
                    onClearResult = { viewModel.clearLastResult() },
                )

                DemoPage.MONITOR -> MonitorPanel(
                    hexStats = hexStats,
                    hexMonitor = viewModel.hexMonitor,
                )

                DemoPage.DEBUG -> DebugPanel(
                    logEntries = viewModel.logEntries,
                    frameAnalyzer = viewModel.frameAnalyzer,
                )

                DemoPage.OTA -> OtaPanel(
                    connectionHandle = viewModel.connectionHandle,
                    otaState = viewModel.otaState,
                    otaProgress = viewModel.otaProgress,
                    otaTotalPackets = viewModel.otaTotalPackets,
                    onOtaTotalPacketsChange = { viewModel.otaTotalPackets = it },
                    onStartOta = { viewModel.startOta() },
                    onCancelOta = { viewModel.cancelOta() },
                )
            }
        }
    }
}
