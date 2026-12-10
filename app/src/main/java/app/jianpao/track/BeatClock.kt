package app.jianpao.track

object BeatClock {
    fun intervalNs(spm: Int): Long {
        val safe = spm.coerceIn(110, 230)
        return 60_000_000_000L / safe
    }

    /** If we fell behind, skip ahead instead of firing a burst of catch-up clicks. */
    fun nextShot(previousNs: Long, intervalNs: Long, nowNs: Long): Long {
        val next = previousNs + intervalNs
        return if (next < nowNs) nowNs + intervalNs else next
    }
}
