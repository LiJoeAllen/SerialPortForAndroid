package serialport.android.mcu.device.heater

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.map
import serialport.android.mcu.core.HeaterCapability
import serialport.android.mcu.core.HeaterStatus
import serialport.android.mcu.device.DeviceController
import serialport.android.mcu.device.RetryPolicy

/**
 * 加热设备能力实现 —— 业务层的最终入口。
 *
 * 业务代码只需要依赖 [HeaterCapability] 接口，
 * 完全不知道串口、CRC、HEX、协议的存在。
 *
 * 使用方式：
 * ```
 * val heater: HeaterCapability = HeaterDevice(controller)
 * heater.setTemp(5f)
 * heater.observeTemp().collect { temp -> /* update UI */ }
 * ```
 */
class HeaterDevice(
    private val controller: DeviceController,
) : HeaterCapability {

    override suspend fun setTemp(value: Float) {
        controller.send(SetTemp(value))
    }

    override suspend fun queryStatus(): HeaterStatus {
        val msg = controller.sendAndWait(
            command = QueryStatus,
            ackMatcher = { it is TempReport },
            timeoutMs = 5000,
            retry = RetryPolicy.few(2),
        ) ?: error("Device did not respond to status query")

        val report = msg as TempReport
        return HeaterStatus(
            currentTemp = report.currentTemp,
            targetTemp = report.targetTemp,
            isRunning = report.isRunning,
        )
    }

    override fun observeTemp(): Flow<Float> {
        return controller.messages
            .filterIsInstance<TempReport>()
            .map { it.currentTemp }
    }
}
