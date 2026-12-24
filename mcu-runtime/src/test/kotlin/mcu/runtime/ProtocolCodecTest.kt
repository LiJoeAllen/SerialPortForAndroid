package mcu.runtime

import mcu.device.annotation.*
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 仓库内 7 个真实协议的编解码测试。
 *
 * 每个协议验证：请求编码 → 服务端请求解码（decodeRequest）、
 * 响应编码（encodeObject）→ 主控端响应解码（decode）。
 */
class ProtocolCodecTest {

    /** 从 Int 变参构造 ByteArray（0xFF 等大于 127 的字面量无需逐个 toByte()） */
    private fun ba(vararg ints: Int): ByteArray = ints.map { it.toByte() }.toByteArray()

    // ─── 加热器 ─────────────────────────────────────────────

    private val heater = AnnotationProtocol(HeaterProtocol::class)

    @Test
    fun `heater set temp roundtrip`() {
        val frame = heater.encode(HeaterProtocol.SetTemp(25.5f))
        // AA 55 LEN CMD ...
        assertEquals(0xAA, frame[0].toInt() and 0xFF)
        assertEquals(0x55, frame[1].toInt() and 0xFF)
        assertEquals(0x01, frame[3].toInt() and 0xFF)

        val req = heater.decodeRequest(frame)
        assertTrue("expected SetTemp but was $req", req is HeaterProtocol.SetTemp)
        req as HeaterProtocol.SetTemp
        assertEquals(25.5f, req.temp, 0.01f)
        assertTrue(req.success)
    }

    @Test
    fun `heater query status roundtrip`() {
        val frame = heater.encode(HeaterProtocol.QueryStatus)
        assertEquals(0x02, frame[3].toInt() and 0xFF)
        val req = heater.decodeRequest(frame)
        assertTrue("expected QueryStatus but was $req", req is HeaterProtocol.QueryStatus)
    }

    @Test
    fun `heater temp report response roundtrip`() {
        val frame = heater.encodeObject(HeaterProtocol.TempReport(25.0f, 5.0f, true))
        assertEquals(0x81, frame[3].toInt() and 0xFF)
        val msg = heater.decode(frame)
        assertTrue("expected TempReport but was $msg", msg is HeaterProtocol.TempReport)
        msg as HeaterProtocol.TempReport
        assertEquals(25.0f, msg.currentTemp, 0.01f)
        assertEquals(5.0f, msg.targetTemp, 0.01f)
        assertTrue(msg.isRunning)
    }

    // ─── 小冻柜 V101 ────────────────────────────────────────

    private val freezer = AnnotationProtocol(FreezerV101Protocol::class)

    @Test
    fun `freezer unlock request roundtrip`() {
        val frame = freezer.encode(FreezerV101Protocol.Unlock(3u))
        // 5A A5 LEN 02 01 CMD ...
        assertEquals(0x5A, frame[0].toInt() and 0xFF)
        assertEquals(0xA5, frame[1].toInt() and 0xFF)
        assertEquals(0x02, frame[3].toInt() and 0xFF)
        assertEquals(0x01, frame[4].toInt() and 0xFF)
        assertEquals(0x03, frame[5].toInt() and 0xFF)

        val req = freezer.decodeRequest(frame)
        assertTrue("expected Unlock but was $req", req is FreezerV101Protocol.Unlock)
        assertEquals(3u.toUByte(), (req as FreezerV101Protocol.Unlock).index)
    }

    @Test
    fun `freezer lock status response roundtrip`() {
        val frame = freezer.encodeObject(FreezerV101Protocol.LockStatusReport(2u, locked = true))
        assertEquals(0x81, frame[5].toInt() and 0xFF)
        val msg = freezer.decode(frame)
        assertTrue("expected LockStatusReport but was $msg", msg is FreezerV101Protocol.LockStatusReport)
        msg as FreezerV101Protocol.LockStatusReport
        assertEquals(2u.toUByte(), msg.index)
        assertTrue(msg.locked)
    }

    @Test
    fun `freezer board status query decodes request`() {
        val frame = freezer.encode(FreezerV101Protocol.BoardStatusQuery)
        assertEquals(0x25, frame[5].toInt() and 0xFF)
        val req = freezer.decodeRequest(frame)
        assertTrue("expected BoardStatusQuery but was $req", req is FreezerV101Protocol.BoardStatusQuery)
    }

    // 文档《小冻柜驱动板指令V101》样例报文逐字节一致性（CRC 覆盖整帧除 CRC 外）
    @Test
    fun `freezer doc sample frames match encode output byte for byte`() {
        // 3.1 锁状态查询 01H：5A A5 06 02 01 01 00 20 18
        assertArrayEquals(
            ba(0x5A, 0xA5, 0x06, 0x02, 0x01, 0x01, 0x00, 0x20, 0x18),
            freezer.encode(FreezerV101Protocol.LockQuery(0u)),
        )
        // 3.4 开锁 03H：5A A5 06 02 01 03 00 21 78
        assertArrayEquals(
            ba(0x5A, 0xA5, 0x06, 0x02, 0x01, 0x03, 0x00, 0x21, 0x78),
            freezer.encode(FreezerV101Protocol.Unlock(0u)),
        )
        // 3.7 板卡运行状态查询 25H：5A A5 05 02 01 25 21 BF
        assertArrayEquals(
            ba(0x5A, 0xA5, 0x05, 0x02, 0x01, 0x25, 0x21, 0xBF),
            freezer.encode(FreezerV101Protocol.BoardStatusQuery),
        )
        // 3.9 温度设置 21H（-1℃ = 0xFF）：5A A5 06 02 01 21 FF 79 98
        assertArrayEquals(
            ba(0x5A, 0xA5, 0x06, 0x02, 0x01, 0x21, 0xFF, 0x79, 0x98),
            freezer.encode(FreezerV101Protocol.SetTemp((-1).toByte())),
        )
    }

    @Test
    fun `freezer doc sample lock reply decodes`() {
        // 板卡回复：5A A5 07 02 00 81 00 01 D9 DD（地址 00 表示回复方向，前缀跳过不校验）
        val reply = ba(0x5A, 0xA5, 0x07, 0x02, 0x00, 0x81, 0x00, 0x01, 0xD9, 0xDD)
        val msg = freezer.decode(reply)
        assertTrue("expected LockStatusReport but was $msg", msg is FreezerV101Protocol.LockStatusReport)
        msg as FreezerV101Protocol.LockStatusReport
        assertEquals(0u.toUByte(), msg.index)
        assertTrue(msg.locked)
    }

    @Test
    fun `freezer board status report is 11 bytes with signed byte temps`() {
        val frame = freezer.encodeObject(
            FreezerV101Protocol.BoardStatusReport(
                thermostatOn = true,
                realTemp = 5,
                targetTemp = (-4).toByte(),
                compressorOn = false, condenserOn = true,
                irTriggered = false, adLightOn = false, cabinetLightOn = false,
                irReportMode = 0u, adLightMode = 0u, cabinetLightMode = 0u,
            )
        )
        // header(2) + len(1) + prefix(2) + cmd(1) + payload(11) + crc(2) = 19
        assertEquals(19, frame.size)
        assertEquals(0x10, frame[2].toInt() and 0xFF) // LEN = 5 + 11 = 16
        assertEquals(0xA5, frame[5].toInt() and 0xFF)

        val msg = freezer.decode(frame)
        assertTrue("expected BoardStatusReport but was $msg", msg is FreezerV101Protocol.BoardStatusReport)
        msg as FreezerV101Protocol.BoardStatusReport
        assertTrue(msg.thermostatOn)
        assertEquals(5.toByte(), msg.realTemp)
        assertEquals((-4).toByte(), msg.targetTemp)
    }

    @Test
    fun `freezer real device board status reply decodes`() {
        // 真机 rk3126c /dev/ttyS0 实测回复（19 字节）：
        // 5A A5 10 02 00 A5 [01 CE 06 00 00 00 01 01 01 01 01] AB D2
        val reply = ba(
            0x5A, 0xA5, 0x10, 0x02, 0x00, 0xA5,
            0x01, 0xCE, 0x06, 0x00, 0x00, 0x00, 0x01, 0x01, 0x01, 0x01, 0x01,
            0xAB, 0xD2,
        )
        val msg = freezer.decode(reply)
        assertTrue("expected BoardStatusReport but was $msg", msg is FreezerV101Protocol.BoardStatusReport)
        msg as FreezerV101Protocol.BoardStatusReport
        assertTrue(msg.thermostatOn)
        assertEquals(0xCE.toByte(), msg.realTemp) // 0xCE = 温控探头故障
        assertEquals(6.toByte(), msg.targetTemp)
        assertFalse(msg.compressorOn)
        assertFalse(msg.condenserOn)
        assertFalse(msg.irTriggered)
        assertTrue(msg.adLightOn)
        assertTrue(msg.cabinetLightOn)
        assertEquals(1u.toUByte(), msg.irReportMode)
        assertEquals(1u.toUByte(), msg.adLightMode)
        assertEquals(1u.toUByte(), msg.cabinetLightMode)
    }

    @Test
    fun `createFrameParser matches protocol frame structure`() {
        // 定长协议 → FixedLengthFrameParser
        assertTrue(AnnotationProtocol(M109EProtocol::class).createFrameParser() is mcu.protocol.FixedLengthFrameParser)
        // 长度前缀协议 → LengthFrameParser
        assertTrue(heater.createFrameParser() is mcu.protocol.LengthFrameParser)
        assertTrue(freezer.createFrameParser() is mcu.protocol.LengthFrameParser)
        assertTrue(jy.createFrameParser() is mcu.protocol.LengthFrameParser)
        assertTrue(midea.createFrameParser() is mcu.protocol.LengthFrameParser)
        // 无长度字段且非定长 → null
        assertNull(wt24.createFrameParser())
    }

    @Test
    fun `freezer length frame parser reassembles split chunks`() {
        val parser = freezer.createFrameParser()!!
        val reply = ba(
            0x5A, 0xA5, 0x10, 0x02, 0x00, 0xA5,
            0x01, 0xCE, 0x06, 0x00, 0x00, 0x00, 0x01, 0x01, 0x01, 0x01, 0x01,
            0xAB, 0xD2,
        )
        // 模拟串口分包：先到 7 字节（不足一帧），再到剩余字节
        assertTrue(parser.feed(reply.copyOfRange(0, 7)).isEmpty())
        val frames = parser.feed(reply.copyOfRange(7, reply.size))
        assertEquals(1, frames.size)
        assertArrayEquals(reply, frames[0])
    }

    @Test
    fun `heater length frame parser reassembles split chunks`() {
        // HeaterProtocol 长度字段不含 CRC → trailingBytes=2
        val parser = heater.createFrameParser()!!
        val frame = heater.encodeObject(HeaterProtocol.TempReport(30.0f, 40.0f, true))
        assertEquals(11, frame.size)

        assertTrue(parser.feed(frame.copyOfRange(0, 5)).isEmpty())
        val frames = parser.feed(frame.copyOfRange(5, frame.size))
        assertEquals(1, frames.size)
        assertArrayEquals(frame, frames[0])

        val msg = heater.decode(frames[0])
        assertTrue("expected TempReport but was $msg", msg is HeaterProtocol.TempReport)
        assertEquals(30.0f, (msg as HeaterProtocol.TempReport).currentTemp, 0.01f)
    }

    // ─── JY-M401 锁控板（请求/响应同命令号）────────────────────

    private val jy = AnnotationProtocol(JY_M401Protocol::class)

    @Test
    fun `jy401 request and response share command byte`() {
        val reqFrame = jy.encode(JY_M401Protocol.LockQuery(2u))
        assertEquals(0x01, reqFrame[5].toInt() and 0xFF)

        // 服务端：请求优先解码
        val req = jy.decodeRequest(reqFrame)
        assertTrue("expected LockQuery but was $req", req is JY_M401Protocol.LockQuery)
        assertEquals(2u.toUByte(), (req as JY_M401Protocol.LockQuery).index)

        // 主控端：响应优先解码（同命令号 0x01）
        val respFrame = jy.encodeObject(JY_M401Protocol.LockStatusReport(2u, locked = true))
        assertEquals(0x01, respFrame[5].toInt() and 0xFF)
        val msg = jy.decode(respFrame)
        assertTrue("expected LockStatusReport but was $msg", msg is JY_M401Protocol.LockStatusReport)
        msg as JY_M401Protocol.LockStatusReport
        assertEquals(2u.toUByte(), msg.index)
        assertTrue(msg.locked)
    }

    @Test
    fun `jy401 thermostat status query roundtrip`() {
        val frame = jy.encode(JY_M401Protocol.ThermostatStatusQuery)
        val req = jy.decodeRequest(frame)
        assertTrue("expected ThermostatStatusQuery but was $req", req is JY_M401Protocol.ThermostatStatusQuery)

        val resp = jy.encodeObject(
            JY_M401Protocol.ThermostatStatusReport(
                thermostatOn = true, realTemp = 5.0f, targetTemp = 4.0f,
                compressorOn = false, fanOn = true,
            )
        )
        val msg = jy.decode(resp) as JY_M401Protocol.ThermostatStatusReport
        assertEquals(5.0f, msg.realTemp, 0.01f)
        assertEquals(4.0f, msg.targetTemp, 0.01f)
        assertTrue(msg.thermostatOn)
    }

    // ─── M109E 售货机（20 字节定长 + 从机地址前缀）──────────────

    private val m109e = AnnotationProtocol(M109EProtocol::class, slaveId = 1)

    @Test
    fun `m109e frames are fixed 20 bytes with address prefix`() {
        val frame = m109e.encode(M109EProtocol.ReadTemp)
        assertEquals(20, frame.size)
        assertEquals(1, frame[0].toInt() and 0xFF)   // 从机地址
        assertEquals(0x07, frame[1].toInt() and 0xFF) // CMD

        val req = m109e.decodeRequest(frame)
        assertTrue("expected ReadTemp but was $req", req is M109EProtocol.ReadTemp)
    }

    @Test
    fun `m109e temp report response roundtrip`() {
        val frame = m109e.encodeObject(M109EProtocol.TempReport(4.5f))
        assertEquals(20, frame.size)
        val msg = m109e.decode(frame)
        assertTrue("expected TempReport but was $msg", msg is M109EProtocol.TempReport)
        assertEquals(4.5f, (msg as M109EProtocol.TempReport).celsius, 0.01f)
    }

    @Test
    fun `m109e get serial request uses object deserialization`() {
        val frame = m109e.encode(M109EProtocol.GetSerial)
        val req = m109e.decodeRequest(frame)
        assertTrue("expected GetSerial but was $req", req is M109EProtocol.GetSerial)
    }

    // ─── 美的开门柜 V12 ─────────────────────────────────────

    private val midea = AnnotationProtocol(MideaCabinetProtocol::class)

    @Test
    fun `midea unlock request and response roundtrip`() {
        val frame = midea.encode(MideaCabinetProtocol.Unlock)
        // 5A A5 LEN 01 03 ...
        assertEquals(0x5A, frame[0].toInt() and 0xFF)
        assertEquals(0x01, frame[3].toInt() and 0xFF)
        assertEquals(0x03, frame[4].toInt() and 0xFF)

        val req = midea.decodeRequest(frame)
        assertTrue("expected Unlock but was $req", req is MideaCabinetProtocol.Unlock)

        val respFrame = midea.encodeObject(MideaCabinetProtocol.UnlockResult(true))
        assertEquals(0x83, respFrame[4].toInt() and 0xFF)
        val msg = midea.decode(respFrame)
        assertTrue("expected UnlockResult but was $msg", msg is MideaCabinetProtocol.UnlockResult)
        assertTrue((msg as MideaCabinetProtocol.UnlockResult).success)
    }

    @Test
    fun `midea light control roundtrip`() {
        val frame = midea.encode(MideaCabinetProtocol.LightControl(true))
        val req = midea.decodeRequest(frame) as MideaCabinetProtocol.LightControl
        assertTrue(req.on)
    }

    // ─── WT24 格子柜（XOR 校验，无帧头/长度）────────────────────

    private val wt24 = AnnotationProtocol(WT24Protocol::class)

    @Test
    fun `wt24 open lock frame layout and xor checksum`() {
        val frame = wt24.encode(WT24Protocol.OpenLock(0x01u, 0x02u))
        assertEquals(4, frame.size)
        assertEquals(0x8A, frame[0].toInt() and 0xFF)
        assertEquals(0x01, frame[1].toInt() and 0xFF)
        assertEquals(0x02, frame[2].toInt() and 0xFF)
        assertEquals(0x8A xor 0x01 xor 0x02, frame[3].toInt() and 0xFF)
    }

    @Test
    fun `wt24 all status report response frame layout`() {
        val frame = wt24.encodeObject(
            WT24Protocol.AllStatusReport(
                addr = 0x01u,
                bitmap24_17 = 0x00u, bitmap16_9 = 0x00u, bitmap8_1 = 0x01u, feature = 0x33u,
            )
        )
        assertEquals(7, frame.size)
        assertEquals(0x80, frame[0].toInt() and 0xFF)
        // XOR 覆盖除校验字节外的整帧
        val expectedXor = (0 until frame.size - 1).fold(0) { acc, i -> acc xor (frame[i].toInt() and 0xFF) }
        assertEquals(expectedXor, frame.last().toInt() and 0xFF)
    }

    @Test
    fun `wt24 read request is decodable by server`() {
        val frame = wt24.encode(WT24Protocol.ReadLock(0x01u, 0x03u))
        val req = wt24.decodeRequest(frame)
        assertNotNull("WT24 读请求应可被服务端解码", req)
        assertTrue(req is WT24Protocol.ReadLock || req is WT24Protocol.ReadAll)
    }

    // ─── 36 路锁控板 ────────────────────────────────────────

    private val lock36 = AnnotationProtocol(Lock36Protocol::class)

    @Test
    fun `lock36 combo open frame layout`() {
        val frame = lock36.encode(
            Lock36Protocol.ComboOpen(
                addr = 0x01u,
                bitmap8_1 = 0x01u, bitmap16_9 = 0x02u, bitmap24_17 = 0x03u,
                bitmap32_25 = 0x04u, bitmap36_33 = 0x05u,
            )
        )
        assertEquals(8, frame.size)
        assertEquals(0x90, frame[0].toInt() and 0xFF)
        assertArrayEquals(
            byteArrayOf(0x01, 0x01, 0x02, 0x03, 0x04, 0x05),
            frame.copyOfRange(1, 7),
        )
        val expectedXor = (0 until frame.size - 1).fold(0) { acc, i -> acc xor (frame[i].toInt() and 0xFF) }
        assertEquals(expectedXor, frame.last().toInt() and 0xFF)
    }

    @Test
    fun `lock36 all status response frame layout`() {
        val frame = lock36.encodeObject(
            Lock36Protocol.AllStatusReport(
                addr = 0x01u,
                bitmap36_33 = 0u, bitmap32_25 = 0u, bitmap24_17 = 0u,
                bitmap16_9 = 0u, bitmap8_1 = 0x01u, feature = 0u,
            )
        )
        assertEquals(9, frame.size) // CMD(1) + ADDR(1) + 5 bitmap + FEATURE(1) + XOR(1)
        assertEquals(0x80, frame[0].toInt() and 0xFF)
        val expectedXor = (0 until frame.size - 1).fold(0) { acc, i -> acc xor (frame[i].toInt() and 0xFF) }
        assertEquals(expectedXor, frame.last().toInt() and 0xFF)
    }
}
