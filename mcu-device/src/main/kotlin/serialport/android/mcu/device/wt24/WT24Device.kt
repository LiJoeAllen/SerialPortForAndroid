package serialport.android.mcu.device.wt24

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filterIsInstance
import serialport.android.mcu.device.DeviceController
import serialport.android.mcu.device.RetryPolicy

/**
 * WT24 格子柜锁控板能力。
 */
interface WT24LockCapability {
    /** 读取单个锁状态 */
    suspend fun readLock(lockIndex: Int): WT24Message.SingleLockStatus

    /** 读取全部锁状态 */
    suspend fun readAll(): WT24Message.AllStatusReport

    /** 开启单个锁 */
    suspend fun openLock(lockIndex: Int): WT24Message.OpenLockResult

    /** 开启全部锁。返回每条结果流。 */
    suspend fun openAll(): Flow<WT24Message.OpenLockResult>

    /** 组合开锁（按位图）。返回每条结果流。 */
    suspend fun comboOpen(
        bitmap24_17: Int,
        bitmap16_9: Int,
        bitmap8_1: Int
    ): Flow<WT24Message.OpenLockResult>

    /** 实时开锁结果流 */
    fun observeResults(): Flow<WT24Message.OpenLockResult>
}

/**
 * WT24 格子柜锁控板设备实现。
 *
 * 注意：WT24 的板卡地址由拨码开关设定，需在构造时指定。
 *
 * @param addr 板卡地址 (1~15)
 */
class WT24Device(
    private val controller: DeviceController,
    private val addr: Int = 1,
) : WT24LockCapability {

    init {
        require(addr in 1..15) { "addr must be 1..15" }
    }

    override suspend fun readLock(lockIndex: Int): WT24Message.SingleLockStatus {
        val msg = controller.sendAndWait(
            command = WT24Command.ReadLock(addr, lockIndex),
            ackMatcher = {
                it is WT24Message.SingleLockStatus &&
                        it.addr == addr && it.lockIndex == lockIndex
            },
        ) ?: error("No response from WT24 addr=$addr lock=$lockIndex")
        return msg as WT24Message.SingleLockStatus
    }

    override suspend fun readAll(): WT24Message.AllStatusReport {
        val msg = controller.sendAndWait(
            command = WT24Command.ReadAll(addr),
            ackMatcher = { it is WT24Message.AllStatusReport && it.addr == addr },
        ) ?: error("No response from WT24 addr=$addr")
        return msg as WT24Message.AllStatusReport
    }

    override suspend fun openLock(lockIndex: Int): WT24Message.OpenLockResult {
        val msg = controller.sendAndWait(
            command = WT24Command.OpenLock(addr, lockIndex),
            ackMatcher = {
                it is WT24Message.OpenLockResult &&
                        it.addr == addr && it.lockIndex == lockIndex
            },
            // 开锁可能需要等待机械动作
            timeoutMs = 3000,
            retry = RetryPolicy.few(1),
        ) ?: error("No response from WT24 addr=$addr lock=$lockIndex")
        return msg as WT24Message.OpenLockResult
    }

    override suspend fun openAll(): Flow<WT24Message.OpenLockResult> {
        controller.send(WT24Command.OpenAll(addr))
        // 全开会收到多条回复，通过 observeResults 获取
        return controller.messages.filterIsInstance<WT24Message.OpenLockResult>()
    }

    override suspend fun comboOpen(
        bitmap24_17: Int, bitmap16_9: Int, bitmap8_1: Int,
    ): Flow<WT24Message.OpenLockResult> {
        controller.send(WT24Command.ComboOpen(addr, bitmap24_17, bitmap16_9, bitmap8_1))
        return controller.messages.filterIsInstance<WT24Message.OpenLockResult>()
    }

    override fun observeResults(): Flow<WT24Message.OpenLockResult> =
        controller.messages.filterIsInstance<WT24Message.OpenLockResult>()
}
