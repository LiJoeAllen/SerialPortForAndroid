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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.heavenlybook.app.ui.component.StatItem
import kotlinx.coroutines.runBlocking
import mcu.device.debug.HexMonitor

@Composable
fun MonitorPanel(
    hexStats: HexMonitor.MonitorStats,
    hexMonitor: HexMonitor,
) {
    val hexEntries = remember { mutableStateListOf<HexMonitor.HexEntry>() }
    LaunchedEffect(Unit) {
        hexMonitor.recentEntries.collect { hexEntries.add(it) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(stringResource(R.string.monitor_rate_title), style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    StatItem(stringResource(R.string.monitor_tx), "${String.format("%.1f", hexStats.txBps)} B/s")
                    StatItem(stringResource(R.string.monitor_rx), "${String.format("%.1f", hexStats.rxBps)} B/s")
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    StatItem(stringResource(R.string.monitor_tx_total), "${hexStats.txBytes} B")
                    StatItem(stringResource(R.string.monitor_rx_total), "${hexStats.rxBytes} B")
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    StatItem(stringResource(R.string.monitor_tx_count), "${hexStats.txCount}")
                    StatItem(stringResource(R.string.monitor_rx_count), "${hexStats.rxCount}")
                    StatItem(stringResource(R.string.monitor_errors), "${hexStats.errorCount}")
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    StatItem(stringResource(R.string.monitor_tx_rate), "${String.format("%.2f", hexStats.txKbps)} Kbps")
                    StatItem(stringResource(R.string.monitor_rx_rate), "${String.format("%.2f", hexStats.rxKbps)} Kbps")
                }
            }
        }

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.monitor_hex_stream), style = MaterialTheme.typography.titleSmall)
                    TextButton(onClick = { runBlocking { hexMonitor.reset() } }) {
                        Text(stringResource(R.string.monitor_reset))
                    }
                }
                Spacer(Modifier.height(8.dp))
                if (hexEntries.isEmpty()) {
                    Text(
                        stringResource(R.string.monitor_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    val listState = rememberLazyListState()
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        items(hexEntries.reversed().take(64)) { entry ->
                            val tag =
                                if (entry.direction == HexMonitor.Direction.TX) stringResource(R.string.monitor_tx) else stringResource(R.string.monitor_rx)
                            val color =
                                if (entry.direction == HexMonitor.Direction.TX) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary
                            Column {
                                Text(
                                    "$tag  [${entry.length}B]  ${entry.hex}",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    color = color
                                )
                                if (entry.parsed != null) {
                                    Text(
                                        "     // ${entry.parsed}",
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
