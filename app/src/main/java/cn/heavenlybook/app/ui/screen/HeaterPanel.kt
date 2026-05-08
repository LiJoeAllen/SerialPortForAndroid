package cn.heavenlybook.app.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import cn.heavenlybook.app.model.ConnectionHandle
import serialport.android.mcu.core.HeaterStatus

@Composable
fun HeaterPanel(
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

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("实时温度观测（Flow 自动订阅）", style = MaterialTheme.typography.titleSmall)
                Text(
                    "controller.messages.filterIsInstance<TempReport>().map { it.currentTemp }",
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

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
