package app.khairiyat.work

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.khairiyat.core.sms.SmsProtocol
import app.khairiyat.graph
import app.khairiyat.sms.Delivery
import java.time.Duration
import java.time.LocalTime
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

/** One result of the morning check, shown on the "Is it working" screen. */
data class Check(val key: String, val ok: Boolean)

object Checks {
    fun run(c: Context): List<Check> {
        fun has(p: String) = ContextCompat.checkSelfPermission(c, p) == PackageManager.PERMISSION_GRANTED
        val pm = c.getSystemService(PowerManager::class.java)
        val lastReply = c.graph.smsSender.status.value.filterKeys { it.startsWith("reply:") }.values.lastOrNull()
        return listOf(
            Check("texts", has(Manifest.permission.RECEIVE_SMS) && has(Manifest.permission.SEND_SMS)),
            Check("location", has(Manifest.permission.ACCESS_FINE_LOCATION) &&
                // Android 8 and 9 have no separate "all the time" permission.
                (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || has(Manifest.permission.ACCESS_BACKGROUND_LOCATION))),
            Check("delivered", lastReply == null || lastReply != Delivery.FAILED),
            Check("awake", pm.isIgnoringBatteryOptimizations(c.packageName)),
        )
    }
}

/**
 * Every morning, without a sound, Mum's phone checks it can still answer. If something is wrong
 * it tells the family helper by text, once, so it can be fixed before it matters.
 */
class DailyCheckWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val g = applicationContext.graph
        val s = g.settings.current()
        if (!s.setupDone || !s.role.shares || !s.dailyCheck) return Result.success()
        val failed = Checks.run(applicationContext).filterNot { it.ok }
        if (failed.isNotEmpty()) {
            val helper = s.helpers.firstOrNull() ?: return Result.success()
            val name = s.myName.ifBlank { "This phone" }
            val body = SmsProtocol.needsFixing(s.languageFor(helper), name)
            g.smsSender.send(helper.phone, body, tag = "check:${helper.id}")
        }
        return Result.success()
    }

    companion object {
        fun schedule(c: Context) {
            val now = ZonedDateTime.now()
            var next = now.with(LocalTime.of(8, 0))
            if (!next.isAfter(now)) next = next.plusDays(1)
            val req = PeriodicWorkRequestBuilder<DailyCheckWorker>(1, TimeUnit.DAYS)
                .setInitialDelay(Duration.between(now, next).toMinutes(), TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(c).enqueueUniquePeriodicWork("daily-check", ExistingPeriodicWorkPolicy.KEEP, req)
        }
    }
}

/**
 * While "Location is off" shows: checks every 15 minutes (Android's shortest), so it clears even if the app
 * was closed when location came back on. Android no longer tells closed apps about the switch.
 */
class LocationCheckWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        app.khairiyat.notify.Notifications.checkLocation(applicationContext)
        return Result.success()
    }

    companion object {
        private const val NAME = "location-check"
        fun start(c: Context) = WorkManager.getInstance(c).enqueueUniquePeriodicWork(
            NAME, ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<LocationCheckWorker>(15, TimeUnit.MINUTES).build())
        fun stop(c: Context) = WorkManager.getInstance(c).cancelUniqueWork(NAME)
    }
}
