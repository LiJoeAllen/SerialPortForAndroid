package mcu.device.heater

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.map
import mcu.core.HeaterCapability
import mcu.core.HeaterStatus
import mcu.device.DeviceController
import mcu.device.RetryPolicy
import mcu.device.annotation.HeaterProtocol

/**
 * 加热设备能力实现 —— 业务层的最终入口。
 *
 * 使用注解协议 [HeaterProtocol] 定义命令/消息，通过 [DeviceController] 收发。
 *
 * 业务代码只需要依赖 [HeaterCapability] 接口：
 * ```kotlin
 * val heater: HeaterCapability = HeaterDevice(controller)
 * heater.setTemp(5f)
 * heater.observeTemp().collect { temp -> /* update UI */ }
 * ```
 */
class HeaterDevice(
    private val controller: DeviceController,
) : HeaterCapability {

    override suspend fun setTemp(value: Float) {
        controller.send(HeaterProtocol.SetTemp(value))
    }

    override suspend fun queryStatus(): HeaterStatus {
        val msg = controller.sendAndWait(
            command = HeaterProtocol.QueryStatus,
            ackMatcher = { it is HeaterProtocol.TempReport },
            timeoutMs = 5000,
            retry = RetryPolicy.few(2),
        ) ?: error("设备未响应状态查询")

        val report = msg as HeaterProtocol.TempReport
        return HeaterStatus(
            currentTemp = report.currentTemp,
            targetTemp = report.targetTemp,
            isRunning = report.isRunning,
        )
    }

    override fun observeTemp(): Flow<Float> {
        return controller.messages
            .filterIsInstance<HeaterProtocol.TempReport>()
            .map { it.currentTemp }
    }
}
