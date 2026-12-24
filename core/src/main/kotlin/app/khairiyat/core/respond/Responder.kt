package app.khairiyat.core.respond

import app.khairiyat.core.geo.Geo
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

/** Street or area names ("Liberty Market"), from the phone's own free lookup. */
fun interface PlaceNamer {
    suspend fun nameFor(at: LatLng): String?
}

/** Settings on the answering phone, read fresh for each request. */
data class ResponderSettings(
    val myName: String,
    val people: List<Person>,
    val places: List<SavedPlace>,
    val pausedUntil: Instant?,
    val replyLanguage: ReplyLanguage,
    val zone: ZoneId,
    /** Answers per person per hour; more get one "too many asks" text, then silence. One every 10 minutes. */
    val asksPerHour: Int = 6,
    /** Follows per person per hour, counted apart from asks: each one can be 30 texts. */
    val followsPerHour: Int = 3,
    /** Reply in each asker's own language (from their request). Off: always [replyLanguage]. */
    val matchAsker: Boolean = true,
) {
    /** The language to write to [p] in, for texts they did not ask for (Help, I've reached...). */
    fun languageFor(p: Person): ReplyLanguage = if (matchAsker) p.language ?: replyLanguage else replyLanguage
}

/** When things happened (asks, follows, texts sent), kept so limits hold even if the app is closed in between. */
interface RateLog {
    /** Times [key] happened within [window] before [now], oldest first. */
    fun times(key: String, window: Duration, now: Instant): List<Instant>
    fun add(key: String, at: Instant)

    /** Records [key] and returns true if it happened fewer than [max] times in [window]; otherwise false and records nothing. */
    fun allow(key: String, window: Duration, max: Int, now: Instant): Boolean = synchronized(this) {
        if (times(key, window, now).size >= max) return false
        add(key, now)
        true
    }
}

class MemoryRateLog : RateLog {
    private val log = mutableMapOf<String, MutableList<Instant>>()
    @Synchronized override fun times(key: String, window: Duration, now: Instant) =
        log[key].orEmpty().filter { Duration.between(it, now) < window }
    @Synchronized override fun add(key: String, at: Instant) { log.getOrPut(key) { mutableListOf() } += at }
}

/** Names a place: saved places first ("Home"), then the phone's lookup, else nothing (the asker sees distance and direction). */
class PlaceNaming(private val namer: PlaceNamer?) {
    suspend fun name(at: LatLng, places: List<SavedPlace>, allowLookup: Boolean = true): String? {
        Geo.matchPlace(at, places)?.let { return it.name }
        if (!allowLookup || namer == null) return null
        return try {
            namer.nameFor(at)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }
}

sealed interface TextDecision {
    /** Not someone on the list: say nothing. */
    data object Ignore : TextDecision
    /**
     * [learned] is set when the asker's language is new or changed, so the app can remember it.
     * [follow]: they also asked to be sent updates for a while (see [FollowSharer]); [plain]: as normal texts.
     */
    data class Reply(
        val to: Person, val body: String, val tooManyAsks: Boolean,
        val learned: ReplyLanguage? = null, val follow: Boolean = false, val plain: Boolean = false,
    ) : TextDecision
    /** "Khairiyat: Stop" from someone being sent updates. */
    data class Stop(val from: Person) : TextDecision
}

/** Answers "Khairiyat: Location?" texts on Mum's phone, from people on her list. */
class TextResponder(
    private val settings: suspend () -> ResponderSettings,
    private val location: LocationSource,
    private val naming: PlaceNaming,
    private val now: () -> Instant,
    private val gpsWait: Duration = Duration.ofSeconds(45),
    private val log: RateLog = MemoryRateLog(),
) {

    suspend fun onText(fromNumber: String, body: String): TextDecision {
        val s = settings()
        if (SmsProtocol.isStop(body)) {
            return s.people.firstOrNull { Phones.same(it.phone, fromNumber) }?.let { TextDecision.Stop(it) } ?: TextDecision.Ignore
        }
        if (!SmsProtocol.isRequest(body)) return TextDecision.Ignore
        val person = s.people.firstOrNull { it.canAsk && Phones.same(it.phone, fromNumber) } ?: return TextDecision.Ignore
        val asked = SmsProtocol.requestLanguage(body)
        val lang = if (s.matchAsker) asked ?: person.language ?: s.replyLanguage else s.replyLanguage
        val learned = asked?.takeIf { it != person.language }
        val follow = SmsProtocol.requestFollows(body)
        // Asks and follows have separate limits, so following just after asking is never blocked.
        val key = (if (follow) "follow:" else "ask:") + person.id
        val t = now()
        if (!log.allow(key, HOUR, if (follow) s.followsPerHour else s.asksPerHour, t)) {
            // Over the limit: say so once, with when they can ask again; after that, stay silent.
            if (!log.allow("limit:$key", HOUR, 1, t)) return TextDecision.Ignore
            val again = log.times(key, HOUR, t).first().plus(HOUR)
            return TextDecision.Reply(person, SmsProtocol.tooMany(lang, SmsProtocol.clock(again, s.zone)), tooManyAsks = true, learned)
        }
        return TextDecision.Reply(person, answer(s, lang), false, learned, follow, SmsProtocol.requestPlain(body))
    }

    /** The reply text for right now. */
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

    private companion object { val HOUR: Duration = Duration.ofHours(1) }
}

/**
 * Sends Mum's position to a follower until [FollowSharer.run]'s end time, each send costing
 * one text: about every minute while she moves, every 5 minutes while she stays put (so the
 * follower knows the phone is still on), and nothing in between.
 */
class FollowSharer(
    private val location: LocationSource,
    private val now: () -> Instant,
    private val every: Duration = Duration.ofMinutes(1),
    private val movedM: Double = 50.0,
    private val stillEvery: Duration = Duration.ofMinutes(5),
) {
    /**
     * Returns when [endsAt] passes, [stopped] turns true, or location is switched off (the first
     * reply already said so). [send] gets each position to pass on.
     */
    suspend fun run(endsAt: () -> Instant, stopped: () -> Boolean, send: suspend (Fix) -> Unit) {
        // The reply just gave the position: that counts as the first send.
        var sentAt: LatLng? = location.lastKnown()?.at
        var sentTime: Instant? = now()
        delay(every.toMillis())
        while (now().isBefore(endsAt()) && !stopped()) {
            if (!location.enabled()) return
            val began = now()
            val fix = location.current(every.dividedBy(2)) ?: location.lastKnown()?.copy(fresh = false)
            val due = fix != null && (sentAt == null || sentTime == null ||
                Geo.distanceM(sentAt, fix.at) >= movedM || !now().isBefore(sentTime.plus(stillEvery)))
            if (fix != null && due && !stopped()) {
                send(fix)
                sentAt = fix.at
                sentTime = now()
            }
            val waited = Duration.between(began, now())
            delay(every.minus(waited).toMillis().coerceAtLeast(1_000))
        }
    }
}
