package app.jianpao.ui

import app.jianpao.MainActivity
import app.jianpao.R
import app.jianpao.data.RunEntity
import app.jianpao.databinding.ItemRunBinding
import app.jianpao.track.ActivityKind
import app.jianpao.track.Formats
import app.jianpao.track.SpeedUnit

internal fun bindRunRow(
    activity: MainActivity,
    row: ItemRunBinding,
    run: RunEntity,
    extremes: String,
) {
    val kind = ActivityKind.from(run.activity)
    row.whenText.text = (if (kind == ActivityKind.BIKE) "骑行 · " else "跑步 · ") +
        Formats.whenLabel(run.startedAt)
    row.distanceText.text = Formats.distanceKm(run.distanceMeters) + " 公里"
    row.durationText.text = Formats.duration(run.movingMs)
    val unit = SpeedUnit.forActivity(kind, activity.settingsSpeedUnit())
    val figure = Formats.averageFigure(run.distanceMeters, run.movingMs, unit)
    row.paceText.text = when {
        figure == "--" -> figure
        unit == SpeedUnit.KMH -> "$figure 公里/小时"
        else -> "$figure /公里"
    }
    row.extremesText.text = extremes
    row.root.setOnClickListener { activity.showDetail(run.id) }
}

internal fun MainActivity.settingsSpeedUnit(): SpeedUnit = (application as app.jianpao.JianPaoApp).settings.speedUnit
