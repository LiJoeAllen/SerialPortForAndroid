package serialport.android.mcu.device

/**
 * 多设备管理器 —— 管理多个 [DeviceController] 实例。
 *
 * ## 使用方式
 *
 * ```
 * val manager = DeviceManager()
 *
 * // 注册多台设备
 * manager.register("heater-1", controller1)
 * manager.register("heater-2", controller2)
 *
 * // 批量操作
 * manager.startAll()
 * manager.stopAll()
 *
 * // 单设备操作
 * val heater = manager.get<HeaterCapability>("heater-1")
 * heater?.setTemp(5f)
 * ```
 */
class DeviceManager {

    private val devices = mutableMapOf<String, DeviceController>()
    private val capabilities = mutableMapOf<String, Any>()

    /** 注册设备。 */
    fun register(id: String, controller: DeviceController, capability: Any? = null) {
        devices[id] = controller
        if (capability != null) {
            capabilities[id] = capability
        }
    }

    /** 注销设备。 */
    fun unregister(id: String) {
        devices.remove(id)
        capabilities.remove(id)
    }

    /** 获取设备控制器。 */
    fun getController(id: String): DeviceController? = devices[id]

    /** 获取设备能力。 */
    @Suppress("UNCHECKED_CAST")
    fun <T : Any> getCapability(id: String): T? = capabilities[id] as? T

    /** 启动所有设备。 */
    suspend fun startAll() {
        devices.values.forEach { it.start() }
    }

    /** 停止所有设备。 */
    suspend fun stopAll() {
        devices.values.forEach { it.stop() }
    }

    /** 已注册设备数量。 */
    val count: Int get() = devices.size

    /** 所有设备 ID。 */
    val ids: Set<String> get() = devices.keys.toSet()
}
