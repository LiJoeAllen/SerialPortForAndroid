# mcu-runtime — 运行时引擎

**Android Library。** 注解协议引擎的核心，实现反射式自动编解码和连接管理。

## 核心类

| 类 | 职责 |
|----|------|
| `AnnotationProtocol` | 注解协议引擎——反射读取 `@McuProtocol`，自动实现 `Protocol` 接口 |
| `FieldSerializer` | 字段序列化/反序列化——处理 Boolean/Byte/Short/Int/Float/String/ByteArray |
| `FieldConverterRegistry` | 自定义转换器注册表 |
| `ChecksumProvider` | 校验算法工厂 |
| `Mcu` | 门面类——`Mcu.connect()` 一键建立连接 |
| `McuConnection` | 连接句柄——类型安全的 `send()` / `fire()` / `observe()` API |
| `McuHub` | 多设备管理器——统一管理多个 `McuConnection` |

## 支持字段类型

| Kotlin 类型 | 字节数 | 说明 |
|------------|--------|------|
| `Boolean` | 1 | 0x00=false, 0x01=true |
| `Byte` / `UByte` | 1 | 大端 |
| `Short` / `UShort` | 2 | 大端 |
| `Int` / `UInt` | 4 | 大端 |
| `Float` | 2（scaling） | 配合 `@Field(scaling = 10f)` 使用 |
| `String` | size | ASCII 编码，需显式指定 `@Field(size = N)` |
| `ByteArray` | size | 原始字节，需显式指定大小 |

## 通信模式

| 模式 | 方法 | 说明 |
|------|------|------|
| 一应一答 | `connection.send(命令)` | 发请求，等响应，超时重试 |
| 一应不答 | `connection.fire(命令)` | 发完即走，不等待 |
| 主动上报 | `connection.observe<T>()` | 监听设备主动推送的消息 |

## 支持帧结构

```
[HEADER] [LENGTH] [PREFIX/SLAVE] [COMMAND] [PAYLOAD...] [CHECKSUM]
   可选     0/1/2     可选/从机      1字节      N字节       可选
```
