package cn.heavenlybook.app.ui.screen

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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.heavenlybook.app.model.ConnectionHandle
import cn.heavenlybook.app.model.ProtocolType
import cn.heavenlybook.app.model.TransportType
import cn.heavenlybook.app.util.stateColor
import cn.heavenlybook.app.util.stateLabel
import mcu.core.DeviceState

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
    modbusSlaveId: String,
    onModbusSlaveIdChange: (String) -> Unit,
    useAutoReconnect: Boolean,
    onUseAutoReconnectChange: (Boolean) -> Unit,
    isConnecting: Boolean,
    connectionError: String?,
    deviceState: DeviceState,
    isConnected: Boolean,
    connectionHandle: ConnectionHandle?,
    serverPort: String,
    onServerPortChange: (String) -> Unit,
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
                        "设备状态 · 已连接",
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
                                placeholder = { Text("127.0.0.1") })
                            OutlinedTextField(
                                value = tcpPort,
                                onValueChange = onTcpPortChange,
                                label = { Text("端口") },
                                modifier = Modifier.fillMaxWidth(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                placeholder = { Text("8500") })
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

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        "本机模拟器服务端",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "在手机上模拟 MCU 设备，App 通过 localhost 连接测试",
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
                            label = { Text("端口") },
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
                            Text(if (isServerRunning) "停止" else "启动")
                        }
                    }
                }
            }
        }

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
