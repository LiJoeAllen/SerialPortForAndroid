package cn.heavenlybook.app.model

enum class TransportType(val label: String) {
    SERIAL("串口 Serial"),
    TCP("网络 TCP"),
    BLE("蓝牙 BLE"),
    USB("USB"),
}
