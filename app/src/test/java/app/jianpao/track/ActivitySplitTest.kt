package app.jianpao.track

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ActivitySplitTest {
    @Test
    fun aSixthRideDoesNotDropARun() {
        val runs = (1..5).map { SavedRun(it.toLong(), it.toLong(), 1000.0, 200_000L, ActivityKind.RUN) }
        val rides = (1..6).map {
            SavedRun(100L + it, it.toLong(), 2000.0, 300_000L, ActivityKind.BIKE)
        }.reversed()
        assertTrue(Mileage.idsToPrune(runs).isEmpty())
        assertEquals(listOf(101L), Mileage.idsToPrune(rides))
    }

    @Test
    fun bicycleIgnoresThePaceSetting() {
        assertEquals(SpeedUnit.KMH, SpeedUnit.forActivity(ActivityKind.BIKE, SpeedUnit.PACE))
        assertEquals(SpeedUnit.PACE, SpeedUnit.forActivity(ActivityKind.RUN, SpeedUnit.PACE))
        assertEquals(SpeedUnit.KMH, SpeedUnit.forActivity(ActivityKind.RUN, SpeedUnit.KMH))
    }

    @Test
    fun oneUnitAtATime() {
        val span = SpeedSpan(slowMps = 2.0, peakMps = 4.0)
        val pace = Formats.extremesLine(span, SpeedUnit.PACE)
        val kmh = Formats.extremesLine(span, SpeedUnit.KMH)
        assertFalse(pace.contains("公里/小时"))
        assertTrue(pace.contains("/公里"))
        assertFalse(kmh.contains("/公里"))
        assertTrue(kmh.contains("公里/小时"))
        assertEquals("10.8", Formats.liveFigure(3.0, SpeedUnit.KMH))
        assertEquals("5:33", Formats.liveFigure(3.0, SpeedUnit.PACE))
    }
}
