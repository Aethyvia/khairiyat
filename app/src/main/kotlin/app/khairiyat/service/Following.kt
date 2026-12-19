package app.khairiyat.service

import android.content.Context
import app.khairiyat.core.model.Fix
import app.khairiyat.core.model.Person
import app.khairiyat.core.respond.FollowSharer
import app.khairiyat.core.sms.Follow
import app.khairiyat.core.sms.SmsProtocol
import app.khairiyat.graph
import app.khairiyat.notify.Notifications
import app.khairiyat.sms.Delivery
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Duration

/**
 * On Mum's phone: someone asked to follow her, so for 30 minutes her position goes to them
 * as silent texts. If their network drops silent texts, the rest go as normal ones.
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
        Notifications.beingWatched(c, to, length)
        sessions[to.id] = g.scope.launch {
            var silent: Boolean? = if (plain) false else null // unknown until the first update is delivered or not
            var n = 0
            fun paused() = g.settings.flow.value.pausedUntil?.isAfter(g.now()) == true
            try {
                FollowSharer(g.location, g.now).run({ endsAt }, { to.id in stopped || paused() }) { fix ->
                    if (silent == false) return@run sendText(c, to, fix)
                    val tag = "follow:${to.id}:${n++}"
                    g.smsSender.sendFollow(to.phone, Follow.Update(fix.at, fix.accuracyM, fix.batteryPct, fix.time, endsAt), tag)
                    if (silent == null) launch {
                        val got = withTimeoutOrNull(90_000) {
                            g.smsSender.status.first { it[tag] == Delivery.DELIVERED || it[tag] == Delivery.FAILED }[tag]
                        }
                        silent = got == Delivery.DELIVERED
                        if (silent == false) sendText(c, to, fix)
                    }
                }
                when {
                    to.id in stopped -> Unit
                    paused() -> g.smsSender.sendFollow(to.phone, Follow.End, "followend:${to.id}")
                    // Location switched off while followed: say so in a normal text, so they call.
                    !g.location.enabled() -> g.smsSender.send(to.phone, g.textResponder.answer(g.responderSettings(), g.settings.current().languageFor(to)), tag = "reply:${to.id}")
                }
            } finally {
                Notifications.watchEnded(c, to)
                synchronized(this@Following) { if (sessions[to.id] == coroutineContext[Job]) sessions.remove(to.id) }
            }
        }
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

    private suspend fun sendText(c: Context, to: Person, fix: Fix) {
        val g = c.graph
        val s = g.settings.current()
        val name = g.naming.name(fix.at, s.places)
        g.smsSender.send(to.phone, SmsProtocol.here(s.languageFor(to), name, SmsProtocol.clock(fix.time, g.zone), fix.batteryPct, fix.at, fix.accuracyM), tag = "follow:${to.id}")
    }
}
