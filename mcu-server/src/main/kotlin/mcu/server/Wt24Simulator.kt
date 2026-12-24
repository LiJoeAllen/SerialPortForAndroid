package mcu.server

import mcu.device.annotation.WT24Protocol

/**
 * WT24 格子柜锁控板模拟器。
 *
 * 注意：WT24 请求与响应共用命令号（0x80/0x8A），且同一命令号下有多个请求类，
 * 服务端通过 [mcu.runtime.AnnotationProtocol.decodeRequest] 按请求表解析。
 */
class Wt24Simulator : DeviceSimulator {

    override suspend fun register(server: TcpDeviceServer<*>) {
        server.responseDelayMs = 30

        server.on(WT24Protocol.ReadLock::class) { req ->
            WT24Protocol.SingleLockStatus(addr = req.addr, lockIndex = req.lockIndex, status = 0x11u)
        }
        server.on(WT24Protocol.ReadAll::class) { req ->
            WT24Protocol.AllStatusReport(
                addr = req.addr,
                bitmap24_17 = 0u, bitmap16_9 = 0u, bitmap8_1 = 0u, feature = 0u,
            )
        }
        server.on(WT24Protocol.OpenLock::class) { req ->
            WT24Protocol.OpenLockResult(addr = req.addr, lockIndex = req.lockIndex, status = 0u)
        }
        server.on(WT24Protocol.OpenAll::class) { req ->
            WT24Protocol.OpenLockResult(addr = req.addr, lockIndex = 0u, status = 0u)
        }
    }
}
