# mcu-server — TCP 设备模拟器

**Android Library。** 在手机上模拟 MCU 设备，通过 TCP 响应 app 端的协议请求，无需真实硬件即可联调。

## 快速开始

### 1. 启动模拟器服务

```kotlin
import serialport.android.mcu.server.DeviceSimulatorService
import androidx.core.content.ContextCompat

// 启动加热器模拟器（端口 8500）
val intent = Intent(this, DeviceSimulatorService::class.java).apply {
    putExtra(DeviceSimulatorService.EXTRA_PORT, 8500)
    putExtra(DeviceSimulatorService.EXTRA_PROTOCOL, "heater")
}
ContextCompat.startForegroundService(this, intent)
```

### 2. App 端连接

```kotlin
val tcp = TcpTransport("127.0.0.1", 8500)
val conn = Mcu.connect(HeaterProtocol::class, tcp)
conn.send(HeaterProtocol.SetTemp(5f))
```

### 3. 编程方式自定义响应

```kotlin
val server = TcpDeviceServer(FreezerV101Protocol::class, port = 8500)

server.on<FreezerV101Protocol.LockQuery> { request ->
    FreezerV101Protocol.LockStatusReport(index = request.index, locked = false)
}
server.on<FreezerV101Protocol.BoardStatusQuery> {
    FreezerV101Protocol.BoardStatusReport(...)
}

server.start()
// ... 测试完成后
server.stop()
```

## 支持的内置协议

| key | 协议 |
|-----|------|
| `heater` | HeaterProtocol |
| `freezer` | FreezerV101Protocol |
| `jy_m401` | JY_M401Protocol |
| `wt24` | WT24Protocol |
| `lock36` | Lock36Protocol |
| `m109e` | M109EProtocol |
| `midea` | MideaCabinetProtocol |
