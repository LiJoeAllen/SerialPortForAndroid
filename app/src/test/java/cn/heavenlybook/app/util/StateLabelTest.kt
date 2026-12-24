package cn.heavenlybook.app.util

import cn.heavenlybook.app.R
import mcu.core.DeviceState
import org.junit.Assert.assertEquals
import org.junit.Test

class StateLabelTest {

    @Test
    fun `disconnected maps to state_disconnected`() {
        assertEquals(R.string.state_disconnected, stateLabelRes(DeviceState.Disconnected))
    }

    @Test
    fun `connecting maps to state_connecting`() {
        assertEquals(R.string.state_connecting, stateLabelRes(DeviceState.Connecting))
    }

    @Test
    fun `handshaking maps to state_handshaking`() {
        assertEquals(R.string.state_handshaking, stateLabelRes(DeviceState.Handshaking))
    }

    @Test
    fun `connected maps to state_connected`() {
        assertEquals(R.string.state_connected, stateLabelRes(DeviceState.Connected))
    }

    @Test
    fun `updating maps to state_updating`() {
        assertEquals(R.string.state_updating, stateLabelRes(DeviceState.Updating))
    }

    @Test
    fun `reconnecting maps to state_reconnecting`() {
        assertEquals(R.string.state_reconnecting, stateLabelRes(DeviceState.Reconnecting))
    }

    @Test
    fun `error maps to state_error`() {
        assertEquals(R.string.state_error, stateLabelRes(DeviceState.Error(RuntimeException("boom"))))
    }
}
