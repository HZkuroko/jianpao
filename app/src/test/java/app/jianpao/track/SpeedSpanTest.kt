package app.jianpao.track

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SpeedSpanTest {
    @Test
    fun stillSpeedIsNotTheMinimum() {
        var slow = Double.NaN
        var peak = Double.NaN
        for (sample in doubleArrayOf(0.0, 0.2, 2.0, 5.5, 3.0, 0.1)) {
            val next = SpeedSpan.include(slow, peak, sample) ?: continue
            slow = next.slowMps
            peak = next.peakMps
        }
        assertEquals(2.0, slow, 0.001)
        assertEquals(5.5, peak, 0.001)
    }

    @Test
    fun pauseBreakDoesNotConnectPoints() {
        val points = listOf(
            point(0, 0.0, 0),
            point(2_000, metersNorth(4.0), 0),
            point(20_000, metersNorth(500.0), 1),
            point(22_000, metersNorth(508.0), 1),
        )
        val span = SpeedSpan.fromPoints(points)
        assertEquals(4.0 / 2.0, span!!.slowMps, 0.05)
        assertEquals(8.0 / 2.0, span.peakMps, 0.05)
    }

    @Test
    fun noPointsMeansNoSpeeds() {
        assertNull(SpeedSpan.fromPoints(emptyList()))
        assertNull(SpeedSpan.resolve(null, null, emptyList()))
    }

    private fun point(time: Long, lat: Double, segment: Int) =
        TrackPoint(time, lat, 121.5, null, segment)

    private fun metersNorth(meters: Double): Double {
        val perDegree = 2.0 * Math.PI * 6_371_000.0 / 360.0
        return meters / perDegree
    }
}
