package app.jianpao.ui

import android.content.res.ColorStateList
import android.view.View
import androidx.core.content.ContextCompat
import app.jianpao.JianPaoApp
import app.jianpao.MainActivity
import app.jianpao.R
import app.jianpao.data.RunDao
import app.jianpao.data.RunEntity
import app.jianpao.databinding.ItemRunBinding
import app.jianpao.databinding.ScreenHomeBinding
import app.jianpao.session.Phase
import app.jianpao.track.ActivityKind
import app.jianpao.track.Formats
import app.jianpao.track.Mileage
import app.jianpao.track.SpeedSpan
import app.jianpao.track.SpeedUnit

class HomeUi(
    private val activity: MainActivity,
    private val binding: ScreenHomeBinding,
) {
    private val app = activity.application as JianPaoApp
    private val session = app.session
    private var alive = true
    private var openRun: RunEntity? = null
    private var loadedEpoch = -1
    private var shownError = session.errorId

    private val onSession: () -> Unit = {
        if (alive) {
            showErrorOnce()
            renderSession()
            if (session.dataEpoch != loadedEpoch) load()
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
        binding.settingsButton.setOnClickListener { activity.openSettings() }
        binding.fitnessCard.setOnClickListener { activity.showFitness() }
        binding.modeRun.setOnClickListener { choose(ActivityKind.RUN) }
        binding.modeBike.setOnClickListener { choose(ActivityKind.BIKE) }
        binding.primaryButton.setOnClickListener {
            if (session.phase != Phase.IDLE) activity.showRun() else activity.startRun()
        }
        binding.metroButton.setOnClickListener { activity.toggleMetronome() }
        binding.historyButton.setOnClickListener { activity.showHistory() }
        binding.continueButton.setOnClickListener { activity.recoverContinue() }
        binding.saveButton.setOnClickListener { activity.recoverSave() }
        binding.discardButton.setOnClickListener { activity.confirmDiscard() }
        session.observe(onSession)
        renderSession()
        load()
    }

    fun unbind() {
        alive = false
        session.unobserve(onSession)
        binding.recentList.removeAllViews()
        binding.bikeList.removeAllViews()
    }

    private fun load() {
        val epoch = session.dataEpoch
        val idle = session.phase == Phase.IDLE
        loadedEpoch = epoch
        app.io.execute {
            try {
                val dao = app.db.dao()
                val totals = app.settings.totals()
                val bikes = app.settings.bikeTotals()
                val fitness = app.settings.fitnessState()
                val unit = app.settings.speedUnit
                val runs = lines(dao, ActivityKind.RUN, unit)
                val rides = lines(dao, ActivityKind.BIKE, SpeedUnit.KMH)
                val open = if (idle) dao.openRun() else null
                activity.runOnUiThread {
                    if (!alive) return@runOnUiThread
                    if (session.dataEpoch != epoch) {
                        load()
                        return@runOnUiThread
                    }
                    binding.statusText.visibility = View.GONE
                    openRun = open
                    binding.lifetimeValue.text = Formats.distanceKm(totals.lifetimeMeters())
                    binding.bikeValue.text = Formats.distanceKm(bikes.lifetimeMeters())
                    renderFitnessCard(fitness)
                    renderList(binding.recentList, binding.emptyText, runs)
                    renderList(binding.bikeList, binding.bikeEmpty, rides)
                    renderSession()
                }
            } catch (_: Exception) {
                activity.runOnUiThread {
                    if (!alive) return@runOnUiThread
                    binding.statusText.visibility = View.VISIBLE
                    binding.statusText.text = activity.getString(R.string.read_failed)
                }
            }
        }
    }

    private fun renderFitnessCard(fitness: app.jianpao.fitness.FitnessState) {
        binding.fitnessTotalValue.text = fitness.totalDays.toString()
        val done = fitness.allDone
        binding.fitnessCard.setCardBackgroundColor(
            ContextCompat.getColor(activity, if (done) R.color.done_bg else R.color.card),
        )
        binding.fitnessCard.strokeColor = ContextCompat.getColor(
            activity,
            if (done) R.color.done_line else R.color.line,
        )
        if (done) {
            binding.fitnessProgressBadge.setText(R.string.fitness_badge_done)
            binding.fitnessProgressBadge.setBackgroundResource(R.drawable.bg_pill_done)
            binding.fitnessProgressBadge.setTextColor(ContextCompat.getColor(activity, R.color.onPrimary))
            binding.fitnessCtaText.setText(R.string.fitness_view)
        } else {
            binding.fitnessProgressBadge.text = activity.getString(
                R.string.fitness_badge_progress,
                fitness.doneItems,
                fitness.totalItems,
            )
            binding.fitnessProgressBadge.setBackgroundResource(R.drawable.bg_pill_soft)
            binding.fitnessProgressBadge.setTextColor(ContextCompat.getColor(activity, R.color.primary))
            binding.fitnessCtaText.setText(
                if (fitness.doneSets > 0) R.string.fitness_continue else R.string.fitness_go,
            )
        }
    }

    private fun lines(dao: RunDao, kind: ActivityKind, unit: SpeedUnit): List<Pair<RunEntity, String>> {
        return dao.recent(kind.code, Mileage.DETAIL_LIMIT).map { run ->
            val points = if (run.peakSpeedMps == null || run.slowSpeedMps == null) dao.points(run.id) else emptyList()
            run to Formats.extremesLine(SpeedSpan.resolve(run.slowSpeedMps, run.peakSpeedMps, points), unit)
        }
    }

    private fun renderList(list: android.widget.LinearLayout, empty: android.widget.TextView, rows: List<Pair<RunEntity, String>>) {
        list.removeAllViews()
        empty.visibility = if (rows.isEmpty()) View.VISIBLE else View.GONE
        for ((run, extremes) in rows) {
            val row = ItemRunBinding.inflate(activity.layoutInflater, list, true)
            bindRunRow(activity, row, run, extremes)
        }
    }

    private fun choose(kind: ActivityKind) {
        if (session.phase != Phase.IDLE || openRun != null) return
        app.settings.nextActivity = kind
        renderSession()
    }

    private fun renderSession() {
        val running = session.phase != Phase.IDLE
        val unresolved = !running && openRun != null
        val nextBike = app.settings.nextActivity == ActivityKind.BIKE
        val activeBike = session.activity == ActivityKind.BIKE
        binding.primaryButton.setText(
            when {
                running && activeBike -> R.string.back_to_bike
                running -> R.string.back_to_run
                nextBike -> R.string.start_bike
                else -> R.string.start_run
            },
        )
        paintMode(runSelected = if (running) !activeBike else !nextBike)
        binding.modeRun.isEnabled = !running && !unresolved
        binding.modeBike.isEnabled = !running && !unresolved
        binding.primaryButton.visibility = if (unresolved) View.GONE else View.VISIBLE
        binding.openCard.visibility = if (unresolved) View.VISIBLE else View.GONE
        val open = openRun
        if (unresolved && open != null) {
            val ride = ActivityKind.from(open.activity) == ActivityKind.BIKE
            binding.openTitle.setText(if (ride) R.string.open_ride_title else R.string.open_run_title)
            binding.openText.text = activity.getString(
                R.string.open_run_stats,
                Formats.whenLabel(open.startedAt),
                Formats.distanceKm(open.distanceMeters),
                Formats.duration(open.movingMs),
            )
        }
        binding.metroStatus.setText(if (session.metronomeOn) R.string.metro_on else R.string.metro_off)
        binding.metroButton.setText(if (session.metronomeOn) R.string.stop_metro else R.string.start_metro)
    }

    private fun paintMode(runSelected: Boolean) {
        val on = ContextCompat.getColor(activity, R.color.primary)
        val onText = ContextCompat.getColor(activity, R.color.onPrimary)
        val off = ContextCompat.getColor(activity, R.color.card)
        val offText = ContextCompat.getColor(activity, R.color.ink)
        binding.modeRun.backgroundTintList = ColorStateList.valueOf(if (runSelected) on else off)
        binding.modeRun.setTextColor(if (runSelected) onText else offText)
        binding.modeBike.backgroundTintList = ColorStateList.valueOf(if (runSelected) off else on)
        binding.modeBike.setTextColor(if (runSelected) offText else onText)
    }

    private fun showErrorOnce() {
        val message = session.error
        if (message != null && session.errorId != shownError) {
            shownError = session.errorId
            activity.toast(message)
        }
    }
}
