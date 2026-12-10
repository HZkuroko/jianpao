package app.jianpao

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import androidx.core.app.NotificationManagerCompat
import androidx.room.Room
import android.util.Log
import app.jianpao.data.AppDb
import app.jianpao.data.Settings
import app.jianpao.session.Session
import app.jianpao.track.SavedRun
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class JianPaoApp : Application() {
    lateinit var db: AppDb
        private set
    lateinit var settings: Settings
        private set
    val session = Session()

    /** One background thread for the database. The metronome uses its own short-lived thread. */
    val io: ExecutorService = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "jianpao-io")
    }

    override fun onCreate() {
        super.onCreate()
        settings = Settings(this)
        session.spm = settings.spm
        db = Room.databaseBuilder(this, AppDb::class.java, "jianpao.db")
            .addMigrations(AppDb.MIGRATION_1_2, AppDb.MIGRATION_2_3)
            .build()
        createChannel()
        io.execute { seedMileage() }
    }

    private fun seedMileage() {
        try {
            val dao = db.dao()
            val newestFirst = dao.history().map {
                SavedRun(
                    it.id,
                    it.startedAt,
                    it.distanceMeters,
                    it.movingMs,
                    app.jianpao.track.ActivityKind.from(it.activity),
                )
            }
            val runs = newestFirst.filter { it.activity == app.jianpao.track.ActivityKind.RUN }
            val rides = newestFirst.filter { it.activity == app.jianpao.track.ActivityKind.BIKE }
            for (id in settings.seedTracked(runs)) dao.deleteRun(id)
            for (id in settings.seedBikes(rides)) dao.deleteRun(id)
        } catch (e: Exception) {
            Log.e("JianPao", "seed mileage", e)
        }
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < 26) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notif_channel),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.notif_channel_desc)
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
        }
        NotificationManagerCompat.from(this).createNotificationChannel(channel)
    }

    companion object {
        const val CHANNEL_ID = "jianpao_run"
    }
}
