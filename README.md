# MCU 通信框架 — 注解驱动，专注协议

[![CI](https://github.com/LiJoeAllen/SerialPortForAndroid/actions/workflows/ci.yml/badge.svg)](https://github.com/LiJoeAllen/SerialPortForAndroid/actions/workflows/ci.yml)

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
mcu-server/        模拟器服务端 —— TCP 设备模拟器（供联调/测试）
sp/                串口 JNI 封装
app/               MCU 调试平台应用
py/                Python 协议分析工具
```

## 快速开始

### 添加依赖

#### 通过 JitPack 引用（推荐用 BOM 统一版本）

```kotlin
// settings.gradle.kts
dependencyResolutionManagement {
    repositories {
        maven("https://jitpack.io")
        google()
        mavenCentral()
    }
}

// build.gradle.kts
dependencies {
    // 用 BOM 统一管理所有模块版本，下方依赖无需再写版本号
    implementation(platform("com.github.LiJoeAllen.SerialPortForAndroid:bom:1.1.0"))

    // JVM 模块
    implementation("com.github.LiJoeAllen.SerialPortForAndroid:mcu-core")
    implementation("com.github.LiJoeAllen.SerialPortForAndroid:mcu-annotations")
    implementation("com.github.LiJoeAllen.SerialPortForAndroid:mcu-protocol")
    // Android 模块
    implementation("com.github.LiJoeAllen.SerialPortForAndroid:mcu-transport")
    implementation("com.github.LiJoeAllen.SerialPortForAndroid:mcu-device")
    implementation("com.github.LiJoeAllen.SerialPortForAndroid:mcu-runtime")
    // 可选：串口 JNI / 模拟器服务端
    implementation("com.github.LiJoeAllen.SerialPortForAndroid:sp")
    implementation("com.github.LiJoeAllen.SerialPortForAndroid:mcu-server")
}
```

BOM 约束的模块：`mcu-core`、`mcu-annotations`、`mcu-protocol`、`mcu-transport`、
`mcu-device`、`mcu-runtime`、`mcu-server`、`sp`。

也可以不引 BOM 逐个指定版本：`com.github.LiJoeAllen.SerialPortForAndroid:<模块名>:<版本/标签>`
（可用版本见 [JitPack 页面](https://jitpack.io/#LiJoeAllen/SerialPortForAndroid)）。

#### 源码模块方式（本地开发/调试）

克隆本仓库后在 settings.gradle.kts 中 `include` 需要的模块：

```kotlin
// build.gradle.kts
dependencies {
    implementation(project(":mcu-core"))
    implementation(project(":mcu-annotations"))
    implementation(project(":mcu-protocol"))
    implementation(project(":mcu-runtime"))
    implementation(project(":mcu-device"))
    implementation(project(":mcu-transport"))
    implementation(project(":sp"))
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

// 第二步：连接设备（suspend，在协程中调用）
import mcu.transport.SerialTransport
val conn = Mcu.connect(Freezer::class, SerialTransport("/dev/ttyS0", 9600))

// 第三步：发送和接收
conn.fire(Freezer.Unlock(3u))                        // 一应不答
val result = conn.send(Freezer.QueryStatus(true, 5.0f)) // 一应一答，返回 Message?
conn.observe<Freezer.QueryStatus>().collect { msg ->    // 监听指定类型的消息
    println("实时温度: ${msg.realTemp}")
}
```

### 多设备管理

```kotlin
val hub = McuHub()
hub.connect("freezer-1", Freezer::class, SerialTransport("/dev/ttyS0", 9600))
hub.connect("freezer-2", Freezer::class, SerialTransport("/dev/ttyS1", 9600), slaveId = 2)
hub.fire("freezer-1", Freezer.Unlock(3u))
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

> 各协议的 CRC 覆盖范围以厂商协议文档为准（如小冻柜 V101 的 CRC 覆盖
> 帧头+长度+类型+地址+命令+数据整帧），已在协议定义与单元测试中逐字节核对。
> 仓库内 7 个协议均有编解码一致性测试（含文档样例报文与真机实测应答帧）。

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
| 主动上报 | `@Event` | `connection.observe<T>()` |

## 校验算法

`NONE` / `CRC8` / `CRC16_MODBUS` / `CRC16_CCITT` / `XOR` / `SUM` / `SUM_INVERTED`

## 传输层

`SerialTransport` / `TcpTransport` / `BleTransport` / `UsbTransport` + `ReconnectingTransport`

- BLE 需声明并通过运行时申请 `BLUETOOTH_CONNECT` 权限（Android 12+）
- USB 需设备支持 USB Host（`android.hardware.usb.host`），首次访问会弹出系统授权框
- 内置 TCP 设备模拟器服务：App「连接」页可一键启动（默认端口 8500），支持
  heater / freezer / jy_m401 / wt24 / lock36 / m109e / midea 协议

## 模拟器服务端

在 App 内或测试中启动 TCP 设备模拟器，主控即可通过 localhost 联调：

```kotlin
val server = TcpDeviceServer(HeaterProtocol::class, port = 8500)
server.useSimulator(HeaterSimulator(currentTemp = 30f, targetTemp = 40f))
server.start()
```

服务端内部使用 `AnnotationProtocol.decodeRequest()` 优先按 `@Request` 解析请求帧
（兼容 JY-M401/WT24/M109E 等收发共用命令号的协议），响应与主动上报通过
`encodeObject()` 编码（支持 `@Response`/`@Event` 对象）。
分帧由 `createFrameParser()` 按协议自动选择（定长 → Fixed，长度前缀 → Length，
`trailingBytes` 处理 CRC 不计入长度字段的协议）。

## App（MCU 调试平台）

`app/` 模块是一个可直接安装的调试平台（中英双语）：

- **连接**：串口 / TCP / BLE / USB 传输切换，7 种注解协议选择；
  内置本机模拟器服务端一键启动；BLE/USB 自动引导运行时权限
- **加热器**：温度设置（无 ACK）与状态查询（ACK 等待 + 重试）、实时温度 Flow 观测
- **监控**：HexMonitor 实时速率/字节统计、HEX 收发流
- **调试**：SerialLogger 日志流、FrameAnalyzer 帧结构分析
- **OTA**：OtaManager 分包升级全流程演示（进入升级 → 分包 → 校验 → 重启）

## 测试

```bash
# JVM 单元测试（Android 模块 + 纯 JVM 模块）
./gradlew testDebugUnitTest :mcu-core:test :mcu-annotations:test :mcu-protocol:test --continue

# 仪器化测试（需连接设备或已启动模拟器）
./gradlew :app:connectedDebugAndroidTest :sp:connectedDebugAndroidTest
```

## License

Apache License 2.0（见 [LICENSE](LICENSE)）
