package iq.halaqi

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Notification
import android.content.Context
import android.content.Intent
import androidx.work.*
import java.util.concurrent.TimeUnit

class App : Application() {
    val api by lazy { Api(this) }
    val store by lazy { Store(this, api) }

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("bookings", "الحجوزات الجديدة", NotificationManager.IMPORTANCE_HIGH))
    }

    fun schedule() = WorkManager.getInstance(this).enqueueUniquePeriodicWork(
        "sync", ExistingPeriodicWorkPolicy.KEEP,
        PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES)
            .setConstraints(Constraints(requiredNetworkType = NetworkType.CONNECTED)).build())

    fun pendingBookings() = store.list("bookings").filter { it.str("status") == "pending" && ms(it.str("end_at")) > System.currentTimeMillis() }.sortedBy { ms(it.str("start_at")) }

    /** ينبّه مرة واحدة لكل طلب حجز جديد. */
    @Synchronized
    fun announce() {
        val seen = store.meta("seen")?.split(",")?.toSet() ?: emptySet()
        val now = pendingBookings()
        val fresh = now.filter { it.getString("id") !in seen }
        if (fresh.isEmpty()) return
        store.setMeta("seen", now.joinToString(",") { it.getString("id") })
        val nm = getSystemService(NotificationManager::class.java)
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        fresh.take(3).forEach {
            val t = ms(it.str("start_at"))
            nm.notify(it.getString("id").hashCode(), Notification.Builder(this, "bookings").setSmallIcon(R.drawable.ic_stat)
                .setContentTitle("حجز جديد: ${it.str("customer_name")}").setContentText("${dayLabel(dayOf(t))} ${clock(t)}")
                .setContentIntent(open).setAutoCancel(true).build())
        }
    }
}

val Context.app get() = applicationContext as App

class SyncWorker(c: Context, p: WorkerParameters) : Worker(c, p) {
    override fun doWork(): Result {
        val app = applicationContext.app
        return runCatching { app.store.sync(); app.announce(); Result.success() }.getOrElse { Result.retry() }
    }
}
