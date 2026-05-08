package serialport.android.mcu.device.debug

/**
 * 帧分析器 —— 分析二进制帧的结构。
 *
 * ## 使用方式
 *
 * ```
 * val analyzer = FrameAnalyzer()
 * val result = analyzer.analyze(frame, headerSize = 2, lengthSize = 1)
 * println(result)
 * ```
 */
class FrameAnalyzer {

    /**
     * 分析帧结构。
     *
     * @param frame           原始帧字节
     * @param headerSize      帧头字节数
     * @param lengthSize      长度字段字节数
     * @param commandSize     命令字段字节数
     * @param checksumSize    校验字段字节数
     * @return 分析结果文本
     */
    fun analyze(
        frame: ByteArray,
        headerSize: Int = 0,
        lengthSize: Int = 0,
        commandSize: Int = 0,
        checksumSize: Int = 0,
    ): String {
        val sb = StringBuilder()
        var offset = 0

        sb.appendLine("═══ Frame Analysis ═══")
        sb.appendLine("Total: ${frame.size} bytes")
        sb.appendLine()

        if (headerSize > 0 && offset + headerSize <= frame.size) {
            val header = frame.copyOfRange(offset, offset + headerSize)
            sb.appendLine("Header [${headerSize}B]: ${hex(header)}")
            offset += headerSize
        }

        if (lengthSize > 0 && offset + lengthSize <= frame.size) {
            val lenBytes = frame.copyOfRange(offset, offset + lengthSize)
            val lenValue = if (lengthSize == 1) lenBytes[0].toInt() and 0xFF
            else ((lenBytes[0].toInt() and 0xFF) shl 8) or (lenBytes[1].toInt() and 0xFF)
            sb.appendLine("Length [${lengthSize}B]: ${hex(lenBytes)} = $lenValue")
            offset += lengthSize
        }

        if (commandSize > 0 && offset + commandSize <= frame.size) {
            val cmd = frame[offset].toInt() and 0xFF
            sb.appendLine(
                "Command [${commandSize}B]: 0x${
                    cmd.toString(16).padStart(2, '0')
                } ($cmd)"
            )
            offset += commandSize
        }

        val payloadEnd = frame.size - checksumSize
        if (offset < payloadEnd) {
            val payload = frame.copyOfRange(offset, payloadEnd)
            sb.appendLine("Payload [${payload.size}B]: ${hex(payload)}")
            offset = payloadEnd
        }

        if (checksumSize > 0 && offset + checksumSize <= frame.size) {
            val cs = frame.copyOfRange(offset, frame.size)
            sb.appendLine("Checksum [${checksumSize}B]: ${hex(cs)}")
        }

        sb.appendLine()
        sb.appendLine("Raw HEX: ${hex(frame)}")
        sb.appendLine("══════════════════════")

        return sb.toString()
    }

    private fun hex(data: ByteArray): String =
        data.joinToString(" ") { String.format("%02X", it.toInt() and 0xFF) }
}
