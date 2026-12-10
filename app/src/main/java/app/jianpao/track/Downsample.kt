package app.jianpao.track

object Downsample {
    fun track(points: List<TrackPoint>, maxPoints: Int): List<TrackPoint> {
        if (points.size <= maxPoints || maxPoints < 2) return points
        val out = ArrayList<TrackPoint>(maxPoints)
        val stride = points.size.toDouble() / (maxPoints - 1)
        var nextIndex = 0.0
        var lastSegment = Int.MIN_VALUE
        for (index in points.indices) {
            val point = points[index]
            val boundary = point.segment != lastSegment
            lastSegment = point.segment
            val last = index == points.lastIndex
            if (boundary || index.toDouble() + 1e-6 >= nextIndex || last) {
                if (out.isEmpty() || out.last() !== point) out.add(point)
                nextIndex = index + stride
            }
            if (out.size == maxPoints - 1 && index != points.lastIndex) {
                val tail = points.last()
                if (out.last() !== tail) out.add(tail)
                return out
            }
        }
        return out
    }
}
