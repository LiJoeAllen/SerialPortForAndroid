package cn.heavenlybook.app.model

import cn.heavenlybook.app.R

enum class TransportType(val labelRes: Int) {
    SERIAL(R.string.transport_serial),
    TCP(R.string.transport_tcp),
    BLE(R.string.transport_ble),
    USB(R.string.transport_usb),
}
