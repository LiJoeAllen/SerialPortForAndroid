package serialport.android.mcu.device.freezer

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filterIsInstance
import serialport.android.mcu.device.DeviceController
import serialport.android.mcu.device.freezer.FreezerMessage.IRTriggerReport

/**
 * 小冻柜能力 —— 锁控制。
 */
interface FreezerLockCapability {
    suspend fun queryLock(index: Int): Boolean
    suspend fun unlock(index: Int)
    suspend fun queryDoor(index: Int): Boolean
    fun observeLockStatus(): Flow<FreezerMessage.LockStatusReport>
}

/**
 * 小冻柜能力 —— 灯光控制。
 */
interface FreezerLightCapability {
    /** 设置广告灯模式 0=auto, 1=manual */
    suspend fun setAdLightMode(mode: Int, delaySec: Int = 10)

    /** 手动开关广告灯 */
    suspend fun setAdLight(on: Boolean)

    /** 设置柜灯模式 0=auto, 1=manual */
    suspend fun setCabinetLightMode(mode: Int, delaySec: Int = 10)

    /** 手动开关柜灯 */
    suspend fun setCabinetLight(on: Boolean)
}

/**
 * 小冻柜能力 —— 红外触发。
 */
interface FreezerIRCapability {
    /** 设置红外模式 0=主动上报, 1=被动查询 */
    suspend fun setIRMode(mode: Int, delaySec: Int = 10)

    /** 红外触发事件流 */
    fun observeIRTrigger(): Flow<IRTriggerReport>
}

/**
 * 小冻柜能力 —— 温控器。
 */
interface FreezerThermostatCapability {
    suspend fun setThermostat(on: Boolean)
    suspend fun setTemp(celsius: Float)
    suspend fun autoDefrost(intervalHours: Int, durationMinutes: Int)
    suspend fun manualDefrost(durationMinutes: Int)
    suspend fun queryBoardStatus(): FreezerMessage.BoardStatusReport
    fun observeBoardStatus(): Flow<FreezerMessage.BoardStatusReport>
}

/**
 * 小冻柜驱动板 V101 设备实现。
 */
class FreezerV101Device(
    private val controller: DeviceController,
) : FreezerLockCapability, FreezerLightCapability, FreezerIRCapability,
    FreezerThermostatCapability {

    // ── Lock ───────────────────────────────────────────

    override suspend fun queryLock(index: Int): Boolean {
        val msg = controller.sendAndWait(
            command = FreezerCommand.LockQuery(index),
            ackMatcher = { it is FreezerMessage.LockStatusReport && it.index == index },
        ) ?: error("No response to lock query")
        return (msg as FreezerMessage.LockStatusReport).locked
    }

    override suspend fun unlock(index: Int) {
        controller.send(FreezerCommand.Unlock(index))
    }

    override suspend fun queryDoor(index: Int): Boolean {
        val msg = controller.sendAndWait(
            command = FreezerCommand.DoorQuery(index),
            ackMatcher = { it is FreezerMessage.DoorStatusReport && it.index == index },
        ) ?: error("No response to door query")
        return (msg as FreezerMessage.DoorStatusReport).open
    }

    override fun observeLockStatus(): Flow<FreezerMessage.LockStatusReport> =
        controller.messages.filterIsInstance<FreezerMessage.LockStatusReport>()

    // ── Light ──────────────────────────────────────────

    override suspend fun setAdLightMode(mode: Int, delaySec: Int) {
        controller.send(FreezerCommand.AdLightMode(mode, delaySec))
    }

    override suspend fun setAdLight(on: Boolean) {
        controller.send(FreezerCommand.AdLightSwitch(on))
    }

    override suspend fun setCabinetLightMode(mode: Int, delaySec: Int) {
        controller.send(FreezerCommand.CabinetLightMode(mode, delaySec))
    }

    override suspend fun setCabinetLight(on: Boolean) {
        controller.send(FreezerCommand.CabinetLightSwitch(on))
    }

    // ── IR ─────────────────────────────────────────────

    override suspend fun setIRMode(mode: Int, delaySec: Int) {
        controller.send(FreezerCommand.IRMode(mode, delaySec))
    }

    override fun observeIRTrigger(): Flow<IRTriggerReport> =
        controller.messages.filterIsInstance<IRTriggerReport>()

    // ── Thermostat ─────────────────────────────────────

    override suspend fun setThermostat(on: Boolean) {
        controller.send(FreezerCommand.ThermostatSwitch(on))
    }

    override suspend fun setTemp(celsius: Float) {
        controller.send(FreezerCommand.SetTemp(celsius))
    }

    override suspend fun autoDefrost(intervalHours: Int, durationMinutes: Int) {
        controller.send(FreezerCommand.AutoDefrost(intervalHours, durationMinutes))
    }

    override suspend fun manualDefrost(durationMinutes: Int) {
        controller.send(FreezerCommand.ManualDefrost(durationMinutes))
    }

    override suspend fun queryBoardStatus(): FreezerMessage.BoardStatusReport {
        val msg = controller.sendAndWait(
            command = FreezerCommand.BoardStatusQuery,
            ackMatcher = { it is FreezerMessage.BoardStatusReport },
        ) ?: error("No response to board status query")
        return msg as FreezerMessage.BoardStatusReport
    }

    override fun observeBoardStatus(): Flow<FreezerMessage.BoardStatusReport> =
        controller.messages.filterIsInstance<FreezerMessage.BoardStatusReport>()
}
