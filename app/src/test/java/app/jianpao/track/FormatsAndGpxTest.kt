package app.jianpao.track

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class FormatsAndGpxTest {
    @Test
    fun paceAndSpeed() {
        val speed = 1000.0 / (5 * 60 + 37)
        assertEquals("5:37", Formats.paceFromSpeed(speed))
        assertEquals("10.7", Formats.kmh(speed))
        assertEquals("5:37", Formats.pace(1000.0, (5 * 60 + 37) * 1000L))
        assertEquals("--", Formats.pace(10.0, 60_000L))
        assertEquals("--", Formats.paceFromSpeed(0.1))
    }

    @Test
    fun duration() {
        assertEquals("00:00", Formats.duration(0))
        assertEquals("01:05", Formats.duration(65_000L))
        assertEquals("1:01:01", Formats.duration(3_661_000L))
    }

    @Test
    fun distanceAndDate() {
        assertEquals("1.23", Formats.distanceKm(1234.0))
        val zone = ZoneOffset.UTC
        val today = LocalDate.of(2026, 11, 30)
        val noon = today.atTime(7, 5).toInstant(zone).toEpochMilli()
        assertEquals("今天 07:05", Formats.whenLabel(noon, zone, today))
        val yesterday = today.minusDays(1).atTime(21, 0).toInstant(zone).toEpochMilli()
        assertEquals("昨天 21:00", Formats.whenLabel(yesterday, zone, today))
    }

    @Test
    fun gpxSplitsSegments() {
        val points = listOf(
            TrackPoint(0L, 31.0, 121.0, 10.0, 0),
            TrackPoint(1000L, 31.001, 121.0, null, 0),
            TrackPoint(5000L, 31.01, 121.01, 12.0, 1),
        )
        val text = buildString { Gpx.write(this, "今天 & 跑步", points) }
        assertTrue(text.contains("<name>今天 &amp; 跑步</name>"))
        assertEquals(2, Regex("<trkseg>").findAll(text).count())
        assertTrue(text.contains("lat=\"31.0\""))
        assertTrue(text.contains("<ele>10.0</ele>"))
        assertTrue(text.contains("1970-01-01T00:00:00Z"))
    }

    @Test
    fun downsampleKeepsEndsAndShrinks() {
        val points = List(1000) { index ->
            TrackPoint(index.toLong(), 31.0 + index * 0.0001, 121.0, null, if (index < 400) 0 else 1)
        }
        val sampled = Downsample.track(points, 40)
        assertTrue(sampled.size <= 40)
        assertEquals(points.first(), sampled.first())
        assertEquals(points.last(), sampled.last())
        assertTrue(sampled.any { it.segment == 1 })
    }

    @Test
    fun clickIsShortAndAudible() {
        val pcm = ClickSynth.pcm
        assertTrue(pcm.size in 100..2000)
        assertTrue(pcm.maxOf { kotlin.math.abs(it.toInt()) } > 1000)
        assertTrue(kotlin.math.abs(pcm.last().toInt()) < 500)
    }

    @Test
    fun beatClockSkipsABurst() {
        val interval = BeatClock.intervalNs(180)
        assertEquals(333_333_333L, interval)
        assertEquals(1_000L, BeatClock.nextShot(0L, 1_000L, 200L))
        assertEquals(3_500L, BeatClock.nextShot(0L, 1_000L, 2_500L))
    }
}
