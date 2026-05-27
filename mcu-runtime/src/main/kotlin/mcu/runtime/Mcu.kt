package mcu.runtime

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlin.reflect.KClass
import mcu.annotation.McuProtocol
import mcu.core.Transport
import mcu.device.DeviceController
import mcu.device.RetryPolicy

/**
 * MCU 通信框架的门面类 —— 一键建立注解驱动的设备连接。
 *
 * ## 使用方式
 *
 * ```kotlin
 * @McuProtocol(header = [0xAA, 0x55], checksum = ChecksumField(CRC16_MODBUS))
 * sealed interface 我的协议 {
 *     @Request(command = 0x01)
 *     @Response(command = 0x81)
 *     data class 设置温度(@Field(0, scaling = 10f) val 温度: Float) : McuCommand, McuMessage
 * }
 *
 * // 创建连接
 * val 连接 = Mcu.connect(我的协议::class, 传输层)
 * 连接.send(我的协议.设置温度(5f))
 * 连接.disconnect()
 * ```
 */
object Mcu {

    /**
     * 创建并打开 MCU 连接。
     *
     * @param T             注解协议 sealed interface 的类型
     * @param protocolClass 标注了 [McuProtocol] 的 sealed interface
     * @param transport     传输层实例（串口/蓝牙/TCP/USB）
     * @param scope         协程作用域
     * @param retryPolicy   命令重试策略
     * @return 连接句柄
     */
    suspend fun <T : Any> connect(
        protocolClass: KClass<T>,
        transport: Transport,
        scope: CoroutineScope = CoroutineScope(Dispatchers.IO + SupervisorJob()),
        retryPolicy: RetryPolicy = RetryPolicy.few(2),
    ): McuConnection<T> {
        val engine = AnnotationProtocol(protocolClass)
        val parser = engine.createFrameParser()
        val controller = DeviceController(
            transport = transport,
            protocol = engine,
            frameParser = parser,
            scope = scope,
        )
        controller.start()
        return McuConnection(controller, engine, scope, retryPolicy)
    }
}
