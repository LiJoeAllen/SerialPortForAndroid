package serialport.android.mcu.device

import serialport.android.mcu.core.FrameParser
import serialport.android.mcu.core.Protocol
import serialport.android.mcu.protocol.ModbusRtuProtocol
import serialport.android.mcu.transport.SerialTransport

/**
 * 设备工厂 —— 一键构建完整的设备控制器。
 *
 * 使用方式：
 * ```
 * val controller = DeviceFactory.create(
 *     path = "/dev/ttyS0",
 *     baudRate = 9600,
 *     protocol = ModbusRtuProtocol(slaveId = 1),
 * )
 * controller.start()
 * ```
 */
object DeviceFactory {

    /**
     * 创建完整的设备控制器。
     *
     * @param path          串口路径
     * @param baudRate      波特率
     * @param protocol      协议实例
     * @param frameParser   帧解析器（可选，默认根据协议自动选择）
     * @param dataBits      数据位
     * @param stopBits      停止位
     * @param parity        校验位
     * @param readBufferSize 读缓冲区大小
     */
    fun create(
        path: String,
        baudRate: Int,
        protocol: Protocol,
        frameParser: FrameParser? = null,
        dataBits: Int = 8,
        stopBits: Int = 1,
        parity: Int = 0,
        readBufferSize: Int = 1024,
    ): DeviceController {
        val transport = SerialTransport(
            path = path,
            baudRate = baudRate,
            dataBits = dataBits,
            stopBits = stopBits,
            parity = parity,
            readBufferSize = readBufferSize,
        )
        return DeviceController(
            transport = transport,
            protocol = protocol,
            frameParser = frameParser,
        )
    }

    /** 使用 ModBus RTU 协议的快捷创建。 */
    fun createModbus(
        path: String,
        baudRate: Int,
        slaveId: Int = 1,
        protocol: ModbusRtuProtocol,
    ): DeviceController {
        return create(
            path = path,
            baudRate = baudRate,
            protocol = protocol,
            frameParser = null, // ModBus 靠 CRC 校验和帧间超时分帧，不需要帧解析器
        )
    }
}
