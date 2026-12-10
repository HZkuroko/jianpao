package app.jianpao.ui

import android.view.View
import androidx.core.content.ContextCompat
import app.jianpao.JianPaoApp
import app.jianpao.MainActivity
import app.jianpao.R
import app.jianpao.databinding.ScreenDetailBinding
import app.jianpao.track.ActivityKind
import app.jianpao.track.Formats
import app.jianpao.track.SpeedSpan
import app.jianpao.track.SpeedUnit

class DetailUi(
    private val activity: MainActivity,
    private val binding: ScreenDetailBinding,
    private val runId: Long,
) {
    private val app = activity.application as JianPaoApp
    private var alive = true

    fun bind() {
        alive = true
        binding.backButton.setOnClickListener { activity.showHistory() }
        binding.sketch.setColor(ContextCompat.getColor(activity, R.color.primary))
        binding.exportButton.setOnClickListener { activity.exportGpx(runId) }
        binding.shareButton.setOnClickListener { activity.shareGpx(runId) }
        binding.deleteButton.setOnClickListener { activity.confirmDelete(runId) }
        load()
    }

    fun unbind() {
        alive = false
        binding.sketch.clear()
    }

    private fun load() {
        app.io.execute {
            try {
                val dao = app.db.dao()
                val run = dao.get(runId)
                val points = if (run == null) emptyList() else dao.points(runId)
                activity.runOnUiThread {
                    if (!alive) return@runOnUiThread
                    if (run == null || run.endedAt == 0L) {
                        binding.titleText.setText(R.string.missing_run)
                        binding.exportButton.isEnabled = false
                        binding.shareButton.isEnabled = false
                        return@runOnUiThread
                    }
                    binding.titleText.text = Formats.whenLabel(run.startedAt)
                    binding.distanceText.text = Formats.distanceKm(run.distanceMeters)
                    binding.durationText.text = Formats.duration(run.movingMs)
                    val kind = ActivityKind.from(run.activity)
                    binding.titleText.setText(
                        if (kind == ActivityKind.BIKE) R.string.detail_ride else R.string.detail_title,
                    )
                    val unit = SpeedUnit.forActivity(kind, app.settings.speedUnit)
                    val showPace = unit == SpeedUnit.PACE
                    binding.paceColumn.visibility = if (showPace) View.VISIBLE else View.GONE
                    binding.speedColumn.visibility = if (showPace) View.GONE else View.VISIBLE
                    binding.paceLabel.setText(if (showPace) R.string.avg_pace else R.string.avg_speed)
                    binding.speedLabel.setText(R.string.avg_speed)
                    binding.paceText.text = Formats.averageFigure(run.distanceMeters, run.movingMs, unit)
                    binding.speedText.text = Formats.averageFigure(run.distanceMeters, run.movingMs, unit)
                    binding.peakLabel.setText(if (showPace) R.string.fast_pace else R.string.peak_speed)
                    binding.slowLabel.setText(if (showPace) R.string.slow_pace else R.string.slow_speed)
                    val span = SpeedSpan.resolve(run.slowSpeedMps, run.peakSpeedMps, points)
                    val peak = if (showPace) Formats.paceFromSpeed(span?.peakMps ?: Double.NaN) else Formats.kmhOrDash(span?.peakMps)
                    val slow = if (showPace) Formats.paceFromSpeed(span?.slowMps ?: Double.NaN) else Formats.kmhOrDash(span?.slowMps)
                    val suffix = if (showPace) activity.getString(R.string.per_km) else " " + activity.getString(R.string.kmh)
                    binding.peakText.text = if (peak == "--" || peak == "—") "—" else peak + suffix
                    binding.slowText.text = if (slow == "--" || slow == "—") "—" else slow + suffix
                    binding.sketch.setTrack(points)
                    val hasTrack = points.size >= 2
                    binding.trackNote.visibility = if (hasTrack) View.GONE else View.VISIBLE
                    binding.exportButton.isEnabled = points.isNotEmpty()
                    binding.shareButton.isEnabled = points.isNotEmpty()
                }
            } catch (_: Exception) {
                activity.runOnUiThread {
                    if (!alive) return@runOnUiThread
                    binding.titleText.setText(R.string.read_failed)
                }
            }
        }
    }
}
