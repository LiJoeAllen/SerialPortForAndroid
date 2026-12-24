package mcu.protocol

import mcu.core.FrameParser

/**
 * 定长帧解析器。
 *
 * 帧格式：每帧固定 [frameLength] 字节。
 * 适用场景：协议帧长度固定（如某些温控器协议）。
 *
 * 例：帧长 = 8 字节
 * ```
 * AA 55 01 02 03 04 05 06  ← 完整帧
 * AA 55 01                ← 半包，等待更多数据
 * ```
 */
class FixedLengthFrameParser(
    private val frameLength: Int,
) : FrameParser {
    private val buffer = mutableListOf<Byte>()

    init {
        require(frameLength > 0) { "frameLength must be positive" }
    }

    override fun feed(data: ByteArray): List<ByteArray> {
        buffer.addAll(data.toList())
        val frames = mutableListOf<ByteArray>()
        while (buffer.size >= frameLength) {
            frames.add(buffer.take(frameLength).toByteArray())
            repeat(frameLength) { buffer.removeFirst() }
        }
        return frames
    }

    override fun reset() {
        buffer.clear()
    }
}

/**
 * 长度前缀帧解析器。
 *
 * 帧格式：[长度字节...] [负载...]
 * 先从数据中解析长度字段，再等待对应数量的负载字节。
 *
 * @param lengthFieldOffset  长度字段在帧内的偏移
 * @param lengthFieldSize    长度字段所占字节数 (1 或 2)
 * @param lengthIncludesSelf 长度值是否包含自身和/或偏移字段
 * @param minFrameSize       最小帧长度（含长度字段自身）
 * @param trailingBytes      长度字段之后、未被长度值计入的尾部字节数
 *                           （典型为 CRC；总帧长 = 偏移 + 长度字段 + 长度值 + 尾部字节）
 */
class LengthFrameParser(
    private val lengthFieldOffset: Int = 0,
    private val lengthFieldSize: Int = 1,
    private val lengthIncludesSelf: Boolean = false,
    private val minFrameSize: Int = 3,
    private val trailingBytes: Int = 0,
) : FrameParser {
    private val buffer = mutableListOf<Byte>()

    init {
        require(lengthFieldSize == 1 || lengthFieldSize == 2) { "lengthFieldSize must be 1 or 2" }
        require(minFrameSize >= lengthFieldOffset + lengthFieldSize) { "minFrameSize too small" }
        require(trailingBytes >= 0) { "trailingBytes must be >= 0" }
    }

    override fun feed(data: ByteArray): List<ByteArray> {
        buffer.addAll(data.toList())
        val frames = mutableListOf<ByteArray>()
        while (true) {
            if (buffer.size < minFrameSize) break

            val payloadLen = readLength()
            val totalLen = if (lengthIncludesSelf) payloadLen + trailingBytes
            else lengthFieldOffset + lengthFieldSize + payloadLen + trailingBytes

            if (buffer.size < totalLen) break

            frames.add(buffer.take(totalLen).toByteArray())
            repeat(totalLen) { buffer.removeFirst() }
        }
        return frames
    }

    private fun readLength(): Int {
        return if (lengthFieldSize == 1) {
            buffer[lengthFieldOffset].toInt() and 0xFF
        } else {
            val hi = buffer[lengthFieldOffset].toInt() and 0xFF
            val lo = buffer[lengthFieldOffset + 1].toInt() and 0xFF
            (hi shl 8) or lo
        }
    }

    override fun reset() {
        buffer.clear()
    }
}

/**
 * 头尾标记帧解析器。
 *
 * 帧格式：[header] [负载...] [tail]
 * 在字节流中查找起始标记和结束标记来分帧。
 *
 * 适用场景：协议有固定帧头和帧尾（如某些自研协议 0xAA55 ... 0x0D0A）。
 *
 * @param header 帧头字节序列
 * @param tail   帧尾字节序列（可为空，此时靠超时或最小长度分帧）
 * @param includeHeader 帧中是否包含帧头
 * @param includeTail   帧中是否包含帧尾
 * @param maxFrameSize  最大帧长度（防止异常数据导致 OOM，默认 4096）
 */
class HeaderTailFrameParser(
    private val header: ByteArray,
    private val tail: ByteArray? = null,
    private val includeHeader: Boolean = true,
    private val includeTail: Boolean = true,
    private val maxFrameSize: Int = 4096,
) : FrameParser {
    private val buffer = mutableListOf<Byte>()

    init {
        require(header.isNotEmpty()) { "header must not be empty" }
        require(maxFrameSize > 0) { "maxFrameSize must be positive" }
    }

    override fun feed(data: ByteArray): List<ByteArray> {
        buffer.addAll(data.toList())
        val frames = mutableListOf<ByteArray>()

        while (true) {
            val headerStart = indexOf(header)
            if (headerStart < 0) {
                // 丢弃超出最大帧长度的无用数据
                if (buffer.size > maxFrameSize) buffer.clear()
                break
            }

            // 丢弃帧头之前的数据
            repeat(headerStart) { buffer.removeFirst() }

            if (tail != null) {
                // 查找帧尾
                val searchFrom = header.size // 至少需要帧头之后的字节
                val tailStart = indexOf(tail, searchFrom)
                if (tailStart < 0) {
                    if (buffer.size > maxFrameSize) {
                        // 未在有效范围内找到帧尾，丢弃并尝试重新同步
                        buffer.removeFirst()
                        continue
                    }
                    break
                }

                val frameEnd = tailStart + tail.size
                val frameStart = if (includeHeader) 0 else header.size
                val frameEndExcl = if (includeTail) frameEnd else frameEnd - tail.size

                val frame = buffer.subList(frameStart, frameEndExcl).toByteArray()
                repeat(frameEnd) { buffer.removeFirst() }
                frames.add(frame)
            } else {
                // 无帧尾时无法分帧，需配合 LengthFrameParser
                break
            }
        }

        return frames
    }

    private fun indexOf(pattern: ByteArray, startIndex: Int = 0): Int {
        if (pattern.isEmpty() || startIndex >= buffer.size) return -1
        outer@ for (i in startIndex..buffer.size - pattern.size) {
            for (j in pattern.indices) {
                if (buffer[i + j] != pattern[j]) continue@outer
            }
            return i
        }
        return -1
    }

    override fun reset() {
        buffer.clear()
    }
}
