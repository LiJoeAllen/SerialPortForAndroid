package cn.heavenlybook.app.ui.screen

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.heavenlybook.app.R
import cn.heavenlybook.app.model.ConnectionHandle
import cn.heavenlybook.app.model.ProtocolType
import cn.heavenlybook.app.model.TransportType
import cn.heavenlybook.app.util.stateColor
import cn.heavenlybook.app.util.stateLabel
import mcu.core.DeviceState

/** 模拟器服务端可选的协议（与 DeviceSimulatorService.BUILTIN_PROTOCOLS 的 key 对应） */
private val SIMULATOR_PROTOCOLS: List<Pair<String, Int>> = listOf(
    "heater" to R.string.protocol_heater,
    "freezer" to R.string.protocol_freezer,
    "jy_m401" to R.string.protocol_jy_m401,
    "m109e" to R.string.protocol_m109e,
    "wt24" to R.string.protocol_wt24,
    "lock36" to R.string.protocol_lock36,
    "midea" to R.string.protocol_midea,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConnectionPanel(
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
    slaveId: String,
    onSlaveIdChange: (String) -> Unit,
    useAutoReconnect: Boolean,
    onUseAutoReconnectChange: (Boolean) -> Unit,
    isConnecting: Boolean,
    connectionError: String?,
    deviceState: DeviceState,
    isConnected: Boolean,
    connectionHandle: ConnectionHandle?,
    serverPort: String,
    onServerPortChange: (String) -> Unit,
    serverProtocol: String,
    onServerProtocolChange: (String) -> Unit,
    isServerRunning: Boolean,
    onToggleServer: () -> Unit,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        stringResource(R.string.conn_device_state),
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
                            text = deviceState.reason.message ?: stringResource(R.string.conn_unknown_error),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(stringResource(R.string.conn_transport_layer), style = MaterialTheme.typography.titleSmall)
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
                            ) { Text(stringResource(t.labelRes), fontSize = 12.sp) }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    when (transportType) {
                        TransportType.SERIAL -> {
                            OutlinedTextField(
                                value = serialPath,
                                onValueChange = onSerialPathChange,
                                label = { Text(stringResource(R.string.conn_serial_path)) },
                                modifier = Modifier.fillMaxWidth(),
                                placeholder = { Text("/dev/ttyS0") })
                            OutlinedTextField(
                                value = serialBaudRate,
                                onValueChange = onSerialBaudRateChange,
                                label = { Text(stringResource(R.string.conn_baud_rate)) },
                                modifier = Modifier.fillMaxWidth(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                placeholder = { Text("9600") })
                        }

                        TransportType.TCP -> {
                            OutlinedTextField(
                                value = tcpHost,
                                onValueChange = onTcpHostChange,
                                label = { Text(stringResource(R.string.conn_tcp_host)) },
                                modifier = Modifier.fillMaxWidth(),
                                placeholder = { Text("127.0.0.1") })
                            OutlinedTextField(
                                value = tcpPort,
                                onValueChange = onTcpPortChange,
                                label = { Text(stringResource(R.string.conn_tcp_port)) },
                                modifier = Modifier.fillMaxWidth(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                placeholder = { Text("8500") })
                        }

                        TransportType.BLE -> {
                            OutlinedTextField(
                                value = bleAddress,
                                onValueChange = onBleAddressChange,
                                label = { Text(stringResource(R.string.conn_ble_address)) },
                                modifier = Modifier.fillMaxWidth(),
                                placeholder = { Text("00:11:22:33:44:55") })
                            OutlinedTextField(
                                value = bleServiceUuid,
                                onValueChange = onBleServiceUuidChange,
                                label = { Text(stringResource(R.string.conn_ble_service_uuid)) },
                                modifier = Modifier.fillMaxWidth(),
                                placeholder = { Text("0000FFE0-...") })
                            OutlinedTextField(
                                value = bleWriteCharUuid,
                                onValueChange = onBleWriteCharUuidChange,
                                label = { Text(stringResource(R.string.conn_ble_char_uuid)) },
                                modifier = Modifier.fillMaxWidth(),
                                placeholder = { Text("0000FFE1-...") })
                        }

                        TransportType.USB -> {
                            OutlinedTextField(
                                value = usbVendorId,
                                onValueChange = onUsbVendorIdChange,
                                label = { Text(stringResource(R.string.conn_usb_vendor_id)) },
                                modifier = Modifier.fillMaxWidth(),
                                placeholder = { Text("0x1A86") })
                            OutlinedTextField(
                                value = usbProductId,
                                onValueChange = onUsbProductIdChange,
                                label = { Text(stringResource(R.string.conn_usb_product_id)) },
                                modifier = Modifier.fillMaxWidth(),
                                placeholder = { Text("0x7523") })
                        }
                    }
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(stringResource(R.string.conn_protocol_layer), style = MaterialTheme.typography.titleSmall)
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
                            ) { Text(stringResource(p.labelRes), fontSize = 12.sp) }
                        }
                    }
                    if (protocolType == ProtocolType.M109E) {
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = slaveId,
                            onValueChange = onSlaveIdChange,
                            label = { Text(stringResource(R.string.conn_slave_id)) },
                            modifier = Modifier.fillMaxWidth(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                        )
                    }
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        stringResource(R.string.conn_local_simulator),
                        style = MaterialTheme.typography.titleSmall
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        stringResource(R.string.conn_local_simulator_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        OutlinedTextField(
                            value = serverPort,
                            onValueChange = onServerPortChange,
                            label = { Text(stringResource(R.string.conn_tcp_port)) },
                            modifier = Modifier.weight(1f),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            enabled = !isServerRunning,
                            placeholder = { Text("8500") },
                        )
                        Spacer(Modifier.width(12.dp))
                        Button(
                            onClick = onToggleServer,
                            enabled = true,
                        ) {
                            Text(stringResource(if (isServerRunning) R.string.conn_stop else R.string.conn_start))
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SIMULATOR_PROTOCOLS.forEach { (key, labelRes) ->
                            FilterChip(
                                selected = serverProtocol == key,
                                onClick = { if (!isServerRunning) onServerProtocolChange(key) },
                                enabled = !isServerRunning,
                                label = { Text(stringResource(labelRes), fontSize = 12.sp) },
                            )
                        }
                    }
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(stringResource(R.string.conn_advanced), style = MaterialTheme.typography.titleSmall)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = useAutoReconnect,
                            onCheckedChange = onUseAutoReconnectChange
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            stringResource(R.string.conn_auto_reconnect),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        }

        item {
            if (connectionError != null) {
                Text(
                    text = stringResource(R.string.conn_connect_failed, connectionError ?: ""),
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
                    Text(stringResource(if (isConnecting) R.string.conn_connecting else R.string.conn_connect))
                }
                OutlinedButton(
                    onClick = onDisconnect,
                    enabled = isConnected,
                    modifier = Modifier.weight(1f)
                ) { Text(stringResource(R.string.conn_disconnect)) }
            }
        }
    }
}
