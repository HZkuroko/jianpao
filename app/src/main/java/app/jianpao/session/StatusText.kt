package app.jianpao.session

import app.jianpao.track.ActivityKind
import app.jianpao.track.Formats
import app.jianpao.track.SpeedUnit

/** Notification copy for the single ongoing notice. */
object StatusText {
    fun title(phase: Phase, metronomeOn: Boolean, activity: ActivityKind = ActivityKind.RUN): String = when {
        phase == Phase.RUNNING -> if (activity == ActivityKind.BIKE) "骑行中" else "跑步中"
        phase == Phase.PAUSED -> if (activity == ActivityKind.BIKE) "骑行已暂停" else "跑步已暂停"
        metronomeOn -> "节拍器"
        else -> "简跑"
    }

    fun body(
        phase: Phase,
        distanceMeters: Double,
        movingMs: Long,
        speedMps: Double,
        metronomeOn: Boolean,
        spm: Int,
        activity: ActivityKind = ActivityKind.RUN,
        unit: SpeedUnit = SpeedUnit.PACE,
    ): String {
        val shown = SpeedUnit.forActivity(activity, unit)
        val distance = Formats.distanceKm(distanceMeters) + " 公里"
        val time = Formats.duration(movingMs)
        val figure = Formats.liveFigure(speedMps, shown)
        val labeled = when {
            figure == "--" -> ""
            shown == SpeedUnit.KMH -> "速度 $figure 公里/小时"
            else -> "配速 $figure /公里"
        }
        return when (phase) {
            Phase.RUNNING -> buildString {
                append(distance).append(" · ").append(time)
                if (labeled.isNotEmpty()) append(" · ").append(labeled)
                if (metronomeOn) append(" · 节拍 ").append(spm.coerceIn(110, 230))
            }
            Phase.PAUSED -> buildString {
                append("已暂停 · ").append(distance).append(" · ").append(time)
                if (metronomeOn) append(" · 节拍 ").append(spm.coerceIn(110, 230))
            }
            Phase.IDLE -> if (metronomeOn) {
                "${spm.coerceIn(110, 230)} 步/分钟 · 音乐继续播放"
            } else {
                "准备就绪"
            }
        }
    }
}
