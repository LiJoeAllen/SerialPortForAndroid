package serialport.android.mcu.device.wt24

import serialport.android.mcu.core.Command
import serialport.android.mcu.core.Message
import serialport.android.mcu.core.Protocol

/**
 * WT24 格子柜锁控板协议。
 *
 * 帧格式（不定长，XOR 校验）：
 * ```
 * TX: CMD(1) ADDR(1) [LOCK#/DATA...] [FIXED/FEATURE](1) XOR(1)
 * RX: CMD(1) ADDR(1) [LOCK#/DATA...] [STATUS](1) XOR(1)
 * ```
 *
 * - CMD: 80=读状态, 8A=开锁, 90=组合开锁
 * - ADDR: 01~0F（拨码开关设定）
 * - LOCK#: 01~18（1~24），00=全部
 * - 校验: XOR，初值 0，覆盖整帧除校验字节
 *
 * ## 指令详情
 *
 * | 指令 | 方向 | 格式 | 响应 |
 * |------|------|------|------|
 * | 读单锁 80 | M→S | 80 ADDR LOCK 33 XOR | 80 ADDR LOCK STATUS XOR |
 * | 读全部 80 | M→S | 80 ADDR 00 33 XOR | 80 ADDR B24-17 B16-9 B8-1 FEATURE XOR |
 * | 开单锁 8A | M→S | 8A ADDR LOCK 11 XOR | 8A ADDR LOCK STATUS XOR |
 * | 全开 8A   | M→S | 8A ADDR 00 11 XOR | 多条 8A ADDR LOCK STATUS XOR |
 * | 组合开 90 | M→S | 90 ADDR B24-17 B16-9 B8-1 XOR | 多条 8A ADDR LOCK STATUS XOR |
 *
 * STATUS 值: 00=断开(ok), 11=闭合(未弹开), 02=未接锁, 03=过载
 */
object WT24Protocol : Protocol {

    override fun encode(command: Command): ByteArray {
        val bytes = when (command) {
            is WT24Command.ReadLock -> byteArrayOf(
                0x80.toByte(),
                command.addr.toByte(),
                command.lockIndex.toByte(),
                0x33.toByte()
            )

            is WT24Command.ReadAll -> byteArrayOf(
                0x80.toByte(),
                command.addr.toByte(),
                0x00.toByte(),
                0x33.toByte()
            )

            is WT24Command.OpenLock -> byteArrayOf(
                0x8A.toByte(),
                command.addr.toByte(),
                command.lockIndex.toByte(),
                0x11.toByte()
            )

            is WT24Command.OpenAll -> byteArrayOf(
                0x8A.toByte(),
                command.addr.toByte(),
                0x00.toByte(),
                0x11.toByte()
            )

            is WT24Command.ComboOpen -> byteArrayOf(
                0x90.toByte(), command.addr.toByte(),
                command.bitmap24_17.toByte(),
                command.bitmap16_9.toByte(),
                command.bitmap8_1.toByte(),
            )

            else -> throw IllegalArgumentException("Unsupported: $command")
        }
        return bytes + byteArrayOf(xorChecksum(bytes).toByte())
    }

    override fun decode(frame: ByteArray): Message? {
        if (frame.size < 4) return null

        val cmd = frame[0].toInt() and 0xFF
        val addr = frame[1].toInt() and 0xFF

        // XOR 校验
        val receivedXor = frame.last().toInt() and 0xFF
        val expectedXor = xorChecksum(frame.copyOfRange(0, frame.size - 1))
        if (receivedXor != expectedXor) return null

        return when (cmd) {
            0x80 -> decodeStatusResponse(addr, frame)
            0x8A -> decodeOpenResponse(addr, frame)
            else -> null
        }
    }

    private fun decodeStatusResponse(addr: Int, frame: ByteArray): Message? {
        return if (frame.size == 7) {
            // Read all response: 80 ADDR B24-17 B16-9 B8-1 FEATURE XOR
            WT24Message.AllStatusReport(
                addr = addr,
                lockStates = decodeBitmap(
                    b24_17 = frame[2].toInt() and 0xFF,
                    b16_9 = frame[3].toInt() and 0xFF,
                    b8_1 = frame[4].toInt() and 0xFF,
                ),
                feature = frame[5].toInt() and 0xFF,
            )
        } else if (frame.size == 5) {
            // Read single response: 80 ADDR LOCK STATUS XOR
            WT24Message.SingleLockStatus(
                addr = addr,
                lockIndex = frame[2].toInt() and 0xFF,
                status = frame[3].toInt() and 0xFF,
            )
        } else null
    }

    private fun decodeOpenResponse(addr: Int, frame: ByteArray): Message? {
        if (frame.size != 5) return null
        return WT24Message.OpenLockResult(
            addr = addr,
            lockIndex = frame[2].toInt() and 0xFF,
            status = frame[3].toInt() and 0xFF,
        )
    }

    /** XOR 校验：初值 0，所有字节异或 */
    private fun xorChecksum(data: ByteArray): Int {
        return data.fold(0) { acc, b -> acc xor (b.toInt() and 0xFF) } and 0xFF
    }

    /** 将 3 个状态字节解码为 24 个锁状态（true=闭合） */
    private fun decodeBitmap(b24_17: Int, b16_9: Int, b8_1: Int): List<Boolean> {
        val bits = (b24_17 shl 16) or (b16_9 shl 8) or b8_1
        return (0..23).map { ((bits shr it) and 1) == 1 }
    }
}

// ─── Commands ────────────────────────────────────────

sealed interface WT24Command : Command {
    /** 读单锁状态 80H */
    data class ReadLock(val addr: Int, val lockIndex: Int) : WT24Command

    /** 读全部锁状态 80H (lockIndex=0) */
    data class ReadAll(val addr: Int) : WT24Command

    /** 开单锁 8AH */
    data class OpenLock(val addr: Int, val lockIndex: Int) : WT24Command

    /** 整机全开 8AH (lockIndex=0) */
    data class OpenAll(val addr: Int) : WT24Command

    /** 组合开锁 90H */
    data class ComboOpen(
        val addr: Int,
        val bitmap24_17: Int,
        val bitmap16_9: Int,
        val bitmap8_1: Int,
    ) : WT24Command
}

// ─── Messages ────────────────────────────────────────

sealed interface WT24Message : Message {
    /** 单锁状态回复 (80H, 5byte) */
    data class SingleLockStatus(
        val addr: Int,
        val lockIndex: Int,
        val status: Int, // 0x00=open(disconnected), 0x11=closed, 0x02=no load, 0x03=overload
    ) : WT24Message {
        val isClosed: Boolean get() = status == 0x11
        val isOpen: Boolean get() = status == 0x00
        val isFault: Boolean get() = status == 0x02 || status == 0x03
    }

    /** 全部锁状态回复 (80H, 7byte) */
    data class AllStatusReport(
        val addr: Int,
        val lockStates: List<Boolean>, // index 0 = lock#1, true = closed
        val feature: Int,
    ) : WT24Message

    /** 开锁结果 (8AH, 5byte) */
    data class OpenLockResult(
        val addr: Int,
        val lockIndex: Int,
        val status: Int, // 0x00=ok(popped), 0x11=stuck, 0x02=no load, 0x03=overload
    ) : WT24Message {
        val isSuccess: Boolean get() = status == 0x00
        val errorMessage: String?
            get() = when (status) {
                0x00 -> null
                0x11 -> "锁未弹开（开关仍闭合）"
                0x02 -> "未接锁或断线"
                0x03 -> "线圈过载或短路"
                else -> "未知状态 $status"
            }
    }
}
