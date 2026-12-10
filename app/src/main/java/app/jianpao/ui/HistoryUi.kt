package app.jianpao.ui

import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import app.jianpao.JianPaoApp
import app.jianpao.MainActivity
import app.jianpao.R
import app.jianpao.data.RunDao
import app.jianpao.data.RunEntity
import app.jianpao.databinding.ItemRunBinding
import app.jianpao.databinding.ScreenHistoryBinding
import app.jianpao.track.ActivityKind
import app.jianpao.track.Formats
import app.jianpao.track.Mileage
import app.jianpao.track.SpeedSpan
import app.jianpao.track.SpeedUnit

class HistoryUi(
    private val activity: MainActivity,
    private val binding: ScreenHistoryBinding,
) {
    private val app = activity.application as JianPaoApp
    private val session = app.session
    private var alive = true
    private var loadedEpoch = -1

    private val onSession: () -> Unit = {
        if (alive && session.dataEpoch != loadedEpoch) load()
    }

    fun bind() {
        alive = true
        binding.backButton.setOnClickListener { activity.showHome() }
        session.observe(onSession)
        load()
    }

    fun unbind() {
        alive = false
        session.unobserve(onSession)
        binding.runList.removeAllViews()
        binding.bikeList.removeAllViews()
    }

    private fun load() {
        val epoch = session.dataEpoch
        val unit = app.settings.speedUnit
        loadedEpoch = epoch
        app.io.execute {
            try {
                val dao = app.db.dao()
                val runs = lines(dao, ActivityKind.RUN, unit)
                val rides = lines(dao, ActivityKind.BIKE, SpeedUnit.KMH)
                activity.runOnUiThread {
                    if (!alive) return@runOnUiThread
                    if (session.dataEpoch != epoch) {
                        load()
                        return@runOnUiThread
                    }
                    fill(binding.runList, binding.emptyText, runs)
                    fill(binding.bikeList, binding.bikeEmpty, rides)
                }
            } catch (_: Exception) {
                activity.runOnUiThread {
                    if (!alive) return@runOnUiThread
                    binding.emptyText.visibility = View.VISIBLE
                    binding.emptyText.setText(R.string.read_failed)
                }
            }
        }
    }

    private fun lines(dao: RunDao, kind: ActivityKind, unit: SpeedUnit): List<Pair<RunEntity, String>> {
        return dao.recent(kind.code, Mileage.DETAIL_LIMIT).map { run ->
            val points = if (run.peakSpeedMps == null || run.slowSpeedMps == null) dao.points(run.id) else emptyList()
            run to Formats.extremesLine(SpeedSpan.resolve(run.slowSpeedMps, run.peakSpeedMps, points), unit)
        }
    }

    private fun fill(list: LinearLayout, empty: TextView, rows: List<Pair<RunEntity, String>>) {
        list.removeAllViews()
        empty.visibility = if (rows.isEmpty()) View.VISIBLE else View.GONE
        for ((run, extremes) in rows) {
            val row = ItemRunBinding.inflate(activity.layoutInflater, list, true)
            bindRunRow(activity, row, run, extremes)
        }
    }
}
