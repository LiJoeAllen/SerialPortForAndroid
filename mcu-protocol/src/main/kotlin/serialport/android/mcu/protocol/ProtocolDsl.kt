package serialport.android.mcu.protocol

import serialport.android.mcu.core.Checksum
import serialport.android.mcu.core.Command
import serialport.android.mcu.core.Message
import serialport.android.mcu.core.Protocol

/**
 * 协议 DSL —— 用声明式语法定义帧协议。
 *
 * ## 使用方式
 *
 * ```
 * val heaterProtocol = defineProtocol {
 *     // 帧结构定义
 *     header(0xAA, 0x55)
 *     length(size = 1)
 *     command(size = 1)
 *     crc(Crc16Modbus())
 *
 *     // 编解码逻辑
 *     onEncode { command ->
 *         when (command) {
 *             is SetTemp -> payload(0x01, command.value.toInt().toByteArray())
 *             else -> error("unsupported")
 *         }
 *     }
 *     onDecode { cmd, payload ->
 *         when (cmd) {
 *             0x81 -> TempReport(/* parse */)
 *             else -> null
 *         }
 *     }
 * }
 * ```
 */

/** 命令编码结果。 */
data class DslCommandPayload(
    val commandId: Int,
    val payload: ByteArray = byteArrayOf(),
)

/** 校验目标。 */
enum class ChecksumTarget {
    /** 仅校验命令+负载 */
    PAYLOAD_COMMAND,

    /** 校验整帧 */
    ALL,

    /** 仅校验负载 */
    PAYLOAD_ONLY,
}

/**
 * 协议定义构建器。
 */
class ProtocolDslBuilder {
    /** 帧头字节 */
    var headerBytes: ByteArray = byteArrayOf()

    /** 帧头字节数（0 = 无帧头） */
    var headerSize: Int = 0

    /** 长度字段大小（0 = 无长度字段） */
    var lengthSize: Int = 0

    /** 长度值是否包含帧头 */
    var lengthIncludesHeader: Boolean = false

    /** 命令字段大小 */
    var commandSize: Int = 1

    /** 校验算法 */
    var checksumAlgo: Checksum? = null

    /** 校验目标 */
    var checksumTarget: ChecksumTarget = ChecksumTarget.PAYLOAD_COMMAND

    /** 编码函数 */
    var encodeFn: ((Command) -> DslCommandPayload)? = null

    /** 解码函数 */
    var decodeFn: ((Int, ByteArray) -> Message?)? = null

    /** 设置帧头。 */
    fun header(vararg bytes: Int) {
        headerBytes = bytes.map { it.toByte() }.toByteArray()
        headerSize = headerBytes.size
    }

    /** 设置长度字段。 */
    fun length(size: Int = 1, includesHeader: Boolean = false) {
        lengthSize = size
        lengthIncludesHeader = includesHeader
    }

    /** 设置命令字段。 */
    fun command(size: Int = 1) {
        commandSize = size
    }

    /** 设置校验。 */
    fun crc(checksum: Checksum, target: ChecksumTarget = ChecksumTarget.PAYLOAD_COMMAND) {
        checksumAlgo = checksum
        checksumTarget = target
    }

    /** 设置编码回调。 */
    fun onEncode(fn: (Command) -> DslCommandPayload) {
        encodeFn = fn
    }

    /** 设置解码回调。 */
    fun onDecode(fn: (Int, ByteArray) -> Message?) {
        decodeFn = fn
    }

    /** 构建 [Protocol] 实例。 */
    fun build(): Protocol = DslProtocol(this)
}

/**
 * 创建协议定义。
 *
 * 使用方式：
 * ```
 * val protocol = defineProtocol {
 *     header(0xAA, 0x55)
 *     length(1)
 *     command(1)
 *     crc(Crc16Modbus())
 *     onEncode { ... }
 *     onDecode { ... }
 * }
 * ```
 */
fun defineProtocol(block: ProtocolDslBuilder.() -> Unit): Protocol {
    return ProtocolDslBuilder().apply(block).build()
}

// ─── DSL 内部实现 ───────────────────────────────────────────────

private class DslProtocol(
    private val def: ProtocolDslBuilder,
) : Protocol {
    override fun encode(command: Command): ByteArray {
        val fn = def.encodeFn ?: throw UnsupportedOperationException("onEncode not set")
        val result = fn(command)

        val headerPart = def.headerBytes
        val bodyLen = def.commandSize + result.payload.size
        val lengthValue = if (def.lengthIncludesHeader) {
            def.headerSize + def.lengthSize + bodyLen
        } else bodyLen

        val lengthPart = when (def.lengthSize) {
            1 -> byteArrayOf(lengthValue.toByte())
            2 -> byteArrayOf((lengthValue shr 8).toByte(), lengthValue.toByte())
            else -> byteArrayOf()
        }

        val bodyPart = byteArrayOf(result.commandId.toByte()) + result.payload

        val cs = def.checksumAlgo
        val checksumPart = if (cs != null) {
            val target = when (def.checksumTarget) {
                ChecksumTarget.PAYLOAD_COMMAND -> bodyPart
                ChecksumTarget.ALL -> headerPart + lengthPart + bodyPart
                ChecksumTarget.PAYLOAD_ONLY -> result.payload
            }
            cs.calculate(target)
        } else byteArrayOf()

        return headerPart + lengthPart + bodyPart + checksumPart
    }

    override fun decode(frame: ByteArray): Message? {
        var offset = 0

        // 跳过帧头
        if (def.headerSize > 0) {
            if (frame.size < def.headerSize) return null
            for (i in 0 until def.headerSize) {
                if (frame[offset + i] != def.headerBytes[i]) return null
            }
            offset += def.headerSize
        }

        // 跳过长度字段
        offset += def.lengthSize

        // 校验
        val cs = def.checksumAlgo
        val csSize = if (cs != null) {
            cs.calculate(byteArrayOf(0)).size
        } else 0

        if (cs != null && csSize > 0) {
            val targetEnd = frame.size - csSize
            val target = when (def.checksumTarget) {
                ChecksumTarget.PAYLOAD_COMMAND -> frame.copyOfRange(offset, targetEnd)
                ChecksumTarget.ALL -> frame.copyOfRange(0, targetEnd)
                ChecksumTarget.PAYLOAD_ONLY -> {
                    val cmd = frame[offset].toInt() and 0xFF
                    val payloadLen = if (def.lengthSize > 0) {
                        val lenBytes =
                            frame.copyOfRange(def.headerSize, def.headerSize + def.lengthSize)
                        val totalLen = if (def.lengthSize == 1) lenBytes[0].toInt() and 0xFF
                        else ((lenBytes[0].toInt() and 0xFF) shl 8) or (lenBytes[1].toInt() and 0xFF)
                        if (def.lengthIncludesHeader) totalLen - def.headerSize - def.lengthSize - 1
                        else totalLen - 1
                    } else frame.size - offset - 1 - csSize
                    frame.copyOfRange(offset + 1, offset + 1 + payloadLen)
                }
            }
            val expected = cs.calculate(target)
            val actual = frame.copyOfRange(frame.size - csSize, frame.size)
            if (!expected.contentEquals(actual)) return null
        }

        // 命令
        if (offset >= frame.size - csSize) return null
        val cmd = frame[offset].toInt() and 0xFF
        offset += def.commandSize

        // 负载
        val payloadEnd = frame.size - csSize
        val payload =
            if (offset < payloadEnd) frame.copyOfRange(offset, payloadEnd) else byteArrayOf()

        return def.decodeFn?.invoke(cmd, payload)
    }
}
