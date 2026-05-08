package serialport.android.mcu.device.m109e

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.map
import serialport.android.mcu.device.DeviceController
import serialport.android.mcu.device.RetryPolicy

/**
 * M109E 售货机能力 —— 电机控制。
 */
interface VendingMotorCapability {
    /** 查询电机运行状态 */
    suspend fun pollMotor(): M109EMessage.MotorStatusReport

    /** 启动电机 */
    suspend fun runMotor(command: M109ECommand.MotorRun): M109EMessage.MotorRunResult

    /** 电机状态流 */
    fun observeMotorStatus(): Flow<M109EMessage.MotorStatusReport>
}

/**
 * M109E 售货机能力 —— 传感器。
 */
interface VendingSensorCapability {
    /** 读温度 */
    suspend fun readTemp(): Float

    /** 读温湿度 */
    suspend fun readRHTemp(): Pair<Float, Float>

    /** 光幕开关 */
    suspend fun setLaser(on: Boolean)

    /** 读光幕状态 */
    suspend fun readLaser(): Int

    /** 读光幕遮挡计数 */
    suspend fun readLaserCount(): Int

    /** 温度流 */
    fun observeTemp(): Flow<Float>
}

/**
 * M109E 售货机能力 —— 数字 IO。
 */
interface VendingDigitalIOCapability {
    /** 开关量输出 */
    suspend fun writeDO(channel: Int, on: Boolean)

    /** 读开关量输入 */
    suspend fun readDI(): M109EMessage.ReadDIReport

    /** 读电机开关 */
    suspend fun readSwitch(motorIndex: Int): Int

    /** 读层开关 */
    suspend fun readLayerSwitch(): List<Int>
}

/**
 * M109E 售货机控制卡设备实现。
 */
class M109EDevice(
    private val controller: DeviceController,
) : VendingMotorCapability, VendingSensorCapability, VendingDigitalIOCapability {

    override suspend fun pollMotor(): M109EMessage.MotorStatusReport {
        val msg = controller.sendAndWait(
            command = M109ECommand.MotorPoll,
            ackMatcher = { it is M109EMessage.MotorStatusReport },
        ) ?: error("No response to motor poll")
        return msg as M109EMessage.MotorStatusReport
    }

    override suspend fun runMotor(command: M109ECommand.MotorRun): M109EMessage.MotorRunResult {
        val msg = controller.sendAndWait(
            command = command,
            ackMatcher = { it is M109EMessage.MotorRunResult },
            retry = RetryPolicy.few(1),
        ) ?: error("No response to motor run")
        return msg as M109EMessage.MotorRunResult
    }

    override fun observeMotorStatus(): Flow<M109EMessage.MotorStatusReport> =
        controller.messages.filterIsInstance<M109EMessage.MotorStatusReport>()

    override suspend fun readTemp(): Float {
        val msg = controller.sendAndWait(
            command = M109ECommand.ReadTemp,
            ackMatcher = { it is M109EMessage.TempReport },
        ) ?: error("No response to temp query")
        return (msg as M109EMessage.TempReport).celsius
    }

    override suspend fun readRHTemp(): Pair<Float, Float> {
        val msg = controller.sendAndWait(
            command = M109ECommand.ReadRHTemp,
            ackMatcher = { it is M109EMessage.RHTempReport },
        ) ?: error("No response to RH/temp query")
        val r = msg as M109EMessage.RHTempReport
        return r.celsius to r.humidity
    }

    override suspend fun setLaser(on: Boolean) {
        controller.send(M109ECommand.LaserControl(on))
    }

    override suspend fun readLaser(): Int {
        val msg = controller.sendAndWait(
            command = M109ECommand.ReadLaser,
            ackMatcher = { it is M109EMessage.ReadLaserReport },
        ) ?: error("No response to laser query")
        return (msg as M109EMessage.ReadLaserReport).status
    }

    override suspend fun readLaserCount(): Int {
        val msg = controller.sendAndWait(
            command = M109ECommand.ReadLaserCount,
            ackMatcher = { it is M109EMessage.LaserCountReport },
        ) ?: error("No response to laser count query")
        return (msg as M109EMessage.LaserCountReport).count
    }

    override fun observeTemp(): Flow<Float> =
        controller.messages.filterIsInstance<M109EMessage.TempReport>().map { it.celsius }

    override suspend fun writeDO(channel: Int, on: Boolean) {
        controller.send(M109ECommand.WriteDO(channel, on))
    }

    override suspend fun readDI(): M109EMessage.ReadDIReport {
        val msg = controller.sendAndWait(
            command = M109ECommand.ReadDI,
            ackMatcher = { it is M109EMessage.ReadDIReport },
        ) ?: error("No response to DI query")
        return msg as M109EMessage.ReadDIReport
    }

    override suspend fun readSwitch(motorIndex: Int): Int {
        val msg = controller.sendAndWait(
            command = M109ECommand.ReadSingleSwitch(motorIndex),
            ackMatcher = { it is M109EMessage.ReadSwitchReport && (it as M109EMessage.ReadSwitchReport).motorIndex == motorIndex },
        ) ?: error("No response to switch query")
        return (msg as M109EMessage.ReadSwitchReport).state
    }

    override suspend fun readLayerSwitch(): List<Int> {
        val msg = controller.sendAndWait(
            command = M109ECommand.ReadLayerSwitch,
            ackMatcher = { it is M109EMessage.ReadLayerSwitchReport },
        ) ?: error("No response to layer switch query")
        return (msg as M109EMessage.ReadLayerSwitchReport).states
    }
}
