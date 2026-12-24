package mcu.server

import mcu.device.annotation.MideaCabinetProtocol

/**
 * 美的开门柜 V12 驱动板模拟器。
 */
class MideaCabinetSimulator(
    private var lightOn: Boolean = false,
    private var realTemp: Int = 5,
    private var targetTemp: Int = 5,
    private var thermostatOn: Boolean = true,
) : DeviceSimulator {

    override suspend fun register(server: TcpDeviceServer<*>) {
        server.responseDelayMs = 30

        server.on(MideaCabinetProtocol.LockQuery::class) {
            MideaCabinetProtocol.LockStatus(locked = false)
        }
        server.on(MideaCabinetProtocol.DoorQuery::class) {
            MideaCabinetProtocol.DoorStatus(magnetic = false, ir = false)
        }
        server.on(MideaCabinetProtocol.Unlock::class) {
            MideaCabinetProtocol.UnlockResult(success = true)
        }
        server.on(MideaCabinetProtocol.Lock::class) {
            MideaCabinetProtocol.LockResult(success = true)
        }
        server.on(MideaCabinetProtocol.LightControl::class) { req ->
            lightOn = req.on
            MideaCabinetProtocol.LightStatus(on = lightOn)
        }
        server.on(MideaCabinetProtocol.SetTemp::class) { req ->
            targetTemp = req.tempCelsius.toInt()
            MideaCabinetProtocol.SetTempResult(success = true)
        }
        server.on(MideaCabinetProtocol.AutoDefrost::class) {
            MideaCabinetProtocol.DefrostResult(success = true)
        }
        server.on(MideaCabinetProtocol.ManualDefrost::class) {
            MideaCabinetProtocol.ManualDefrostResult(success = true)
        }
        server.on(MideaCabinetProtocol.ThermostatQuery::class) {
            MideaCabinetProtocol.ThermostatStatus(
                thermostatOn = thermostatOn,
                realTemp = realTemp.toByte(),
                targetTemp = targetTemp.toByte(),
                compressorOn = realTemp > targetTemp + 1,
                condenserOn = true,
                fanOn = thermostatOn,
            )
        }
    }
}
