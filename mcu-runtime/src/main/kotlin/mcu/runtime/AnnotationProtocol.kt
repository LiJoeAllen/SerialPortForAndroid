package mcu.runtime

import kotlin.reflect.KClass
import kotlin.reflect.full.companionObject
import kotlin.reflect.full.companionObjectInstance
import kotlin.reflect.full.findAnnotation
import kotlin.reflect.full.memberProperties
// sealedSubclasses is a direct member of KClass in Kotlin 2.x
import mcu.annotation.*
import mcu.core.*
import mcu.protocol.FixedLengthFrameParser
import mcu.protocol.LengthFrameParser

/**
 * 注解协议引擎 —— 通过反射读取 [McuProtocol] / [Request] / [Response] / [Event] / [Field] 注解，
 * 自动实现 [Protocol] 接口的 encode/decode。
 *
 * ## 工作原理
 *
 * ```
 * 构造时：扫描 sealed interface 的所有嵌套类 → 建立命令/响应/事件映射表
 * encode(): 查命令映射 → 字段序列化 → 装配帧
 * decode(): 校验帧 → 提取命令字节 → 查响应/事件映射 → 字段反序列化
 * ```
 *
 * ## 支持帧结构
 *
 * ```
 * [HEADER] [LENGTH] [PREFIX_BYTES] [COMMAND] [PAYLOAD...] [CHECKSUM]
 * ```
 * 每一段都可选（通过 @McuProtocol 参数控制）。
 *
 * @param protocolClass 标注了 [McuProtocol] 的 sealed interface 的 KClass
 * @param slaveId       从机地址（-1 = 无从机地址校验）
 */
class AnnotationProtocol(
    private val protocolClass: KClass<*>,
    private val slaveId: Int = -1,
) : Protocol {

    // ─── 从注解解析的配置 ─────────────────────────────────────
    private val config: ProtocolConfig = parseProtocolConfig()

    // ─── 命令映射表 ───────────────────────────────────────────
    private val requestByCommand: Map<Int, RequestDef>
    private val requestByClass: Map<KClass<*>, RequestDef>
    private val responseByCommand: Map<Int, ResponseDef>
    private val responseByClass: Map<KClass<*>, ResponseDef>
    private val eventByCommand: Map<Int, EventDef>
    private val eventByClass: Map<KClass<*>, EventDef>

    // ─── 校验算法实例 ─────────────────────────────────────────
    private val checksum: Checksum? = ChecksumProvider.create(config.checksumType)

    init {
        val nestedClasses = collectNestedClasses(protocolClass)

        val requests = mutableListOf<RequestDef>()
        val responses = mutableListOf<ResponseDef>()
        val events = mutableListOf<EventDef>()

        for (cls in nestedClasses) {
            val requestAnn = cls.findAnnotation<Request>()
            val responseAnn = cls.findAnnotation<Response>()
            val eventAnn = cls.findAnnotation<Event>()

            if (requestAnn != null) requests.add(RequestDef(cls, requestAnn))
            if (responseAnn != null) responses.add(ResponseDef(cls, responseAnn))
            if (eventAnn != null) events.add(EventDef(cls, eventAnn))
        }

        requestByCommand = requests.associateBy { it.annotation.command }
        requestByClass = requests.associateBy { it.clazz }
        // 冲突消解：同时带 @Request 的条目（如 SetTemp 上的 @Response(0x81) 只是查应答类的元数据）
        // 排在纯响应类之前，associateBy 后写覆盖，保证 decode 命中真正的响应类（如 TempReport）
        responseByCommand = responses
            .sortedBy { if (requestByClass.containsKey(it.clazz)) 0 else 1 }
            .associateBy { it.annotation.command }
        responseByClass = responses.associateBy { it.clazz }
        eventByCommand = events.associateBy { it.annotation.command }
        eventByClass = events.associateBy { it.clazz }
    }

    // ═════════════════════════════════════════════════════════
    //  Protocol 接口实现
    // ═════════════════════════════════════════════════════════

    /**
     * 编码：业务命令 → 完整的帧字节数组。
     *
     * 1. 查命令定义
     * 2. 序列化 [Field] 字段 → 负载
     * 3. 装配：[HEADER] [LENGTH] [PREFIX] [CMD] [PAYLOAD] [CHECKSUM]
     */
    override fun encode(command: Command): ByteArray {
        val cmdObj = command as Any
        val cmdClass = cmdObj::class
        val requestDef = requestByClass[cmdClass]
            ?: throw IllegalArgumentException("Unknown command: ${cmdClass.qualifiedName}")

        val payload = serializePayload(cmdObj)
        return buildFrame(requestDef.annotation.command, payload)
    }

    /**
     * 编码任意协议对象（@Request 命令 / @Response 响应 / @Event 事件）。
     *
     * [encode] 只接受命令；模拟器服务端等场景需要编码响应或主动上报事件，
     * 按对象类上的注解命令号组帧。
     */
    fun encodeObject(obj: Any): ByteArray {
        val cls = obj::class
        val command = requestByClass[cls]?.annotation?.command
            ?: responseByClass[cls]?.annotation?.command
            ?: eventByClass[cls]?.annotation?.command
            ?: throw IllegalArgumentException("Unknown protocol object: ${cls.qualifiedName}")
        return buildFrame(command, serializePayload(obj))
    }

    /**
     * 解码：完整的帧 → 业务消息。
     *
     * 1. 校验帧头
     * 2. 读取长度（或计算定长帧位置）
     * 3. 校验校验和
     * 4. 提取命令 → 查映射表 → 反序列化负载
     */
    override fun decode(frame: ByteArray): Message? {
        val parsed = parseFrame(frame) ?: return null
        val (cmd, payload) = parsed

        // 查表：响应/事件优先（主控端主路径），最后请求（模拟器服务端解码请求帧）
        // 注意部分协议（如 XOR 锁控板）请求与响应共用命令号，响应优先保证原行为不变
        val responseDef = responseByCommand[cmd]
        if (responseDef != null) return deserializeMessage(responseDef.clazz, payload) as? Message

        val eventDef = eventByCommand[cmd]
        if (eventDef != null) return deserializeMessage(eventDef.clazz, payload) as? Message

        val requestDef = requestByCommand[cmd]
        if (requestDef != null) return deserializeMessage(requestDef.clazz, payload) as? Message

        return null
    }

    /**
     * 解码请求帧（模拟器/服务端用）：与 [decode] 相反，优先按 `@Request` 映射解析。
     *
     * 部分协议（如 JY-M401、WT24、M109E）请求与响应共用同一命令号，
     * 主控端用 [decode] 命中响应类，服务端需用本方法命中请求类。
     */
    fun decodeRequest(frame: ByteArray): Message? {
        val parsed = parseFrame(frame) ?: return null
        val (cmd, payload) = parsed

        val requestDef = requestByCommand[cmd]
        if (requestDef != null) return deserializeMessage(requestDef.clazz, payload) as? Message

        val responseDef = responseByCommand[cmd]
        if (responseDef != null) return deserializeMessage(responseDef.clazz, payload) as? Message

        val eventDef = eventByCommand[cmd]
        if (eventDef != null) return deserializeMessage(eventDef.clazz, payload) as? Message

        return null
    }

    /**
     * 解析帧结构：校验帧头/长度/前缀/校验和，提取命令号与负载。
     * @return Pair(命令号, 负载字节)，帧不合法时返回 null
     */
    private fun parseFrame(frame: ByteArray): Pair<Int, ByteArray>? {
        var pos = 0
        pos += validateHeader(frame, pos) ?: return null
        pos += readLength(frame, pos) ?: return null
        pos += validatePrefix(frame, pos) ?: return null

        if (pos >= frame.size) return null
        val cmd = frame[pos].toInt() and 0xFF
        pos += 1

        val payloadEnd = if (config.checksumSize > 0) frame.size - config.checksumSize else frame.size
        val payload = if (pos < payloadEnd) frame.copyOfRange(pos, payloadEnd) else byteArrayOf()

        if (!validateChecksum(frame)) return null
        return Pair(cmd, payload)
    }

    // ─── 公共辅助方法 ─────────────────────────────────────────

    /** 获取某请求的响应类（用于 ACK 匹配），null = 无响应 */
    fun getResponseClass(requestClass: KClass<*>): KClass<*>? {
        val req = requestByClass[requestClass] ?: return null
        if (req.annotation.noResponse) return null
        val resp = req.clazz.findAnnotation<Response>() ?: return null
        return responseByCommand[resp.command]?.clazz
    }

    /** 获取命令映射的请求类 */
    fun getRequestClass(requestClass: KClass<*>): RequestDef? = requestByClass[requestClass]

    /**
     * 创建默认 FrameParser：
     * - 定长协议 → [FixedLengthFrameParser]
     * - 长度字段计入「前缀+命令/数据+校验」的变长协议 → [LengthFrameParser]
     *   （帧总长 = 帧头 + 长度字段 + 长度值；处理串口/网络分包粘包）
     * - 无长度字段且非定长（如 XOR 锁控板）或长度语义无法映射 → null
     */
    fun createFrameParser(): FrameParser? {
        if (config.fixedFrameSize > 0) return FixedLengthFrameParser(config.fixedFrameSize)
        if (config.lengthSize > 0 && !config.lengthIncludesHeader) {
            // 长度值 L = 命令/数据 + lengthExtra；长度字段之后的字节 = 前缀 + 命令/数据 + 校验
            // → 帧总长 = header + lengthSize + L + (prefix.size + checksumSize - lengthExtra)
            val trailing = config.prefix.size - config.lengthExtra + config.checksumSize
            if (trailing >= 0) {
                return LengthFrameParser(
                    lengthFieldOffset = config.header.size,
                    lengthFieldSize = config.lengthSize,
                    lengthIncludesSelf = false,
                    minFrameSize = config.header.size + config.lengthSize,
                    trailingBytes = trailing,
                )
            }
        }
        return null
    }

    // ═════════════════════════════════════════════════════════
    //  帧装配/解析
    // ═════════════════════════════════════════════════════════

    /** 有效前缀（含 slaveId） */
    private val effectivePrefixBytes: ByteArray by lazy {
        val p = config.prefix.toByteArray()
        if (slaveId >= 0) byteArrayOf(slaveId.toByte()) + p else p
    }

    private fun buildFrame(command: Int, payload: ByteArray): ByteArray {
        val headerBytes = config.header.toByteArray()
        val prefixBytes = effectivePrefixBytes
        val cmdByte = command.toByte()
        val body = byteArrayOf(cmdByte) + payload  // 命令 + 负载

        // 长度字段值
        val lengthValue = when {
            config.fixedFrameSize > 0 -> config.fixedFrameSize
            else -> {
                var len = body.size
                if (config.lengthIncludesHeader) len += headerBytes.size + config.lengthSize
                len + config.lengthExtra
            }
        }

        val lengthBytes = when (config.lengthSize) {
            0 -> byteArrayOf()
            1 -> byteArrayOf(lengthValue.toByte())
            2 -> byteArrayOf(((lengthValue shr 8) and 0xFF).toByte(), (lengthValue and 0xFF).toByte())
            else -> byteArrayOf()
        }

        // 固定帧：填充到定长
        val finalBody = if (config.fixedFrameSize > 0) {
            val prefixLen = prefixBytes.size
            val headerLen = headerBytes.size + config.lengthSize
            val used = headerLen + prefixLen + body.size + config.checksumSize
            val pad = config.fixedFrameSize - used
            if (pad > 0) body + ByteArray(pad) else body
        } else body

        val frameWithoutCs = headerBytes + lengthBytes + prefixBytes + finalBody

        // 校验和
        val csBytes = computeChecksum(frameWithoutCs, finalBody, payload)

        return frameWithoutCs + csBytes
    }

    /** 跳过帧头（不校验值，兼容收/发声头不同的协议） */
    private fun validateHeader(frame: ByteArray, pos: Int): Int? {
        if (config.header.isEmpty()) return 0
        if (pos + config.header.size > frame.size) return null
        return config.header.size
    }

    private fun readLength(frame: ByteArray, pos: Int): Int? {
        if (config.lengthSize == 0) {
            // 定长或无长度字段
            if (config.fixedFrameSize > 0) return 0
            return 0
        }
        if (pos + config.lengthSize > frame.size) return null
        // 仅跳过长度字段，不校验值
        return config.lengthSize
    }

    /** 跳过前缀（不校验值，兼容一收一发前缀不同的协议如 美的 01/00） */
    private fun validatePrefix(frame: ByteArray, pos: Int): Int? {
        val ep = effectivePrefixBytes
        if (ep.isEmpty()) return 0
        if (pos + ep.size > frame.size) return null
        return ep.size
    }

    private fun validateChecksum(frame: ByteArray): Boolean {
        if (checksum == null || config.checksumSize == 0) return true
        val targetEnd = frame.size - config.checksumSize
        if (targetEnd < 0) return false

        val prefixLen = effectivePrefixBytes.size
        val target = when (config.checksumTarget) {
            ChecksumTarget.ALL -> frame.copyOfRange(0, targetEnd)
            ChecksumTarget.COMMAND_PAYLOAD -> {
                val headerEnd = config.header.size + config.lengthSize + prefixLen
                frame.copyOfRange(headerEnd, targetEnd)
            }
            ChecksumTarget.PAYLOAD_ONLY -> {
                val cmdPos = config.header.size + config.lengthSize + prefixLen + 1
                frame.copyOfRange(cmdPos, targetEnd)
            }
        }
        val expected = checksum.calculate(target)
        val actual = frame.copyOfRange(targetEnd, frame.size)
        return expected.contentEquals(actual)
    }

    private fun computeChecksum(frameWithoutCs: ByteArray, body: ByteArray, payload: ByteArray): ByteArray {
        if (checksum == null || config.checksumSize == 0) return byteArrayOf()
        val target = when (config.checksumTarget) {
            ChecksumTarget.ALL -> frameWithoutCs
            ChecksumTarget.COMMAND_PAYLOAD -> body
            ChecksumTarget.PAYLOAD_ONLY -> payload
        }
        return checksum.calculate(target)
    }

    // ═════════════════════════════════════════════════════════
    //  序列化/反序列化
    // ═════════════════════════════════════════════════════════

    private fun serializePayload(cmdObj: Any): ByteArray {
        val fields = cmdObj::class.memberProperties
            .filter { it.findAnnotation<Field>() != null }
        if (fields.isEmpty()) return byteArrayOf()
        return FieldSerializer.serializeFields(cmdObj)
    }

    private fun deserializeMessage(cls: KClass<*>, payload: ByteArray): Any {
        val fields = cls.memberProperties.filter { it.findAnnotation<Field>() != null }
        if (fields.isEmpty()) {
            // Kotlin object / data object（如 QueryStatus）：无构造器，取单例
            cls.objectInstance?.let { return it }
            // data class 的无参形态
            val companion = cls.companionObject
            if (companion != null) {
                val inst = companion.memberProperties.firstOrNull { it.name == "INSTANCE" }
                if (inst != null) @Suppress("UNCHECKED_CAST") return inst.call(companion.companionObjectInstance!!) as Any
            }
            @Suppress("UNCHECKED_CAST")
            return cls.constructors.first().call() as Any
        }
        @Suppress("UNCHECKED_CAST")
        return FieldSerializer.deserializeFields(cls as KClass<Any>, payload)
    }

    private fun collectNestedClasses(cls: KClass<*>): List<KClass<*>> {
        return cls.nestedClasses.filter { it != cls.companionObject }
    }

    // ═════════════════════════════════════════════════════════
    //  配置解析
    // ═════════════════════════════════════════════════════════

    private fun parseProtocolConfig(): ProtocolConfig {
        val ann = protocolClass.findAnnotation<McuProtocol>()
            ?: throw IllegalArgumentException("${protocolClass.qualifiedName} must have @McuProtocol")

        val cf = ann.checksum
        val checksumSize = when (cf.type) {
            ChecksumType.NONE -> 0
            ChecksumType.CRC8, ChecksumType.XOR, ChecksumType.SUM, ChecksumType.SUM_INVERTED -> 1
            ChecksumType.CRC16_MODBUS, ChecksumType.CRC16_CCITT -> 2
        }

        return ProtocolConfig(
            header = ann.header.toList(),
            lengthSize = ann.length.size,
            lengthIncludesHeader = ann.length.includesHeader,
            lengthExtra = ann.length.extra,
            prefix = ann.prefixBytes.toList(),
            fixedFrameSize = ann.fixedFrameSize,
            checksumType = cf.type,
            checksumTarget = cf.target,
            checksumSize = checksumSize,
        )
    }

    // ═════════════════════════════════════════════════════════
    //  内部数据结构
    // ═════════════════════════════════════════════════════════

    class RequestDef(val clazz: KClass<*>, val annotation: Request)
    class ResponseDef(val clazz: KClass<*>, val annotation: Response)
    class EventDef(val clazz: KClass<*>, val annotation: Event)

    data class ProtocolConfig(
        val header: List<Int>,
        val lengthSize: Int,
        val lengthIncludesHeader: Boolean = false,
        val lengthExtra: Int = 0,
        val prefix: List<Int>,
        val fixedFrameSize: Int,
        val checksumType: ChecksumType,
        val checksumTarget: ChecksumTarget,
        val checksumSize: Int,
    )

}

/** 将 Int 数组转为 ByteArray */
private fun IntArray.toByteArray(): ByteArray = map { it.toByte() }.toByteArray()
private fun List<Int>.toByteArray(): ByteArray = map { it.toByte() }.toByteArray()

// FixedLengthFrameParser 使用 mcu-protocol 模块的公共实现
