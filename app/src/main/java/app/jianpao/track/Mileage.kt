package app.jianpao.track

/**
 * Lifetime numbers that outlive the five detail rows.
 *
 * [baselineMeters] is a previous total the user typed in. It has no duration,
 * so it changes [lifetimeMeters] and nothing else.
 * [trackedMeters] and [trackedMovingMs] are every GPS run ever saved, including
 * runs whose detail rows have already been deleted.
 */
data class MileageTotals(
    val baselineMeters: Double = 0.0,
    val trackedMeters: Double = 0.0,
    val trackedMovingMs: Long = 0L,
) {
    fun lifetimeMeters(): Double = baselineMeters.coerceAtLeast(0.0) + trackedMeters.coerceAtLeast(0.0)

    fun trackedSpeedMps(): Double {
        if (trackedMovingMs <= 0L || trackedMeters <= 0.0) return Double.NaN
        return trackedMeters / (trackedMovingMs / 1000.0)
    }
}

data class SavedRun(
    val id: Long,
    val startedAt: Long,
    val distanceMeters: Double,
    val movingMs: Long,
    val activity: ActivityKind = ActivityKind.RUN,
)

object Mileage {
    const val DETAIL_LIMIT = 5
    private const val MAX_KM = 1_000_000.0

    fun addTracked(totals: MileageTotals, distanceMeters: Double, movingMs: Long): MileageTotals {
        return totals.copy(
            trackedMeters = totals.trackedMeters + distanceMeters.coerceAtLeast(0.0),
            trackedMovingMs = totals.trackedMovingMs + movingMs.coerceAtLeast(0L),
        )
    }

    fun withBaseline(totals: MileageTotals, baselineMeters: Double): MileageTotals {
        return totals.copy(baselineMeters = baselineMeters.coerceAtLeast(0.0))
    }

    /** Sum every existing detail row once, when upgrading a phone that already has runs. */
    fun seed(newestFirst: List<SavedRun>): MileageTotals {
        var meters = 0.0
        var moving = 0L
        for (run in newestFirst) {
            meters += run.distanceMeters.coerceAtLeast(0.0)
            moving += run.movingMs.coerceAtLeast(0L)
        }
        return MileageTotals(trackedMeters = meters, trackedMovingMs = moving)
    }

    /** [newestFirst] is newest at index 0. Returns ids of detail rows that should be deleted. */
    fun idsToPrune(newestFirst: List<SavedRun>, keep: Int = DETAIL_LIMIT): List<Long> {
        if (keep < 0 || newestFirst.size <= keep) return emptyList()
        return newestFirst.drop(keep).map { it.id }
    }

    /** Empty input means zero. Comma or dot decimals are both accepted. */
    fun parseKm(text: String): Double? {
        val cleaned = text.trim().replace("公里", "").trim().replace(',', '.')
        if (cleaned.isEmpty()) return 0.0
        val value = cleaned.toDoubleOrNull() ?: return null
        if (!value.isFinite() || value < 0.0 || value > MAX_KM) return null
        return value
    }

    fun formatKmInput(meters: Double): String {
        val km = meters.coerceAtLeast(0.0) / 1000.0
        val text = String.format(java.util.Locale.US, "%.2f", km)
        return text.trimEnd('0').trimEnd('.').ifEmpty { "0" }
    }
}
