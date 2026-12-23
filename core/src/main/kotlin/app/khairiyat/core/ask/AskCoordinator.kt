package app.khairiyat.core.ask

import app.khairiyat.core.model.Fix
import app.khairiyat.core.model.Person
import app.khairiyat.core.sms.Follow
import app.khairiyat.core.sms.SmsProtocol
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.transform
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.produceIn
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Duration
import java.time.Instant

/** Texts to and from the person being asked. */
interface TextChannel {
    /**
     * Sends "Khairiyat: Location?" worded in this phone's own language, so the answer comes back in it.
     * [follow] adds " Live 30 min"; [plain] asks for the updates as normal texts.
     */
    suspend fun sendRequest(person: Person, follow: Boolean, plain: Boolean = false)

    /** Ends following early: a silent text, or "Khairiyat: Stop" when silent texts don't get through ([plain]). */
    suspend fun sendStop(person: Person, plain: Boolean)

    /** Every Khairiyat text that arrives from [person]'s number. A hot stream. */
    fun replies(person: Person): Flow<SmsProtocol.Reply>

    /** Silent follow updates from [person]'s number. A hot stream. */
    fun follow(person: Person): Flow<Follow.Msg>
}

sealed interface AskEvent {
    data class Asking(val at: Instant, val follow: Boolean) : AskEvent
    data class TextReply(val reply: SmsProtocol.Reply, val receivedAt: Instant) : AskEvent
    /** Following: their newest position, until [endsAt]. */
    data class Live(val fix: Fix, val endsAt: Instant) : AskEvent
    data class Paused(val backAt: String?) : AskEvent
    data object NoReply : AskEvent
    data object LiveEnded : AskEvent
    /** No silent update got through, so updates were asked for again as normal texts. Remember it for next time. */
    data object SilentFailed : AskEvent
}

data class AskTimings(
    /** "No reply after 5 minutes". */
    val textReply: Duration = Duration.ofMinutes(5),
    /** How long their phone keeps sending updates. */
    val follow: Duration = Duration.ofMinutes(30),
    /** A still phone sends every 5 minutes: this long with nothing means it went quiet (off, no signal). */
    val quiet: Duration = Duration.ofMinutes(12),
    /** The first update comes a minute after the reply: none after this long means silent texts don't get through. */
    val silentCheck: Duration = Duration.ofMinutes(3),
)

/**
 * One "Where's Mum?" press, from start to end: a text out, her reply back. Following carries on
 * after the reply with her updates until the 30 minutes are up; leaving early sends a stop, so
 * her phone stops spending texts.
 */
class AskCoordinator(
    private val texts: TextChannel,
    private val now: () -> Instant,
    private val timings: AskTimings = AskTimings(),
) {
    fun ask(person: Person, follow: Boolean = false): Flow<AskEvent> = channelFlow {
        // Updates always come as normal texts, so they show in Messages too.
        var plain = true
        send(AskEvent.Asking(now(), follow))
        // Listen before sending, so a quick reply is not missed.
        val reply = async(start = CoroutineStart.UNDISPATCHED) {
            withTimeoutOrNull(timings.textReply.toMillis()) { texts.replies(person).first { it.kind in ANSWERS } }
        }
        texts.sendRequest(person, follow, plain)
        val r = reply.await()
        when {
            r == null -> { send(AskEvent.NoReply); return@channelFlow }
            r.kind == SmsProtocol.Kind.PAUSED -> { send(AskEvent.Paused(r.backAt)); return@channelFlow }
            else -> send(AskEvent.TextReply(r, now()))
        }
        if (!follow) return@channelFlow
        // Their first update comes a minute after the reply, so listening starts now.
        val updates = merge(
            texts.follow(person),
            // Updates come as normal texts when their network drops silent ones.
            texts.replies(person).transform { r ->
                if (r.kind == SmsProtocol.Kind.HERE || r.kind == SmsProtocol.Kind.REACHED)
                    r.at?.let { emit(Follow.Update(it, r.accuracyM ?: 50f, r.batteryPct, now(), Instant.MIN)) }
                // "I've reached" ends the follow: they've arrived, and their phone has stopped sending.
                if (r.kind == SmsProtocol.Kind.REACHED) emit(Follow.End)
            },
        ).produceIn(this)

        var endsAt = now().plus(timings.follow)
        r.at?.let { send(AskEvent.Live(Fix(it, r.accuracyM ?: 50f, now(), r.batteryPct, r.kind == SmsProtocol.Kind.HERE), endsAt)) }
        var ended = false
        var heardSilent = false
        val checkAt = now().plus(timings.silentCheck)
        try {
            while (now().isBefore(endsAt)) {
                val checking = !plain && !heardSilent && now().isBefore(checkAt)
                val left = Duration.between(now(), endsAt).coerceAtMost(timings.quiet)
                    .let { if (checking) it.coerceAtMost(Duration.between(now(), checkAt)) else it }
                // receive(), not receiveCatching(): leaving cancels the channel too, and that must not look like the end.
                val next = withTimeoutOrNull(left.toMillis()) { updates.receive() }
                if (next == null && checking) {
                    // Nothing silent got through: ask again, for normal texts this time.
                    plain = true
                    send(AskEvent.SilentFailed)
                    texts.sendRequest(person, follow = true, plain = true)
                    endsAt = now().plus(timings.follow)
                    continue
                }
                when (next) {
                    null -> break // the end time, or their phone went quiet (off, no signal)
                    is Follow.Update -> {
                        if (next.endsAt != Instant.MIN) heardSilent = true
                        if (next.endsAt != Instant.MIN) endsAt = next.endsAt
                        send(AskEvent.Live(Fix(next.at, next.accuracyM, next.time, next.batteryPct), endsAt))
                    }
                    Follow.End -> break
                    Follow.Stop -> Unit
                }
            }
            ended = true
            send(AskEvent.LiveEnded)
        } finally {
            updates.cancel()
            // Left before the end: tell their phone to stop spending texts.
            if (!ended) withContext(NonCancellable) { runCatching { texts.sendStop(person, plain) } }
        }
    }

    companion object {
        private val ANSWERS = setOf(SmsProtocol.Kind.HERE, SmsProtocol.Kind.LAST_KNOWN, SmsProtocol.Kind.PAUSED)
    }
}
