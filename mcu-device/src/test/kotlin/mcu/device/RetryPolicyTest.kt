package mcu.device

import org.junit.Assert.assertEquals
import org.junit.Test

class RetryPolicyTest {

    @Test
    fun `none means single attempt`() {
        val policy = RetryPolicy.none()
        assertEquals(0, policy.maxRetries)
        assertEquals(1000L, policy.baseDelayMs)
        assertEquals(30000L, policy.maxDelayMs)
    }

    @Test
    fun `once retries one time`() {
        assertEquals(1, RetryPolicy.once().maxRetries)
    }

    @Test
    fun `few defaults to three retries`() {
        assertEquals(3, RetryPolicy.few().maxRetries)
        assertEquals(2, RetryPolicy.few(2).maxRetries)
    }

    @Test
    fun `custom backoff values are kept`() {
        val policy = RetryPolicy(maxRetries = 5, baseDelayMs = 50L, maxDelayMs = 200L)
        assertEquals(5, policy.maxRetries)
        assertEquals(50L, policy.baseDelayMs)
        assertEquals(200L, policy.maxDelayMs)
    }
}
