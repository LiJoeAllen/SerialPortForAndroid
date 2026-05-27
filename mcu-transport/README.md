# mcu-transport — 传输层

**Android Library。** 提供多种物理层传输实现，支持串口、蓝牙、TCP、USB。

## 传输方式

| 类 | 传输方式 | 配置参数 |
|----|---------|---------|
| `SerialTransport` | 串口 UART | 路径, 波特率, 数据位, 停止位, 校验位 |
| `TcpTransport` | 网络 TCP | IP 地址, 端口, 超时, KeepAlive |
| `BleTransport` | 蓝牙 BLE | MAC 地址, Service UUID, Characteristic UUID |
| `UsbTransport` | USB (Host API) | Vendor ID, Product ID |

## 装饰器

| 类 | 功能 |
|----|------|
| `ReconnectingTransport` | 自动重连 + 指数退避 + 连接状态暴露 |

## 使用示例

```kotlin
import serialport.android.mcu.transport.*
import java.util.UUID

// 串口
val serial = SerialTransport("/dev/ttyS0", 9600)

// TCP
val tcp = TcpTransport("192.168.1.100", 502)

// 蓝牙
val ble = BleTransport(
    context = context,
    deviceAddress = "00:11:22:33:44:55",
    serviceUuid = UUID.fromString("0000FFE0-0000-1000-8000-00805F9B34FB"),
    writeCharUuid = UUID.fromString("0000FFE1-0000-1000-8000-00805F9B34FB"),
    notifyCharUuid = UUID.fromString("0000FFE1-0000-1000-8000-00805F9B34FB"),
)

// USB
val usb = UsbTransport(context = context, vendorId = 0x1A86, productId = 0x7523)

// 自动重连
val autoReconnect = ReconnectingTransport(serial, scope)
```
