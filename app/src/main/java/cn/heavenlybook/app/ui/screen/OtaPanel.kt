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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import cn.heavenlybook.app.model.ConnectionHandle
import serialport.android.mcu.device.ota.OtaProgress
import serialport.android.mcu.device.ota.OtaState

@Composable
fun OtaPanel(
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
