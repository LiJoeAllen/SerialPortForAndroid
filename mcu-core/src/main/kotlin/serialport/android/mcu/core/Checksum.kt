package serialport.android.mcu.core

/**
 * 校验算法抽象。
 *
 * MCU 领域常见的校验方式：
 * - CRC8 / CRC16 / CRC32
 * - XOR（异或和）
 * - SUM（累加和）
 * - 自定义算法
 *
 * 使用方式：
 * ```
 * val crc16: Checksum = Crc16Modbus()
 * val checksum = crc16.calculate(data)
 * ```
 */
fun interface Checksum {

    /**
     * 计算数据的校验值。
     *
     * @param data 待校验数据
     * @return 校验值字节数组（长度由具体算法决定：CRC8=1, CRC16=2, CRC32=4）
     */
    fun calculate(data: ByteArray): ByteArray
}
