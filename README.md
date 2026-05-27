# MCU 通信框架 — 注解驱动，专注协议

> **让开发者只需要关注协议本身**，无需手写编解码代码。

## 项目理念

MCU（微控制器）通信中，每个设备厂商都定义自己的私有协议。传统开发方式需要为每个协议手写 encode/decode 逻辑，重复且易错。

本框架通过 **数据类 + 注解** 描述协议帧结构，自动完成序列化/反序列化：

```kotlin
// 只需要定义协议——不需要写编解码代码
@McuProtocol(
    header = [0xAA, 0x55],
    checksum = ChecksumField(type = ChecksumType.CRC16_MODBUS, target = ChecksumTarget.COMMAND_PAYLOAD)
)
sealed interface Heater {

    @Request(command = 0x01)
    @Response(command = 0x81)
    data class SetTemp(@Field(order = 0, scaling = 10f) val temp: Float) : McuCommand, McuMessage

    @Request(command = 0x03, noResponse = true)
    data class Unlock(@Field(order = 0) val index: UByte) : McuCommand

    @Event(command = 0x8A)
    data object IRTriggered : McuMessage
}
```

## 项目结构

```
mcu-core/          核心抽象层 —— 接口定义
mcu-annotations/   注解定义层
mcu-protocol/      协议实现层 —— ModBus、CRC、帧解析器
mcu-transport/     传输层实现 —— 串口/蓝牙/USB/TCP
mcu-device/        设备能力层 —— DeviceController + 注解协议定义
mcu-runtime/       运行时引擎 —— 反射注解、自动编解码、连接管理
sp/                串口 JNI 封装
app/               Demo 演示应用
py/                Python 协议分析工具
```

## 快速开始

### 添加依赖

```kotlin
// settings.gradle.kts
dependencyResolutionManagement {
    repositories {
        maven("https://jitpack.io")
        mavenCentral()
    }
}

// build.gradle.kts
dependencies {
    implementation("io.github.heavenlybook:mcu-annotations:1.0.0-SNAPSHOT")
    implementation("io.github.heavenlybook:mcu-core:1.0.0-SNAPSHOT")
    // Android 还需要
    implementation(project(":mcu-transport"))
    implementation(project(":mcu-device"))
    implementation(project(":mcu-runtime"))
}
```

### 三步完成通信

```kotlin
// 第一步：定义协议
@McuProtocol(
    header = [0x5A, 0xA5],
    checksum = ChecksumField(type = ChecksumType.CRC16_MODBUS, target = ChecksumTarget.COMMAND_PAYLOAD),
    prefixBytes = [0x02, 0x01]
)
sealed interface Freezer {

    @Request(command = 0x25)
    @Response(command = 0xA5)
    data class QueryStatus(
        @Field(order = 0) val thermostatOn: Boolean,
        @Field(order = 1, scaling = 10f) val realTemp: Float
    ) : McuCommand, McuMessage

    @Request(command = 0x03)
    @Response(command = 0x83)
    data class Unlock(@Field(order = 0) val lockIndex: UByte) : McuCommand, McuMessage
}

// 第二步：连接设备
import serialport.android.mcu.transport.SerialTransport
val conn = Mcu.connect(Freezer::class, SerialTransport("/dev/ttyS0", 9600))

// 第三步：发送和接收
conn.fire(Freezer.Unlock(3u))                 // 一应不答
val result = conn.send(Freezer.QueryStatus(true, 5.0f))  // 一应一答
conn.observe(Freezer.QueryStatus::class).collect { msg ->
    println("实时温度: ${msg.realTemp}")
}
```

### 多设备管理

```kotlin
val hub = McuHub()
hub.connect("freezer-1", Freezer::class, SerialTransport("/dev/ttyS0", 9600))
hub.connect("freezer-2", Freezer::class, SerialTransport("/dev/ttyS1", 9600), slaveId = 2)
hub["freezer-1"]?.fire(Freezer.Unlock(3u))
hub.broadcast(Freezer.Unlock(3u))
```

## 支持协议

| 协议 | 注解定义 | 帧格式 | 已实现 |
|------|---------|--------|--------|
| 加热器 | `HeaterProtocol.kt` | `AA 55 LEN CMD DATA CRC16` | ✅ |
| 小冻柜 V101 | `FreezerV101Protocol.kt` | `5A A5 LEN 02 01 CMD DATA CRC16` | ✅ |
| JY-M401 锁控板 | `JY_M401Protocol.kt` | `DB 01 LEN 02 01 CMD DATA CRC16` | ✅ |
| M109E 售货机 | `M109EProtocol.kt` | 20 字节定长 | ✅ |
| WT24 格子柜 | `WT24Protocol.kt` | `CMD ADDR DATA FIXED XOR` | ✅ |
| 36路锁控板 | `Lock36Protocol.kt` | `CMD ADDR DATA FIXED XOR` | ✅ |
| 美的开门柜 V12 | `MideaCabinetProtocol.kt` | `5A A5 LEN 01/00 CMD DATA CRC16` | ✅ |

## 注解参考

| 注解 | 位置 | 作用 |
|------|------|------|
| `@McuProtocol` | sealed interface | 定义帧结构：帧头、长度、校验、前缀 |
| `@Request` | 命令类 | 标记为发送命令，指定命令字节 |
| `@Response` | 响应类 | 标记为接收消息，指定命令字节 |
| `@Event` | 事件类 | 标记为设备主动上报 |
| `@Field` | 数据类属性 | 标记字段位置、缩放、转换器 |
| `@LengthField` | (嵌套) | 长度字段大小和计算方式 |
| `@ChecksumField` | (嵌套) | 校验算法和覆盖范围 |

## 通信模式

| 模式 | 注解 | 方法 |
|------|------|------|
| 一应一答 | `@Request` + `@Response` | `connection.send(cmd)` |
| 一应不答 | `@Request(noResponse = true)` | `connection.fire(cmd)` |
| 主动上报 | `@Event` | `connection.observe(T::class)` |

## 校验算法

`NONE` / `CRC8` / `CRC16_MODBUS` / `CRC16_CCITT` / `XOR` / `SUM` / `SUM_INVERTED`

## 传输层

`SerialTransport` / `TcpTransport` / `BleTransport` / `UsbTransport` + `ReconnectingTransport`

## License

Apache License 2.0
