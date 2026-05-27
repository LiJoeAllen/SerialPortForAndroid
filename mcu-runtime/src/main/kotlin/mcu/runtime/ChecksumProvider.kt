package mcu.runtime

import mcu.annotation.ChecksumType
import mcu.core.Checksum
import mcu.protocol.Crc16Ccitt
import mcu.protocol.Crc16Modbus
import mcu.protocol.Crc8
import mcu.protocol.SumChecksum
import mcu.protocol.XorChecksum

/**
 * 校验算法工厂 —— 根据 [ChecksumType] 创建 [Checksum] 实例。
 *
 * 委托给 mcu-protocol 模块的公共实现，避免算法代码重复。
 * 仅包含 mcu-protocol 中没有的专用算法（如 SUM_INVERTED）。
 */
internal object ChecksumProvider {

    fun create(type: ChecksumType): Checksum? = when (type) {
        ChecksumType.NONE -> null
        ChecksumType.CRC8 -> Crc8()
        ChecksumType.CRC16_MODBUS -> Crc16Modbus()
        ChecksumType.CRC16_CCITT -> Crc16Ccitt()
        ChecksumType.XOR -> XorChecksum()
        ChecksumType.SUM -> SumChecksum()
        ChecksumType.SUM_INVERTED -> SumInvertedChecksum()
    }

    /** (~sum)+1 累加和补码，净水机协议使用（mcu-protocol 中无此实现） */
    private class SumInvertedChecksum : Checksum {
        override fun calculate(data: ByteArray): ByteArray {
            val sum = data.fold(0) { acc, b -> acc + (b.toInt() and 0xFF) }
            val inverted = ((sum.inv()) + 1) and 0xFF
            return byteArrayOf(inverted.toByte())
        }
    }
}
