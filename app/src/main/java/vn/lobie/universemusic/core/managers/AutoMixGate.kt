package vn.lobie.universemusic.core.managers

/**
 * Cooldown for automatic Mix/infinite-play requests. Without it a
 * failing request (offline, rate-limited, empty Mix) was retried on
 * every track change and every timeline change near the end of the
 * queue, with a failure toast each time.
 */
object AutoMixGate {

    const val FAILURE_COOLDOWN_MS = 3 * 60 * 1000L

    fun shouldAttempt(
        nowMs: Long,
        lastFailureAtMs: Long,
        cooldownMs: Long = FAILURE_COOLDOWN_MS,
    ): Boolean {
        if (lastFailureAtMs <= 0L) return true
        return nowMs - lastFailureAtMs >= cooldownMs
    }
}
