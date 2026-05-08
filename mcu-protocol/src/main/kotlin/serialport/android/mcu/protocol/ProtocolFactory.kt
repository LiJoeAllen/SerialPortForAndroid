package serialport.android.mcu.protocol

import serialport.android.mcu.core.Protocol

/**
 * 协议工厂 —— 运行时动态切换协议。
 *
 * 根据设备类型或协议标识，创建对应的 [Protocol] 实例：
 * ```
 * val protocol = ProtocolFactory.create("MODBUS_RTU")
 * val protocol = ProtocolFactory.create("HAIER_V1")
 * ```
 */
object ProtocolFactory {

    private val registry = mutableMapOf<String, () -> Protocol>()

    /** 注册协议创建器。 */
    fun register(key: String, factory: () -> Protocol) {
        registry[key] = factory
    }

    /** 创建协议实例。@throws IllegalArgumentException 未注册时 */
    fun create(key: String): Protocol {
        return registry[key]?.invoke()
            ?: throw IllegalArgumentException("Unknown protocol: $key. Available: ${registry.keys}")
    }

    /** 是否已注册。 */
    fun isRegistered(key: String): Boolean = key in registry
}
