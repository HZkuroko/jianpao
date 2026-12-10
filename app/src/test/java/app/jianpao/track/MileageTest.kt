package app.jianpao.track

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MileageTest {
    @Test
    fun baselineAddsToTotalButNotToAverageSpeed() {
        val withBaseline = Mileage.withBaseline(MileageTotals(), 42_000.0)
        val after = Mileage.addTracked(withBaseline, 1_000.0, 300_000L)

        assertEquals(43_000.0, after.lifetimeMeters(), 0.01)
        assertEquals(1_000.0 / 300.0, after.trackedSpeedMps(), 0.001)
        assertEquals(withBaseline.trackedSpeedMps(), MileageTotals().trackedSpeedMps(), 0.0)
        assertTrue(withBaseline.trackedSpeedMps().isNaN())
    }

    @Test
    fun bicycleImportDoesNotChangeRunning() {
        val running = Mileage.withBaseline(MileageTotals(trackedMeters = 1_000.0), 12_000.0)
        val bike = Mileage.withBaseline(MileageTotals(trackedMeters = 500.0), 8_000.0)
        val afterRide = Mileage.addTracked(bike, 2_000.0, 400_000L)

        assertEquals(13_000.0, running.lifetimeMeters(), 0.01)
        assertEquals(12_000.0, running.baselineMeters, 0.01)
        assertEquals(10_500.0, afterRide.lifetimeMeters(), 0.01)
        assertEquals(8_000.0, afterRide.baselineMeters, 0.01)
        assertEquals(2_500.0, afterRide.trackedMeters, 0.01)
    }

    @Test
    fun sixthRunDropsOldestDetailAndKeepsLifetime() {
        var totals = MileageTotals(baselineMeters = 5_000.0)
        val newestFirst = ArrayList<SavedRun>()
        repeat(6) { index ->
            val run = SavedRun(
                id = (index + 1).toLong(),
                startedAt = index * 1_000L,
                distanceMeters = 1_000.0,
                movingMs = 200_000L,
            )
            totals = Mileage.addTracked(totals, run.distanceMeters, run.movingMs)
            newestFirst.add(0, run)
        }

        val dropped = Mileage.idsToPrune(newestFirst)
        assertEquals(listOf(1L), dropped)
        val kept = newestFirst.filter { it.id !in dropped }
        assertEquals(listOf(6L, 5L, 4L, 3L, 2L), kept.map { it.id })
        assertEquals(5_000.0 + 6_000.0, totals.lifetimeMeters(), 0.01)
        assertEquals(6 * 200_000L, totals.trackedMovingMs)
        assertEquals(6_000.0 / (6 * 200.0), totals.trackedSpeedMps(), 0.001)
    }

    @Test
    fun fiveKeptRowsDoNotChangeTheLifetimeTotal() {
        val oldest = SavedRun(1L, 1L, 1_000.0, 1_000_000L)
        val newer = (2..6).map { id ->
            SavedRun(id.toLong(), id.toLong(), 2_000.0, 400_000L)
        }
        val newestFirst = newer.reversed() + oldest
        val totals = Mileage.withBaseline(Mileage.seed(newestFirst), 50_000.0)
        val keptIds = newestFirst.filter { it.id !in Mileage.idsToPrune(newestFirst) }.map { it.id }

        assertEquals(listOf(6L, 5L, 4L, 3L, 2L), keptIds)
        assertEquals(61_000.0, totals.lifetimeMeters(), 0.01)
        assertEquals(11_000.0 / 3_000.0, totals.trackedSpeedMps(), 0.001)
    }

    @Test
    fun parseKmAcceptsEmptyCommaAndRejectsJunk() {
        assertEquals(0.0, Mileage.parseKm("")!!, 0.0)
        assertEquals(12.5, Mileage.parseKm("12.5")!!, 0.0)
        assertEquals(12.5, Mileage.parseKm("12,5 公里")!!, 0.0)
        assertEquals(3.0, Mileage.parseKm(" 3 ")!!, 0.0)
        assertNull(Mileage.parseKm("-1"))
        assertNull(Mileage.parseKm("很多"))
        assertEquals("42.5", Mileage.formatKmInput(42_500.0))
        assertEquals("0", Mileage.formatKmInput(0.0))
    }
}
