package app.jianpao

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import app.jianpao.databinding.ActivityMainBinding
import app.jianpao.databinding.DialogBaselineBinding
import app.jianpao.databinding.DialogSettingsBinding
import app.jianpao.databinding.ScreenDetailBinding
import app.jianpao.databinding.ScreenFitnessBinding
import app.jianpao.databinding.ScreenHistoryBinding
import app.jianpao.databinding.ScreenHomeBinding
import app.jianpao.databinding.ScreenRunBinding
import app.jianpao.fitness.FitnessPlan
import app.jianpao.service.RunService
import app.jianpao.session.Phase
import app.jianpao.track.ActivityKind
import app.jianpao.track.Formats
import app.jianpao.track.Gpx
import app.jianpao.track.Mileage
import app.jianpao.track.SpeedUnit
import app.jianpao.ui.DetailUi
import app.jianpao.ui.FitnessUi
import app.jianpao.ui.HistoryUi
import app.jianpao.ui.HomeUi
import app.jianpao.ui.RunUi
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.io.File
import kotlin.math.roundToInt

class MainActivity : AppCompatActivity() {
    private val app by lazy { application as JianPaoApp }
    private val session get() = app.session
    private val settings get() = app.settings

    private lateinit var container: FrameLayout
    private var screen = Screen.HOME
    private var detailId = 0L
    private var home: HomeUi? = null
    private var runUi: RunUi? = null
    private var history: HistoryUi? = null
    private var detail: DetailUi? = null
    private var fitness: FitnessUi? = null
    private var dialog: android.app.Dialog? = null
    private var pending = Pending.NONE
    private var pendingExportId = 0L

    private val permissionRequest = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { onPermissions() }

    private val backgroundRequest = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {
        settings.askedBackground = true
        if (pending == Pending.START_RUN) reallyStartRun()
        pending = Pending.NONE
    }

    private val exportRequest = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/gpx+xml"),
    ) { uri ->
        val id = pendingExportId
        pendingExportId = 0L
        if (uri != null && id != 0L) writeGpx(id, uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        container = binding.container
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= 29) {
            window.isStatusBarContrastEnforced = false
            window.isNavigationBarContrastEnforced = false
        }
        val night = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val insets = WindowCompat.getInsetsController(window, window.decorView)
        insets.isAppearanceLightStatusBars = !night
        insets.isAppearanceLightNavigationBars = !night
        ViewCompat.setOnApplyWindowInsetsListener(container) { view, windowInsets ->
            val bars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            windowInsets
        }
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() = onBack()
            },
        )
        when {
            session.phase != Phase.IDLE -> showRun()
            savedInstanceState?.getString(KEY_SCREEN) == Screen.HISTORY.name -> showHistory()
            savedInstanceState?.getString(KEY_SCREEN) == Screen.DETAIL.name ->
                showDetail(savedInstanceState.getLong(KEY_DETAIL))
            savedInstanceState?.getString(KEY_SCREEN) == Screen.FITNESS.name -> showFitness()
            else -> showHome()
        }
        if (!settings.baselineSet) promptBaseline()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (session.phase != Phase.IDLE) showRun()
    }

    override fun onStart() {
        super.onStart()
        runUi?.onHostStart()
    }

    override fun onStop() {
        runUi?.onHostStop()
        super.onStop()
    }

    override fun onDestroy() {
        dialog?.dismiss()
        dialog = null
        clearUis()
        super.onDestroy()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_SCREEN, screen.name)
        outState.putLong(KEY_DETAIL, detailId)
    }

    fun isStarted(): Boolean = lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)

    fun toast(message: String) {
        if (!isFinishing) Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    fun showHome() = swap(Screen.HOME) {
        val binding = ScreenHomeBinding.inflate(layoutInflater, container, true)
        home = HomeUi(this, binding).also { it.bind() }
    }

    fun showRun() = swap(Screen.RUN) {
        val binding = ScreenRunBinding.inflate(layoutInflater, container, true)
        runUi = RunUi(this, binding).also { it.bind() }
    }

    fun showHistory() = swap(Screen.HISTORY) {
        val binding = ScreenHistoryBinding.inflate(layoutInflater, container, true)
        history = HistoryUi(this, binding).also { it.bind() }
    }

    fun showDetail(id: Long) {
        detailId = id
        swap(Screen.DETAIL) {
            val binding = ScreenDetailBinding.inflate(layoutInflater, container, true)
            detail = DetailUi(this, binding, id).also { it.bind() }
        }
    }

    fun showFitness() = swap(Screen.FITNESS) {
        val binding = ScreenFitnessBinding.inflate(layoutInflater, container, true)
        fitness = FitnessUi(this, binding).also { it.bind() }
    }

    fun confirmResetFitness(counted: Boolean, onConfirm: () -> Unit) {
        showDialog {
            setTitle(R.string.fitness_reset_title)
            setMessage(if (counted) R.string.fitness_reset_msg_counted else R.string.fitness_reset_msg)
            setNegativeButton(R.string.cancel, null)
            setPositiveButton(R.string.fitness_reset_confirm) { _, _ -> onConfirm() }
        }
    }

    fun startRun() {
        if (session.phase != Phase.IDLE) {
            showRun()
            return
        }
        pending = Pending.START_RUN
        if (!ensureNotifications()) return
        if (!ensureFineLocation()) return
        if (!gpsEnabled()) {
            showGpsDialog()
            return
        }
        if (Build.VERSION.SDK_INT >= 29 && !hasBackground() && !settings.askedBackground) {
            showBackgroundDialog()
            return
        }
        reallyStartRun()
    }

    fun toggleMetronome() {
        if (session.metronomeOn) {
            RunService.send(this, RunService.ACTION_METRO_STOP)
            return
        }
        pending = Pending.START_METRO
        if (!ensureNotifications()) return
        pending = Pending.NONE
        RunService.send(this, RunService.ACTION_METRO_START)
    }

    fun setSpm(spm: Int) {
        val safe = spm.coerceIn(110, 230)
        settings.spm = safe
        session.spm = safe
        if (session.metronomeOn || session.phase != Phase.IDLE) {
            RunService.send(this, RunService.ACTION_SET_SPM) {
                putExtra(RunService.EXTRA_SPM, safe)
            }
        }
    }

    fun pauseOrResume() {
        val action = if (session.phase == Phase.PAUSED) {
            RunService.ACTION_RESUME
        } else {
            RunService.ACTION_PAUSE
        }
        RunService.send(this, action)
    }

    fun askStop() {
        val distance = Formats.distanceKm(session.distanceMeters)
        val duration = Formats.duration(session.elapsedMs(SystemClock.elapsedRealtime()))
        val short = session.distanceMeters < 30.0
        showDialog {
            setTitle(
                when {
                    short -> R.string.stop_short
                    session.activity == ActivityKind.BIKE -> R.string.stop_bike
                    else -> R.string.stop_ask
                },
            )
            setMessage("$distance 公里 · $duration")
            setNegativeButton(R.string.cancel, null)
            if (short) {
                setNeutralButton(R.string.drop) { _, _ ->
                    RunService.send(this@MainActivity, RunService.ACTION_STOP_DISCARD)
                    showHome()
                }
                setPositiveButton(R.string.keep) { _, _ ->
                    RunService.send(this@MainActivity, RunService.ACTION_STOP_SAVE)
                    showHome()
                }
            } else {
                setPositiveButton(
                    if (session.activity == ActivityKind.BIKE) R.string.keep_riding else R.string.keep_running,
                    null,
                )
                setNeutralButton(R.string.end) { _, _ ->
                    RunService.send(this@MainActivity, RunService.ACTION_STOP_SAVE)
                    showHome()
                }
            }
        }
    }

    fun recoverContinue() {
        pending = Pending.START_RUN
        if (!ensureNotifications()) return
        if (!ensureFineLocation()) return
        if (!gpsEnabled()) {
            showGpsDialog()
            return
        }
        pending = Pending.NONE
        RunService.send(this, RunService.ACTION_RECOVER_CONTINUE)
        showRun()
    }

    fun recoverSave() {
        RunService.send(this, RunService.ACTION_RECOVER_SAVE)
    }

    fun confirmDiscard() {
        showDialog {
            setMessage(R.string.discard_ask)
            setNegativeButton(R.string.cancel, null)
            setPositiveButton(R.string.drop) { _, _ ->
                RunService.send(this@MainActivity, RunService.ACTION_RECOVER_DISCARD)
            }
        }
    }

    fun confirmDelete(id: Long) {
        showDialog {
            setMessage(R.string.delete_ask)
            setNegativeButton(R.string.cancel, null)
            setPositiveButton(R.string.delete) { _, _ -> deleteRun(id) }
        }
    }

    fun exportGpx(id: Long) {
        pendingExportId = id
        exportRequest.launch("jianpao-$id.gpx")
    }

    fun shareGpx(id: Long) {
        app.io.execute {
            val dao = app.db.dao()
            val run = dao.get(id)
            val points = dao.points(id)
            if (run == null || points.isEmpty()) {
                runOnUiThread { toast(getString(R.string.no_gpx)) }
                return@execute
            }
            val dir = File(cacheDir, "gpx").apply { mkdirs() }
            dir.listFiles()?.forEach { file -> file.delete() }
            val file = File(dir, "jianpao-$id.gpx")
            file.bufferedWriter().use { writer ->
                Gpx.write(writer, Formats.whenLabel(run.startedAt), points)
            }
            runOnUiThread {
                val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
                val send = Intent(Intent.ACTION_SEND)
                    .setType("application/gpx+xml")
                    .putExtra(Intent.EXTRA_STREAM, uri)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                startActivity(Intent.createChooser(send, getString(R.string.share_chooser)))
            }
        }
    }

    fun openSettings() {
        val binding = DialogSettingsBinding.inflate(layoutInflater)
        binding.screenSwitch.isChecked = settings.keepScreenOn
        binding.screenSwitch.setOnCheckedChangeListener { _, checked ->
            settings.keepScreenOn = checked
            refreshScreenOn()
        }
        val percent = (settings.volume * 100f).roundToInt().coerceIn(0, 100)
        binding.volumeSlider.value = percent.toFloat()
        binding.volumeValue.text = "$percent"
        binding.volumeSlider.addOnChangeListener { _, value, fromUser ->
            val shown = value.roundToInt().coerceIn(0, 100)
            binding.volumeValue.text = shown.toString()
            if (!fromUser) return@addOnChangeListener
            val volume = shown / 100f
            settings.volume = volume
            if (session.metronomeOn) {
                RunService.send(this, RunService.ACTION_SET_VOLUME) {
                    putExtra(RunService.EXTRA_VOLUME, volume)
                }
            }
        }
        binding.unitPace.isChecked = settings.speedUnit == SpeedUnit.PACE
        binding.unitKmh.isChecked = settings.speedUnit == SpeedUnit.KMH
        binding.unitGroup.setOnCheckedChangeListener { _, checkedId ->
            settings.speedUnit = if (checkedId == R.id.unitKmh) SpeedUnit.KMH else SpeedUnit.PACE
            session.bumpData()
        }
        val version = try {
            packageManager.getPackageInfo(packageName, 0).versionName ?: "1.0.0"
        } catch (_: Exception) {
            "1.0.0"
        }
        binding.aboutText.text = getString(R.string.about_body) + "\n" + version
        binding.baselineInput.setText(Mileage.formatKmInput(settings.totals().baselineMeters))
        binding.bikeBaselineInput.setText(Mileage.formatKmInput(settings.bikeTotals().baselineMeters))
        val fitBaseline = settings.fitnessState().baselineDays
        binding.fitnessBaselineInput.setText(if (fitBaseline > 0) fitBaseline.toString() else "")
        val alert = showDialog {
            setTitle(R.string.settings)
            setView(binding.root)
            setPositiveButton(R.string.save_baseline, null)
        } ?: return
        alert.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val saved = applyBaselines(
                binding.baselineInput.text?.toString().orEmpty(),
                binding.bikeBaselineInput.text?.toString().orEmpty(),
                binding.fitnessBaselineInput.text?.toString().orEmpty(),
            )
            if (saved) alert.dismiss()
        }
    }

    private fun promptBaseline() {
        val form = DialogBaselineBinding.inflate(layoutInflater)
        val alert = showDialog {
            setTitle(R.string.import_title)
            setView(form.root)
            setNegativeButton(R.string.skip) { _, _ -> settings.markBaselineSet() }
            setPositiveButton(R.string.save_baseline, null)
            setOnCancelListener { settings.markBaselineSet() }
        } ?: return
        alert.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            if (applyBaseline(form.kilometersInput.text?.toString().orEmpty())) alert.dismiss()
        }
    }

    private fun applyBaseline(text: String): Boolean {
        val km = Mileage.parseKm(text) ?: run {
            toast(getString(R.string.baseline_invalid))
            return false
        }
        settings.setBaselineMeters(km * 1000.0)
        session.bumpData()
        return true
    }

    /** Writes the typed baselines into separate keys. An invalid box saves none. */
    private fun applyBaselines(runText: String, bikeText: String, fitnessText: String): Boolean {
        val runKm = Mileage.parseKm(runText)
        val bikeKm = Mileage.parseKm(bikeText)
        if (runKm == null || bikeKm == null) {
            toast(getString(R.string.baseline_invalid))
            return false
        }
        val fitnessDays = FitnessPlan.parseDays(fitnessText)
        if (fitnessDays == null) {
            toast(getString(R.string.fitness_baseline_invalid))
            return false
        }
        settings.setBaselineMeters(runKm * 1000.0)
        settings.setBikeBaselineMeters(bikeKm * 1000.0)
        settings.setFitnessBaselineDays(fitnessDays)
        session.bumpData()
        return true
    }

    fun refreshScreenOn() {
        val on = screen == Screen.RUN && settings.keepScreenOn && session.phase != Phase.IDLE
        if (on) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private fun deleteRun(id: Long) {
        if (id == session.runId && session.phase != Phase.IDLE) return
        app.io.execute {
            app.db.dao().deleteRun(id)
            runOnUiThread {
                session.bumpData()
                toast(getString(R.string.deleted))
                if (screen == Screen.DETAIL && detailId == id) showHistory()
            }
        }
    }

    private fun writeGpx(id: Long, uri: Uri) {
        app.io.execute {
            try {
                val dao = app.db.dao()
                val run = dao.get(id)
                val points = dao.points(id)
                if (points.isEmpty()) {
                    runOnUiThread { toast(getString(R.string.no_gpx)) }
                    return@execute
                }
                contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { writer ->
                    val name = if (run != null) Formats.whenLabel(run.startedAt) else getString(R.string.app_name)
                    Gpx.write(writer, name, points)
                } ?: error("no stream")
                runOnUiThread { toast(getString(R.string.saved_gpx)) }
            } catch (e: Exception) {
                Log.e(TAG, "gpx", e)
                runOnUiThread { toast(getString(R.string.export_failed)) }
            }
        }
    }

    private fun reallyStartRun() {
        pending = Pending.NONE
        RunService.send(this, RunService.ACTION_START_RUN) {
            putExtra(RunService.EXTRA_ACTIVITY, settings.nextActivity.code)
        }
        showRun()
    }

    private fun onPermissions() {
        when (pending) {
            Pending.START_RUN -> startRun()
            Pending.START_METRO -> toggleMetronome()
            Pending.NONE -> Unit
        }
    }

    private fun ensureNotifications(): Boolean {
        if (Build.VERSION.SDK_INT < 33 || hasNotif()) return true
        if (settings.askedNotif &&
            !ActivityCompat.shouldShowRequestPermissionRationale(this, Manifest.permission.POST_NOTIFICATIONS)
        ) {
            showSettingsDialog(getString(R.string.need_notif))
            return false
        }
        settings.askedNotif = true
        permissionRequest.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
        return false
    }

    private fun ensureFineLocation(): Boolean {
        if (hasFine()) return true
        if (settings.askedFine &&
            !ActivityCompat.shouldShowRequestPermissionRationale(this, Manifest.permission.ACCESS_FINE_LOCATION)
        ) {
            showSettingsDialog(getString(R.string.need_fine))
            return false
        }
        settings.askedFine = true
        permissionRequest.launch(
            arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION,
            ),
        )
        return false
    }

    private fun showBackgroundDialog() {
        showDialog {
            setTitle(R.string.need_bg_title)
            setMessage(R.string.need_bg)
            setPositiveButton(R.string.go_grant) { _, _ ->
                backgroundRequest.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
            }
            setNegativeButton(R.string.start_anyway) { _, _ ->
                settings.askedBackground = true
                reallyStartRun()
            }
            setOnCancelListener { settings.askedBackground = true }
        }
    }

    private fun showGpsDialog() {
        showDialog {
            setTitle(R.string.gps_dialog_title)
            setMessage(R.string.gps_dialog)
            setNegativeButton(R.string.cancel, null)
            setPositiveButton(R.string.open_location_settings) { _, _ ->
                startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
            }
        }
    }

    private fun showSettingsDialog(message: String) {
        showDialog {
            setMessage(message)
            setNegativeButton(R.string.cancel, null)
            setPositiveButton(R.string.go_settings) { _, _ ->
                val intent = Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", packageName, null),
                )
                startActivity(intent)
            }
        }
    }

    private fun showDialog(fill: MaterialAlertDialogBuilder.() -> Unit): AlertDialog? {
        if (isFinishing) return null
        dialog?.dismiss()
        val created = MaterialAlertDialogBuilder(this).apply(fill).create()
        dialog = created
        created.show()
        return created
    }

    private fun onBack() {
        when (screen) {
            Screen.HOME -> finish()
            Screen.RUN, Screen.HISTORY -> showHome()
            Screen.FITNESS -> if (fitness?.handleBack() != true) showHome()
            Screen.DETAIL -> showHistory()
        }
    }

    private fun swap(next: Screen, inflate: () -> Unit) {
        screen = next
        clearUis()
        inflate()
        refreshScreenOn()
    }

    private fun clearUis() {
        home?.unbind()
        runUi?.unbind()
        history?.unbind()
        detail?.unbind()
        fitness?.unbind()
        home = null
        runUi = null
        history = null
        detail = null
        fitness = null
        container.removeAllViews()
    }

    private fun hasFine(): Boolean = granted(Manifest.permission.ACCESS_FINE_LOCATION)

    private fun hasNotif(): Boolean =
        Build.VERSION.SDK_INT < 33 || granted(Manifest.permission.POST_NOTIFICATIONS)

    private fun hasBackground(): Boolean =
        Build.VERSION.SDK_INT < 29 || granted(Manifest.permission.ACCESS_BACKGROUND_LOCATION)

    private fun granted(permission: String): Boolean =
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

    private fun gpsEnabled(): Boolean = try {
        val manager = getSystemService(android.location.LocationManager::class.java)
        manager.isProviderEnabled(android.location.LocationManager.GPS_PROVIDER)
    } catch (_: Exception) {
        false
    }

    private enum class Screen { HOME, RUN, HISTORY, DETAIL, FITNESS }

    private enum class Pending { NONE, START_RUN, START_METRO }

    companion object {
        private const val TAG = "JianPao"
        private const val KEY_SCREEN = "screen"
        private const val KEY_DETAIL = "detail"
    }
}
