package mcu.device

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceManagerTest {

    private fun newController(): DeviceController = DeviceController(FakeTransport(), FakeProtocol())

    @Test
    fun `register and unregister devices`() {
        val manager = DeviceManager()
        val c1 = newController()
        val c2 = newController()

        manager.register("dev-1", c1)
        manager.register("dev-2", c2)
        assertEquals(2, manager.count)
        assertEquals(setOf("dev-1", "dev-2"), manager.ids)
        assertEquals(c1, manager.getController("dev-1"))
        assertEquals(c2, manager.getController("dev-2"))

        manager.unregister("dev-1")
        assertEquals(1, manager.count)
        assertNull(manager.getController("dev-1"))
    }

    @Test
    fun `register overwrites same id`() {
        val manager = DeviceManager()
        val c1 = newController()
        val c2 = newController()

        manager.register("dev", c1)
        manager.register("dev", c2)

        assertEquals(1, manager.count)
        assertEquals(c2, manager.getController("dev"))
    }

    @Test
    fun `capability is stored and retrieved by type`() {
        val manager = DeviceManager()
        val capability = object : mcu.core.Capability {}

        manager.register("dev", newController(), capability)

        // 泛型擦除下 as? T 无法运行时校验，故只验证命中与缺失两种情形
        assertTrue(manager.getCapability<mcu.core.Capability>("dev") === capability)
        assertNull(manager.getCapability<mcu.core.Capability>("missing"))
        assertNull(manager.getCapability<mcu.core.Capability>("dev".also { manager.unregister(it) }))
    }

    @Test
    fun `startAll and stopAll affect every device`() = runBlocking {
        withTimeout(5000) {
            val manager = DeviceManager()
            val t1 = FakeTransport()
            val t2 = FakeTransport()
            manager.register("dev-1", DeviceController(t1, FakeProtocol()))
            manager.register("dev-2", DeviceController(t2, FakeProtocol()))

            manager.startAll()
            assertTrue(t1.isOpen)
            assertTrue(t2.isOpen)

            manager.stopAll()
            assertFalse(t1.isOpen)
            assertFalse(t2.isOpen)
        }
    }
}
