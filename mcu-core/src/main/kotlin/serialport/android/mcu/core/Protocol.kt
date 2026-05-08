package serialport.android.mcu.core

/**
 * 协议层抽象。
 *
 * 职责：完成 [Command] ↔ [ByteArray] 的双向转换。
 * 每种具体协议（ModBus、海尔、自研协议等）都实现此接口。
 *
 * 使用方式：
 * ```
 * val protocol: Protocol = ModbusRtuProtocol()
 * val bytes = protocol.encode(ReadHoldingRegisters(0x01, 0x0000, 0x000A))
 * val message = protocol.decode(frame) // frame 已经过 FrameParser 拆包
 * ```
 */
interface Protocol : Encoder, Decoder {

    /**
     * 将业务命令编码为待发送的字节数组。
     * 包含完整的组帧（帧头、长度、命令、负载、校验、帧尾）。
     *
     * @param command 业务命令
     * @return 完整的待发送字节
     * @throws IllegalArgumentException 命令不被此协议支持时抛出
     */
    override fun encode(command: Command): ByteArray

    /**
     * 将一帧完整数据解码为业务消息。
     *
     * @param frame 已完成拆包的完整帧（已去除粘包干扰）
     * @return 解码成功返回 [Message]，无法识别返回 null
     */
    override fun decode(frame: ByteArray): Message?
}
