package mcu.server

import mcu.device.annotation.HeaterProtocol


class HeaterSimulator(
    private var currentTemp: Float = 25.0f,
    private var targetTemp: Float = 25.0f,
) : DeviceSimulator {

    override suspend fun register(server: TcpDeviceServer<*>) {
        server.responseDelayMs = 30

        server.on(HeaterProtocol.SetTemp::class) { req ->
            targetTemp = req.temp
            HeaterProtocol.TempReport(currentTemp, targetTemp, true)
        }
        server.on(HeaterProtocol.QueryStatus::class) {
            HeaterProtocol.TempReport(currentTemp, targetTemp, true)
        }

        server.every(5000) {
            currentTemp += (targetTemp - currentTemp) * 0.1f
            HeaterProtocol.TempReport(currentTemp, targetTemp, true)
        }
    }
}
