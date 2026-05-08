package cn.heavenlybook.app.model

enum class ProtocolType(val label: String) {
    HEATER("加热器协议"),
    MODBUS("ModBus RTU"),
    DSL("DSL 自定义"),
    JY_M401("JY-M401 锁控板"),
    M109E("M109E 售货机"),
    FREEZER("小冻柜 V101"),
    WT24("WT24 格子柜"),
}
