package cn.heavenlybook.app.model

import cn.heavenlybook.app.R

enum class DemoPage(val labelRes: Int, val icon: String) {
    CONNECTION(R.string.nav_connection, "⚙"),
    HEATER(R.string.nav_heater, "🔥"),
    MONITOR(R.string.nav_monitor, "📊"),
    DEBUG(R.string.nav_debug, "🔍"),
    OTA(R.string.nav_ota, "⬆"),
}
