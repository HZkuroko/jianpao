package app.jianpao.service

import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import app.jianpao.JianPaoApp
import app.jianpao.MainActivity
import app.jianpao.R
import app.jianpao.data.PointEntity
import app.jianpao.data.RunEntity
import app.jianpao.session.GpsState
import app.jianpao.session.MetroPolicy
import app.jianpao.session.Phase
import app.jianpao.session.StatusText
import app.jianpao.track.ActivityKind
import app.jianpao.track.FilterResult
import app.jianpao.track.Mileage
import app.jianpao.track.Sample
import app.jianpao.track.SavedRun
import app.jianpao.track.SpeedSpan
import app.jianpao.track.TrackFilter

/**
 * The only long-lived component. GPS and the metronome share this service,
 * this process, and one notification. It does not request audio focus.
 */
class RunService : Service() {
    private val app by lazy { application as JianPaoApp }
    private val dao get() = app.db.dao()
    private val handler = Handler(Looper.getMainLooper())
    private val locationManager by lazy { getSystemService(LocationManager::class.java) }
    private val filter = TrackFilter()
    private val player = MetronomePlayer()

    @Volatile private var phase = Phase.IDLE
    @Volatile private var metro = false
    @Volatile private var runId = 0L
    @Volatile private var startedAt = 0L
    @Volatile private var distance = 0.0
    @Volatile private var baseMoving = 0L
    @Volatile private var segmentStart = 0L
    @Volatile private var speed = 0.0
    @Volatile private var sport = ActivityKind.RUN
    @Volatile private var slowMps = Double.NaN
    @Volatile private var peakMps = Double.NaN
    @Volatile private var gps = GpsState.UNKNOWN
    @Volatile private var accuracy = 0f
    @Volatile private var lastFixElapsed = 0L
    @Volatile private var lastMoveElapsed = 0L

    private var segment = 0
    private var speedReady = false
    private var updatesOn = false
    private var appliedType = -1
    private var lastNotif = 0L

    private val listener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            val sample = toSample(location)
            app.io.execute { ingest(sample) }
        }

        @Deprecated("LocationListener")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit

        override fun onProviderEnabled(provider: String) {
            if (provider != LocationManager.GPS_PROVIDER) return
            app.io.execute {
                if (phase == Phase.RUNNING && gps == GpsState.OFF) {
                    gps = GpsState.WAITING
                    handler.post { publishLive(forceNotif = true) }
                }
            }
        }

        override fun onProviderDisabled(provider: String) {
            if (provider != LocationManager.GPS_PROVIDER) return
            app.io.execute {
                gps = GpsState.OFF
                handler.post { publishLive(forceNotif = true) }
            }
        }
    }

    private val flushTick = object : Runnable {
        override fun run() {
            if (phase != Phase.RUNNING) return
            app.io.execute { flushProgress() }
            val now = SystemClock.elapsedRealtime()
            if (lastMoveElapsed > 0L && now - lastMoveElapsed > 5_000L) speed = 0.0
            if (gps != GpsState.OFF && (lastFixElapsed == 0L || now - lastFixElapsed > 8_000L)) {
                gps = GpsState.WAITING
            }
            publishLive(forceNotif = true)
            handler.postDelayed(this, 5_000L)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: ACTION_RESTORE
        try {
            val type = bootstrapType(action)
            ServiceCompat.startForeground(this, NOTIF_ID, buildNotification(), type)
            appliedType = type
        } catch (e: Exception) {
            Log.e(TAG, "startForeground", e)
            app.session.error = getString(R.string.fg_failed)
            app.session.errorId++
            app.session.publish()
        }
        when (action) {
            ACTION_START_RUN -> {
                val kind = ActivityKind.from(intent?.getStringExtra(EXTRA_ACTIVITY))
                app.io.execute { cmdStart(kind) }
            }
            ACTION_PAUSE -> app.io.execute { cmdPause() }
            ACTION_RESUME -> app.io.execute { cmdResume() }
            ACTION_STOP_SAVE -> app.io.execute { cmdStopSave() }
            ACTION_STOP_DISCARD -> app.io.execute { cmdStopDiscard() }
            ACTION_METRO_START -> app.io.execute { cmdMetroStart() }
            ACTION_METRO_STOP -> app.io.execute { cmdMetroStop() }
            ACTION_RECOVER_CONTINUE -> app.io.execute { cmdRecoverContinue() }
            ACTION_RECOVER_SAVE -> app.io.execute { cmdRecoverSave() }
            ACTION_RECOVER_DISCARD -> app.io.execute { cmdRecoverDiscard() }
            ACTION_SET_SPM -> applySpm(intent?.getIntExtra(EXTRA_SPM, app.settings.spm) ?: app.settings.spm)
            ACTION_SET_VOLUME -> applyVolume(intent?.getFloatExtra(EXTRA_VOLUME, app.settings.volume) ?: app.settings.volume)
            else -> app.io.execute { cmdRestore() }
        }
        val stay = phase != Phase.IDLE || metro ||
            action == ACTION_START_RUN ||
            action == ACTION_METRO_START ||
            action == ACTION_RESTORE ||
            action == ACTION_RECOVER_CONTINUE ||
            action == ACTION_PAUSE ||
            action == ACTION_RESUME ||
            action == ACTION_STOP_SAVE ||
            action == ACTION_STOP_DISCARD ||
            action == ACTION_RECOVER_SAVE ||
            action == ACTION_RECOVER_DISCARD
        return if (stay) START_STICKY else START_NOT_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(flushTick)
        removeUpdates()
        player.stop()
        super.onDestroy()
    }

    private fun cmdStart(kind: ActivityKind) {
        if (phase != Phase.IDLE) {
            handler.post { onMainTransition() }
            return
        }
        val existing = dao.openRun()
        if (existing != null) {
            adopt(existing, startMetronome = true)
            return
        }
        if (!hasFine()) {
            fail(getString(R.string.need_fine))
            return
        }
        if (!gpsOn()) {
            fail(getString(R.string.gps_dialog), GpsState.OFF)
            return
        }
        val now = System.currentTimeMillis()
        val id = dao.insertRun(
            RunEntity(
                startedAt = now,
                endedAt = 0L,
                movingMs = 0L,
                distanceMeters = 0.0,
                activity = kind.code,
            ),
        )
        sport = kind
        runId = id
        startedAt = now
        distance = 0.0
        baseMoving = 0L
        segmentStart = SystemClock.elapsedRealtime()
        segment = 0
        phase = Phase.RUNNING
        gps = GpsState.WAITING
        speed = 0.0
        speedReady = false
        slowMps = Double.NaN
        peakMps = Double.NaN
        accuracy = 0f
        lastFixElapsed = 0L
        lastMoveElapsed = 0L
        filter.reset()
        armMetronome(MetroPolicy.afterStart())
        handler.post { onMainTransition() }
    }

    private fun cmdRecoverContinue() {
        if (phase != Phase.IDLE) {
            handler.post { onMainTransition() }
            return
        }
        val open = dao.openRun()
        if (open == null) {
            fail(getString(R.string.nothing_open))
            return
        }
        if (!hasFine()) {
            fail(getString(R.string.need_fine))
            return
        }
        if (!gpsOn()) {
            fail(getString(R.string.gps_dialog), GpsState.OFF)
            return
        }
        adopt(open, startMetronome = true)
    }

    private fun cmdRestore() {
        if (phase == Phase.IDLE) {
            val open = dao.openRun()
            if (open != null && hasFine() && gpsOn()) adopt(open, startMetronome = false)
        }
        if (!metro && app.settings.metronomeWanted) metro = true
        handler.post { onMainTransition() }
    }

    private fun adopt(open: RunEntity, startMetronome: Boolean) {
        runId = open.id
        sport = ActivityKind.from(open.activity)
        startedAt = open.startedAt
        distance = open.distanceMeters
        baseMoving = open.movingMs
        segmentStart = SystemClock.elapsedRealtime()
        segment = (dao.maxSegment(open.id) ?: -1) + 1
        phase = Phase.RUNNING
        gps = GpsState.WAITING
        speed = 0.0
        speedReady = false
        val span = SpeedSpan.fromPoints(dao.points(open.id))
        slowMps = span?.slowMps ?: Double.NaN
        peakMps = span?.peakMps ?: Double.NaN
        lastFixElapsed = 0L
        lastMoveElapsed = 0L
        filter.reset()
        if (startMetronome) armMetronome(MetroPolicy.afterStart())
        handler.post { onMainTransition() }
    }

    private fun cmdPause() {
        if (phase != Phase.RUNNING) {
            handler.post { onMainTransition() }
            return
        }
        app.db.runInTransaction {
            applyResult(filter.flush())
            foldTime()
            phase = Phase.PAUSED
            speed = 0.0
            speedReady = false
            dao.updateOpen(runId, distance, baseMoving)
        }
        armMetronome(MetroPolicy.afterPause())
        handler.post { onMainTransition() }
    }

    private fun cmdResume() {
        if (phase != Phase.PAUSED) {
            handler.post { onMainTransition() }
            return
        }
        filter.reset()
        segment += 1
        segmentStart = SystemClock.elapsedRealtime()
        phase = Phase.RUNNING
        gps = GpsState.WAITING
        armMetronome(MetroPolicy.afterResume())
        handler.post { onMainTransition() }
    }

    private fun cmdStopSave() {
        if (phase == Phase.IDLE) {
            val open = dao.openRun()
            if (open != null) {
                val span = SpeedSpan.fromPoints(dao.points(open.id))
                dao.finish(
                    open.id,
                    open.distanceMeters,
                    open.movingMs,
                    System.currentTimeMillis(),
                    span?.peakMps,
                    span?.slowMps,
                )
                rememberFinished(ActivityKind.from(open.activity), open.distanceMeters, open.movingMs)
            }
            armMetronome(MetroPolicy.afterStop())
            handler.post {
                app.session.bumpData()
                onMainTransition()
            }
            return
        }
        var savedDistance = 0.0
        var savedMoving = 0L
        var saved = false
        app.db.runInTransaction {
            applyResult(filter.flush())
            foldTime()
            if (runId != 0L) {
                val span = SpeedSpan.fromPoints(dao.points(runId))
                dao.finish(
                    runId,
                    distance,
                    baseMoving,
                    System.currentTimeMillis(),
                    span?.peakMps,
                    span?.slowMps,
                )
                savedDistance = distance
                savedMoving = baseMoving
                saved = true
            }
        }
        if (saved) rememberFinished(sport, savedDistance, savedMoving)
        filter.reset()
        armMetronome(MetroPolicy.afterStop())
        clearRun()
        handler.post {
            app.session.bumpData()
            onMainTransition()
        }
    }

    /** Adds the run to the lifetime totals, then drops detail rows older than the newest five. */
    private fun rememberFinished(kind: ActivityKind, distanceMeters: Double, movingMs: Long) {
        app.settings.addTracked(kind, distanceMeters, movingMs)
        val newestFirst = dao.historyOf(kind.code).map {
            SavedRun(it.id, it.startedAt, it.distanceMeters, it.movingMs, kind)
        }
        for (id in Mileage.idsToPrune(newestFirst)) dao.deleteRun(id)
    }

    private fun cmdStopDiscard() {
        val id = if (runId != 0L) runId else dao.openRun()?.id ?: 0L
        if (id != 0L) dao.deleteRun(id)
        filter.reset()
        armMetronome(MetroPolicy.afterStop())
        clearRun()
        handler.post {
            app.session.bumpData()
            onMainTransition()
        }
    }

    private fun cmdRecoverSave() {
        cmdStopSave()
    }

    private fun cmdRecoverDiscard() {
        if (phase != Phase.IDLE) {
            cmdStopDiscard()
            return
        }
        val open = dao.openRun()
        if (open != null) dao.deleteRun(open.id)
        handler.post {
            app.session.bumpData()
            onMainTransition()
        }
    }

    private fun cmdMetroStart() {
        val next = MetroPolicy.afterManual(phase, true) ?: run {
            handler.post { onMainTransition() }
            return
        }
        armMetronome(next)
        handler.post { onMainTransition() }
    }

    private fun cmdMetroStop() {
        val next = MetroPolicy.afterManual(phase, false) ?: run {
            handler.post { onMainTransition() }
            return
        }
        armMetronome(next)
        handler.post { onMainTransition() }
    }

    private fun armMetronome(on: Boolean) {
        metro = on
        app.settings.metronomeWanted = on
    }

    private fun ingest(sample: Sample) {
        if (phase != Phase.RUNNING || runId == 0L) return
        val result = filter.accept(sample)
        if (result.fixOk) {
            lastFixElapsed = SystemClock.elapsedRealtime()
            accuracy = sample.accuracyMeters
            gps = if (sample.accuracyMeters > 15f) GpsState.WEAK else GpsState.FIX
        }
        if (result.keepPoint || result.addedMeters > 0.0) {
            app.db.runInTransaction {
                applyResult(result)
                if (runId != 0L) dao.updateOpen(runId, distance, movingNow())
            }
        }
        if (result.hasSpeed) {
            speed = if (!speedReady) result.speedMps else result.speedMps * 0.35 + speed * 0.65
            speedReady = true
            if (result.addedMeters > 0.0) lastMoveElapsed = SystemClock.elapsedRealtime()
        }
        handler.post { publishLive(forceNotif = result.addedMeters > 0.0) }
    }

    private fun flushProgress() {
        if (phase == Phase.IDLE || runId == 0L) return
        dao.updateOpen(runId, distance, movingNow())
    }

    private fun applyResult(result: FilterResult?) {
        if (result == null) return
        if (result.newSegment) segment += 1
        if (result.addedMeters > 0.0) {
            distance += result.addedMeters
            noteMovingSpeed(result.speedMps)
        }
        val point = result.point ?: return
        if (!result.keepPoint || runId == 0L) return
        dao.insertPoint(
            PointEntity(
                runId = runId,
                timeMillis = point.timeMillis,
                lat = point.lat,
                lon = point.lon,
                altitudeMeters = point.altitudeMeters,
                segment = segment,
            ),
        )
    }

    private fun noteMovingSpeed(sample: Double) {
        val next = SpeedSpan.include(slowMps, peakMps, sample) ?: return
        slowMps = next.slowMps
        peakMps = next.peakMps
    }

    private fun foldTime() {
        if (phase == Phase.RUNNING && segmentStart > 0L) {
            baseMoving += SystemClock.elapsedRealtime() - segmentStart
            segmentStart = 0L
        }
    }

    private fun movingNow(): Long {
        return if (phase == Phase.RUNNING && segmentStart > 0L) {
            baseMoving + (SystemClock.elapsedRealtime() - segmentStart)
        } else {
            baseMoving
        }
    }

    private fun clearRun() {
        phase = Phase.IDLE
        runId = 0L
        startedAt = 0L
        distance = 0.0
        baseMoving = 0L
        segmentStart = 0L
        segment = 0
        speed = 0.0
        speedReady = false
        slowMps = Double.NaN
        peakMps = Double.NaN
        gps = GpsState.UNKNOWN
        accuracy = 0f
        lastFixElapsed = 0L
        lastMoveElapsed = 0L
    }

    private fun fail(message: String, gpsState: GpsState = gps) {
        gps = gpsState
        handler.post {
            app.session.error = message
            app.session.errorId++
            app.session.gps = gpsState
            onMainTransition()
        }
    }

    private fun onMainTransition() {
        publishLive(forceNotif = true)
        if (phase == Phase.RUNNING) requestUpdates() else removeUpdates()
        if (metro) {
            player.spm = app.settings.spm
            player.volume = app.settings.volume
            player.start()
        } else {
            player.stop()
        }
        handler.removeCallbacks(flushTick)
        if (phase == Phase.RUNNING) handler.postDelayed(flushTick, 5_000L)
        if (phase == Phase.IDLE && !metro) {
            stopEverything()
        } else {
            bringForeground()
        }
    }

    private fun publishLive(forceNotif: Boolean) {
        val session = app.session
        session.phase = phase
        session.runId = runId
        session.startedAt = startedAt
        session.distanceMeters = distance
        session.speedMps = speed
        session.peakSpeedMps = peakMps
        session.slowSpeedMps = slowMps
        session.activity = sport
        session.baseMovingMs = baseMoving
        session.segmentStartElapsed = segmentStart
        session.metronomeOn = metro
        session.spm = app.settings.spm
        session.gps = gps
        session.accuracyMeters = accuracy
        session.lastFixElapsed = lastFixElapsed
        session.lastMoveElapsed = lastMoveElapsed
        session.publish()
        if (phase != Phase.IDLE || metro) notificationThrottled(forceNotif)
    }

    private fun bringForeground() {
        val type = foregroundType()
        try {
            ServiceCompat.startForeground(this, NOTIF_ID, buildNotification(), type)
            appliedType = type
            lastNotif = SystemClock.elapsedRealtime()
        } catch (e: Exception) {
            Log.e(TAG, "startForeground", e)
            app.session.error = getString(R.string.fg_failed)
            app.session.errorId++
            app.session.publish()
        }
    }

    private fun notificationThrottled(force: Boolean) {
        val now = SystemClock.elapsedRealtime()
        if (!force && now - lastNotif < 1_000L) return
        val type = foregroundType()
        if (type != appliedType) {
            bringForeground()
            return
        }
        lastNotif = now
        NotificationManagerCompat.from(this).notify(NOTIF_ID, buildNotification())
    }

    private fun stopEverything() {
        handler.removeCallbacks(flushTick)
        removeUpdates()
        player.stop()
        appliedType = -1
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun requestUpdates() {
        if (updatesOn || !hasFine()) return
        try {
            locationManager.requestLocationUpdates(
                LocationManager.GPS_PROVIDER,
                1_000L,
                0f,
                listener,
                Looper.getMainLooper(),
            )
            updatesOn = true
        } catch (e: Exception) {
            Log.e(TAG, "gps", e)
            gps = GpsState.OFF
            app.session.gps = GpsState.OFF
            app.session.error = getString(R.string.gps_dialog)
            app.session.errorId++
            app.session.publish()
        }
    }

    private fun removeUpdates() {
        if (!updatesOn) return
        try {
            locationManager.removeUpdates(listener)
        } catch (_: Exception) {
        }
        updatesOn = false
    }

    private fun applySpm(value: Int) {
        val safe = value.coerceIn(110, 230)
        app.settings.spm = safe
        player.spm = safe
        app.session.spm = safe
        app.session.publish()
        if (phase != Phase.IDLE || metro) notificationThrottled(true) else stopEverything()
    }

    private fun applyVolume(value: Float) {
        val safe = value.coerceIn(0f, 1f)
        app.settings.volume = safe
        player.volume = safe
        if (phase == Phase.IDLE && !metro) stopEverything()
    }

    private fun hasFine(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    private fun gpsOn(): Boolean = try {
        locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)
    } catch (_: Exception) {
        false
    }

    private fun foregroundType(): Int {
        val tracking = phase != Phase.IDLE && hasFine()
        var type = ServiceTypes.mask(tracking, metro, android.os.Build.VERSION.SDK_INT)
        if (type == 0 && android.os.Build.VERSION.SDK_INT >= 34) type = ServiceTypes.SPECIAL
        return type
    }

    private fun bootstrapType(action: String): Int {
        val wantTrack = phase != Phase.IDLE || action == ACTION_START_RUN ||
            action == ACTION_PAUSE || action == ACTION_RESUME ||
            action == ACTION_RECOVER_CONTINUE
        val wantMetro = metro || action == ACTION_METRO_START ||
            (action == ACTION_RESTORE && app.settings.metronomeWanted)
        var type = ServiceTypes.mask(wantTrack && hasFine(), wantMetro, android.os.Build.VERSION.SDK_INT)
        if (type == 0 && android.os.Build.VERSION.SDK_INT >= 34) type = ServiceTypes.SPECIAL
        return type
    }

    private fun buildNotification(): Notification {
        val session = app.session
        val moving = session.elapsedMs(SystemClock.elapsedRealtime())
        val open = PendingIntent.getActivity(
            this,
            1,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PI,
        )
        val builder = NotificationCompat.Builder(this, JianPaoApp.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(StatusText.title(session.phase, session.metronomeOn, session.activity))
            .setContentText(
                StatusText.body(
                    session.phase,
                    session.distanceMeters,
                    moving,
                    session.speedMps,
                    session.metronomeOn,
                    session.spm,
                    session.activity,
                    app.settings.speedUnit,
                ),
            )
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_WORKOUT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(open)
        when (session.phase) {
            Phase.RUNNING -> {
                builder.addAction(android.R.drawable.ic_media_pause, getString(R.string.pause), pi(ACTION_PAUSE, 2))
                builder.addAction(android.R.drawable.ic_menu_close_clear_cancel, getString(R.string.stop), pi(ACTION_STOP_SAVE, 3))
            }
            Phase.PAUSED -> {
                builder.addAction(android.R.drawable.ic_media_play, getString(R.string.resume), pi(ACTION_RESUME, 4))
                builder.addAction(android.R.drawable.ic_menu_close_clear_cancel, getString(R.string.stop), pi(ACTION_STOP_SAVE, 3))
            }
            Phase.IDLE -> Unit
        }
        if (session.metronomeOn) {
            builder.addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                getString(R.string.stop_metro),
                pi(ACTION_METRO_STOP, 5),
            )
        }
        return builder.build()
    }

    private fun pi(action: String, code: Int): PendingIntent =
        PendingIntent.getService(this, code, Intent(this, RunService::class.java).setAction(action), PI)

    companion object {
        private const val TAG = "JianPao"
        private const val NOTIF_ID = 7
        private const val PI = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

        const val ACTION_START_RUN = "app.jianpao.START_RUN"
        const val ACTION_PAUSE = "app.jianpao.PAUSE"
        const val ACTION_RESUME = "app.jianpao.RESUME"
        const val ACTION_STOP_SAVE = "app.jianpao.STOP_SAVE"
        const val ACTION_STOP_DISCARD = "app.jianpao.STOP_DISCARD"
        const val ACTION_METRO_START = "app.jianpao.METRO_START"
        const val ACTION_METRO_STOP = "app.jianpao.METRO_STOP"
        const val ACTION_SET_SPM = "app.jianpao.SET_SPM"
        const val ACTION_SET_VOLUME = "app.jianpao.SET_VOLUME"
        const val ACTION_RECOVER_CONTINUE = "app.jianpao.RECOVER_CONTINUE"
        const val ACTION_RECOVER_SAVE = "app.jianpao.RECOVER_SAVE"
        const val ACTION_RECOVER_DISCARD = "app.jianpao.RECOVER_DISCARD"
        const val ACTION_RESTORE = "app.jianpao.RESTORE"
        const val EXTRA_SPM = "spm"
        const val EXTRA_VOLUME = "volume"
        const val EXTRA_ACTIVITY = "activity"

        fun send(context: Context, action: String, fill: Intent.() -> Unit = {}) {
            val intent = Intent(context, RunService::class.java).setAction(action).apply(fill)
            ContextCompat.startForegroundService(context, intent)
        }
    }
}

private fun toSample(location: Location): Sample {
    return Sample(
        timeMillis = if (location.time > 0L) location.time else System.currentTimeMillis(),
        lat = location.latitude,
        lon = location.longitude,
        accuracyMeters = if (location.hasAccuracy()) location.accuracy else 0f,
        speedMps = if (location.hasSpeed()) location.speed else null,
        altitudeMeters = if (location.hasAltitude()) location.altitude else null,
    )
}
