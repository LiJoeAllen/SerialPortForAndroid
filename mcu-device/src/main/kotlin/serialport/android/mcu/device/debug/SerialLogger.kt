package serialport.android.mcu.device.debug

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * 串口日志系统 —— 记录所有 TX/RX 数据及解析结果。
 *
 * ## 使用方式
 *
 * ```
 * val logger = SerialLogger()
 *
 * // 记录收发
 * logger.logTx(data, "SetTemp(5f)")
 * logger.logRx(data, "TempReport(current=25.0)")
 *
 * // 观察日志流
 * logger.observe().collect { entry ->
 *     println("[${entry.direction}] ${entry.hex}  ${entry.parsed}")
 * }
 * ```
 */
class SerialLogger(
    private val maxEntries: Int = 1000,
) {
    private val _entries = MutableSharedFlow<LogEntry>(
        replay = maxEntries.coerceAtMost(256),
        extraBufferCapacity = 64,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    /** 日志条目流。 */
    fun observe(): Flow<LogEntry> = _entries.asSharedFlow()

    /** 记录发送数据。 */
    fun logTx(data: ByteArray, parsed: String? = null) {
        _entries.tryEmit(
            LogEntry(
                timestamp = currentTime(),
                direction = Direction.TX,
                hex = data.toHexString(),
                parsed = parsed,
            )
        )
    }

    /** 记录接收数据。 */
    fun logRx(data: ByteArray, parsed: String? = null) {
        _entries.tryEmit(
            LogEntry(
                timestamp = currentTime(),
                direction = Direction.RX,
                hex = data.toHexString(),
                parsed = parsed,
            )
        )
    }

    private fun currentTime(): String {
        val now = java.time.LocalTime.now()
        return String.format(
            "%02d:%02d:%02d.%03d",
            now.hour,
            now.minute,
            now.second,
            now.nano / 1_000_000
        )
    }

    private fun ByteArray.toHexString(): String = joinToString(" ") { byte ->
        String.format("%02X", byte.toInt() and 0xFF)
    }

    // ─── 数据类型 ────────────────────────────────────────────────

    enum class Direction { TX, RX }

    data class LogEntry(
        val timestamp: String,
        val direction: Direction,
        val hex: String,
        val parsed: String?,
    ) {
        val formatted: String
            get() {
                val tag = if (direction == Direction.TX) "→ TX" else "← RX"
                val parseInfo = if (parsed != null) "  // $parsed" else ""
                return "[$timestamp] $tag  $hex$parseInfo"
            }
    }
}
