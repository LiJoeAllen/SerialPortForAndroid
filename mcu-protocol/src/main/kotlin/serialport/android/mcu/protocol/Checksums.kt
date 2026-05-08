package serialport.android.mcu.protocol

import serialport.android.mcu.core.Checksum

/**
 * CRC-8 (多项式 0x31, 初始值 0xFF).
 * 常用于 1-Wire、Dallas 传感器等。
 */
class Crc8(
    private val polynomial: Int = 0x31,
    private val initial: Int = 0xFF,
) : Checksum {
    private val table = IntArray(256).also { tbl ->
        for (i in 0..255) {
            var crc = i
            repeat(8) {
                crc = if ((crc and 0x80) != 0) (crc shl 1) xor polynomial else crc shl 1
            }
            tbl[i] = crc and 0xFF
        }
    }

    override fun calculate(data: ByteArray): ByteArray {
        var crc = initial
        for (b in data) {
            crc = table[(crc xor (b.toInt() and 0xFF)) and 0xFF] xor (crc shl 8) and 0xFF
        }
        return byteArrayOf(crc.toByte())
    }
}

/**
 * CRC-16/MODBUS (多项式 0x8005, 初始值 0xFFFF, 输出异或 0x0000).
 * 最常用的工业 CRC16，ModBus RTU 标准。
 */
class Crc16Modbus : Checksum {
    private val table = IntArray(256).also { tbl ->
        for (i in 0..255) {
            var crc = i
            repeat(8) {
                crc = if ((crc and 0x0001) != 0) {
                    ((crc shr 1) xor 0xA001)
                } else {
                    (crc shr 1)
                }
            }
            tbl[i] = crc and 0xFFFF
        }
    }

    override fun calculate(data: ByteArray): ByteArray {
        var crc = 0xFFFF
        for (b in data) {
            val index = (crc xor (b.toInt() and 0xFF)) and 0xFF
            crc = ((crc shr 8) xor table[index]) and 0xFFFF
        }
        return byteArrayOf((crc and 0xFF).toByte(), ((crc shr 8) and 0xFF).toByte())
    }
}

/**
 * CRC-16/CCITT (多项式 0x1021, 初始值 0xFFFF).
 * 常用于 X.25、HDLC、PPP 等。
 */
class Crc16Ccitt : Checksum {
    private val table = IntArray(256).also { tbl ->
        for (i in 0..255) {
            var crc = i shl 8
            repeat(8) {
                crc = if ((crc and 0x8000) != 0) {
                    ((crc shl 1) xor 0x1021)
                } else {
                    (crc shl 1)
                }
            }
            tbl[i] = crc and 0xFFFF
        }
    }

    override fun calculate(data: ByteArray): ByteArray {
        var crc = 0xFFFF
        for (b in data) {
            val index = ((crc shr 8) xor (b.toInt() and 0xFF)) and 0xFF
            crc = ((crc shl 8) xor table[index]) and 0xFFFF
        }
        return byteArrayOf(((crc shr 8) and 0xFF).toByte(), (crc and 0xFF).toByte())
    }
}

/**
 * XOR 校验和：所有字节异或。
 * 简单 MCU 协议常用。
 */
class XorChecksum : Checksum {
    override fun calculate(data: ByteArray): ByteArray {
        val xor = data.fold(0) { acc, b -> acc xor b.toInt() }
        return byteArrayOf((xor and 0xFF).toByte())
    }
}

/**
 * SUM 累加和：所有字节相加（保留低 8 位）。
 */
class SumChecksum : Checksum {
    override fun calculate(data: ByteArray): ByteArray {
        val sum = data.fold(0) { acc, b -> acc + (b.toInt() and 0xFF) }
        return byteArrayOf((sum and 0xFF).toByte())
    }
}
