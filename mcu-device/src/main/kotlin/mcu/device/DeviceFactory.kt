package mcu.device

import mcu.core.FrameParser
import mcu.core.Protocol
import mcu.core.Transport
import mcu.transport.SerialTransport

/**
 * 设备工厂 —— 构建设备控制器。
 *
 * 用于创建传输层 + 控制器的快捷方式。协议实例由调用方传入（手写或注解引擎均可）。
 *
 * ```kotlin
 * // 注解协议
 * val engine = AnnotationProtocol(FreezerV101Protocol::class)
 * val ctrl = DeviceFactory.create(transport, engine)
 *
 * // ModBus 手写协议
 * val ctrl = DeviceFactory.create(transport, ModbusRtuProtocol(slaveId = 1))
 * ```
 */
object DeviceFactory {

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
        val transport = SerialTransport(path, baudRate, dataBits, stopBits, parity, readBufferSize = readBufferSize)
        return DeviceController(transport = transport, protocol = protocol, frameParser = frameParser)
    }

    fun create(transport: Transport, protocol: Protocol, frameParser: FrameParser? = null): DeviceController {
        return DeviceController(transport = transport, protocol = protocol, frameParser = frameParser)
    }
}
