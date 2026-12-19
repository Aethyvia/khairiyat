package app.khairiyat

import app.khairiyat.billing.Support
import android.app.Application
import android.content.Context
import app.khairiyat.core.ask.AskCoordinator
import app.khairiyat.core.ask.LiveChannel
import app.khairiyat.core.ask.LiveUpdate
import app.khairiyat.core.mode.ModeController
import app.khairiyat.core.mode.Plan
import app.khairiyat.core.mode.QuotaGuard
import app.khairiyat.core.model.Person
import app.khairiyat.core.model.Phones
import app.khairiyat.core.respond.LiveResponder
import app.khairiyat.core.respond.PlaceNaming
import app.khairiyat.core.respond.ResponderSettings
import app.khairiyat.core.respond.TextResponder
import app.khairiyat.core.sms.SmsProtocol
import app.khairiyat.data.HelpCall
import app.khairiyat.data.Inbox
import app.khairiyat.data.LastHeard
import app.khairiyat.data.PrefsQuotaStore
import app.khairiyat.data.SettingsRepository
import app.khairiyat.live.FirebaseLive
import app.khairiyat.live.GoogleStreetNames
import app.khairiyat.live.LiveUnavailableException
import app.khairiyat.location.AndroidLocationSource
import app.khairiyat.location.Connectivity
import app.khairiyat.notify.Notifications
import app.khairiyat.sms.AndroidTextChannel
import app.khairiyat.sms.SmsSender
import app.khairiyat.widget.Widgets
import app.khairiyat.work.DailyCheckWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

class KhairiyatApp : Application() {
    lateinit var graph: AppGraph
        private set

    override fun onCreate() {
        super.onCreate()
        runCatching { AppCheckSetup.install(this) }
        graph = AppGraph(this)
        Notifications.createChannels(this)
        DailyCheckWorker.schedule(this)
    }
}

val Context.graph: AppGraph get() = (applicationContext as KhairiyatApp).graph

/** Builds every part of the app once and connects them. */
class AppGraph(private val app: Application) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val now: () -> Instant = Instant::now
    val zone: ZoneId get() = ZoneId.systemDefault()

    val settings = SettingsRepository(app, scope)
    val inbox = Inbox(app)
    val connectivity = Connectivity(app)
    val location = AndroidLocationSource(app)
    val smsSender = SmsSender(app) { settings.flow.value.simId }
    /** Requests go out in this phone's own language, so the answer comes back in it. */
    val texts = AndroidTextChannel(smsSender, inbox) { settings.flow.value.replyLanguage }

    val quota = QuotaGuard(PrefsQuotaStore(app), now)

    // ---- The switch ------------------------------------------------------------------------

    private val plan = settings.flow.map {
        if (BuildConfig.HAS_FIREBASE) it.plan else Plan.TEXTS_ONLY
    }.stateIn(scope, SharingStarted.Eagerly, Plan.TEXTS_ONLY)
    private val linked = settings.flow.map { it.linked }.stateIn(scope, SharingStarted.Eagerly, false)

    /** Live or texts, right now. Every screen and service reads this; nobody has to switch by hand. */
    val mode = ModeController(quota, plan, linked, connectivity.online, scope, now)

    /** Small timings that must survive a restart: the help time and the last live start. */
    private val timings = app.getSharedPreferences("timings", android.content.Context.MODE_PRIVATE)

    val support by lazy { Support(app) }

    val firebase: FirebaseLive? = if (BuildConfig.HAS_FIREBASE) FirebaseLive(quota, timings) else null

    private val liveChannel: LiveChannel = firebase?.channel { p -> p.familyId ?: settings.flow.value.familyId } ?: NoLive
    val naming = PlaceNaming(mode, quota, GoogleStreetNames(app, BuildConfig.MAPS_API_KEY).takeIf { BuildConfig.MAPS_API_KEY.isNotBlank() })

    val asker = AskCoordinator(mode, quota, liveChannel, texts, now)

    /** When "Come and get me" was last sent from this phone. Kept across restarts. */
    var helpAt: java.time.Instant?
        get() = timings.getLong("helpAt", 0L).takeIf { it > 0 }?.let(java.time.Instant::ofEpochMilli)
        set(v) { timings.edit().putLong("helpAt", v?.toEpochMilli() ?: 0L).apply() }

    suspend fun responderSettings(): ResponderSettings {
        val s = settings.current()
        return ResponderSettings(s.myName, s.people, s.familyCode, s.places, s.pausedUntil, s.replyLanguage, zone, matchAsker = s.matchAsker, helpAt = helpAt)
    }

    val textResponder = TextResponder(::responderSettings, location, naming, now)

    val liveResponder: LiveResponder? = firebase?.let { fb ->
        LiveResponder(
            settings = ::responderSettings,
            uplink = fb.uplink { settings.flow.value.familyId },
            location = location, naming = naming, quota = quota, textResponder = textResponder,
            sendText = { p, body -> smsSender.send(p.phone, body, tag = "reply:${p.id}") },
            now = now,
        )
    }

    init {
        // Tell the people this phone shares with when it moves between live and texts.
        // Only a change is shown, never a steady state.
        mode.state.map { it.mode }.distinctUntilChanged().drop(1)
            .onEach { Notifications.modeChanged(app, mode.state.value); Widgets.refresh(app) }
            .launchIn(scope)
        // Keep the shared allowance count fresh while live.
        scope.launch {
            if (mode.state.value.isLive) runCatching { firebase?.refreshSharedUsage() }
            runCatching { firebase?.cleanUp(settings.current().families) }
        }
    }

    /** A Khairiyat text arrived (a reply, a help call, "I'm coming" and so on). */
    fun onKhairiyatText(from: String, reply: SmsProtocol.Reply) {
        inbox.onText(from, reply)
        scope.launch {
            val s = settings.current()
            val person = s.people.firstOrNull { Phones.same(it.phone, from) } ?: return@launch
            val t = now()
            when (reply.kind) {
                SmsProtocol.Kind.HELP -> {
                    inbox.raiseHelp(HelpCall(person.id, reply, t))
                    Notifications.helpAlarm(app, person, reply)
                }
                SmsProtocol.Kind.COMING -> {
                    inbox.markComing(person.id, t)
                    Notifications.someoneComing(app, person)
                }
                SmsProtocol.Kind.MISTAKE -> {
                    inbox.raiseHelp(null)
                    Notifications.cancelHelp(app)
                }
                else -> Unit
            }
            if (reply.kind != SmsProtocol.Kind.COMING && reply.kind != SmsProtocol.Kind.MISTAKE) {
                inbox.record(LastHeard(person.id, reply.kind, reply.placeName, reply.at, reply.accuracyM, reply.batteryPct, t, reply.backAt))
                if (reply.kind == SmsProtocol.Kind.REACHED || reply.kind == SmsProtocol.Kind.LOW_BATTERY) {
                    Notifications.update(app, person, reply)
                }
                Widgets.refresh(app)
            }
        }
    }

    fun person(id: String): Person? = settings.flow.value.people.firstOrNull { it.id == id }
}

/** Stands in for Firebase when the app is built without google-services.json: always texts. */
private object NoLive : LiveChannel {
    override suspend fun requestLive(person: Person): String = throw LiveUnavailableException("Built without Firebase")
    override fun updates(person: Person, sessionId: String): Flow<LiveUpdate> = throw LiveUnavailableException("Built without Firebase")
    override suspend fun stopLive(person: Person, sessionId: String) = Unit
}
