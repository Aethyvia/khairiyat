package app.khairiyat.core.ask

import app.khairiyat.core.mode.ModeController
import app.khairiyat.core.mode.Plugin
import app.khairiyat.core.mode.QuotaExceededException
import app.khairiyat.core.mode.QuotaGuard
import app.khairiyat.core.model.Fix
import app.khairiyat.core.model.Person
import app.khairiyat.core.sms.SmsProtocol
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.ProducerScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.produceIn
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Duration
import java.time.Instant

/** The live-map side, backed by Firebase on Android. */
interface LiveChannel {
    /** Asks [person]'s phone to share live. Returns a session id. May throw [QuotaExceededException] or [TooSoonException]. */
    suspend fun requestLive(person: Person): String

    /** Positions as they arrive. Ends when the session ends. May fail with [QuotaExceededException]. */
    fun updates(person: Person, sessionId: String): Flow<LiveUpdate>

    /** The asker stopped watching. */
    suspend fun stopLive(person: Person, sessionId: String)
}

/** This phone started a live session less than a minute ago (the anti-spam rule). */
class TooSoonException : Exception("Live map started a moment ago")

sealed interface LiveUpdate {
    data class Position(val fix: Fix, val placeName: String?, val endsAt: Instant) : LiveUpdate
    data class Paused(val backAt: String) : LiveUpdate
    /** Their phone could not keep sharing live (for example its own limit was hit) and texted instead. */
    data object MovedToTexts : LiveUpdate
    data object Ended : LiveUpdate
}

/** The SMS side. Always available. */
interface TextChannel {
    /** Sends "Location 4821" worded in this phone's own language, so the answer comes back in it. */
    suspend fun sendRequest(person: Person, code: String)

    /** Every Khairiyat text that arrives from [person]'s number. A hot stream. */
    fun replies(person: Person): Flow<SmsProtocol.Reply>
}

enum class Via { LIVE, TEXT }

enum class FallbackReason {
    /** The free allowance ran out, before or during the ask. */
    LIMIT_REACHED,
    /** A live session was started less than a minute ago. */
    TOO_SOON,
    /** Their phone did not answer over the internet in time. */
    NO_LIVE_ANSWER,
    /** Live updates stopped arriving. */
    LIVE_WENT_QUIET,
    /** Their phone switched to texts by itself. */
    THEY_MOVED_TO_TEXTS,
    LIVE_ERROR,
}

sealed interface AskEvent {
    data class Asking(val via: Via, val at: Instant) : AskEvent
    /** Shown as a small line, not an error: "Live map is paused, asking by text instead". */
    data class SwitchedToTexts(val reason: FallbackReason) : AskEvent
    data class Live(val fix: Fix, val placeName: String?, val endsAt: Instant) : AskEvent
    data class TextReply(val reply: SmsProtocol.Reply, val receivedAt: Instant) : AskEvent
    data class Paused(val backAt: String?) : AskEvent
    data object NoReply : AskEvent
    data object LiveEnded : AskEvent
}

data class AskTimings(
    /** How long to wait for the first live position before also texting. */
    val firstLiveAnswer: Duration = Duration.ofSeconds(40),
    /** A live session with no update for this long is treated as gone quiet. A still phone updates every 2 minutes. */
    val liveQuiet: Duration = Duration.ofMinutes(4),
    /** "No reply after 5 minutes". */
    val textReply: Duration = Duration.ofMinutes(5),
)

/**
 * One "Where's Mum?" press, from start to end.
 *
 * In live mode it asks over the internet and shows the map. If the allowance is already used up,
 * runs out part-way, or Mum's phone does not answer, it texts "Location 4821" instead, with no
 * action from the user. The screen only learns that the answer will come as a text.
 */
class AskCoordinator(
    private val mode: ModeController,
    private val quota: QuotaGuard,
    private val live: LiveChannel,
    private val texts: TextChannel,
    private val now: () -> Instant,
    private val timings: AskTimings = AskTimings(),
) {
    fun ask(person: Person, familyCode: String): Flow<AskEvent> = channelFlow {
        val canGoLive = mode.state.value.isLive && person.liveMemberId != null
        if (canGoLive && !quota.canSpend(Plugin.LIVE_SYNC, LIVE_SESSION_COST)) {
            // About to run out: don't start a session that can't finish.
            send(AskEvent.Asking(Via.TEXT, now()))
            send(AskEvent.SwitchedToTexts(FallbackReason.LIMIT_REACHED))
        } else if (canGoLive) {
            send(AskEvent.Asking(Via.LIVE, now()))
            val fallback = runLive(person) ?: return@channelFlow
            send(AskEvent.SwitchedToTexts(fallback))
        } else {
            send(AskEvent.Asking(Via.TEXT, now()))
        }
        runTexts(person, familyCode)
    }

    /** Null when the live session finished normally; otherwise why texts should take over. */
    private suspend fun ProducerScope<AskEvent>.runLive(person: Person): FallbackReason? {
        val session = try {
            live.requestLive(person)
        } catch (e: QuotaExceededException) {
            quota.markExhausted(e.plugin)
            return FallbackReason.LIMIT_REACHED
        } catch (e: TooSoonException) {
            return FallbackReason.TOO_SOON
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return FallbackReason.LIVE_ERROR
        }
        quota.recordSpend(Plugin.LIVE_SYNC, LIVE_SESSION_COST)

        return try {
            coroutineScope {
                // flow { } so that even a failure while setting up the stream ends in the fallback.
                val updates = flow { emitAll(live.updates(person, session)) }
                    .map { Result.success(it) }
                    .catch { emit(Result.failure(it)) }
                    .produceIn(this)
                var heard = false
                var result: FallbackReason? = null
                while (true) {
                    val wait = if (heard) timings.liveQuiet else timings.firstLiveAnswer
                    val next = withTimeoutOrNull(wait.toMillis()) { updates.receiveCatching() }
                    if (next == null) {
                        result = if (heard) FallbackReason.LIVE_WENT_QUIET else FallbackReason.NO_LIVE_ANSWER
                        break
                    }
                    if (next.isClosed) { send(AskEvent.LiveEnded); break }
                    val item = next.getOrThrow()
                    val err = item.exceptionOrNull()
                    if (err != null) {
                        if (err is CancellationException) throw err
                        result = if (err is QuotaExceededException) {
                            quota.markExhausted(err.plugin)
                            FallbackReason.LIMIT_REACHED
                        } else FallbackReason.LIVE_ERROR
                        break
                    }
                    when (val update = item.getOrThrow()) {
                        is LiveUpdate.Position -> { heard = true; send(AskEvent.Live(update.fix, update.placeName, update.endsAt)) }
                        is LiveUpdate.Paused -> { send(AskEvent.Paused(update.backAt)); break }
                        LiveUpdate.MovedToTexts -> { result = FallbackReason.THEY_MOVED_TO_TEXTS; break }
                        LiveUpdate.Ended -> { send(AskEvent.LiveEnded); break }
                    }
                }
                updates.cancel()
                result
            }
        } finally {
            withContext(NonCancellable) { runCatching { live.stopLive(person, session) } }
        }
    }

    private suspend fun ProducerScope<AskEvent>.runTexts(person: Person, code: String) = coroutineScope {
        // Listen before sending, so a quick reply is not missed.
        val reply = async(start = CoroutineStart.UNDISPATCHED) {
            withTimeoutOrNull(timings.textReply.toMillis()) {
                texts.replies(person).first { it.kind in ANSWERS }
            }
        }
        texts.sendRequest(person, code)
        val r = reply.await()
        when {
            r == null -> send(AskEvent.NoReply)
            r.kind == SmsProtocol.Kind.PAUSED -> send(AskEvent.Paused(r.backAt))
            else -> send(AskEvent.TextReply(r, now()))
        }
    }

    companion object {
        /**
         * What a typical session costs, booked against the shared count when it starts: about 30
         * position writes (update by movement), the request, the stop and the "still watching" marks.
         * A session always moving costs up to 70; the 5% margin under the free limit absorbs those.
         */
        const val LIVE_SESSION_COST = 35L
        private val ANSWERS = setOf(
            SmsProtocol.Kind.HERE, SmsProtocol.Kind.LAST_KNOWN, SmsProtocol.Kind.PAUSED,
        )
    }
}
