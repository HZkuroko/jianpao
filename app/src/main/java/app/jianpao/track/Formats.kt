package app.jianpao.track

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

object Formats {
    private val clock: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.CHINA)
    private val monthDay: DateTimeFormatter = DateTimeFormatter.ofPattern("M月d日", Locale.CHINA)
    private val fullDate: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy年M月d日", Locale.CHINA)

    fun distanceKm(meters: Double): String =
        String.format(Locale.CHINA, "%.2f", (meters.coerceAtLeast(0.0)) / 1000.0)

    fun duration(ms: Long): String {
        val total = (ms.coerceAtLeast(0L) / 1000L)
        val hours = total / 3600L
        val minutes = (total % 3600L) / 60L
        val seconds = total % 60L
        return if (hours > 0) {
            String.format(Locale.CHINA, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.CHINA, "%02d:%02d", minutes, seconds)
        }
    }

    fun pace(distanceMeters: Double, movingMs: Long): String {
        if (distanceMeters < 20.0 || movingMs < 5_000L) return "--"
        val secondsPerKm = (movingMs / 1000.0) / (distanceMeters / 1000.0)
        return formatPace(secondsPerKm)
    }

    fun paceFromSpeed(metersPerSecond: Double): String {
        if (!metersPerSecond.isFinite() || metersPerSecond < 0.4) return "--"
        return formatPace(1000.0 / metersPerSecond)
    }

    fun kmh(metersPerSecond: Double): String {
        if (!metersPerSecond.isFinite() || metersPerSecond < 0.4) return "--"
        return String.format(Locale.CHINA, "%.1f", metersPerSecond * 3.6)
    }

    /** Lifetime and last-five averages. Any real movement counts; a missing time stays blank. */
    fun averageKmh(metersPerSecond: Double): String {
        if (!metersPerSecond.isFinite() || metersPerSecond <= 0.0) return "--"
        return String.format(Locale.CHINA, "%.1f", metersPerSecond * 3.6)
    }

    fun kmhOrDash(metersPerSecond: Double?): String {
        if (metersPerSecond == null || !metersPerSecond.isFinite() || metersPerSecond <= 0.0) return "—"
        return String.format(Locale.CHINA, "%.1f", metersPerSecond * 3.6)
    }

    fun extremesLine(span: SpeedSpan?, unit: SpeedUnit): String {
        if (span == null) return extremesLine(Double.NaN, Double.NaN, unit)
        return extremesLine(span.slowMps, span.peakMps, unit)
    }

    fun extremesLine(slowMps: Double, peakMps: Double, unit: SpeedUnit): String {
        return if (unit == SpeedUnit.KMH) {
            "峰值 ${kmhOrDash(peakMps)} · 最慢 ${kmhOrDash(slowMps)} 公里/小时"
        } else {
            "最快 ${paceOrDash(peakMps)} · 最慢 ${paceOrDash(slowMps)} /公里"
        }
    }

    fun liveFigure(metersPerSecond: Double, unit: SpeedUnit): String {
        return if (unit == SpeedUnit.KMH) kmh(metersPerSecond) else paceFromSpeed(metersPerSecond)
    }

    fun averageFigure(distanceMeters: Double, movingMs: Long, unit: SpeedUnit): String {
        if (unit == SpeedUnit.PACE) return pace(distanceMeters, movingMs)
        val speed = if (movingMs > 0L) distanceMeters / (movingMs / 1000.0) else Double.NaN
        return averageKmh(speed)
    }

    private fun paceOrDash(metersPerSecond: Double?): String {
        if (metersPerSecond == null || !metersPerSecond.isFinite() || metersPerSecond <= 0.0) return "—"
        val pace = paceFromSpeed(metersPerSecond)
        return if (pace == "--") "—" else pace
    }

    fun whenLabel(
        epochMs: Long,
        zone: ZoneId = ZoneId.systemDefault(),
        today: LocalDate = LocalDate.now(zone),
    ): String {
        val dateTime = Instant.ofEpochMilli(epochMs).atZone(zone)
        val date = dateTime.toLocalDate()
        val day = when {
            date == today -> "今天"
            date == today.minusDays(1) -> "昨天"
            date.year == today.year -> date.format(monthDay)
            else -> date.format(fullDate)
        }
        return day + " " + dateTime.format(clock)
    }

    private fun formatPace(secondsPerKm: Double): String {
        if (!secondsPerKm.isFinite() || secondsPerKm <= 0.0 || secondsPerKm > 30 * 60) return "--"
        val total = secondsPerKm.roundToInt()
        val minutes = total / 60
        val seconds = total % 60
        return String.format(Locale.CHINA, "%d:%02d", minutes, seconds)
    }
}
