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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import cn.heavenlybook.app.model.ConnectionHandle
import mcu.core.HeaterStatus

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
                Text(stringResource(R.string.heater_title), style = MaterialTheme.typography.titleSmall)
                Text(
                    stringResource(R.string.heater_subtitle),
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
                Text(stringResource(R.string.heater_current_temp), style = MaterialTheme.typography.labelLarge)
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
                Text(stringResource(R.string.heater_set_temp), style = MaterialTheme.typography.titleSmall)
                Text(
                    stringResource(R.string.heater_set_temp_hint),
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
                        label = { Text(stringResource(R.string.heater_unit_celsius)) },
                        modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                    )
                    Button(onClick = onSetTemp, enabled = connected) { Text(stringResource(R.string.heater_send_set)) }
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(stringResource(R.string.heater_query_title), style = MaterialTheme.typography.titleSmall)
                Text(
                    stringResource(R.string.heater_query_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Button(onClick = onQueryStatus, enabled = connected) { Text(stringResource(R.string.heater_query)) }
                heaterStatus?.let { s ->
                    Spacer(Modifier.height(12.dp)); HorizontalDivider(); Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.heater_status_current, s.currentTemp)); Text(stringResource(R.string.heater_status_target, s.targetTemp))
                    Text(stringResource(R.string.heater_status_running, if (s.isRunning) "✅" else "❌")); Text(stringResource(R.string.heater_status_error_code, s.errorCode))
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(stringResource(R.string.heater_observe_title), style = MaterialTheme.typography.titleSmall)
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
                    TextButton(onClick = onClearResult) { Text(stringResource(R.string.heater_clear)) }
                }
            }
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
