package serialport.android.mcu.device

import serialport.android.mcu.core.FrameParser
import serialport.android.mcu.core.Protocol
import serialport.android.mcu.core.Transport
import serialport.android.mcu.device.freezer.FreezerV101Protocol
import serialport.android.mcu.device.jy_m401.JY_M401Protocol
import serialport.android.mcu.device.m109e.M109EProtocol
import serialport.android.mcu.device.wt24.WT24Protocol
import serialport.android.mcu.protocol.FixedLengthFrameParser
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

    /**
     * 使用预构建的 Transport 创建控制器。
     * 适用于需要自定义传输层装饰（如重连、日志监控）的场景。
     */
    fun create(
        transport: Transport,
        protocol: Protocol,
        frameParser: FrameParser? = null,
    ): DeviceController {
        return DeviceController(
            transport = transport,
            protocol = protocol,
            frameParser = frameParser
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

    /** 创建 JY-M401 锁控板。 */
    fun createJY_M401(path: String, baudRate: Int = 9600): DeviceController {
        return create(path = path, baudRate = baudRate, protocol = JY_M401Protocol)
    }

    /** 创建 M109E 售货机控制卡（20 字节定长帧）。 */
    fun createM109E(path: String, baudRate: Int = 9600, slaveId: Int = 1): DeviceController {
        return create(
            path = path,
            baudRate = baudRate,
            protocol = M109EProtocol(slaveId = slaveId),
            frameParser = FixedLengthFrameParser(frameLength = 20),
        )
    }

    /** 创建小冻柜驱动板 V101。 */
    fun createFreezerV101(path: String, baudRate: Int = 9600): DeviceController {
        return create(path = path, baudRate = baudRate, protocol = FreezerV101Protocol)
    }

    /** 创建 WT24 格子柜锁控板。 */
    fun createWT24(path: String, baudRate: Int = 9600): DeviceController {
        return create(path = path, baudRate = baudRate, protocol = WT24Protocol)
    }
}
