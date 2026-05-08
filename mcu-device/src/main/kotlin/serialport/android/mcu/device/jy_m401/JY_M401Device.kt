package serialport.android.mcu.device.jy_m401

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filterIsInstance
import serialport.android.mcu.device.DeviceController

/**
 * JY-M401 锁控板能力 —— 锁控制。
 */
interface LockCapability {
    /** 查询锁状态，true=已锁 */
    suspend fun queryLock(index: Int): Boolean

    /** 开锁 */
    suspend fun unlock(index: Int)

    /** 查询门状态，true=打开 */
    suspend fun queryDoor(index: Int): Boolean

    /** 实时锁状态流 */
    fun observeLockStatus(): Flow<JY_M401Message.LockStatusReport>
}

/**
 * JY-M401 锁控板能力 —— 温控器。
 */
interface ThermostatCapability {
    /** 开关温控 */
    suspend fun setThermostat(on: Boolean)

    /** 设置温度 */
    suspend fun setTemp(celsius: Float)

    /** 自动化霜 */
    suspend fun autoDefrost(intervalHours: Int, durationMinutes: Int)

    /** 手动化霜 */
    suspend fun manualDefrost(durationMinutes: Int)

    /** 查询温控状态 */
    suspend fun queryThermostatStatus(): JY_M401Message.ThermostatStatusReport

    /** 查询供电状态 */
    suspend fun queryPower(): JY_M401Message.PowerReport

    /** 实时温控状态流 */
    fun observeThermostatStatus(): Flow<JY_M401Message.ThermostatStatusReport>
}

/**
 * JY-M401 锁控板设备实现。
 */
class JY_M401Device(
    private val controller: DeviceController,
) : LockCapability, ThermostatCapability {

    override suspend fun queryLock(index: Int): Boolean {
        val msg = controller.sendAndWait(
            command = JY_M401Command.LockQuery(index),
            ackMatcher = { it is JY_M401Message.LockStatusReport && (it as JY_M401Message.LockStatusReport).index == index },
        ) ?: error("No response to lock query")
        return (msg as JY_M401Message.LockStatusReport).locked
    }

    override suspend fun unlock(index: Int) {
        controller.send(JY_M401Command.Unlock(index))
    }

    override suspend fun queryDoor(index: Int): Boolean {
        val msg = controller.sendAndWait(
            command = JY_M401Command.DoorQuery(index),
            ackMatcher = { it is JY_M401Message.DoorStatusReport && (it as JY_M401Message.DoorStatusReport).index == index },
        ) ?: error("No response to door query")
        return (msg as JY_M401Message.DoorStatusReport).open
    }

    override fun observeLockStatus(): Flow<JY_M401Message.LockStatusReport> =
        controller.messages.filterIsInstance<JY_M401Message.LockStatusReport>()

    override suspend fun setThermostat(on: Boolean) {
        controller.send(JY_M401Command.ThermostatSwitch(on))
    }

    override suspend fun setTemp(celsius: Float) {
        controller.send(JY_M401Command.SetTemp(celsius))
    }

    override suspend fun autoDefrost(intervalHours: Int, durationMinutes: Int) {
        controller.send(JY_M401Command.AutoDefrost(intervalHours, durationMinutes))
    }

    override suspend fun manualDefrost(durationMinutes: Int) {
        controller.send(JY_M401Command.ManualDefrost(durationMinutes))
    }

    override suspend fun queryThermostatStatus(): JY_M401Message.ThermostatStatusReport {
        val msg = controller.sendAndWait(
            command = JY_M401Command.ThermostatStatusQuery,
            ackMatcher = { it is JY_M401Message.ThermostatStatusReport },
        ) ?: error("No response to thermostat query")
        return msg as JY_M401Message.ThermostatStatusReport
    }

    override suspend fun queryPower(): JY_M401Message.PowerReport {
        val msg = controller.sendAndWait(
            command = JY_M401Command.PowerQuery,
            ackMatcher = { it is JY_M401Message.PowerReport },
        ) ?: error("No response to power query")
        return msg as JY_M401Message.PowerReport
    }

    override fun observeThermostatStatus(): Flow<JY_M401Message.ThermostatStatusReport> =
        controller.messages.filterIsInstance<JY_M401Message.ThermostatStatusReport>()
}
