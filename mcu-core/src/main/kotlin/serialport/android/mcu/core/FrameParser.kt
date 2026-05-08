package serialport.android.mcu.core

/**
 * 帧解析器抽象，解决 MCU 通信中最容易忽略的粘包/半包问题。
 *
 * 物理层收到的字节流可能为：
 * ```
 * AA 55 01 02 AA 55 03    ← 粘包：两帧合并在一起
 * AA 55                   ← 半包：一帧被拆成多次读取
 * 01 02
 * ```
 *
 * [feed] 接收字节块，内部缓存不完整数据，返回已完整的帧列表。
 *
 * 使用方式：
 * ```
 * val parser: FrameParser = LengthFrameParser()
 * transport.observe().collect { chunk ->
 *     val frames = parser.feed(chunk)
 *     for (frame in frames) {
 *         val message = protocol.decode(frame)
 *     }
 * }
 * ```
 */
interface FrameParser {

    /**
     * 输入字节数据，输出解析完成的帧列表。
     *
     * @param data 从物理层读取的字节块
     * @return 完整帧的列表，可能为空（数据不足以组成完整帧）
     */
    fun feed(data: ByteArray): List<ByteArray>

    /** 重置内部缓存，丢弃未完成的数据。 */
    fun reset()
}
