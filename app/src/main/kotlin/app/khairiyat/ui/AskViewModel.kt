package app.khairiyat.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.khairiyat.core.ask.AskEvent
import app.khairiyat.core.ask.FallbackReason
import app.khairiyat.core.ask.Via
import app.khairiyat.core.model.Fix
import app.khairiyat.core.model.LatLng
import app.khairiyat.core.model.Person
import app.khairiyat.core.sms.SmsProtocol
import app.khairiyat.data.LastHeard
import app.khairiyat.graph
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant

enum class Phase { ASKING, LIVE, HERE, LAST_KNOWN, PAUSED, NO_REPLY, LIVE_ENDED }

/** Everything the asking screens show. One per ask. */
data class AskUi(
    val person: Person,
    val phase: Phase = Phase.ASKING,
    val via: Via = Via.TEXT,
    val startedAt: Instant = Instant.now(),
    /** Set when live was tried, or meant to be, and texts took over. Shown as a calm line. */
    val switched: FallbackReason? = null,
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
    private val _ui = MutableStateFlow<AskUi?>(null)
    val ui: StateFlow<AskUi?> = _ui.asStateFlow()
    private var job: Job? = null

    fun ask(person: Person) {
        // Asking again while their live map is still open reopens it, at no extra cost.
        val cur = _ui.value
        if (job?.isActive == true && cur?.person?.id == person.id && cur.phase == Phase.LIVE) return
        job?.cancel()
        _ui.value = AskUi(person)
        job = viewModelScope.launch {
            // Your own position, for the compass. From this phone's GPS, not the internet.
            launch {
                val me = g.location.lastKnown() ?: g.location.current(Duration.ofSeconds(20))
                me?.let { f -> _ui.value = _ui.value?.copy(me = f.at) }
            }
            g.asker.ask(person, familyCodeFor(person)).collect { e -> _ui.value = _ui.value?.let { reduce(it, e) } }
        }
    }

    /** "Stop watching": ends the live session early. */
    fun stop() {
        job?.cancel()
        _ui.value = _ui.value?.copy(phase = Phase.LIVE_ENDED)
    }

    private fun familyCodeFor(p: Person) = g.settings.flow.value.familyCode

    private fun reduce(s: AskUi, e: AskEvent): AskUi = when (e) {
        is AskEvent.Asking -> s.copy(via = e.via, startedAt = e.at)
        is AskEvent.SwitchedToTexts -> s.copy(via = Via.TEXT, switched = e.reason, phase = Phase.ASKING)
        is AskEvent.Live -> {
            g.inbox.record(LastHeard(s.person.id, SmsProtocol.Kind.HERE, e.placeName, e.fix.at, e.fix.accuracyM, e.fix.batteryPct, e.fix.time, viaLive = true))
            s.copy(phase = Phase.LIVE, fix = e.fix, placeName = e.placeName, liveEndsAt = e.endsAt)
        }
        is AskEvent.TextReply -> {
            val r = e.reply
            val fix = r.at?.let { Fix(it, r.accuracyM ?: 50f, e.receivedAt, r.batteryPct, r.kind == SmsProtocol.Kind.HERE) }
            s.copy(phase = if (r.kind == SmsProtocol.Kind.LAST_KNOWN) Phase.LAST_KNOWN else Phase.HERE,
                fix = fix, placeName = r.placeName, reply = r, repliedAt = e.receivedAt)
        }
        is AskEvent.Paused -> s.copy(phase = Phase.PAUSED, backAt = e.backAt)
        AskEvent.NoReply -> s.copy(phase = Phase.NO_REPLY)
        AskEvent.LiveEnded -> s.copy(phase = Phase.LIVE_ENDED)
    }
}
