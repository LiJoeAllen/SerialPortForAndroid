package mcu.server

import mcu.device.annotation.M109EProtocol

/**
 * M109E 售货机控制卡模拟器。
 *
 * 注意：M109E 请求与响应共用同一命令号，服务端通过
 * [mcu.runtime.AnnotationProtocol.decodeRequest] 优先按请求类解析。
 */
class M109ESimulator(
    private var temperature: Float = 4.5f,
) : DeviceSimulator {

    override suspend fun register(server: TcpDeviceServer<*>) {
        server.responseDelayMs = 30

        server.on(M109EProtocol.GetSerial::class) {
            M109EProtocol.SerialNumberReport(id = "M109E0000001".encodeToByteArray())
        }
        server.on(M109EProtocol.MotorPoll::class) {
            M109EProtocol.MotorStatusReport(
                status = 0u, runningMotor = 0u, result = 0u,
                peakCurrent = 0u, avgCurrent = 0u, runTimeMs = 0u, lightCurtainMs = 0u,
            )
        }
        server.on(M109EProtocol.MotorRun::class) {
            M109EProtocol.MotorRunResult(result = 0u)
        }
        server.on(M109EProtocol.ReadTemp::class) {
            M109EProtocol.TempReport(celsius = temperature)
        }
        server.on(M109EProtocol.LaserControl::class) { req ->
            M109EProtocol.LaserControlResult(success = req.on)
        }
        server.on(M109EProtocol.ReadLaser::class) {
            M109EProtocol.ReadLaserReport(status = 0u)
        }
        server.on(M109EProtocol.ReadLaserCount::class) {
            M109EProtocol.LaserCountReport(count = 0u)
        }
        server.on(M109EProtocol.WriteDO::class) {
            M109EProtocol.WriteDOResult(success = true)
        }
        server.on(M109EProtocol.ReadDI::class) {
            M109EProtocol.ReadDIReport(di1 = 0u, di2 = 0u, di3 = 0u, di4 = 0u)
        }
        server.on(M109EProtocol.ReadRHTemp::class) {
            M109EProtocol.RHTempReport(celsius = 25.0f, humidity = 50.0f)
        }
        server.on(M109EProtocol.ReadSingleSwitch::class) { req ->
            M109EProtocol.ReadSwitchReport(motorIndex = req.motorIndex, state = 0u)
        }
        server.on(M109EProtocol.ReadLayerSwitch::class) {
            M109EProtocol.ReadLayerSwitchReport(states = ByteArray(10))
        }
    }
}
