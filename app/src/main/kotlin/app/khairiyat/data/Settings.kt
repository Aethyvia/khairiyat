package app.khairiyat.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.khairiyat.core.mode.Plan
import app.khairiyat.core.model.LatLng
import app.khairiyat.core.model.Person
import app.khairiyat.core.model.ReplyLanguage
import app.khairiyat.core.model.SavedPlace
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import kotlin.random.Random

enum class Role { FIND, SHARE, BOTH;
    val asks get() = this != SHARE
    val shares get() = this != FIND
}

data class Accessibility(
    val textSize: Int = 2,          // 0 small, 1 medium, 2 large
    val highContrast: Boolean = false,
    val bold: Boolean = true,
    val listenButton: Boolean = true,
    val sayAlerts: Boolean = true,
    val flash: Boolean = false,
    val holdToPress: Int = 1,       // 0 off, 1 = 1 sec, 2 = 2 sec
    val vibrate: Boolean = true,
    val simpleHome: Boolean = false,
    /** Family asking or a help alert takes the phone off silent and Do Not Disturb. */
    val ringOnSilent: Boolean = true,
)

data class AppSettings(
    val setupDone: Boolean = false,
    val language: String = "en",            // en, ur, ur-Latn
    val role: Role = Role.SHARE,
    val myName: String = "",
    val plan: Plan = Plan.LIVE_UNTIL_LIMIT,
    /** Who can ask this phone (Mum's side), or whom this phone asks (your side). */
    val people: List<Person> = emptyList(),
    val familyCode: String = "%04d".format(Random.nextInt(1000, 10000)),
    val places: List<SavedPlace> = emptyList(),
    val tellOnArrive: Boolean = true,
    val pausedUntil: Instant? = null,
    /** The language this phone writes texts in: its requests, and replies to people not yet heard from. */
    val replyLanguage: ReplyLanguage = ReplyLanguage.ENGLISH, // matches the default screens; the language page sets both
    /** Answer each person in the language their own phone asked in (a son in English, Dadi in Urdu). */
    val matchAsker: Boolean = true,
    /** Subscription id of the SIM to text from, or -1 for the phone's default. */
    val simId: Int = -1,
    val lowBatteryAt: Int = 10,
    val dailyCheck: Boolean = true,
    val familyId: String? = null,
    val access: Accessibility = Accessibility(),
) {
    /** This phone's own live family (for those who find it) and the families of people it finds. */
    val families get() = (listOfNotNull(familyId) + people.mapNotNull { it.familyId }).distinct()
    val linked get() = families.isNotEmpty()
    /** Who can find you. */
    val helpers get() = people.filter { it.canAsk }
    /** Who you can find. */
    val finds get() = people.filter { it.findable }

    /** The language to write to [p] in: theirs if this phone has heard from them, else this phone's own. */
    fun languageFor(p: Person): ReplyLanguage = if (matchAsker) p.language ?: replyLanguage else replyLanguage

    /** Remembers the language [personId]'s phone writes in. */
    fun withLanguage(personId: String, lang: ReplyLanguage) =
        copy(people = people.map { if (it.id == personId) it.copy(language = lang) else it })
}

/** Takes [id] off one list with [off]; someone on neither list is deleted. */
fun AppSettings.dropFrom(id: String, off: (Person) -> Person) =
    copy(people = people.map { if (it.id == id) off(it) else it }.filter { it.canAsk || it.findable })

private val Context.store by preferencesDataStore("khairiyat")
private val KEY = stringPreferencesKey("settings")

/** Everything set on this phone, saved as one JSON document. Nothing here leaves the phone. */
class SettingsRepository(private val context: Context, scope: CoroutineScope) {
    val flow: StateFlow<AppSettings> = context.store.data
        .map { prefs -> prefs[KEY]?.let(::decode) ?: AppSettings() }
        .stateIn(scope, SharingStarted.Eagerly, AppSettings())

    suspend fun current(): AppSettings = context.store.data.first()[KEY]?.let(::decode) ?: AppSettings()

    suspend fun update(change: (AppSettings) -> AppSettings) {
        context.store.edit { prefs ->
            val now = prefs[KEY]?.let(::decode) ?: AppSettings()
            prefs[KEY] = encode(change(now))
        }
    }

    companion object {
        fun encode(s: AppSettings): String = JSONObject().apply {
            put("setupDone", s.setupDone); put("language", s.language); put("role", s.role.name)
            put("myName", s.myName); put("plan", s.plan.name); put("familyCode", s.familyCode)
            put("tellOnArrive", s.tellOnArrive); put("pausedUntil", s.pausedUntil?.toEpochMilli() ?: 0L)
            put("replyLanguage", s.replyLanguage.name); put("matchAsker", s.matchAsker); put("simId", s.simId)
            put("lowBatteryAt", s.lowBatteryAt); put("dailyCheck", s.dailyCheck)
            put("familyId", s.familyId ?: "")
            put("people", JSONArray().apply {
                s.people.forEach { p ->
                    put(JSONObject().put("id", p.id).put("name", p.name).put("phone", p.phone)
                        .put("canAsk", p.canAsk).put("live", p.liveMemberId ?: "").put("lang", p.language?.name ?: "")
                        .put("findable", p.findable).put("code", p.code ?: "").put("fid", p.familyId ?: ""))
                }
            })
            put("places", JSONArray().apply {
                s.places.forEach { p ->
                    put(JSONObject().put("id", p.id).put("name", p.name).put("lat", p.center.lat)
                        .put("lng", p.center.lng).put("r", p.radiusM))
                }
            })
            val a = s.access
            put("access", JSONObject().put("size", a.textSize).put("contrast", a.highContrast).put("bold", a.bold)
                .put("listen", a.listenButton).put("say", a.sayAlerts).put("flash", a.flash).put("ring", a.ringOnSilent)
                .put("hold", a.holdToPress).put("vibrate", a.vibrate).put("simple", a.simpleHome))
        }.toString()

        fun decode(json: String): AppSettings {
            val o = JSONObject(json)
            val d = AppSettings()
            val a = o.optJSONObject("access")
            val role = runCatching { Role.valueOf(o.getString("role")) }.getOrDefault(d.role)
            return AppSettings(
                setupDone = o.optBoolean("setupDone"),
                language = o.optString("language", d.language),
                role = role,
                myName = o.optString("myName"),
                plan = runCatching { Plan.valueOf(o.getString("plan")) }.getOrDefault(d.plan),
                people = o.optJSONArray("people")?.let { arr ->
                    (0 until arr.length()).map { i ->
                        val p = arr.getJSONObject(i)
                        // Before the two lists, one list meant "can find me" on Mum's side and "I find" on yours.
                        val old = !p.has("findable")
                        Person(p.getString("id"), p.getString("name"), p.getString("phone"),
                            p.optBoolean("canAsk", true) && !(old && role == Role.FIND),
                            p.optString("live").ifEmpty { null },
                            p.optString("lang").let { l -> ReplyLanguage.entries.firstOrNull { it.name == l } },
                            findable = if (old) role.asks else p.getBoolean("findable"),
                            code = p.optString("code").ifEmpty { null }, familyId = p.optString("fid").ifEmpty { null })
                    }.filter { it.canAsk || it.findable }
                } ?: emptyList(),
                familyCode = o.optString("familyCode", d.familyCode),
                places = o.optJSONArray("places")?.let { arr ->
                    (0 until arr.length()).map { i ->
                        val p = arr.getJSONObject(i)
                        SavedPlace(p.getString("id"), p.getString("name"), LatLng(p.getDouble("lat"), p.getDouble("lng")), p.getDouble("r"))
                    }
                } ?: emptyList(),
                tellOnArrive = o.optBoolean("tellOnArrive", true),
                pausedUntil = o.optLong("pausedUntil").takeIf { it > 0 }?.let(Instant::ofEpochMilli),
                replyLanguage = runCatching { ReplyLanguage.valueOf(o.getString("replyLanguage")) }.getOrDefault(d.replyLanguage),
                matchAsker = o.optBoolean("matchAsker", true),
                simId = o.optInt("simId", -1),
                lowBatteryAt = o.optInt("lowBatteryAt", 10),
                dailyCheck = o.optBoolean("dailyCheck", true),
                familyId = o.optString("familyId").ifEmpty { null },
                access = if (a == null) Accessibility() else Accessibility(
                    a.optInt("size", 2), a.optBoolean("contrast"), a.optBoolean("bold", true), a.optBoolean("listen", true),
                    a.optBoolean("say", true), a.optBoolean("flash"), a.optInt("hold", 1), a.optBoolean("vibrate", true),
                    a.optBoolean("simple"), a.optBoolean("ring", true),
                ),
            )
        }
    }
}
