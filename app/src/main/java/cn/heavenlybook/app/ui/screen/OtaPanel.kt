package cn.heavenlybook.app.ui.screen

import cn.heavenlybook.app.R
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import cn.heavenlybook.app.model.ConnectionHandle
import mcu.device.ota.OtaProgress
import mcu.device.ota.OtaState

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
                Text(stringResource(R.string.ota_title), style = MaterialTheme.typography.titleSmall)
                Text(
                    stringResource(R.string.ota_flow),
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
                Text(stringResource(R.string.ota_config), style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = otaTotalPackets,
                    onValueChange = onOtaTotalPacketsChange,
                    label = { Text(stringResource(R.string.ota_sim_packets)) },
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    enabled = !isRunning
                )
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            val (stateText, stateColor2) = when (otaState) {
                OtaState.IDLE -> stringResource(R.string.ota_state_idle) to MaterialTheme.colorScheme.onSurface
                OtaState.ENTERING -> stringResource(R.string.ota_state_entering) to MaterialTheme.colorScheme.tertiary
                OtaState.TRANSFERRING -> stringResource(R.string.ota_state_transferring) to MaterialTheme.colorScheme.secondary
                OtaState.VERIFYING -> stringResource(R.string.ota_state_verifying) to MaterialTheme.colorScheme.secondary
                OtaState.REBOOTING -> stringResource(R.string.ota_state_rebooting) to MaterialTheme.colorScheme.secondary
                OtaState.COMPLETED -> stringResource(R.string.ota_state_completed) to MaterialTheme.colorScheme.primary
                OtaState.FAILED -> stringResource(R.string.ota_state_failed, otaProgress.error?.message ?: stringResource(R.string.ota_unknown)) to MaterialTheme.colorScheme.error
            }
            Column(modifier = Modifier.padding(16.dp)) {
                Text(stringResource(R.string.ota_progress), style = MaterialTheme.typography.titleSmall)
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
                            stringResource(R.string.ota_packets, otaProgress.currentPacket, otaProgress.totalPackets),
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
            ) { Text(stringResource(R.string.ota_start)) }
            OutlinedButton(
                onClick = onCancelOta,
                enabled = isRunning,
                modifier = Modifier.weight(1f)
            ) { Text(stringResource(R.string.ota_cancel)) }
        }

        if (!connected) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Text(
                    stringResource(R.string.device_not_connected),
                    modifier = Modifier.padding(16.dp),
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}
