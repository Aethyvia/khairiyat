package app.khairiyat.data

import android.content.Context
import app.khairiyat.core.respond.RateLog
import java.time.Duration
import java.time.Instant

/** [RateLog] kept on the phone, so limits survive Android closing the app between texts. Entries older than a day are dropped. */
class PrefsRateLog(context: Context) : RateLog {
    private val prefs = context.getSharedPreferences("limits", Context.MODE_PRIVATE)

    @Synchronized
    override fun times(key: String, window: Duration, now: Instant): List<Instant> =
        read(key).filter { Duration.between(it, now) < window }

    @Synchronized
    override fun add(key: String, at: Instant) {
        val kept = read(key).filter { Duration.between(it, at) < Duration.ofDays(1) } + at
        prefs.edit().putString(key, kept.joinToString(",") { it.toEpochMilli().toString() }).apply()
    }

    private fun read(key: String): List<Instant> =
        prefs.getString(key, null).orEmpty().split(',').mapNotNull { it.toLongOrNull()?.let(Instant::ofEpochMilli) }
}
