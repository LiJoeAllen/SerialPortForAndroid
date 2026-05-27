# mcu-annotations — 注解定义层

**纯 Kotlin JVM 模块。** 定义框架全部注解，开发者编写协议时直接引用。

## 注解一览

| 注解 | 标注目标 | 作用 |
|------|----------|------|
| `@McuProtocol` | sealed interface | 帧结构定义：帧头、长度、校验、前缀 |
| `@Request` | data class | 标记为发送命令，指定命令字节 |
| `@Response` | data class | 标记为接收消息，指定命令字节 |
| `@Event` | data class / object | 标记为设备主动上报事件 |
| `@Field` | data class 属性 | 字段在负载中的位置、字节数、缩放 |
| `@LengthField` | (嵌套) | 长度字段的字节数、包含范围、额外值 |
| `@ChecksumField` | (嵌套) | 校验算法、覆盖范围 |

## 枚举

| 枚举 | 值 |
|------|----|
| `ChecksumType` | `NONE` / `CRC8` / `CRC16_MODBUS` / `CRC16_CCITT` / `XOR` / `SUM` / `SUM_INVERTED` |
| `ChecksumTarget` | `ALL` / `COMMAND_PAYLOAD` / `PAYLOAD_ONLY` |

## 接口

| 接口 | 说明 |
|------|------|
| `FieldConverter<T>` | 自定义字段转换器 |
| `McuCommand` | 标记接口，继承 `Command` |
| `McuMessage` | 标记接口，继承 `Message` |

## 使用示例

```kotlin
@McuProtocol(
    header = [0x5A, 0xA5],
    length = LengthField(size = 1, extra = 4),
    checksum = ChecksumField(type = ChecksumType.CRC16_MODBUS, target = ChecksumTarget.COMMAND_PAYLOAD),
    prefixBytes = [0x02, 0x01],
)
sealed interface FreezerProtocol {

    @Request(command = 0x25)
    @Response(command = 0xA5)
    data class QueryStatus(
        @Field(order = 0) val on: Boolean
    ) : McuCommand, McuMessage
}
```

## 发布

```bash
gradlew :mcu-annotations:publishReleasePublicationToMavenLocal
```

坐标：`io.github.heavenlybook:mcu-annotations:1.0.0-SNAPSHOT`
