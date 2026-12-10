package app.jianpao.session

import app.jianpao.track.ActivityKind
import java.util.concurrent.CopyOnWriteArrayList

/**
 * In-process snapshot of the one service. Touched on the main thread.
 * There is no second process and no second copy of this state.
 */
class Session {
    var phase: Phase = Phase.IDLE
    var runId: Long = 0L
    var startedAt: Long = 0L
    var distanceMeters: Double = 0.0
    var speedMps: Double = 0.0
    var peakSpeedMps: Double = Double.NaN
    var slowSpeedMps: Double = Double.NaN
    var activity: ActivityKind = ActivityKind.RUN
    var baseMovingMs: Long = 0L
    var segmentStartElapsed: Long = 0L
    var metronomeOn: Boolean = false
    var spm: Int = 180
    var gps: GpsState = GpsState.UNKNOWN
    var accuracyMeters: Float = 0f
    var lastFixElapsed: Long = 0L
    var lastMoveElapsed: Long = 0L
    var error: String? = null
    var errorId: Int = 0
    var dataEpoch: Int = 0

    private val listeners = CopyOnWriteArrayList<() -> Unit>()

    fun elapsedMs(nowElapsed: Long): Long {
        return if (phase == Phase.RUNNING && segmentStartElapsed > 0L) {
            baseMovingMs + (nowElapsed - segmentStartElapsed).coerceAtLeast(0L)
        } else {
            baseMovingMs
        }
    }

    fun observe(listener: () -> Unit) {
        listeners.add(listener)
    }

    fun unobserve(listener: () -> Unit) {
        listeners.remove(listener)
    }

    fun publish() {
        for (listener in listeners) listener()
    }

    fun bumpData() {
        dataEpoch += 1
        publish()
    }
}
