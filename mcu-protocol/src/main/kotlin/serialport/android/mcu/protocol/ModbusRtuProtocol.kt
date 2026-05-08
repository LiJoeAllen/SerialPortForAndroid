package serialport.android.mcu.protocol

import serialport.android.mcu.core.Command
import serialport.android.mcu.core.Message
import serialport.android.mcu.core.Protocol

/**
 * ModBus RTU 协议实现。
 *
 * ModBus RTU 帧格式：
 * ```
 * [ADDRESS] [FUNCTION] [DATA...] [CRC_LOW] [CRC_HIGH]
 * ```
 * - ADDRESS: 1 byte，从机地址 (1~247)
 * - FUNCTION: 1 byte，功能码
 * - DATA: 可变长度
 * - CRC16: 2 bytes，小端序
 *
 * 常用功能码：
 * - 0x01: 读取线圈状态  ReadCoils
 * - 0x03: 读取保持寄存器  ReadHoldingRegisters
 * - 0x06: 写单个寄存器   WriteSingleRegister
 * - 0x10: 写多个寄存器   WriteMultipleRegisters
 *
 * 使用时需继承并实现 [encodeCommand] 和 [decodeMessage]：
 * ```
 * class HeaterModbusProtocol : ModbusRtuProtocol(slaveId = 0x01) {
 *     override fun encodeCommand(command: Command): ModbusPayload = when (command) {
 *         is QueryTemp -> ModbusPayload(0x03, 0x0000, 0x0001) // 读保持寄存器起始地址0，长度1
 *         else -> error("unsupported")
 *     }
 *     override fun decodeMessage(function: Int, data: ByteArray): Message? = when (function) {
 *         0x03 -> TempReport(/* parse 2 bytes as float */)
 *         else -> null
 *     }
 * }
 * ```
 *
 * @param slaveId 从机地址 (1-247)
 */
open class ModbusRtuProtocol(
    private val slaveId: Int = 1,
) : Protocol {

    private val crc16 = Crc16Modbus()

    init {
        require(slaveId in 1..247) { "slaveId must be 1-247" }
    }

    override fun encode(command: Command): ByteArray {
        val (function, data) = encodeCommand(command)
        val frame = byteArrayOf(slaveId.toByte(), function.toByte()) + data
        val crc = crc16.calculate(frame)
        // ModBus CRC 小端序：低字节在前
        return frame + crc
    }

    override fun decode(frame: ByteArray): Message? {
        if (frame.size < 5) return null // addr(1) + func(1) + data(min 0) + crc(2) = min 4, but really min 5

        val addr = frame[0].toInt() and 0xFF
        if (addr != slaveId) return null

        // CRC 校验
        val receivedCrc = frame.copyOfRange(frame.size - 2, frame.size)
        val expectedCrc = crc16.calculate(frame.copyOfRange(0, frame.size - 2))
        if (!receivedCrc.contentEquals(expectedCrc)) return null

        val function = frame[1].toInt() and 0xFF
        val data = frame.copyOfRange(2, frame.size - 2)

        // 异常响应：功能码最高位为 1
        if (function and 0x80 != 0) {
            val errorCode = if (data.isNotEmpty()) data[0].toInt() and 0xFF else 0
            return ModbusError(slaveId, function and 0x7F, errorCode)
        }

        return decodeMessage(function, data)
    }

    // ---- 子类实现 ----

    /** 将业务命令编码为 ModBus 功能码 + 数据 */
    protected open fun encodeCommand(command: Command): ModbusPayload {
        throw UnsupportedOperationException("encodeCommand not implemented")
    }

    /** 将 ModBus 功能码 + 数据解码为业务消息 */
    protected open fun decodeMessage(function: Int, data: ByteArray): Message? = null

    /**
     * ModBus 编码结果。
     * @param function 功能码
     * @param data 数据字节
     */
    data class ModbusPayload(
        val function: Int,
        val data: ByteArray,
    ) {
        companion object {
            /** 读取保持寄存器 */
            fun readHoldingRegisters(startAddr: Int, quantity: Int) =
                ModbusPayload(0x03, encodeWord(startAddr) + encodeWord(quantity))

            /** 写单个寄存器 */
            fun writeSingleRegister(addr: Int, value: Int) =
                ModbusPayload(0x06, encodeWord(addr) + encodeWord(value))

            /** 写多个寄存器 */
            fun writeMultipleRegisters(startAddr: Int, values: List<Int>) =
                ModbusPayload(
                    0x10,
                    encodeWord(startAddr) + encodeWord(values.size) + encodeByte(values.size * 2) + values.flatMap {
                        encodeWord(it).toList()
                    }.toByteArray()
                )

            private fun encodeWord(v: Int) = byteArrayOf(
                ((v shr 8) and 0xFF).toByte(),
                (v and 0xFF).toByte(),
            )

            private fun encodeByte(v: Int) = byteArrayOf(
                (v and 0xFF).toByte(),
            )
        }
    }
}

/** ModBus 异常响应消息。 */
data class ModbusError(
    val slaveId: Int,
    val function: Int,
    val errorCode: Int,
) : Message {
    companion object {
        val errorMessages = mapOf(
            0x01 to "ILLEGAL_FUNCTION",
            0x02 to "ILLEGAL_DATA_ADDRESS",
            0x03 to "ILLEGAL_DATA_VALUE",
            0x04 to "SLAVE_DEVICE_FAILURE",
            0x05 to "ACKNOWLEDGE",
            0x06 to "SLAVE_DEVICE_BUSY",
            0x08 to "MEMORY_PARITY_ERROR",
            0x0A to "GATEWAY_PATH_UNAVAILABLE",
            0x0B to "GATEWAY_TARGET_NO_RESPONSE",
        )
    }

    val errorMessage: String get() = errorMessages[errorCode] ?: "UNKNOWN($errorCode)"

    override fun toString() =
        "ModbusError(slaveId=$slaveId, func=0x${function.toString(16)}, code=0x${
            errorCode.toString(16)
        }: $errorMessage)"
}
