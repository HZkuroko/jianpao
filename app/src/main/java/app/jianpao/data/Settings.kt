package app.jianpao.data

import android.content.Context
import app.jianpao.track.ActivityKind
import app.jianpao.track.Mileage
import app.jianpao.track.MileageTotals
import app.jianpao.track.SavedRun
import app.jianpao.track.SpeedUnit

class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("jianpao", Context.MODE_PRIVATE)

    var spm: Int
        get() = prefs.getInt(KEY_SPM, 180).coerceIn(110, 230)
        set(value) {
            prefs.edit().putInt(KEY_SPM, value.coerceIn(110, 230)).apply()
        }

    var keepScreenOn: Boolean
        get() = prefs.getBoolean(KEY_SCREEN, true)
        set(value) {
            prefs.edit().putBoolean(KEY_SCREEN, value).apply()
        }

    var volume: Float
        get() = prefs.getFloat(KEY_VOLUME, 1f).coerceIn(0f, 1f)
        set(value) {
            prefs.edit().putFloat(KEY_VOLUME, value.coerceIn(0f, 1f)).apply()
        }

    /** Written with commit so a kill while the beat is running can restore it. */
    var metronomeWanted: Boolean
        get() = prefs.getBoolean(KEY_METRO, false)
        set(value) {
            prefs.edit().putBoolean(KEY_METRO, value).commit()
        }

    var askedFine: Boolean
        get() = prefs.getBoolean(KEY_ASKED_FINE, false)
        set(value) {
            prefs.edit().putBoolean(KEY_ASKED_FINE, value).apply()
        }

    var askedNotif: Boolean
        get() = prefs.getBoolean(KEY_ASKED_NOTIF, false)
        set(value) {
            prefs.edit().putBoolean(KEY_ASKED_NOTIF, value).apply()
        }

    var askedBackground: Boolean
        get() = prefs.getBoolean(KEY_ASKED_BG, false)
        set(value) {
            prefs.edit().putBoolean(KEY_ASKED_BG, value).apply()
        }

    val baselineSet: Boolean
        get() = prefs.getBoolean(KEY_BASELINE_SET, false)

    fun totals(): MileageTotals {
        return MileageTotals(
            baselineMeters = bits(KEY_BASELINE),
            trackedMeters = bits(KEY_TRACKED_M),
            trackedMovingMs = prefs.getLong(KEY_TRACKED_MS, 0L).coerceAtLeast(0L),
        )
    }

    fun setBaselineMeters(meters: Double) {
        prefs.edit()
            .putLong(KEY_BASELINE, meters.coerceAtLeast(0.0).toRawBits())
            .putBoolean(KEY_BASELINE_SET, true)
            .commit()
    }

    fun markBaselineSet() {
        prefs.edit().putBoolean(KEY_BASELINE_SET, true).commit()
    }

    var speedUnit: SpeedUnit
        get() = SpeedUnit.from(prefs.getString(KEY_UNIT, SpeedUnit.PACE.code))
        set(value) {
            prefs.edit().putString(KEY_UNIT, value.code).apply()
        }

    var nextActivity: ActivityKind
        get() = ActivityKind.from(prefs.getString(KEY_NEXT, ActivityKind.RUN.code))
        set(value) {
            prefs.edit().putString(KEY_NEXT, value.code).apply()
        }

    fun bikeTotals(): MileageTotals {
        return MileageTotals(
            baselineMeters = bits(KEY_BIKE_BASELINE),
            trackedMeters = bits(KEY_BIKE_M),
            trackedMovingMs = prefs.getLong(KEY_BIKE_MS, 0L).coerceAtLeast(0L),
        )
    }

    /** Typed-in bicycle kilometers. Does not touch the running baseline or any detail row. */
    fun setBikeBaselineMeters(meters: Double) {
        prefs.edit()
            .putLong(KEY_BIKE_BASELINE, meters.coerceAtLeast(0.0).toRawBits())
            .commit()
    }

    fun addTracked(kind: ActivityKind, distanceMeters: Double, movingMs: Long) {
        if (kind == ActivityKind.BIKE) {
            val next = Mileage.addTracked(bikeTotals(), distanceMeters, movingMs)
            prefs.edit()
                .putLong(KEY_BIKE_M, next.trackedMeters.toRawBits())
                .putLong(KEY_BIKE_MS, next.trackedMovingMs)
                .commit()
        } else {
            addTracked(distanceMeters, movingMs)
        }
    }

    fun addTracked(distanceMeters: Double, movingMs: Long) {
        val next = Mileage.addTracked(totals(), distanceMeters, movingMs)
        prefs.edit()
            .putLong(KEY_TRACKED_M, next.trackedMeters.toRawBits())
            .putLong(KEY_TRACKED_MS, next.trackedMovingMs)
            .commit()
    }

    /**
     * First launch after an upgrade copies whatever detail rows already exist into the
     * persistent totals, once. Later deletes do not subtract from those totals.
     * Returns detail ids that are past the five-row limit.
     */
    fun seedTracked(newestFirst: List<SavedRun>): List<Long> {
        if (prefs.getBoolean(KEY_SEEDED, false)) return emptyList()
        val seeded = Mileage.seed(newestFirst)
        prefs.edit()
            .putLong(KEY_TRACKED_M, seeded.trackedMeters.toRawBits())
            .putLong(KEY_TRACKED_MS, seeded.trackedMovingMs)
            .putBoolean(KEY_SEEDED, true)
            .commit()
        return Mileage.idsToPrune(newestFirst)
    }

    /** Same one-time copy for rides. Existing phones have none, so this stays at zero. */
    fun seedBikes(newestFirst: List<SavedRun>): List<Long> {
        if (prefs.getBoolean(KEY_BIKE_SEEDED, false)) return emptyList()
        val seeded = Mileage.seed(newestFirst)
        prefs.edit()
            .putLong(KEY_BIKE_M, seeded.trackedMeters.toRawBits())
            .putLong(KEY_BIKE_MS, seeded.trackedMovingMs)
            .putBoolean(KEY_BIKE_SEEDED, true)
            .commit()
        return Mileage.idsToPrune(newestFirst)
    }

    private fun bits(key: String): Double {
        val value = Double.fromBits(prefs.getLong(key, 0.0.toRawBits()))
        return if (value.isFinite() && value > 0.0) value else 0.0
    }

    companion object {
        private const val KEY_SPM = "spm"
        private const val KEY_SCREEN = "screen"
        private const val KEY_VOLUME = "vol"
        private const val KEY_METRO = "metro"
        private const val KEY_ASKED_FINE = "asked_fine"
        private const val KEY_ASKED_NOTIF = "asked_notif"
        private const val KEY_ASKED_BG = "asked_bg"
        private const val KEY_BASELINE = "baseline_m"
        private const val KEY_BASELINE_SET = "baseline_set"
        private const val KEY_TRACKED_M = "tracked_m"
        private const val KEY_TRACKED_MS = "tracked_ms"
        private const val KEY_SEEDED = "tracked_seeded"
        private const val KEY_UNIT = "speed_unit"
        private const val KEY_NEXT = "next_activity"
        private const val KEY_BIKE_BASELINE = "bike_baseline_m"
        private const val KEY_BIKE_M = "bike_m"
        private const val KEY_BIKE_MS = "bike_ms"
        private const val KEY_BIKE_SEEDED = "bike_seeded"
    }
}
