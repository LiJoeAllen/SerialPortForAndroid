# mcu-core — 核心抽象层

**纯 Kotlin JVM 模块，零平台依赖。** 定义了整套 MCU 通信框架的核心接口。

## 接口一览

| 接口 | 文件 | 职责 |
|------|------|------|
| `Message` | `Message.kt` | 设备上报消息的标记接口 |
| `Command` | `Command.kt` | 业务命令的标记接口 |
| `Protocol` | `Protocol.kt` | `Command ↔ ByteArray` 双向转换 |
| `Transport` | `Transport.kt` | 物理层收发（Flow 驱动） |
| `FrameParser` | `FrameParser.kt` | 粘包/半包拆分 |
| `Checksum` | `Checksum.kt` | 校验算法抽象 |
| `Encoder` | `Encoder.kt` | 编码器分离接口 |
| `Decoder` | `Decoder.kt` | 解码器分离接口 |
| `DeviceState` | `DeviceState.kt` | 设备状态机（7 种状态） |
| `Capability` | `Capability.kt` | 设备能力接口 + 示例 |

## 状态机

```
Disconnected → Connecting → Handshaking → Connected
Connected → Disconnected
Connected → Error → Reconnecting → Handshaking → Connected
Connected → Updating → Connected / Error
```

## 使用方式

```kotlin
// 自定义传输层
class MyTransport : Transport { ... }

// 自定义协议
class MyProtocol : Protocol { ... }

// 自定义帧解析
class MyParser : FrameParser { ... }

// 自定义校验
val checksum = Checksum { data -> calculateChecksum(data) }
```

## 发布

```bash
gradlew :mcu-core:publishReleasePublicationToMavenLocal
```

坐标：`io.github.heavenlybook:mcu-core:1.0.0-SNAPSHOT`
