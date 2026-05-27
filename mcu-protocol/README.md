# mcu-protocol — 协议实现层

**纯 Kotlin JVM 模块。** 提供常用协议实现和编解码工具。

## 校验算法

| 类 | 算法 | 字节数 | 适用场景 |
|----|------|--------|---------|
| `Crc8` | CRC-8 (poly 0x31) | 1 | 1-Wire, Dallas 传感器 |
| `Crc16Modbus` | CRC-16/MODBUS (poly 0x8005) | 2 | ModBus, 冰柜, 锁控板 |
| `Crc16Ccitt` | CRC-16/CCITT (poly 0x1021) | 2 | X.25, HDLC |
| `XorChecksum` | XOR | 1 | WT24, 36路锁控板 |
| `SumChecksum` | SUM | 1 | 简单校验 |

## 帧解析器

| 类 | 类型 | 适用场景 |
|----|------|---------|
| `FixedLengthFrameParser` | 定长 | M109E (20 字节定长) |
| `LengthFrameParser` | 长度前缀 | 大多数自定义协议 |
| `HeaderTailFrameParser` | 头尾标记 | 有固定帧头帧尾的协议 |

## ModBus RTU

```kotlin
// 继承 ModbusRtuProtocol 实现自定义协议
class TempSensorProtocol(slaveId: Int = 1) : ModbusRtuProtocol(slaveId) {

    override fun encodeCommand(command: Command): ModbusPayload = when (command) {
        is ReadTemp -> ModbusPayload.readHoldingRegisters(0x0000, 1)
        else -> error("unsupported command: $command")
    }

    override fun decodeMessage(function: Int, data: ByteArray): Message? = when (function) {
        0x03 -> TempReport(parseTemp(data))
        else -> null
    }

    private fun parseTemp(data: ByteArray): Float {
        val raw = ((data[0].toInt() and 0xFF) shl 8) or (data[1].toInt() and 0xFF)
        return raw.toFloat() / 10f
    }
}

// 使用
val protocol = TempSensorProtocol(slaveId = 1)
val bytes = protocol.encode(ReadTemp())
val msg = protocol.decode(bytes)
```

## 发布

```bash
gradlew :mcu-protocol:publishReleasePublicationToMavenLocal
```

坐标：`io.github.heavenlybook:mcu-protocol:1.0.0-SNAPSHOT`
