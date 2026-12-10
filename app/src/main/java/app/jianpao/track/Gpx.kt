package app.jianpao.track

import java.time.Instant
import java.time.format.DateTimeFormatter

data class TrackPoint(
    val timeMillis: Long,
    val lat: Double,
    val lon: Double,
    val altitudeMeters: Double?,
    val segment: Int,
)

object Gpx {
    fun write(out: Appendable, name: String, points: List<TrackPoint>) {
        out.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        out.append("<gpx version=\"1.1\" creator=\"简跑\" xmlns=\"http://www.topografix.com/GPX/1/1\">\n")
        out.append("  <metadata><name>").append(escape(name)).append("</name></metadata>\n")
        out.append("  <trk>\n")
        out.append("    <name>").append(escape(name)).append("</name>\n")
        if (points.isEmpty()) {
            out.append("    <trkseg></trkseg>\n")
        } else {
            var open = false
            var segment = Int.MIN_VALUE
            for (point in points) {
                if (!open || point.segment != segment) {
                    if (open) out.append("    </trkseg>\n")
                    out.append("    <trkseg>\n")
                    open = true
                    segment = point.segment
                }
                out.append("      <trkpt lat=\"")
                out.append(point.lat.toString())
                out.append("\" lon=\"")
                out.append(point.lon.toString())
                out.append("\">")
                val altitude = point.altitudeMeters
                if (altitude != null && altitude.isFinite()) {
                    out.append("<ele>").append(altitude.toString()).append("</ele>")
                }
                out.append("<time>")
                out.append(DateTimeFormatter.ISO_INSTANT.format(Instant.ofEpochMilli(point.timeMillis)))
                out.append("</time></trkpt>\n")
            }
            if (open) out.append("    </trkseg>\n")
        }
        out.append("  </trk>\n")
        out.append("</gpx>\n")
    }

    private fun escape(text: String): String = buildString(text.length) {
        for (ch in text) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                else -> append(ch)
            }
        }
    }
}
