package app.khairiyat.core.respond

import app.khairiyat.core.geo.Geo
import app.khairiyat.core.mode.ModeController
import app.khairiyat.core.mode.Plugin
import app.khairiyat.core.mode.QuotaExceededException
import app.khairiyat.core.mode.QuotaGuard
import app.khairiyat.core.model.Fix
import app.khairiyat.core.model.LatLng
import app.khairiyat.core.model.Person
import app.khairiyat.core.model.Phones
import app.khairiyat.core.model.ReplyLanguage
import app.khairiyat.core.model.SavedPlace
import app.khairiyat.core.sms.SmsProtocol
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

interface LocationSource {
    /** A new reading, or null if none came within [timeout] (indoors, GPS off). */
    suspend fun current(timeout: Duration): Fix?
    /** The last reading the phone knows, however old. */
    suspend fun lastKnown(): Fix?
    /** The phone's location switch is on. When off, no new reading can come. */
    fun enabled(): Boolean = true
}

/** Google place names ("Near Liberty Market"). May throw [QuotaExceededException]. */
interface RemotePlaceNamer {
    suspend fun nameFor(at: LatLng): String?
}

/** Settings on the answering phone, read fresh for each request. */
data class ResponderSettings(
    val myName: String,
    val people: List<Person>,
    val familyCode: String,
    val places: List<SavedPlace>,
    val pausedUntil: Instant?,
    val replyLanguage: ReplyLanguage,
    val zone: ZoneId,
    /** "warns after 3 asks in an hour" */
    val warnAfterAsksPerHour: Int = 3,
    /** Reply in each asker's own language (from their request). Off: always [replyLanguage]. */
    val matchAsker: Boolean = true,
    /** When this phone last sent "Come and get me". Live sharing goes faster for a while after. */
    val helpAt: Instant? = null,
) {
    /** The language to write to [p] in, for texts they did not ask for (Help, I've reached...). */
    fun languageFor(p: Person): ReplyLanguage = if (matchAsker) p.language ?: replyLanguage else replyLanguage
}

/**
 * Names a place: saved places first ("Home"), then Google's street name while that allowance
 * lasts, then nothing (the asker's phone shows distance and compass direction instead).
 */
class PlaceNaming(
    private val mode: ModeController,
    private val quota: QuotaGuard,
    private val remote: RemotePlaceNamer?,
) {
    suspend fun name(at: LatLng, places: List<SavedPlace>, allowRemote: Boolean = true): String? {
        Geo.matchPlace(at, places)?.let { return it.name }
        if (!allowRemote || remote == null || !mode.state.value.placeNamesOn) return null
        if (!quota.canSpend(Plugin.PLACE_NAMES, 1)) return null
        return try {
            quota.recordSpend(Plugin.PLACE_NAMES, 1)
            remote.nameFor(at)
        } catch (e: QuotaExceededException) {
            quota.markExhausted(e.plugin)
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }
}

sealed interface TextDecision {
    /** Not someone on the list, or wrong code: say nothing. */
    data object Ignore : TextDecision
    /** [learned] is set when the asker's language is new or changed, so the app can remember it. */
    data class Reply(val to: Person, val body: String, val tooManyAsks: Boolean, val learned: ReplyLanguage? = null) : TextDecision
}

/**
 * Answers "Location 4821" texts on Mum's phone. Works the same in both modes:
 * texts are the part that is always free.
 */
class TextResponder(
    private val settings: suspend () -> ResponderSettings,
    private val location: LocationSource,
    private val naming: PlaceNaming,
    private val now: () -> Instant,
    private val gpsWait: Duration = Duration.ofSeconds(45),
) {
    private val asks = mutableMapOf<String, MutableList<Instant>>()

    suspend fun onText(fromNumber: String, body: String): TextDecision {
        val code = SmsProtocol.requestCode(body) ?: return TextDecision.Ignore
        val s = settings()
        if (code != s.familyCode) return TextDecision.Ignore
        val person = s.people.firstOrNull { it.canAsk && Phones.same(it.phone, fromNumber) } ?: return TextDecision.Ignore
        val tooMany = countAsk(person, s.warnAfterAsksPerHour)
        val asked = SmsProtocol.requestLanguage(body)
        val lang = if (s.matchAsker) asked ?: person.language ?: s.replyLanguage else s.replyLanguage
        val learned = asked?.takeIf { it != person.language }
        return TextDecision.Reply(person, answer(s, lang), tooMany, learned)
    }

    /** The reply text for right now. Also used by the live side when it has to fall back. */
    suspend fun answer(settings: ResponderSettings, lang: ReplyLanguage = settings.replyLanguage): String {
        val s = settings.copy(replyLanguage = lang)
        val t = now()
        val paused = s.pausedUntil
        if (paused != null && t.isBefore(paused)) {
            return SmsProtocol.paused(s.replyLanguage, SmsProtocol.clock(paused, s.zone))
        }
        val off = !location.enabled()
        // Off: don't wait 45 seconds for a reading that can't come.
        val fix = if (off) null else location.current(gpsWait)
        if (fix != null) {
            val name = naming.name(fix.at, s.places)
            return SmsProtocol.here(s.replyLanguage, name, SmsProtocol.clock(fix.time, s.zone), fix.batteryPct, fix.at, fix.accuracyM)
        }
        val last = location.lastKnown() ?: return SmsProtocol.noPlace(s.replyLanguage, off)
        val name = naming.name(last.at, s.places)
        return SmsProtocol.lastKnown(s.replyLanguage, name, SmsProtocol.clock(last.time, s.zone), last.batteryPct, last.at, last.accuracyM, off)
    }

    @Synchronized
    private fun countAsk(p: Person, limit: Int): Boolean {
        val t = now()
        val list = asks.getOrPut(p.id) { mutableListOf() }
        list.removeAll { Duration.between(it, t) > Duration.ofHours(1) }
        list += t
        return list.size > limit
    }
}

/** The internet side on Mum's phone, backed by Firebase on Android. */
interface LiveUplink {
    suspend fun publish(sessionId: String, fix: Fix, placeName: String?, endsAt: Instant)
    suspend fun publishPaused(sessionId: String, backAt: String)
    /** Tells the asker this phone moved to texts. Best effort: it may itself fail at the limit. */
    suspend fun publishMovedToTexts(sessionId: String)
    suspend fun isStopped(sessionId: String): Boolean
    suspend fun end(sessionId: String)
}

data class LiveRequest(val sessionId: String, val fromMemberId: String)

enum class LiveOutcome { FINISHED, STOPPED_BY_ASKER, PAUSED, IGNORED, MOVED_TO_TEXTS }

/**
 * Shares live for 30 minutes when someone on the list asks over the internet.
 *
 * If Firebase refuses a write because the allowance is used up, it marks the plugin as
 * exhausted (so this phone stops trying until the reset), and sends the same answer by text,
 * so the asker still gets it.
 */
class LiveResponder(
    private val settings: suspend () -> ResponderSettings,
    private val uplink: LiveUplink,
    private val location: LocationSource,
    private val naming: PlaceNaming,
    private val quota: QuotaGuard,
    private val textResponder: TextResponder,
    private val sendText: suspend (Person, String) -> Unit,
    private val now: () -> Instant,
    /** How often to check the position while sharing. An update is sent only if due (see below). */
    private val checkEvery: Duration = Duration.ofSeconds(30),
    /** Moved at least this far since the last update: send one. */
    private val movedM: Double = 25.0,
    /** Not moved: still send one this often, so the asker sees "updated just now". */
    private val stillEvery: Duration = Duration.ofMinutes(2),
    /** For this long after "Come and get me", send every [helpEvery] whatever happens. */
    private val helpFor: Duration = Duration.ofMinutes(30),
    private val helpEvery: Duration = Duration.ofSeconds(20),
    private val length: Duration = Duration.ofMinutes(30),
    /** Look the street name up again only after moving this far, to save the monthly allowance. */
    private val renameAfterM: Double = 200.0,
) {
    suspend fun serve(req: LiveRequest): LiveOutcome {
        val s = settings()
        val asker = s.people.firstOrNull { it.canAsk && it.liveMemberId == req.fromMemberId } ?: return LiveOutcome.IGNORED
        val endsAt = now().plus(length)
        var lastNamedAt: LatLng? = null
        var name: String? = null
        try {
            val paused = s.pausedUntil
            if (paused != null && now().isBefore(paused)) {
                uplink.publishPaused(req.sessionId, SmsProtocol.clock(paused, s.zone))
                return LiveOutcome.PAUSED
            }
            if (!location.enabled()) {
                // Nothing to show live: tell the asker by text now, rather than leave them waiting.
                runCatching { uplink.publishMovedToTexts(req.sessionId) }
                sendText(asker, textResponder.answer(s, s.languageFor(asker)))
                return LiveOutcome.MOVED_TO_TEXTS
            }
            var sentAt: LatLng? = null
            var sentTime: Instant? = null
            while (now().isBefore(endsAt)) {
                if (uplink.isStopped(req.sessionId)) return LiveOutcome.STOPPED_BY_ASKER
                val help = settings().helpAt?.let { now().isBefore(it.plus(helpFor)) } == true
                val tick = if (help) helpEvery else checkEvery
                val fix = location.current(tick) ?: location.lastKnown()?.copy(fresh = false)
                val due = fix != null && (help || sentAt == null || sentTime == null ||
                    Geo.distanceM(sentAt, fix.at) >= movedM || !now().isBefore(sentTime.plus(stillEvery)))
                if (fix != null && due) {
                    if (lastNamedAt == null || Geo.distanceM(lastNamedAt, fix.at) > renameAfterM) {
                        name = naming.name(fix.at, s.places)
                        lastNamedAt = fix.at
                    }
                    uplink.publish(req.sessionId, fix, name, endsAt)
                    quota.recordSpend(Plugin.LIVE_SYNC, 1)
                    sentAt = fix.at
                    sentTime = now()
                }
                delay(tick.toMillis())
            }
            uplink.end(req.sessionId)
            return LiveOutcome.FINISHED
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The allowance ran out, or the internet went: either way the asker gets a text.
            if (e is QuotaExceededException) quota.markExhausted(e.plugin)
            runCatching { uplink.publishMovedToTexts(req.sessionId) }
            val s2 = settings()
            sendText(asker, textResponder.answer(s2, s2.languageFor(asker)))
            return LiveOutcome.MOVED_TO_TEXTS
        }
    }
}
