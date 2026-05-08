package serialport.android.mcu.protocol

import serialport.android.mcu.core.Checksum
import serialport.android.mcu.core.Command
import serialport.android.mcu.core.Message
import serialport.android.mcu.core.Protocol

/**
 * 通用简单帧协议。
 *
 * 帧格式：
 * ```
 * [HEADER] [LENGTH] [COMMAND] [PAYLOAD...] [CHECKSUM]
 * ```
 *
 * 适用于大多数自定义 MCU 协议。
 * 可配置帧头、长度字段位置、校验算法等。
 *
 * 使用时需继承此类，实现 [encodeCommand] 和 [decodeMessage]：
 * ```
 * class HeaterProtocol : SimpleFrameProtocol(
 *     header = byteArrayOf(0xAA.toByte(), 0x55.toByte()),
 *     checksum = Crc16Modbus(),
 * ) {
 *     override fun encodeCommand(command: Command): ProtocolPayload = when (command) {
 *         is SetTemp -> ProtocolPayload(0x01, command.value.toByteArray())
 *         else -> error("unsupported: $command")
 *     }
 *     override fun decodeMessage(cmd: Int, payload: ByteArray): Message? = when (cmd) {
 *         0x02 -> TempReport(/* parse payload */)
 *         else -> null
 *     }
 * }
 * ```
 *
 * @param header     帧头（固定字节序列）
 * @param headerSize 帧头字节数
 * @param lengthSize 长度字段字节数 (1 或 2)
 * @param lengthIncludesHeader 长度值是否包含帧头
 * @param checksum   校验算法（null 表示无校验）
 * @param checksumCoverage 校验范围，默认仅覆盖命令+负载
 */
open class SimpleFrameProtocol(
    private val header: ByteArray = byteArrayOf(0xAA.toByte(), 0x55.toByte()),
    private val headerSize: Int = header.size,
    private val lengthSize: Int = 1,
    private val lengthIncludesHeader: Boolean = false,
    private val checksum: Checksum? = null,
    private val checksumCoverage: ChecksumCoverage = ChecksumCoverage.PAYLOAD_COMMAND,
) : Protocol {

    init {
        require(headerSize >= 0) { "headerSize must be >= 0" }
        require(lengthSize == 1 || lengthSize == 2) { "lengthSize must be 1 or 2" }
    }

    /** 编码：业务命令 → 协议帧字节数组 */
    override fun encode(command: Command): ByteArray {
        val (cmdId, payload) = encodeCommand(command)
        val payloadBytes = payload ?: byteArrayOf()
        val headerBytes = header.take(headerSize).toByteArray()

        // 长度字段
        val bodyLen = 1 + payloadBytes.size // command(1) + payload
        val lengthValue = if (lengthIncludesHeader) headerSize + lengthSize + bodyLen else bodyLen
        val lengthBytes = if (lengthSize == 1) {
            byteArrayOf(lengthValue.toByte())
        } else {
            byteArrayOf((lengthValue shr 8).toByte(), lengthValue.toByte())
        }

        // 命令 + 负载
        val body = byteArrayOf(cmdId.toByte()) + payloadBytes

        // 校验范围
        val checksumTarget = when (checksumCoverage) {
            ChecksumCoverage.PAYLOAD_COMMAND -> body
            ChecksumCoverage.ALL -> headerBytes + lengthBytes + body
            ChecksumCoverage.PAYLOAD_ONLY -> payloadBytes
        }
        val cs = checksum?.calculate(checksumTarget) ?: byteArrayOf()

        return headerBytes + lengthBytes + body + cs
    }

    /** 解码：完整协议帧 → 业务消息 */
    override fun decode(frame: ByteArray): Message? {
        var offset = 0

        // 跳过帧头
        if (headerSize > 0) {
            if (frame.size < headerSize) return null
            for (i in 0 until headerSize) {
                if (frame[offset + i] != header[i]) return null
            }
            offset += headerSize
        }

        // 长度字段
        val lengthValue = if (lengthSize == 1) {
            frame[offset].toInt() and 0xFF
        } else {
            val hi = frame[offset].toInt() and 0xFF
            val lo = frame[offset + 1].toInt() and 0xFF
            (hi shl 8) or lo
        }
        offset += lengthSize

        // 校验 CRC
        if (checksum != null) {
            val expectedCs = checksum.calculate(
                when (checksumCoverage) {
                    ChecksumCoverage.PAYLOAD_COMMAND -> frame.copyOfRange(
                        offset,
                        frame.size - checksum.calculate(byteArrayOf()).size
                    )

                    ChecksumCoverage.ALL -> frame.copyOfRange(
                        0,
                        frame.size - checksum.calculate(byteArrayOf()).size
                    )

                    ChecksumCoverage.PAYLOAD_ONLY -> {
                        val cmdLen = 1
                        val payloadLen =
                            if (lengthIncludesHeader) lengthValue - headerSize - lengthSize - cmdLen
                            else lengthValue - cmdLen
                        frame.copyOfRange(offset + cmdLen, offset + cmdLen + payloadLen)
                    }
                }
            )
            val csSize = expectedCs.size
            val actualCs = frame.copyOfRange(frame.size - csSize, frame.size)
            if (!expectedCs.contentEquals(actualCs)) return null
        }

        // 命令
        val cmd = frame[offset].toInt() and 0xFF
        offset += 1

        // 负载
        val payloadLen = if (lengthIncludesHeader) {
            lengthValue - headerSize - lengthSize - 1
        } else {
            lengthValue - 1
        }
        val payload = if (payloadLen > 0) {
            frame.copyOfRange(offset, offset + payloadLen)
        } else byteArrayOf()

        return decodeMessage(cmd, payload)
    }

    // ---- 子类实现 ----

    /** 将业务命令编码为协议命令 ID + 负载 */
    protected open fun encodeCommand(command: Command): ProtocolPayload {
        throw UnsupportedOperationException("encodeCommand not implemented")
    }

    /** 将协议命令 ID + 负载解码为业务消息 */
    protected open fun decodeMessage(cmd: Int, payload: ByteArray): Message? = null

    /** 编码结果：命令 ID + 负载字节 */
    data class ProtocolPayload(
        val commandId: Int,
        val payload: ByteArray? = null,
    )
}

/** 校验范围 */
enum class ChecksumCoverage {
    /** 仅校验命令+负载（最常见） */
    PAYLOAD_COMMAND,

    /** 校验整帧（含帧头、长度） */
    ALL,

    /** 仅校验负载 */
    PAYLOAD_ONLY,
}
