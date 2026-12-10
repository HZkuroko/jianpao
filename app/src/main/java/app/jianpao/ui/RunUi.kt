package app.jianpao.ui

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import app.jianpao.JianPaoApp
import app.jianpao.MainActivity
import app.jianpao.R
import app.jianpao.databinding.ScreenRunBinding
import app.jianpao.session.GpsState
import app.jianpao.session.Phase
import app.jianpao.track.ActivityKind
import app.jianpao.track.Formats
import app.jianpao.track.SpeedUnit

class RunUi(
    private val activity: MainActivity,
    private val binding: ScreenRunBinding,
) {
    private val app = activity.application as JianPaoApp
    private val session = app.session
    private val handler = Handler(Looper.getMainLooper())
    private var alive = true
    private var ticking = false
    private var shownError = session.errorId

    private val onSession: () -> Unit = {
        if (alive) {
            showErrorOnce()
            render()
            activity.refreshScreenOn()
        }
    }

    private val tick = object : Runnable {
        override fun run() {
            if (!ticking) return
            renderClock()
            handler.postDelayed(this, 1_000L)
        }
    }

    fun bind() {
        alive = true
        val spm = app.settings.spm
        binding.spmSlider.value = spm.toFloat()
        binding.spmValue.text = spm.toString()
        binding.spmSlider.addOnChangeListener { _, value, fromUser ->
            val next = value.toInt().coerceIn(110, 230)
            binding.spmValue.text = next.toString()
            if (fromUser) activity.setSpm(next)
        }
        binding.backButton.setOnClickListener { activity.showHome() }
        binding.pauseButton.setOnClickListener { activity.pauseOrResume() }
        binding.stopButton.setOnClickListener { activity.askStop() }
        binding.metroButton.setOnClickListener { activity.toggleMetronome() }
        session.observe(onSession)
        render()
        if (activity.isStarted()) startTicking()
    }

    fun unbind() {
        alive = false
        stopTicking()
        session.unobserve(onSession)
    }

    fun onHostStart() = startTicking()

    fun onHostStop() = stopTicking()

    private fun startTicking() {
        if (!alive || ticking) return
        ticking = true
        handler.post(tick)
    }

    private fun stopTicking() {
        ticking = false
        handler.removeCallbacks(tick)
    }

    private fun render() {
        renderClock()
        binding.screenTitle.setText(
            if (session.activity == ActivityKind.BIKE) R.string.ride_title else R.string.run_title,
        )
        binding.distanceText.text = Formats.distanceKm(session.distanceMeters)
        val speed = displaySpeed()
        val unit = SpeedUnit.forActivity(session.activity, app.settings.speedUnit)
        val showPace = unit == SpeedUnit.PACE
        binding.paceColumn.visibility = if (showPace) android.view.View.VISIBLE else android.view.View.GONE
        binding.speedColumn.visibility = if (showPace) android.view.View.GONE else android.view.View.VISIBLE
        binding.paceLabel.setText(if (session.activity == ActivityKind.BIKE) R.string.speed else R.string.pace)
        binding.paceText.text = Formats.liveFigure(speed, unit)
        binding.speedText.text = Formats.liveFigure(speed, unit)
        binding.extremesText.text = Formats.extremesLine(session.slowSpeedMps, session.peakSpeedMps, unit)
        binding.gpsText.text = gpsLine()
        binding.pauseButton.setText(if (session.phase == Phase.PAUSED) R.string.resume else R.string.pause)
        binding.metroButton.setText(if (session.metronomeOn) R.string.stop_metro else R.string.start_metro)
    }

    private fun renderClock() {
        binding.durationText.text = Formats.duration(session.elapsedMs(SystemClock.elapsedRealtime()))
        val speed = displaySpeed()
        val unit = SpeedUnit.forActivity(session.activity, app.settings.speedUnit)
        binding.paceText.text = Formats.liveFigure(speed, unit)
        binding.speedText.text = Formats.liveFigure(speed, unit)
    }

    private fun displaySpeed(): Double {
        val now = SystemClock.elapsedRealtime()
        if (session.phase != Phase.RUNNING) return 0.0
        if (session.lastMoveElapsed > 0L && now - session.lastMoveElapsed > 5_000L) return 0.0
        return session.speedMps
    }

    private fun gpsLine(): String {
        val now = SystemClock.elapsedRealtime()
        val stale = session.lastFixElapsed == 0L || now - session.lastFixElapsed > 8_000L
        if (session.gps == GpsState.OFF) return activity.getString(R.string.gps_off)
        if (session.gps == GpsState.WAITING || session.gps == GpsState.UNKNOWN || stale) {
            return activity.getString(R.string.gps_wait)
        }
        val accuracy = if (session.accuracyMeters > 0f) {
            " · " + activity.getString(R.string.accuracy_fmt, session.accuracyMeters.toInt())
        } else {
            ""
        }
        val base = if (session.gps == GpsState.WEAK) R.string.gps_weak else R.string.gps_ok
        return activity.getString(base) + accuracy
    }

    private fun showErrorOnce() {
        val message = session.error
        if (message != null && session.errorId != shownError) {
            shownError = session.errorId
            activity.toast(message)
        }
    }
}
