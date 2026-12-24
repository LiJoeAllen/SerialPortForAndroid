package cn.heavenlybook.app.util

import mcu.core.DeviceState
import org.junit.Assert.assertEquals
import org.junit.Test

class StateLabelTest {

    @Test
    fun `disconnected maps to 未连接`() {
        assertEquals("未连接", stateLabel(DeviceState.Disconnected))
    }

    @Test
    fun `connecting maps to 连接中`() {
        assertEquals("连接中…", stateLabel(DeviceState.Connecting))
    }

    @Test
    fun `handshaking maps to 协议握手`() {
        assertEquals("协议握手…", stateLabel(DeviceState.Handshaking))
    }

    @Test
    fun `connected maps to 已连接`() {
        assertEquals("已连接", stateLabel(DeviceState.Connected))
    }

    @Test
    fun `updating maps to 固件升级中`() {
        assertEquals("固件升级中…", stateLabel(DeviceState.Updating))
    }

    @Test
    fun `reconnecting maps to 重新连接`() {
        assertEquals("重新连接…", stateLabel(DeviceState.Reconnecting))
    }

    @Test
    fun `error maps to 错误`() {
        assertEquals("错误", stateLabel(DeviceState.Error(RuntimeException("boom"))))
    }
}
