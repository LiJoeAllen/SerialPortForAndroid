package mcu.device.debug

import kotlinx.coroutines.flow.first
import mcu.device.ba
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mcu.device.awaitUntil
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HexMonitorTest {

    @Test
    fun `recordTx updates stats`() = runBlocking {
        withTimeout(3000) {
            val monitor = HexMonitor()
            monitor.recordTx(byteArrayOf(1, 2, 3), "SetTemp(5f)")

            awaitUntil { monitor.stats.value.txCount == 1L }
            assertEquals(1L, monitor.stats.value.txCount)
            assertEquals(3L, monitor.stats.value.txBytes)
            assertEquals(0L, monitor.stats.value.rxCount)
        }
    }

    @Test
    fun `recordRx updates stats`() = runBlocking {
        withTimeout(3000) {
            val monitor = HexMonitor()
            monitor.recordRx(ba(0xAA, 0x55))

            awaitUntil { monitor.stats.value.rxCount == 1L }
            assertEquals(1L, monitor.stats.value.rxCount)
            assertEquals(2L, monitor.stats.value.rxBytes)
            assertEquals(0L, monitor.stats.value.txCount)
        }
    }

    @Test
    fun `recentEntries stream carries hex and parsed info`() = runBlocking {
        withTimeout(3000) {
            val monitor = HexMonitor()
            monitor.recordTx(ba(0xDE, 0xAD), "hello")

            val entry = monitor.recentEntries.first()
            assertEquals(HexMonitor.Direction.TX, entry.direction)
            assertEquals(2, entry.length)
            assertEquals("DE AD", entry.hex)
            assertEquals("hello", entry.parsed)
        }
    }

    @Test
    fun `recordError increments error count`() = runBlocking {
        withTimeout(3000) {
            val monitor = HexMonitor()
            monitor.recordError("frame broken")
            monitor.recordError("crc mismatch")

            awaitUntil { monitor.stats.value.errorCount == 2L }
        }
    }

    @Test
    fun `reset clears all counters`() = runBlocking {
        withTimeout(3000) {
            val monitor = HexMonitor()
            monitor.recordTx(byteArrayOf(1))
            monitor.recordRx(byteArrayOf(2))
            monitor.recordError("x")
            awaitUntil { monitor.stats.value.txCount == 1L }

            monitor.reset()

            awaitUntil { monitor.stats.value.txCount == 0L }
            val stats = monitor.stats.value
            assertEquals(0L, stats.rxCount)
            assertEquals(0L, stats.txBytes)
            assertEquals(0L, stats.rxBytes)
            assertEquals(0L, stats.errorCount)
        }
    }

    @Test
    fun `stats accumulates multiple records`() = runBlocking {
        withTimeout(3000) {
            val monitor = HexMonitor()
            repeat(3) { monitor.recordTx(byteArrayOf(1, 2)) }
            repeat(2) { monitor.recordRx(byteArrayOf(1)) }

            awaitUntil { monitor.stats.value.txCount == 3L }
            awaitUntil { monitor.stats.value.rxCount == 2L }
            assertEquals(6L, monitor.stats.value.txBytes)
            assertEquals(2L, monitor.stats.value.rxBytes)
            assertTrue(monitor.stats.value.txKbps >= 0)
        }
    }
}
