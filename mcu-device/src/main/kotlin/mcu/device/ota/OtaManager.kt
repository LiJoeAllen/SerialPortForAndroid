package mcu.device.ota

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import mcu.device.DeviceController
import mcu.device.RetryPolicy
import java.io.IOException
import kotlin.coroutines.CoroutineContext

/**
 * OTA 升级管理器 —— 编排完整升级流程。
 *
 * ## 升级流程
 *
 * ```
 * ① 进入升级模式 → 等待 ACK
 * ② 分包发送固件 → 每包等待 ACK（含重试）
 * ③ 校验固件 → 等待结果
 * ④ 重启设备
 * ```
 *
 * ## 使用方式
 *
 * ```
 * val otaManager = OtaManager(controller, otaProtocol)
 * otaManager.progress.collect { progress ->
 *     ui.updateProgress(progress.percent)
 * }
 * otaManager.startUpdate(firmware)
 * ```
 */
class OtaManager(
    private val controller: DeviceController,
    private val otaProtocol: OtaProtocol,
    private val parentContext: CoroutineContext = Dispatchers.IO,
) {
    private val scope = CoroutineScope(parentContext + SupervisorJob())

    private val _state = MutableStateFlow(OtaState.IDLE)
    private val _progress = MutableStateFlow(OtaProgress.EMPTY)

    /** OTA 状态流。 */
    val state: StateFlow<OtaState> = _state.asStateFlow()

    /** 升级进度流。 */
    val progress: StateFlow<OtaProgress> = _progress.asStateFlow()

    private var updateJob: Job? = null

    /**
     * 开始固件升级。
     *
     * @param firmware 固件数据
     * @param retry   每包重试策略
     */
    suspend fun startUpdate(firmware: FirmwareInfo, retry: RetryPolicy = RetryPolicy.few(2)) {
        val state = _state.value
        if (state == OtaState.ENTERING || state == OtaState.TRANSFERRING ||
            state == OtaState.VERIFYING || state == OtaState.REBOOTING
        ) {
            throw IOException("OTA already in progress")
        }

        updateJob?.cancel()
        updateJob = scope.launch {
            try {
                // ① 进入升级模式
                _state.value = OtaState.ENTERING
                _progress.value = OtaProgress(state = OtaState.ENTERING, percent = 0f)
                enterUpdateMode()

                // ② 分包发送
                _state.value = OtaState.TRANSFERRING
                sendFirmware(firmware, retry)

                // ③ 校验
                _state.value = OtaState.VERIFYING
                _progress.value = OtaProgress(state = OtaState.VERIFYING, percent = 95f)
                verifyFirmware()

                // ④ 重启
                _state.value = OtaState.REBOOTING
                _progress.value = OtaProgress(state = OtaState.REBOOTING, percent = 100f)
                rebootDevice()

                _state.value = OtaState.COMPLETED
                _progress.value = OtaProgress(state = OtaState.COMPLETED, percent = 100f)
            } catch (e: CancellationException) {
                // 用户调用 cancel() 时已先把状态置为 IDLE，这里不要覆盖回 FAILED
                if (_state.value != OtaState.IDLE) {
                    _state.value = OtaState.FAILED
                    _progress.value = OtaProgress(
                        state = OtaState.FAILED,
                        percent = _progress.value.percent,
                        error = e
                    )
                }
                throw e
            } catch (e: Exception) {
                _state.value = OtaState.FAILED
                _progress.value = OtaProgress(
                    state = OtaState.FAILED,
                    percent = _progress.value.percent,
                    error = e
                )
            }
        }
        updateJob?.join()
    }

    /** 取消升级。 */
    fun cancel() {
        // 先置 IDLE 再取消协程，避免被取消协程的 catch 把状态覆盖为 FAILED
        _state.value = OtaState.IDLE
        _progress.value = OtaProgress.EMPTY
        updateJob?.cancel()
    }

    private suspend fun enterUpdateMode() {
        val ack = controller.sendAndWait(
            command = otaProtocol.encodeEnterUpdate(),
            ackMatcher = otaProtocol.enterAckMatcher,
            timeoutMs = 10000,
            retry = RetryPolicy.few(2),
        ) ?: throw IOException("Failed to enter update mode: no ACK")
    }

    private suspend fun sendFirmware(firmware: FirmwareInfo, retry: RetryPolicy) {
        val total = firmware.totalPackets
        for (i in 0 until total) {
            if (!isActive()) throw CancellationException("OTA cancelled")

            val packet = firmware.getPacket(i)
            val ack = controller.sendAndWait(
                command = otaProtocol.encodeFirmwarePacket(i, packet, total),
                ackMatcher = otaProtocol.packetAckMatcher(i),
                timeoutMs = 3000,
                retry = retry,
            ) ?: throw IOException("Packet $i failed: no ACK")

            val percent = (i + 1).toFloat() / total * 90f + 5f // 5%~95% for transfer
            _progress.value = OtaProgress(
                state = OtaState.TRANSFERRING,
                currentPacket = i + 1,
                totalPackets = total,
                percent = percent,
            )
        }
    }

    private suspend fun verifyFirmware() {
        val result = controller.sendAndWait(
            command = otaProtocol.encodeVerify(),
            ackMatcher = otaProtocol.verifyMatcher,
            timeoutMs = 30000,
            retry = RetryPolicy.few(2),
        ) ?: throw IOException("Verify failed: no response")

        if (!otaProtocol.verifyMatcher(result)) {
            throw IOException("Firmware verification failed")
        }
    }

    private suspend fun rebootDevice() {
        controller.send(otaProtocol.encodeReboot())
        delay(2000)
    }

    private fun isActive(): Boolean = updateJob?.isActive != false
}

/** OTA 阶段状态。 */
enum class OtaState {
    IDLE, ENTERING, TRANSFERRING, VERIFYING, REBOOTING, COMPLETED, FAILED
}

/** OTA 进度。 */
data class OtaProgress(
    val state: OtaState = OtaState.IDLE,
    val currentPacket: Int = 0,
    val totalPackets: Int = 0,
    val percent: Float = 0f,
    val error: Throwable? = null,
) {
    companion object {
        val EMPTY = OtaProgress()
    }
}
