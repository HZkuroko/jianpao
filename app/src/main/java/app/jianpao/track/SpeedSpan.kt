package app.jianpao.track

import kotlin.math.max
import kotlin.math.min

/**
 * Fastest and slowest moving speed of one run.
 * Speeds below the still threshold are ignored so the slowest value is not zero.
 */
data class SpeedSpan(val slowMps: Double, val peakMps: Double) {
    companion object {
        fun include(slow: Double, peak: Double, sample: Double): SpeedSpan? {
            val known = slow.isFinite() && peak.isFinite()
            val moving = sample.isFinite() &&
                sample >= TrackFilter.STILL_MPS &&
                sample <= TrackFilter.MAX_SPEED_MPS
            if (!moving) return if (known) SpeedSpan(slow, peak) else null
            if (!known) return SpeedSpan(sample, sample)
            return SpeedSpan(min(slow, sample), max(peak, sample))
        }

        /** Implied speed between consecutive points in the same segment. Pauses start a new segment. */
        fun fromPoints(points: List<TrackPoint>): SpeedSpan? {
            var slow = Double.NaN
            var peak = Double.NaN
            for (index in 1 until points.size) {
                val previous = points[index - 1]
                val current = points[index]
                if (previous.segment != current.segment) continue
                val dt = (current.timeMillis - previous.timeMillis) / 1000.0
                if (dt < TrackFilter.MIN_DT_SEC) continue
                val implied = Geo.meters(previous.lat, previous.lon, current.lat, current.lon) / dt
                val next = include(slow, peak, implied) ?: continue
                slow = next.slowMps
                peak = next.peakMps
            }
            return if (slow.isFinite() && peak.isFinite()) SpeedSpan(slow, peak) else null
        }

        fun resolve(storedSlow: Double?, storedPeak: Double?, points: List<TrackPoint>): SpeedSpan? {
            if (storedSlow != null && storedPeak != null &&
                storedSlow.isFinite() && storedPeak.isFinite() &&
                storedSlow >= TrackFilter.STILL_MPS && storedPeak >= TrackFilter.STILL_MPS
            ) {
                return SpeedSpan(storedSlow, storedPeak)
            }
            return fromPoints(points)
        }
    }
}
