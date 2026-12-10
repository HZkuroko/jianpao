package app.jianpao.track

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackFilterTest {
    @Test
    fun steadyRunAddsTheRealDistance() {
        val filter = TrackFilter()
        var total = 0.0
        for (second in 0..60) {
            total += filter.accept(sample(second, second * 3.0, speed = 3f)).addedMeters
        }
        total += filter.flush()?.addedMeters ?: 0.0
        assertEquals(180.0, total, 3.0)
    }

    @Test
    fun standingJitterAddsNothing() {
        val filter = TrackFilter()
        val wobble = doubleArrayOf(0.0, 4.0, 0.0, -3.0, 1.0, 0.0, 5.0, -2.0, 0.5, 0.0)
        var total = 0.0
        for (i in wobble.indices) {
            total += filter.accept(sample(i, wobble[i], speed = null)).addedMeters
        }
        assertEquals(0.0, total, 0.01)
    }

    @Test
    fun outAndBackDoesNotCount() {
        val filter = TrackFilter()
        filter.accept(sample(0, 0.0, speed = null))
        filter.accept(sample(1, 12.0, speed = null))
        val back = filter.accept(sample(2, 0.0, speed = null))
        assertEquals(0.0, back.addedMeters, 0.01)
    }

    @Test
    fun slowDriftAddsNothing() {
        val filter = TrackFilter()
        var total = 0.0
        for (second in 0..80) {
            total += filter.accept(sample(second, second * 0.3, speed = null)).addedMeters
        }
        assertEquals(0.0, total, 0.01)
    }

    @Test
    fun teleportIsNotMileage() {
        val filter = TrackFilter()
        filter.accept(sample(0, 0.0, speed = null))
        val jump = filter.accept(sample(1, 500.0, speed = null))
        assertEquals(0.0, jump.addedMeters, 0.01)
        val settled = filter.accept(sample(2, 503.0, speed = null))
        assertTrue(settled.newSegment)
        assertEquals(0.0, settled.addedMeters, 0.01)
        var total = 0.0
        for (second in 3..20) {
            val north = 503.0 + (second - 2) * 3.0
            total += filter.accept(sample(second, north, speed = 3f)).addedMeters
        }
        total += filter.flush()?.addedMeters ?: 0.0
        assertTrue("continued run was $total", total in 30.0..60.0)
    }

    @Test
    fun poorAccuracyIsIgnored() {
        val filter = TrackFilter()
        val bad = filter.accept(sample(0, 0.0, accuracy = 40f))
        assertFalse(bad.fixOk)
        assertFalse(bad.keepPoint)
        val first = filter.accept(sample(1, 0.0, accuracy = 6f, speed = 0f))
        assertTrue(first.keepPoint)
        assertEquals(0.0, first.addedMeters, 0.01)
    }

    @Test
    fun reportedStillIgnoresAPositionJump() {
        val filter = TrackFilter()
        var total = 0.0
        for (second in 0..15) {
            val north = if (second == 0) 0.0 else 10.0
            total += filter.accept(sample(second, north, speed = 0f)).addedMeters
        }
        assertEquals(0.0, total, 0.01)
    }

    @Test
    fun resetDoesNotBridgeTheGap() {
        val filter = TrackFilter()
        var before = 0.0
        for (second in 0..12) {
            before += filter.accept(sample(second, second * 3.0, speed = 3f)).addedMeters
        }
        assertTrue(before > 20.0)
        filter.reset()
        val next = filter.accept(sample(13, 10_000.0, speed = 3f))
        assertEquals(0.0, next.addedMeters, 0.01)
        assertTrue(next.keepPoint)
    }

    private fun sample(
        second: Int,
        northMeters: Double,
        accuracy: Float = 5f,
        speed: Float? = null,
    ): Sample {
        return Sample(
            timeMillis = second * 1000L,
            lat = northMeters / METERS_PER_DEGREE,
            lon = 121.5,
            accuracyMeters = accuracy,
            speedMps = speed,
            altitudeMeters = 12.0,
        )
    }

    companion object {
        private const val METERS_PER_DEGREE = 2.0 * Math.PI * 6_371_000.0 / 360.0
    }
}
