package mcu.server

import mcu.device.annotation.JY_M401Protocol

/**
 * JY-M401 锁控板模拟器。
 *
 * 注意：JY-M401 请求与响应共用同一命令号（回复不加 0x80），
 * 服务端通过 [mcu.runtime.AnnotationProtocol.decodeRequest] 优先按请求类解析。
 */
class JY_M401Simulator(
    private var locked: Boolean = false,
    private var thermostatOn: Boolean = true,
    private var realTemp: Float = 5.0f,
    private var targetTemp: Float = 5.0f,
) : DeviceSimulator {

    override suspend fun register(server: TcpDeviceServer<*>) {
        server.responseDelayMs = 30

        server.on(JY_M401Protocol.LockQuery::class) { req ->
            JY_M401Protocol.LockStatusReport(index = req.index, locked = locked)
        }
        server.on(JY_M401Protocol.DoorQuery::class) { req ->
            JY_M401Protocol.DoorStatusReport(index = req.index, open = false)
        }
        server.on(JY_M401Protocol.Unlock::class) { req ->
            locked = false
            JY_M401Protocol.UnlockResult(index = req.index, unlocked = true)
        }
        server.on(JY_M401Protocol.Lock::class) { req ->
            locked = true
            JY_M401Protocol.LockResult(index = req.index, state = 1u)
        }
        server.on(JY_M401Protocol.SetTemp::class) { req ->
            targetTemp = req.tempCelsius
            null
        }
        server.on(JY_M401Protocol.ThermostatSwitch::class) { req ->
            thermostatOn = req.on
            null
        }
        server.on(JY_M401Protocol.ThermostatStatusQuery::class) {
            JY_M401Protocol.ThermostatStatusReport(
                thermostatOn = thermostatOn,
                realTemp = realTemp,
                targetTemp = targetTemp,
                compressorOn = realTemp > targetTemp + 1f,
                fanOn = thermostatOn,
            )
        }
        server.on(JY_M401Protocol.PowerQuery::class) {
            JY_M401Protocol.PowerReport(power = 0u, batteryVoltage = 12.0f)
        }
    }
}
