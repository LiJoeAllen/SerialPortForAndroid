package mcu.device.debug

import kotlinx.coroutines.flow.first
import mcu.device.ba
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SerialLoggerTest {

    @Test
    fun `logTx emits entry`() = runBlocking {
        withTimeout(3000) {
            val logger = SerialLogger()
            logger.logTx(byteArrayOf(0x01, 0x02), "SetTemp(5f)")

            val entry = logger.observe().first()
            assertEquals(SerialLogger.Direction.TX, entry.direction)
            assertEquals("01 02", entry.hex)
            assertEquals("SetTemp(5f)", entry.parsed)
        }
    }

    @Test
    fun `logRx emits entry`() = runBlocking {
        withTimeout(3000) {
            val logger = SerialLogger()
            logger.logRx(ba(0xAA), "TempReport(current=25.0)")

            val entry = logger.observe().first()
            assertEquals(SerialLogger.Direction.RX, entry.direction)
            assertEquals("AA", entry.hex)
        }
    }

    @Test
    fun `formatted output includes direction and hex`() = runBlocking {
        withTimeout(3000) {
            val logger = SerialLogger()
            logger.logTx(byteArrayOf(0x5A), "cmd")

            val entry = logger.observe().first()
            assertTrue(entry.formatted.contains("TX"))
            assertTrue(entry.formatted.contains("5A"))
            assertTrue(entry.formatted.contains("// cmd"))
        }
    }

    @Test
    fun `entries replay for late subscribers`() = runBlocking {
        withTimeout(3000) {
            val logger = SerialLogger()
            logger.logTx(byteArrayOf(1))
            logger.logTx(byteArrayOf(2))

            // 无新数据时订阅，replay 仍能收到历史
            val entries = logger.observe().take(2).toList()
            assertEquals(2, entries.size)
        }
    }

    @Test
    fun `parsed can be null`() = runBlocking {
        withTimeout(3000) {
            val logger = SerialLogger()
            logger.logTx(byteArrayOf(1))

            val entry = logger.observe().first()
            assertEquals(null, entry.parsed)
        }
    }
}
