package app.jianpao.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View
import app.jianpao.track.Downsample
import app.jianpao.track.TrackPoint
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min

/** A small local sketch of the route. No bitmap and no map tiles. */
class TrackSketchView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val path = Path()
    private var xs = FloatArray(0)
    private var ys = FloatArray(0)
    private var breaks = BooleanArray(0)
    private var count = 0
    private var spanX = 1f
    private var spanY = 1f
    private var pathReady = false

    fun setColor(color: Int) {
        paint.color = color
        dot.color = color
        invalidate()
    }

    fun setTrack(points: List<TrackPoint>) {
        val sampled = Downsample.track(points, 400)
        count = sampled.size
        path.reset()
        pathReady = false
        if (count == 0) {
            xs = FloatArray(0)
            ys = FloatArray(0)
            breaks = BooleanArray(0)
            invalidate()
            return
        }
        val cosLat = cos(Math.toRadians(sampled[0].lat)).coerceAtLeast(0.2)
        val rawX = DoubleArray(count)
        val rawY = DoubleArray(count)
        var minX = Double.POSITIVE_INFINITY
        var maxX = Double.NEGATIVE_INFINITY
        var minY = Double.POSITIVE_INFINITY
        var maxY = Double.NEGATIVE_INFINITY
        val segmentBreaks = BooleanArray(count)
        var segment = sampled[0].segment
        for (i in 0 until count) {
            segmentBreaks[i] = i == 0 || sampled[i].segment != segment
            segment = sampled[i].segment
            val x = sampled[i].lon * cosLat
            val y = sampled[i].lat
            rawX[i] = x
            rawY[i] = y
            if (x < minX) minX = x
            if (x > maxX) maxX = x
            if (y < minY) minY = y
            if (y > maxY) maxY = y
        }
        spanX = max(maxX - minX, 1e-9).toFloat()
        spanY = max(maxY - minY, 1e-9).toFloat()
        xs = FloatArray(count)
        ys = FloatArray(count)
        for (i in 0 until count) {
            xs[i] = (rawX[i] - minX).toFloat()
            ys[i] = (rawY[i] - minY).toFloat()
        }
        breaks = segmentBreaks
        invalidate()
    }

    fun clear() {
        count = 0
        xs = FloatArray(0)
        ys = FloatArray(0)
        breaks = BooleanArray(0)
        path.reset()
        pathReady = false
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        pathReady = false
    }

    override fun onDraw(canvas: Canvas) {
        if (count == 0) return
        val pad = dp(16f)
        val availableW = width - pad * 2f
        val availableH = height - pad * 2f
        if (availableW <= 0f || availableH <= 0f) return
        paint.strokeWidth = dp(3f)
        if (count == 1 || spanX < 1e-6f && spanY < 1e-6f) {
            canvas.drawCircle(width / 2f, height / 2f, dp(5f), dot)
            return
        }
        if (!pathReady) {
            path.reset()
            val scale = min(availableW / spanX, availableH / spanY)
            val usedW = spanX * scale
            val usedH = spanY * scale
            val originX = pad + (availableW - usedW) / 2f
            val originY = pad + (availableH - usedH) / 2f
            var started = false
            for (i in 0 until count) {
                val px = originX + xs[i] * scale
                val py = originY + usedH - ys[i] * scale
                if (breaks[i] || !started) {
                    path.moveTo(px, py)
                    started = true
                } else {
                    path.lineTo(px, py)
                }
            }
            pathReady = true
        }
        canvas.drawPath(path, paint)
    }

    private fun dp(value: Float): Float = value * resources.displayMetrics.density
}
