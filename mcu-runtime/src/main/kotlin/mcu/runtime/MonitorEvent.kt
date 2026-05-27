package mcu.runtime

import mcu.core.Message
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 数据监控事件 —— 记录每一次收发操作的详细信息。
 *
 * 通过 [McuConnection.events] 流获取，可用于 UI 实时显示或调试日志。
 *
 * ## 事件类型
 *
 * - [Tx]：发送的原始字节 + 解析后的命令名称
 * - [Rx]：接收的原始字节 + 解析后的消息对象
 * - [Error]：收发过程中发生的异常
 */
sealed class MonitorEvent {

    /** 事件发生时间（HH:mm:ss.SSS） */
    abstract val timestamp: String

    /** 原始字节的十六进制字符串 */
    abstract val hex: String

    /** 解析后的可读描述 */
    abstract val parsed: String

    /** 方向标记 */
    abstract val direction: String

    /**
     * 发送事件。
     * @param data    发送的原始字节
     * @param parsed  命令的可读描述
     */
    data class Tx(
        override val timestamp: String = now(),
        override val hex: String,
        override val parsed: String,
    ) : MonitorEvent() {
        override val direction: String get() = "→ TX"
    }

    /**
     * 接收事件。
     * @param data    接收的原始字节
     * @param message 解码后的消息对象（可能为 null）
     * @param parsed  消息的可读描述
     */
    data class Rx(
        override val timestamp: String = now(),
        override val hex: String,
        val message: Message?,
        override val parsed: String,
    ) : MonitorEvent() {
        override val direction: String get() = "← RX"
    }

    /**
     * 错误事件。
     * @param error 异常对象
     */
    data class Error(
        override val timestamp: String = now(),
        override val hex: String = "",
        override val parsed: String,
        val error: Throwable,
    ) : MonitorEvent() {
        override val direction: String get() = "✗ ERR"
    }

    companion object {
        private val dateFormat by lazy {
            SimpleDateFormat("HH:mm:ss.SSS", Locale.getDefault())
        }
        private fun now(): String = dateFormat.format(Date())
    }
}

/** ByteArray 转十六进制字符串 */
internal fun ByteArray.toHex(): String = joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }
