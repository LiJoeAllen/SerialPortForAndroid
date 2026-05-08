package cn.heavenlybook.app.model

import cn.heavenlybook.app.transport.LoggingTransport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import serialport.android.mcu.device.DeviceController
import serialport.android.mcu.device.DeviceManager
import serialport.android.mcu.device.heater.HeaterDevice
import serialport.android.mcu.device.ota.OtaManager

class ConnectionHandle(
    val controller: DeviceController,
    val device: Any,
    val heater: HeaterDevice,
    val otaManager: OtaManager,
    val monitorTransport: LoggingTransport,
    val coroutineScope: CoroutineScope,
) {
    val deviceManager = DeviceManager().apply {
        register("main", controller, device)
    }

    suspend fun disconnect() {
        coroutineScope.cancel()
        controller.stop()
        deviceManager.unregister("main")
    }
}
