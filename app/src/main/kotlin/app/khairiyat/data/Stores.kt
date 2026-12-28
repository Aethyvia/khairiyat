package app.khairiyat.data

import androidx.core.content.edit
import android.content.Context
import app.khairiyat.core.model.LatLng
import app.khairiyat.core.sms.Follow
import app.khairiyat.core.sms.SmsProtocol
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.time.Instant

/** The latest thing heard from a person, shown on the home screen and widget. */
data class LastHeard(
    val personId: String,
    val kind: SmsProtocol.Kind,
    val placeName: String?,
    val at: LatLng?,
    val accuracyM: Float?,
    val batteryPct: Int?,
    val time: Instant,
    val backAt: String? = null,
    val viaLive: Boolean = false,
)

/** This phone's last answer: who asked, when, and the place they were told. */
data class Asked(val name: String, val time: Instant, val place: String?)

data class HelpCall(val personId: String, val reply: SmsProtocol.Reply, val receivedAt: Instant)

/**
 * Texts and follow updates coming in, for screens to show. Saved, so the home screen still shows
 * "At Nani's house, 6:40 pm" after the phone restarts.
 */
class Inbox(context: Context) {
    private val prefs = context.getSharedPreferences("inbox", Context.MODE_PRIVATE)

    private val _replies = MutableSharedFlow<Pair<String, SmsProtocol.Reply>>(extraBufferCapacity = 16)
    /** Every Khairiyat text, tagged with the sender's number. Hot: [app.khairiyat.core.ask.TextChannel] reads it. */
    val replies: SharedFlow<Pair<String, SmsProtocol.Reply>> = _replies.asSharedFlow()

    private val _follow = MutableSharedFlow<Pair<String, Follow.Msg>>(extraBufferCapacity = 16)
    /** Silent follow updates, tagged with the sender's number. */
    val follow: SharedFlow<Pair<String, Follow.Msg>> = _follow.asSharedFlow()

    private val _last = MutableStateFlow(loadLast())
    val last: StateFlow<Map<String, LastHeard>> = _last.asStateFlow()

    private val _help = MutableStateFlow<HelpCall?>(null)
    val help: StateFlow<HelpCall?> = _help.asStateFlow()

    /** Who said "I'm coming" to this phone's last help call. Person id to time. */
    private val _coming = MutableStateFlow<Map<String, Instant>>(emptyMap())
    val coming: StateFlow<Map<String, Instant>> = _coming.asStateFlow()

    private val _asked = MutableStateFlow(runCatching {
        JSONObject(prefs.getString("asked", null)!!).let { Asked(it.getString("name"), Instant.ofEpochMilli(it.getLong("time")), it.optString("place").ifEmpty { null }) }
    }.getOrNull())
    val asked: StateFlow<Asked?> = _asked.asStateFlow()

    fun noteAsked(a: Asked) {
        _asked.value = a
        prefs.edit { putString("asked", JSONObject().put("name", a.name).put("time", a.time.toEpochMilli()).put("place", a.place ?: "").toString()) }
    }

    fun onText(fromNumber: String, reply: SmsProtocol.Reply) { _replies.tryEmit(fromNumber to reply) }

    fun onFollow(fromNumber: String, msg: Follow.Msg) { _follow.tryEmit(fromNumber to msg) }

    fun record(h: LastHeard) {
        _last.value = _last.value + (h.personId to h)
        prefs.edit().putString("last_" + h.personId, JSONObject().apply {
            put("kind", h.kind.name); put("place", h.placeName ?: ""); h.at?.let { put("lat", it.lat); put("lng", it.lng) }
           ; put("acc", (h.accuracyM ?: -1f).toDouble()); put("bat", h.batteryPct ?: -1)
            put("time", h.time.toEpochMilli()); put("back", h.backAt ?: ""); put("live", h.viaLive)
        }.toString()).apply()
    }

    fun raiseHelp(call: HelpCall?) { _help.value = call }
    fun markComing(personId: String, at: Instant) { _coming.value = _coming.value + (personId to at) }
    fun clearComing() { _coming.value = emptyMap() }

    private fun loadLast(): Map<String, LastHeard> = prefs.all.keys.filter { it.startsWith("last_") }.mapNotNull { k ->
        runCatching {
            val o = JSONObject(prefs.getString(k, null)!!)
            val lat = o.optDouble("lat"); val lng = o.optDouble("lng")
            val id = k.removePrefix("last_")
            id to LastHeard(
                id, SmsProtocol.Kind.valueOf(o.getString("kind")), o.optString("place").ifEmpty { null },
                if (lat.isNaN()) null else LatLng(lat, lng), o.optDouble("acc").toFloat().takeIf { it >= 0 },
                o.optInt("bat").takeIf { it >= 0 }, Instant.ofEpochMilli(o.getLong("time")),
                o.optString("back").ifEmpty { null }, o.optBoolean("live"),
            )
        }.getOrNull()
    }.toMap()
}
