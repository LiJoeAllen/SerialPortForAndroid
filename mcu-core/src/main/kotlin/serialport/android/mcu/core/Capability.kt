package serialport.android.mcu.core

import kotlinx.coroutines.flow.Flow

/**
 * 设备能力抽象 —— 这是"真正的泛化核心"。
 *
 * 业务层只依赖能力接口，不关心底层协议差异。
 * 不同 MCU 实现同一个能力接口，业务代码可无感知切换。
 *
 * 例如加热设备：
 * ```
 * class HeaterV1(controller: DeviceController) : HeaterCapability
 * class HeaterV2(controller: DeviceController) : HeaterCapability
 * ```
 *
 * 业务层使用：
 * ```
 * val heater: HeaterCapability = deviceFactory.create()
 * heater.setTemp(5f)
 * heater.observeTemp().collect { temp -> /* update UI */ }
 * ```
 */
interface Capability

/**
 * 加热设备能力示例。
 */
interface HeaterCapability : Capability {
    /** 设置目标温度 */
    suspend fun setTemp(value: Float)

    /** 查询当前状态 */
    suspend fun queryStatus(): HeaterStatus

    /** 实时温度监测流 */
    fun observeTemp(): Flow<Float>
}

/**
 * 加热设备状态。
 */
data class HeaterStatus(
    val currentTemp: Float,
    val targetTemp: Float,
    val isRunning: Boolean,
    val errorCode: Int = 0,
)

/**
 * 照明设备能力示例。
 */
interface LightCapability : Capability {
    suspend fun setBrightness(value: Int)
    suspend fun setColor(r: Int, g: Int, b: Int)
    fun observeBrightness(): Flow<Int>
}
