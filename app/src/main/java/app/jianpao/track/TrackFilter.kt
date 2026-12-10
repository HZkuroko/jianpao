package app.jianpao.track

/**
 * What to do with one GPS sample.
 *
 * [speedMps] is NaN when the display speed should stay unchanged.
 * [point] is set only when the sample is worth keeping in the track.
 */
data class FilterResult(
    val keepPoint: Boolean,
    val addedMeters: Double,
    val speedMps: Double,
    val newSegment: Boolean,
    val fixOk: Boolean,
    val point: Sample?,
) {
    val hasSpeed: Boolean get() = speedMps.isFinite()

    companion object {
        fun rejectFix() = FilterResult(false, 0.0, Double.NaN, false, false, null)
        fun hold() = FilterResult(false, 0.0, Double.NaN, false, true, null)
        fun still() = FilterResult(false, 0.0, 0.0, false, true, null)
        fun point(sample: Sample, added: Double, speed: Double, newSegment: Boolean) =
            FilterResult(true, added, speed, newSegment, true, sample)
    }
}

/**
 * Turns noisy GPS into distance that does not grow while you stand at the start.
 *
 * A fix is counted only after it stays a few meters away from the last counted
 * point and the next fix does not jump back. Teleports are dropped. Two fixes
 * that agree with each other but not with the anchor start a new segment and
 * add no distance across the gap, so a bad jump does not become mileage.
 *
 * Call [accept] and [flush] from one thread. Call [reset] when a run pauses so
 * the next fix does not draw a straight line across the break.
 */
class TrackFilter {
    private var anchor: Sample? = null
    private var pending: Sample? = null
    private var glitch: Sample? = null

    fun reset() {
        anchor = null
        pending = null
        glitch = null
    }

    fun accept(sample: Sample): FilterResult {
        if (!sample.lat.isFinite() || !sample.lon.isFinite() ||
            sample.lat !in -90.0..90.0 || sample.lon !in -180.0..180.0
        ) {
            return FilterResult.rejectFix()
        }
        if (sample.accuracyMeters < 0f || sample.accuracyMeters > MAX_ACC_M) {
            return FilterResult.rejectFix()
        }
        val previous = anchor
        if (previous == null) {
            anchor = sample
            return FilterResult.point(sample, added = 0.0, speed = Double.NaN, newSegment = false)
        }
        val dt = (sample.timeMillis - previous.timeMillis) / 1000.0
        if (dt < MIN_DT_SEC) return FilterResult.hold()
        val dist = Geo.meters(previous.lat, previous.lon, sample.lat, sample.lon)
        val implied = dist / dt
        if (implied > MAX_SPEED_MPS) return onGlitch(sample)
        glitch = null

        val chip = sample.speedMps
        val chipStill = chip != null && chip >= 0f && chip < STILL_MPS
        if (implied < STILL_MPS || (chipStill && implied < 1.5)) {
            pending = null
            anchor = sample
            return FilterResult.still()
        }
        // The chip says we are still, but the coordinate jumped. Ignore it so
        // standing jitter does not become distance.
        if (chipStill && implied >= 1.5) return FilterResult.hold()

        val gate = if (chip != null && chip >= STILL_MPS) GATE_WITH_SPEED_M else GATE_POSITION_M
        if (dist < gate) return FilterResult.hold()

        val candidate = pending
        if (candidate == null) {
            pending = sample
            return FilterResult.hold()
        }
        val candidateDist = Geo.meters(previous.lat, previous.lon, candidate.lat, candidate.lon)
        if (dist + REVERSE_SLACK_M < candidateDist) {
            pending = null
            return FilterResult.hold()
        }
        val between = (sample.timeMillis - candidate.timeMillis) / 1000.0
        if (between >= 0.4) {
            val step = Geo.meters(candidate.lat, candidate.lon, sample.lat, sample.lon) / between
            if (step > MAX_SPEED_MPS) {
                pending = sample
                return FilterResult.hold()
            }
        }
        pending = null
        anchor = sample
        return FilterResult.point(sample, dist, implied, newSegment = false)
    }

    /** Count a confirmed step that was still waiting when the user paused or stopped. */
    fun flush(): FilterResult? {
        val previous = anchor ?: return null
        val candidate = pending ?: return null
        val dt = (candidate.timeMillis - previous.timeMillis) / 1000.0
        if (dt < MIN_DT_SEC) return null
        val dist = Geo.meters(previous.lat, previous.lon, candidate.lat, candidate.lon)
        val implied = dist / dt
        if (implied !in STILL_MPS..MAX_SPEED_MPS) return null
        val chip = candidate.speedMps
        if (chip != null && chip < STILL_MPS && implied >= 1.5) return null
        val gate = if (chip != null && chip >= STILL_MPS) GATE_WITH_SPEED_M else GATE_POSITION_M
        if (dist < gate) return null
        pending = null
        anchor = candidate
        return FilterResult.point(candidate, dist, implied, newSegment = false)
    }

    private fun onGlitch(sample: Sample): FilterResult {
        val previousGlitch = glitch
        if (previousGlitch != null) {
            val dt = (sample.timeMillis - previousGlitch.timeMillis) / 1000.0
            if (dt >= MIN_DT_SEC) {
                val speed = Geo.meters(
                    previousGlitch.lat,
                    previousGlitch.lon,
                    sample.lat,
                    sample.lon,
                ) / dt
                if (speed <= MAX_SPEED_MPS) {
                    anchor = sample
                    pending = null
                    glitch = null
                    return FilterResult.point(sample, added = 0.0, speed = 0.0, newSegment = true)
                }
            }
        }
        glitch = sample
        return FilterResult.hold()
    }

    companion object {
        const val MAX_ACC_M = 25f
        const val MAX_SPEED_MPS = 12.0
        const val STILL_MPS = 0.5
        const val MIN_DT_SEC = 0.75
        const val GATE_WITH_SPEED_M = 5.0
        const val GATE_POSITION_M = 8.0
        const val REVERSE_SLACK_M = 2.0
    }
}
