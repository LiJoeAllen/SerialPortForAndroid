package mcu.server

import mcu.device.annotation.FreezerV101Protocol
import kotlin.math.roundToInt


class FreezerSimulator(
    private val defaultTemp: Float = 5.0f,
    private val irIntervalMs: Long = 30000,
) : DeviceSimulator {

    override suspend fun register(server: TcpDeviceServer<*>) {
        server.responseDelayMs = 50

        server.on(FreezerV101Protocol.LockQuery::class) { req ->
            FreezerV101Protocol.LockStatusReport(index = req.index, locked = false)
        }
        server.on(FreezerV101Protocol.DoorQuery::class) { req ->
            FreezerV101Protocol.DoorStatusReport(index = req.index, open = false)
        }
        server.on(FreezerV101Protocol.Unlock::class) { req ->
            FreezerV101Protocol.UnlockResult(index = req.index, unlocked = true)
        }
        server.on(FreezerV101Protocol.Lock::class) { req ->
            FreezerV101Protocol.LockResult(index = req.index, state = 1u)
        }
        server.on(FreezerV101Protocol.SetTemp::class) { req ->
            simTarget = req.tempCelsius.toFloat(); null
        }
        server.on(FreezerV101Protocol.BoardStatusQuery::class) {
            simTemp += (simTarget - simTemp) * 0.1f
            FreezerV101Protocol.BoardStatusReport(
                thermostatOn = true,
                realTemp = simTemp.roundToInt().toByte(),
                targetTemp = simTarget.roundToInt().toByte(),
                compressorOn = simTemp > simTarget + 1f, condenserOn = true,
                irTriggered = false, adLightOn = false, cabinetLightOn = false,
                irReportMode = 0u, adLightMode = 0u, cabinetLightMode = 0u,
            )
        }

        server.every(irIntervalMs) { FreezerV101Protocol.IRTriggerReport }
    }

    private var simTemp: Float = defaultTemp
    private var simTarget: Float = defaultTemp
}
