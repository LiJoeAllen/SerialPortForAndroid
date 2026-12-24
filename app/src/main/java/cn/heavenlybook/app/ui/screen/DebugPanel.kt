package cn.heavenlybook.app.ui.screen

import cn.heavenlybook.app.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import mcu.device.debug.FrameAnalyzer
import mcu.device.debug.SerialLogger

@Composable
fun DebugPanel(
    logEntries: List<SerialLogger.LogEntry>,
    frameAnalyzer: FrameAnalyzer,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(stringResource(R.string.debug_log_title), style = MaterialTheme.typography.titleSmall)
                Text(
                    stringResource(R.string.debug_log_format),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                if (logEntries.isEmpty()) {
                    Text(
                        stringResource(R.string.debug_log_empty),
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
                                    SerialLogger.Direction.TX -> MaterialTheme.colorScheme.primary
                                    SerialLogger.Direction.RX -> MaterialTheme.colorScheme.tertiary
                                }
                            )
                        }
                    }
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(stringResource(R.string.debug_frame_title), style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(8.dp))
                var analyzeHex by remember { mutableStateOf("") }
                var analyzeResult by remember { mutableStateOf<String?>(null) }
                val invalidHexMessage = stringResource(R.string.debug_hex_invalid)
                OutlinedTextField(
                    value = analyzeHex,
                    onValueChange = { analyzeHex = it },
                    label = { Text(stringResource(R.string.debug_hex_input)) },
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
                        analyzeResult = invalidHexMessage
                    }
                }, enabled = analyzeHex.isNotBlank()) { Text(stringResource(R.string.debug_analyze)) }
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
