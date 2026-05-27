# mcu-device — 设备能力层

**Android Library。** 串联传输层、协议层、设备能力的核心枢纽。

## 核心类

| 类 | 职责 |
|----|------|
| `DeviceController` | 设备生命周期、粘包处理、命令排队、ACK 匹配 |
| `CommandQueue` | 半双工命令串行化 + 超时重试 + 指数退避 |
| `DeviceFactory` | 一键创建设备控制器 |
| `DeviceManager` | 多设备注册/批量启停 |
| `RetryPolicy` | 命令重试策略 |

## 内置协议注解定义

| 协议定义 | 文件 | 帧格式 |
|---------|------|--------|
| 加热器 | `annotation/HeaterProtocol.kt` | `AA 55 LEN CMD DATA CRC16` |
| 小冻柜 V101 | `annotation/FreezerV101Protocol.kt` | `5A A5 LEN 02 01 CMD DATA CRC16` |
| JY-M401 锁控板 | `annotation/JY_M401Protocol.kt` | `DB 01 LEN 02 01 CMD DATA CRC16` |
| M109E 售货机 | `annotation/M109EProtocol.kt` | 20 字节定长 |
| WT24 格子柜 | `annotation/WT24Protocol.kt` | `CMD ADDR DATA FIXED XOR` |
| 36路锁控板 | `annotation/Lock36Protocol.kt` | `CMD ADDR DATA FIXED XOR` |
| 美的开门柜 | `annotation/MideaCabinetProtocol.kt` | `5A A5 LEN 01/00 CMD DATA CRC16` |

## 调试工具

| 类 | 功能 |
|----|------|
| `SerialLogger` | TX/RX 日志流 |
| `HexMonitor` | 实时 HEX 监控 + 速率统计 |
| `FrameAnalyzer` | 离线的帧结构分析 |

## OTA 升级

| 类 | 功能 |
|----|------|
| `OtaManager` | 完整升级流程编排 |
| `OtaProtocol` | OTA 协议抽象接口 |
| `FirmwareInfo` | 固件数据描述 |

## 数据流

```
Transport.observe()
  → FrameParser.feed()        ← 粘包/半包处理
  → Protocol.decode()          ← 业务消息解码
  → CommandQueue.onMessage()   ← ACK 匹配
  → Flow<Message>              ← 业务层消费
```
