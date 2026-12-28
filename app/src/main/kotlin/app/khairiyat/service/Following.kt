package app.khairiyat.service

import android.content.Context
import android.os.PowerManager
import app.khairiyat.core.model.Fix
import app.khairiyat.core.model.Person
import app.khairiyat.core.respond.FollowSharer
import app.khairiyat.core.sms.Follow
import app.khairiyat.core.sms.SmsProtocol
import app.khairiyat.graph
import app.khairiyat.notify.Notifications
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.time.Duration

/**
 * On Mum's phone: someone asked to follow her, so for 30 minutes her position goes to them
 * as normal texts.
 */
object Following {
    private val sessions = mutableMapOf<String, Job>()
    private val stopped = mutableSetOf<String>()
    val length: Duration = Duration.ofMinutes(30)

    @Synchronized
    fun start(c: Context, to: Person, plain: Boolean) {
        val g = c.graph
        sessions.remove(to.id)?.cancel()
        stopped.remove(to.id)
        val endsAt = g.now().plus(length)
        sessions[to.id] = g.scope.launch {
            fun paused() = g.settings.flow.value.pausedUntil?.isAfter(g.now()) == true
            // Keeps the phone awake while followed: asleep, the minute waits and the place lookup stall and texts go out late.
            val awake = c.getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "khairiyat:follow")
                .apply { acquire(length.plusMinutes(2).toMillis()) } // the timeout frees it even if something goes wrong
            try {
                // Every update is a normal text, so it shows in Messages on both phones.
                FollowSharer(g.location, g.now).run({ endsAt }, { to.id in stopped || paused() }) { fix -> sendText(c, to, fix) }
                when {
                    to.id in stopped -> Unit
                    // Paused while followed: the normal "Not sharing right now, back at ..." text.
                    paused() -> g.smsSender.send(to.phone, g.textResponder.answer(g.responderSettings(), g.settings.current().languageFor(to)), tag = "reply:${to.id}")
                    // Location switched off while followed: say so in a normal text, so they call.
                    !g.location.enabled() -> g.smsSender.send(to.phone, g.textResponder.answer(g.responderSettings(), g.settings.current().languageFor(to)), tag = "reply:${to.id}")
                }
            } finally {
                if (awake.isHeld) awake.release()
                synchronized(this@Following) { if (sessions[to.id] == coroutineContext[Job]) sessions.remove(to.id) }
                Notifications.watchEnded(c, to)
                SharingService.stopIfIdle(c)
            }
        }
        Notifications.beingWatched(c, to, endsAt)
    }

    /** Stop on Mum's "can see you live" notification: ends it now and tells their phone. */
    fun stopByMe(c: Context, to: Person) {
        stop(to)
        c.graph.scope.launch { c.graph.smsSender.sendFollow(to.phone, Follow.End, "followend:${to.id}") }
    }

    /** "Stop" from [from]: only the person being sent updates can stop them. */
    @Synchronized
    fun stop(from: Person) {
        if (sessions.containsKey(from.id)) stopped += from.id
        sessions.remove(from.id)?.cancel()
    }

    @Synchronized
    fun active() = sessions.isNotEmpty()

    /** "I've reached": ends every follow. Their phones end it when the Reached text arrives. */
    @Synchronized
    fun stopAll() {
        stopped += sessions.keys
        sessions.values.forEach { it.cancel() }
        sessions.clear()
    }

    private suspend fun sendText(c: Context, to: Person, fix: Fix) {
        val g = c.graph
        val s = g.settings.current()
        val name = g.naming.name(fix.at, s.places)
        val sent = g.smsSender.send(to.phone, SmsProtocol.here(s.languageFor(to), name, SmsProtocol.clock(fix.time, g.zone), fix.batteryPct, fix.at, fix.accuracyM), tag = "follow:${to.id}", optional = true)
        // Skipped over the text limit: the last one sent stays on the notification.
        if (sent) Notifications.followSent(c, to, name, fix.time)
    }
}
