package serialport.android.mcu.core

/**
 * 编码器 —— 将 [Command] 编码为字节数组。
 *
 * 可与 [Decoder] 分离实现，再组合为完整的 [Protocol]。
 */
interface Encoder {
    fun encode(command: Command): ByteArray
}
