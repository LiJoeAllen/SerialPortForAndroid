package mcu.runtime

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.map
import kotlin.reflect.KClass
import mcu.core.Message
import mcu.core.Transport
import mcu.device.DeviceController
import mcu.device.RetryPolicy

/**
 * 多设备连接管理器 —— 统一管理多个 MCU 设备连接。
 *
 * ```kotlin
 * val hub = McuHub()
 * hub.connect("freezer-1", FreezerV101Protocol::class, serial1)
 * hub.connect("lock-36", Lock36Protocol::class, serial2)
 *
 * hub["freezer-1"]?.send(FreezerV101Protocol.SetTemp(5f))
 * hub["lock-36"]?.fire(Lock36Protocol.Unlock(0x01u, 0x03u))
 * hub.broadcast(FreezerV101Protocol.Unlock(0x01u, 0x03u))
 *
 * hub.observeAll<FreezerV101Protocol.BoardStatusReport>().collect { event ->
 *     println("[${event.sourceId}] ${event.message}")
 * }
 *
 * hub.shutdown()
 * ```
 */
class McuHub {

    private val connections = mutableMapOf<String, McuConnection<*>>()
    private val scopes = mutableMapOf<String, CoroutineScope>()

    val size: Int get() = connections.size
    val ids: Set<String> get() = connections.keys.toSet()
    val all: Map<String, McuConnection<*>> get() = connections.toMap()

    // ═════════════════════════════════════════════════════════
    //  连接管理
    // ═════════════════════════════════════════════════════════

    suspend fun <T : Any> connect(
        id: String,
        protocolClass: KClass<T>,
        transport: Transport,
        slaveId: Int = -1,
        retryPolicy: RetryPolicy = RetryPolicy.few(2),
    ): McuConnection<T> {
        require(id !in connections) { "设备 '$id' 已注册" }
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val engine = AnnotationProtocol(protocolClass, slaveId)
        val parser = engine.createFrameParser()
        val ctrl = DeviceController(transport, engine, parser, scope)
        ctrl.start()
        val conn = McuConnection<T>(ctrl, engine, scope, retryPolicy)
        connections[id] = conn
        scopes[id] = scope
        return conn
    }

    fun register(id: String, connection: McuConnection<*>) {
        require(id !in connections) { "设备 '$id' 已注册" }
        connections[id] = connection
    }

    @Suppress("UNCHECKED_CAST")
    operator fun <T : Any> get(id: String): McuConnection<T>? = connections[id] as? McuConnection<T>

    suspend fun remove(id: String) {
        connections.remove(id)?.disconnect()
        scopes.remove(id)?.cancel()
    }

    suspend fun shutdown() {
        connections.keys.toList().forEach { remove(it) }
    }

    // ═════════════════════════════════════════════════════════
    //  发送
    // ═════════════════════════════════════════════════════════

    suspend fun send(id: String, cmd: Any, timeoutMs: Long = 5000): Message? {
        val conn = connections[id] ?: return null
        return conn.send(cmd, timeoutMs)
    }

    suspend fun fire(id: String, cmd: Any) {
        connections[id]?.fire(cmd)
    }

    suspend fun broadcast(cmd: Any) {
        connections.values.forEach { try { it.fire(cmd) } catch (_: Exception) {} }
    }

    suspend fun broadcastAndWait(cmd: Any, timeoutMs: Long = 5000): Map<String, Message?> {
        val r = mutableMapOf<String, Message?>()
        for ((id, c) in connections) try { r[id] = c.send(cmd, timeoutMs) } catch (_: Exception) { r[id] = null }
        return r
    }

    // ═════════════════════════════════════════════════════════
    //  观察
    // ═════════════════════════════════════════════════════════

    @Suppress("UNCHECKED_CAST")
    fun <T : Any> observe(id: String, kClass: KClass<T>): Flow<T> {
        val conn = connections[id] ?: return emptyFlow()
        return conn.messages.filter { kClass.isInstance(it) }.map { it as T }
    }

    @Suppress("UNCHECKED_CAST")
    fun <T : Any> observeAll(kClass: KClass<T>): Flow<McuHubEvent<T>> {
        val flows = connections.entries.map { (id, conn) ->
            conn.messages.filter { kClass.isInstance(it) }.map { McuHubEvent(id, it as T) }
        }
        return if (flows.isEmpty()) emptyFlow()
        else flows.reduce { a, b -> merge(a, b) }
    }
}

data class McuHubEvent<T : Any>(
    val sourceId: String,
    val message: T,
)
