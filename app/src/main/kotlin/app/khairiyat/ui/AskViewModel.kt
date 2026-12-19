package app.khairiyat.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.khairiyat.core.ask.AskEvent
import app.khairiyat.core.geo.Geo
import app.khairiyat.core.model.Fix
import app.khairiyat.core.model.LatLng
import app.khairiyat.core.model.Person
import app.khairiyat.core.sms.SmsProtocol
import app.khairiyat.data.LastHeard
import app.khairiyat.graph
import app.khairiyat.notify.ActionReceiver
import app.khairiyat.notify.Notifications
import app.khairiyat.sms.Delivery
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant

enum class Phase { ASKING, LIVE, HERE, LAST_KNOWN, PAUSED, NO_REPLY, LIVE_ENDED }

/** Everything the asking screens show. One per person being asked or followed. */
data class AskUi(
    val person: Person,
    val follow: Boolean = false,
    val phase: Phase = Phase.ASKING,
    val startedAt: Instant = Instant.now(),
    val fix: Fix? = null,
    val placeName: String? = null,
    val liveEndsAt: Instant? = null,
    val reply: SmsProtocol.Reply? = null,
    val repliedAt: Instant? = null,
    val backAt: String? = null,
    val me: LatLng? = null,
)

class AskViewModel(app: Application) : AndroidViewModel(app) {
    private val g = app.graph
    /** One ask or follow per person, so following Mum keeps going while you ask Abbu. */
    private val _all = MutableStateFlow<Map<String, AskUi>>(emptyMap())
    val all: StateFlow<Map<String, AskUi>> = _all.asStateFlow()
    private val jobs = mutableMapOf<String, Job>()
    private val namedAt = mutableMapOf<String, LatLng>()

    init {
        viewModelScope.launch { ActionReceiver.stopFollow.collect { stop(it) } }
    }

    private fun edit(id: String, f: (AskUi) -> AskUi) = _all.update { m -> m[id]?.let { m + (id to f(it)) } ?: m }

    /** [follow]: keep getting their position for 30 minutes after the reply. */
    fun ask(person: Person, follow: Boolean) {
        val id = person.id
        jobs[id]?.cancel()
        namedAt.remove(id)
        g.smsSender.forget("ask:$id")
        _all.update { it + (id to AskUi(person, follow)) }
        val c = getApplication<Application>()
        Notifications.followEnded(c, person)
        Notifications.asking(c, person, delivered = false)
        jobs[id] = viewModelScope.launch {
            launch {
                val d = g.smsSender.status.first { it["ask:$id"] == Delivery.DELIVERED || it["ask:$id"] == Delivery.FAILED }["ask:$id"]
                if (d == Delivery.DELIVERED) Notifications.asking(c, person, delivered = true) else Notifications.askEnded(c, person)
            }
            // Your own position, for distance and direction. Kept fresh while following (driving to them).
            launch {
                while (true) {
                    val me = g.location.current(Duration.ofSeconds(20)) ?: g.location.lastKnown()
                    me?.let { f -> edit(id) { it.copy(me = f.at) }; _all.value[id]?.let(::postFollowing) }
                    if (_all.value[id]?.follow != true) break
                    delay(30_000)
                }
            }
            g.asker.ask(g.person(id) ?: person, follow).collect { e -> edit(id) { reduce(it, e) } }
        }
    }

    /** "Stop following": ends early; their phone is told to stop sending. */
    fun stop(personId: String) {
        jobs.remove(personId)?.cancel()
        edit(personId) { it.copy(phase = Phase.LIVE_ENDED) }
        _all.value[personId]?.let { Notifications.followEnded(getApplication(), it.person) }
    }

    /** Silent updates carry no street name: this phone looks it up, free, when they have moved. */
    private fun nameIfMoved(id: String, at: LatLng) {
        val last = namedAt[id]
        if (last != null && Geo.distanceM(last, at) < 100) return
        namedAt[id] = at
        viewModelScope.launch {
            val name = g.naming.name(at, g.settings.current().places)
            edit(id) { if (it.fix?.at == at) it.copy(placeName = name) else it }
        }
    }

    /** The following notification, kept up to date with their place and your own. */
    private fun postFollowing(u: AskUi) {
        val fix = u.fix ?: return
        val ends = u.liveEndsAt ?: return
        if (u.phase == Phase.LIVE) Notifications.following(getApplication(), u.person, fix.at, u.placeName, u.me, fix.time, ends, Duration.ofMinutes(30))
    }

    private fun reduce(s: AskUi, e: AskEvent): AskUi = when (e) {
        is AskEvent.Asking -> s.copy(startedAt = e.at)
        is AskEvent.Live -> {
            g.inbox.record(LastHeard(s.person.id, SmsProtocol.Kind.HERE, null, e.fix.at, e.fix.accuracyM, e.fix.batteryPct, e.fix.time, viaLive = true))
            if (s.phase == Phase.LIVE) nameIfMoved(s.person.id, e.fix.at) else namedAt[s.person.id] = e.fix.at
            s.copy(phase = Phase.LIVE, fix = e.fix, liveEndsAt = e.endsAt).also(::postFollowing)
        }
        is AskEvent.TextReply -> {
            val r = e.reply
            val fix = r.at?.let { Fix(it, r.accuracyM ?: 50f, e.receivedAt, r.batteryPct, r.kind == SmsProtocol.Kind.HERE) }
            s.copy(phase = if (r.kind == SmsProtocol.Kind.LAST_KNOWN) Phase.LAST_KNOWN else Phase.HERE,
                fix = fix, placeName = r.placeName, reply = r, repliedAt = e.receivedAt)
        }
        is AskEvent.Paused -> s.copy(phase = Phase.PAUSED, backAt = e.backAt)
        AskEvent.NoReply -> { Notifications.askEnded(getApplication(), s.person); s.copy(phase = Phase.NO_REPLY) }
        AskEvent.LiveEnded -> { Notifications.followEnded(getApplication(), s.person); s.copy(phase = Phase.LIVE_ENDED) }
        AskEvent.SilentFailed -> {
            viewModelScope.launch { g.settings.update { st -> st.copy(people = st.people.map { if (it.id == s.person.id) it.copy(silentTexts = false) else it }) } }
            s
        }
    }
}
