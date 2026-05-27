package cn.heavenlybook.app.model

import cn.heavenlybook.app.transport.LoggingTransport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import mcu.device.DeviceController
import mcu.device.DeviceManager

class ConnectionHandle(
    val controller: DeviceController,
    val monitorTransport: LoggingTransport? = null,
    val coroutineScope: CoroutineScope,
) {
    val deviceManager = DeviceManager().apply {
        register("main", controller)
    }

    suspend fun disconnect() {
        coroutineScope.cancel()
        controller.stop()
    }
}
