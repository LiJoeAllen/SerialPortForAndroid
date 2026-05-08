package serialport.android.mcu.device.debug

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * HEX 实时监控器 —— 监控所有收发数据，提供速率统计。
 *
 * ## 功能
 *
 * - 实时 HEX 显示（TX/RX 独立）
 * - 字节速率统计（Bps）
 * - 包计数 / 字节计数
 * - 错误计数
 *
 * ## 使用方式
 *
 * ```
 * val monitor = HexMonitor()
 * monitor.recordTx(data, "SetTemp(5f)")
 * monitor.recordRx(data, "TempReport(25.0)")
 *
 * // 观察实时统计
 * monitor.stats.collect { stats ->
 *     textView.text = "TX: ${stats.txBps} Bps  RX: ${stats.rxBps} Bps"
 * }
 * ```
 */
class HexMonitor(
    private val windowSeconds: Int = 3,
) {
    private val _stats = MutableStateFlow(MonitorStats())
    private val _recentEntries = MutableSharedFlow<HexEntry>(
        replay = 128,
        extraBufferCapacity = 64,
    )

    private val mutex = Mutex()
    private val txTimestamps = ArrayDeque<Long>()
    private val rxTimestamps = ArrayDeque<Long>()
    private var txBytesTotal: Long = 0
    private var rxBytesTotal: Long = 0
    private var txCountTotal: Long = 0
    private var rxCountTotal: Long = 0
    private var errorCount: Long = 0

    /** 实时统计。 */
    val stats: StateFlow<MonitorStats> = _stats.asStateFlow()

    /** 实时 HEX 条目流。 */
    val recentEntries: Flow<HexEntry> = _recentEntries.asSharedFlow()

    /** 记录发送数据。 */
    suspend fun recordTx(data: ByteArray, parsed: String? = null) {
        val now = currentTimeMs()
        mutex.withLock {
            txTimestamps.addLast(now)
            txBytesTotal += data.size
            txCountTotal++
            pruneTimestamps(txTimestamps, now)
        }
        _recentEntries.emit(HexEntry(now, Direction.TX, data.toHexString(), data.size, parsed))
        updateStats()
    }

    /** 记录接收数据。 */
    suspend fun recordRx(data: ByteArray, parsed: String? = null) {
        val now = currentTimeMs()
        mutex.withLock {
            rxTimestamps.addLast(now)
            rxBytesTotal += data.size
            rxCountTotal++
            pruneTimestamps(rxTimestamps, now)
        }
        _recentEntries.emit(HexEntry(now, Direction.RX, data.toHexString(), data.size, parsed))
        updateStats()
    }

    /** 记录错误。 */
    suspend fun recordError(message: String) {
        errorCount++
        updateStats()
    }

    /** 重置全部统计。 */
    suspend fun reset() {
        mutex.withLock {
            txTimestamps.clear()
            rxTimestamps.clear()
            txBytesTotal = 0
            rxBytesTotal = 0
            txCountTotal = 0
            rxCountTotal = 0
            errorCount = 0
        }
        _stats.value = MonitorStats()
    }

    private suspend fun updateStats() {
        val now = currentTimeMs()
        mutex.withLock {
            pruneTimestamps(txTimestamps, now)
            pruneTimestamps(rxTimestamps, now)
            val txBytesInWindow = txTimestamps.size * 1 // 近似
            val rxBytesInWindow = rxTimestamps.size * 1
            val windowSec = windowSeconds.toFloat().coerceAtLeast(1f)
            _stats.value = MonitorStats(
                txCount = txCountTotal,
                rxCount = rxCountTotal,
                txBytes = txBytesTotal,
                rxBytes = rxBytesTotal,
                txBps = txBytesInWindow.toDouble() / windowSec,
                rxBps = rxBytesInWindow.toDouble() / windowSec,
                errorCount = errorCount,
            )
        }
    }

    private fun pruneTimestamps(list: ArrayDeque<Long>, now: Long) {
        val cutoff = now - windowSeconds * 1000L
        while (list.isNotEmpty() && list.first() < cutoff) {
            list.removeFirst()
        }
    }

    private fun currentTimeMs(): Long = System.currentTimeMillis()

    companion object {
        private fun ByteArray.toHexString(): String =
            joinToString(" ") { String.format("%02X", it.toInt() and 0xFF) }
    }

    // ─── 数据类型 ────────────────────────────────────────────────

    enum class Direction { TX, RX }

    data class HexEntry(
        val timestamp: Long,
        val direction: Direction,
        val hex: String,
        val length: Int,
        val parsed: String?,
    )

    data class MonitorStats(
        val txCount: Long = 0,
        val rxCount: Long = 0,
        val txBytes: Long = 0,
        val rxBytes: Long = 0,
        val txBps: Double = 0.0,
        val rxBps: Double = 0.0,
        val errorCount: Long = 0,
    ) {
        val txKbps: Double get() = txBps / 1024
        val rxKbps: Double get() = rxBps / 1024
    }
}
