package app.jianpao.fitness

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FitnessPlanTest {
    private fun emptyState(
        items: List<FitnessItem> = FitnessPlan.defaultItems(),
        baseline: Int = 12,
        day: String = "2026-12-17",
    ): FitnessState {
        return FitnessState(
            items = items,
            setsDone = emptyMap(),
            baselineDays = baseline,
            trackedDays = 0,
            currentDayCounted = false,
            lastActiveDayKey = day,
        )
    }

    @Test
    fun defaultPlanHasElevenItemsAndTwentySevenSets() {
        val items = FitnessPlan.defaultItems()
        assertEquals(11, items.size)
        assertEquals(27, items.sumOf { it.targetSets })
    }

    @Test
    fun completingAllItemsIncrementsCompletedDaysAndUndoReverts() {
        val shortPlan = listOf(
            FitnessItem("a", "俯卧撑", 2),
            FitnessItem("b", "引体向上", 1),
        )
        var state = emptyState(items = shortPlan, baseline = 5)

        val (s1, e1) = FitnessPlan.increment(state, "a", "2026-12-17")
        assertEquals(FitnessEvent.INCREMENTED, e1)
        assertEquals(5, s1.totalDays)

        val (s2, e2) = FitnessPlan.increment(s1, "a", "2026-12-17")
        assertEquals(FitnessEvent.INCREMENTED, e2)
        assertEquals(5, s2.totalDays)

        val (s3, e3) = FitnessPlan.increment(s2, "b", "2026-12-17")
        assertEquals(FitnessEvent.DAY_COMPLETED, e3)
        assertTrue(s3.allDone)
        assertTrue(s3.currentDayCounted)
        assertEquals(6, s3.totalDays)

        val (s4, e4) = FitnessPlan.decrement(s3, "a", "2026-12-17")
        assertEquals(FitnessEvent.DAY_REVERTED, e4)
        assertFalse(s4.allDone)
        assertFalse(s4.currentDayCounted)
        assertEquals(5, s4.totalDays)
    }

    @Test
    fun newCalendarDayResetsSetsWhileKeepingCompletedDays() {
        val shortPlan = listOf(FitnessItem("a", "日常背夹", 1))
        val (done, _) = FitnessPlan.increment(emptyState(items = shortPlan, baseline = 3), "a", "2026-12-17")
        assertEquals(4, done.totalDays)

        val nextDay = FitnessPlan.rolloverIfNewDay(done, "2026-12-18")
        assertEquals(0, nextDay.doneSets)
        assertFalse(nextDay.currentDayCounted)
        assertEquals(4, nextDay.totalDays)
        assertEquals("2026-12-18", nextDay.lastActiveDayKey)
    }

    @Test
    fun updateItemsClampsProgressAndRecalculatesCompletion() {
        val base = listOf(FitnessItem("a", "俯卧撑", 3))
        var state = emptyState(items = base, baseline = 0)
        state = FitnessPlan.increment(state, "a", "2026-12-17").first
        state = FitnessPlan.increment(state, "a", "2026-12-17").first

        val edited = FitnessPlan.updateItems(
            state,
            listOf(FitnessItem("a", "俯卧撑", 2)),
            "2026-12-17",
        )!!
        assertTrue(edited.allDone)
        assertEquals(1, edited.totalDays)

        assertNull(FitnessPlan.updateItems(edited, listOf(FitnessItem("x", "   ", 2)), "2026-12-17"))
    }

    @Test
    fun encodeDecodeRoundTripPreservesItemsAndSets() {
        val items = listOf(
            FitnessItem("id1", "保加利亚深蹲", 2),
            FitnessItem("id2", "臀桥 / 三点支撑\\测试", 4),
        )
        val encoded = FitnessPlan.encodeItems(items)
        assertEquals(items, FitnessPlan.decodeItems(encoded))

        val sets = mapOf("id1" to 2, "id2" to 1)
        assertEquals(sets, FitnessPlan.decodeSets(FitnessPlan.encodeSets(sets)))
    }

    @Test
    fun parseDaysHandlesValidAndInvalidInput() {
        assertEquals(0, FitnessPlan.parseDays(""))
        assertEquals(12, FitnessPlan.parseDays(" 12 "))
        assertNull(FitnessPlan.parseDays("-1"))
        assertNull(FitnessPlan.parseDays("1.5"))
    }
}
