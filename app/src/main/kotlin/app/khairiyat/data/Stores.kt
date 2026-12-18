package app.khairiyat.data

import android.content.Context
import app.khairiyat.core.mode.Plugin
import app.khairiyat.core.mode.QuotaRecord
import app.khairiyat.core.mode.QuotaStore
import app.khairiyat.core.model.LatLng
import app.khairiyat.core.sms.SmsProtocol
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.time.Instant

/** The free-allowance counters, kept across restarts so a phone never forgets it hit the limit. */
class PrefsQuotaStore(context: Context) : QuotaStore {
    private val prefs = context.getSharedPreferences("quota", Context.MODE_PRIVATE)

    override fun load(): Map<Plugin, QuotaRecord> = Plugin.entries.mapNotNull { p ->
        val json = prefs.getString(p.name, null) ?: return@mapNotNull null
        val o = JSONObject(json)
        p to QuotaRecord(
            periodKey = o.getString("period"),
            usedHere = o.optLong("here"),
            usedShared = o.optLong("shared"),
            exhaustedUntil = o.optLong("until").takeIf { it > 0 }?.let(Instant::ofEpochMilli),
        )
    }.toMap()

    override fun save(records: Map<Plugin, QuotaRecord>) {
        val e = prefs.edit()
        records.forEach { (p, r) ->
            e.putString(p.name, JSONObject().put("period", r.periodKey).put("here", r.usedHere)
                .put("shared", r.usedShared).put("until", r.exhaustedUntil?.toEpochMilli() ?: 0L).toString())
        }
        e.apply()
    }
}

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

data class HelpCall(val personId: String, val reply: SmsProtocol.Reply, val receivedAt: Instant)

/**
 * Texts and live positions coming in, for screens to show. Saved, so the home screen still shows
 * "At Nani's house, 6:40 pm" after the phone restarts.
 */
class Inbox(context: Context) {
    private val prefs = context.getSharedPreferences("inbox", Context.MODE_PRIVATE)

    private val _replies = MutableSharedFlow<Pair<String, SmsProtocol.Reply>>(extraBufferCapacity = 16)
    /** Every Khairiyat text, tagged with the sender's number. Hot: [app.khairiyat.core.ask.TextChannel] reads it. */
    val replies: SharedFlow<Pair<String, SmsProtocol.Reply>> = _replies.asSharedFlow()

    private val _last = MutableStateFlow(loadLast())
    val last: StateFlow<Map<String, LastHeard>> = _last.asStateFlow()

    private val _help = MutableStateFlow<HelpCall?>(null)
    val help: StateFlow<HelpCall?> = _help.asStateFlow()

    /** Who said "I'm coming" to this phone's last help call. Person id to time. */
    private val _coming = MutableStateFlow<Map<String, Instant>>(emptyMap())
    val coming: StateFlow<Map<String, Instant>> = _coming.asStateFlow()

    fun onText(fromNumber: String, reply: SmsProtocol.Reply) { _replies.tryEmit(fromNumber to reply) }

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
