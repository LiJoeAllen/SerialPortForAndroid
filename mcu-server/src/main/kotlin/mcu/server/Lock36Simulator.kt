package mcu.server

import mcu.device.annotation.Lock36Protocol

/**
 * 36 路锁控板模拟器。
 */
class Lock36Simulator : DeviceSimulator {

    override suspend fun register(server: TcpDeviceServer<*>) {
        server.responseDelayMs = 30

        server.on(Lock36Protocol.ReadLock::class) { req ->
            Lock36Protocol.SingleLockStatus(addr = req.addr, lockIndex = req.lockIndex, status = 0x11u)
        }
        server.on(Lock36Protocol.ReadAll::class) { req ->
            Lock36Protocol.AllStatusReport(
                addr = req.addr,
                bitmap36_33 = 0u, bitmap32_25 = 0u, bitmap24_17 = 0u,
                bitmap16_9 = 0u, bitmap8_1 = 0u, feature = 0u,
            )
        }
        server.on(Lock36Protocol.OpenLock::class) { req ->
            Lock36Protocol.OpenLockResult(addr = req.addr, lockIndex = req.lockIndex, status = 0u)
        }
        server.on(Lock36Protocol.OpenAll::class) { req ->
            Lock36Protocol.OpenLockResult(addr = req.addr, lockIndex = 0u, status = 0u)
        }
    }
}
