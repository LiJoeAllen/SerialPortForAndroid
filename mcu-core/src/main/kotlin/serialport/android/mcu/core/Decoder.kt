package serialport.android.mcu.core

/**
 * 解码器 —— 将帧字节数组解码为 [Message]。
 *
 * 可与 [Encoder] 分离实现，再组合为完整的 [Protocol]。
 */
interface Decoder {
    fun decode(frame: ByteArray): Message?
}
