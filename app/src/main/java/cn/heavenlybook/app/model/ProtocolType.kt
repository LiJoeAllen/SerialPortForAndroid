package cn.heavenlybook.app.model

import cn.heavenlybook.app.R

enum class ProtocolType(val labelRes: Int) {
    HEATER(R.string.protocol_heater),
    JY_M401(R.string.protocol_jy_m401),
    M109E(R.string.protocol_m109e),
    FREEZER(R.string.protocol_freezer),
    WT24(R.string.protocol_wt24),
}
