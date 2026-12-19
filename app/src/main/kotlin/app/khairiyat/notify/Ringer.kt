package app.khairiyat.notify

import android.app.NotificationManager
import android.content.Context
import android.media.AudioManager
import app.khairiyat.graph

/** Takes the phone off silent when family is trying to reach it. */
object Ringer {
    /** Do Not Disturb access, given once in setup. Without it Android allows vibrate to ring, not silent to ring. */
    fun allowed(c: Context) = c.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted

    fun loud(c: Context) {
        if (!c.graph.settings.flow.value.access.ringOnSilent) return
        val nm = c.getSystemService(NotificationManager::class.java)
        val am = c.getSystemService(AudioManager::class.java)
        runCatching { if (nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL) nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL) }
        runCatching { am.ringerMode = AudioManager.RINGER_MODE_NORMAL }
        runCatching { am.setStreamVolume(AudioManager.STREAM_RING, am.getStreamMaxVolume(AudioManager.STREAM_RING), 0) }
    }
}
