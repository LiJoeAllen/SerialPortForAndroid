package serialport.android.mcu.device

/**
 * 命令重试策略。
 *
 * @param maxRetries  最大重试次数（0 = 不重试）
 * @param baseDelayMs 初始重试延迟（毫秒），后续按指数退避
 * @param maxDelayMs  最大重试延迟（毫秒）
 */
data class RetryPolicy(
    val maxRetries: Int = 0,
    val baseDelayMs: Long = 1000L,
    val maxDelayMs: Long = 30000L,
) {
    companion object {
        /** 不重试，发一次即止。 */
        fun none() = RetryPolicy(0)

        /** 重试一次。 */
        fun once() = RetryPolicy(maxRetries = 1)

        /** 重试多次（默认 3 次）。 */
        fun few(times: Int = 3) = RetryPolicy(maxRetries = times)
    }
}
