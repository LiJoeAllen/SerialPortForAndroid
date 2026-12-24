package mcu.server

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import kotlinx.coroutines.*

class DeviceSimulatorService : Service() {

    companion object {
        private const val CHANNEL_ID = "mcu_device_simulator"
        private const val NOTIFICATION_ID = 1001
        const val EXTRA_PORT = "port"
        const val EXTRA_PROTOCOL = "protocol"

        val BUILTIN_PROTOCOLS = mapOf(
            "heater" to "mcu.device.annotation.HeaterProtocol",
            "freezer" to "mcu.device.annotation.FreezerV101Protocol",
            "jy_m401" to "mcu.device.annotation.JY_M401Protocol",
            "wt24" to "mcu.device.annotation.WT24Protocol",
            "lock36" to "mcu.device.annotation.Lock36Protocol",
            "m109e" to "mcu.device.annotation.M109EProtocol",
            "midea" to "mcu.device.annotation.MideaCabinetProtocol",
        )
    }

    private var server: TcpDeviceServer<*>? = null
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val port = intent?.getIntExtra(EXTRA_PORT, 8500) ?: 8500
        val protocolKey = intent?.getStringExtra(EXTRA_PROTOCOL) ?: "heater"

        val protocolClass = loadProtocol(protocolKey)
        if (protocolClass == null) { stopSelf(); return START_NOT_STICKY }

        startServer(protocolClass, port, protocolKey)

        val notification = buildNotification(protocolKey, port)
        startForeground(NOTIFICATION_ID, notification)
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        server?.stop(); scope.cancel(); super.onDestroy()
    }

    @Suppress("UNCHECKED_CAST")
    private fun loadProtocol(key: String): kotlin.reflect.KClass<Any>? {
        val cn = BUILTIN_PROTOCOLS[key] ?: return null
        return try { Class.forName(cn).kotlin as? kotlin.reflect.KClass<Any> } catch (e: Exception) { null }
    }

    private fun startServer(pc: kotlin.reflect.KClass<Any>, port: Int, key: String) {
        // M109E 帧内自带从机地址（作为 1 字节前缀处理），服务端需配置从机地址
        val slaveId = if (key == "m109e") 1 else -1
        server = TcpDeviceServer(pc, port, scope, slaveId)
        server?.let { s ->
            when (key) {
                "heater" -> s.useSimulator(HeaterSimulator())
                "freezer" -> s.useSimulator(FreezerSimulator())
                "jy_m401" -> s.useSimulator(JY_M401Simulator())
                "wt24" -> s.useSimulator(Wt24Simulator())
                "lock36" -> s.useSimulator(Lock36Simulator())
                "m109e" -> s.useSimulator(M109ESimulator())
                "midea" -> s.useSimulator(MideaCabinetSimulator())
            }
        }
        server?.start()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(CHANNEL_ID, "MCU Device Simulator", NotificationManager.IMPORTANCE_LOW)
            ch.description = "MCU device simulator background service"
            (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(ch)
        }
    }

    @Suppress("DEPRECATION")
    private fun buildNotification(protocol: String, port: Int): Notification {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
                .setContentTitle("MCU Device Simulator")
                .setContentText("Protocol: $protocol | Port: $port | Running")
                .setSmallIcon(android.R.drawable.ic_menu_compass)
                .setOngoing(true).build()
        } else {
            Notification.Builder(this)
                .setContentTitle("MCU Device Simulator")
                .setContentText("Protocol: $protocol | Port: $port | Running")
                .setSmallIcon(android.R.drawable.ic_menu_compass)
                .setOngoing(true).setPriority(Notification.PRIORITY_LOW).build()
        }
    }
}
