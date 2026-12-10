package app.jianpao.session

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MetroPolicyTest {
    @Test
    fun startAndResumeTurnItOn() {
        assertEquals(true, MetroPolicy.afterStart())
        assertEquals(true, MetroPolicy.afterResume())
    }

    @Test
    fun pauseAndStopTurnItOff() {
        assertEquals(false, MetroPolicy.afterPause())
        assertEquals(false, MetroPolicy.afterStop())
    }

    @Test
    fun manualOffWhileRunningStaysOffUntilResume() {
        assertEquals(false, MetroPolicy.afterManual(Phase.RUNNING, false))
        assertEquals(true, MetroPolicy.afterResume())
        assertEquals(true, MetroPolicy.afterManual(Phase.RUNNING, true))
    }

    @Test
    fun manualWhilePausedIsIgnored() {
        assertNull(MetroPolicy.afterManual(Phase.PAUSED, true))
        assertNull(MetroPolicy.afterManual(Phase.PAUSED, false))
    }

    @Test
    fun manualWhileIdleStillWorks() {
        assertEquals(true, MetroPolicy.afterManual(Phase.IDLE, true))
        assertEquals(false, MetroPolicy.afterManual(Phase.IDLE, false))
    }
}
