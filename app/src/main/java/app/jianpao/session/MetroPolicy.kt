package app.jianpao.session

/**
 * When the metronome follows the run, and when a manual tap is allowed.
 * Start and resume turn it on. Pause and stop turn it off.
 * A manual change is ignored while paused, and kept while running or idle.
 */
object MetroPolicy {
    fun afterStart(): Boolean = true

    fun afterResume(): Boolean = true

    fun afterPause(): Boolean = false

    fun afterStop(): Boolean = false

    fun afterManual(phase: Phase, turnOn: Boolean): Boolean? {
        if (phase == Phase.PAUSED) return null
        return turnOn
    }
}
