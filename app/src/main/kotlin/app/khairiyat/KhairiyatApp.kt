package app.khairiyat

import android.app.Application
import android.content.Context
import app.khairiyat.core.ask.AskCoordinator
import app.khairiyat.core.model.Person
import app.khairiyat.core.model.Phones
import app.khairiyat.core.respond.PlaceNaming
import app.khairiyat.core.respond.ResponderSettings
import app.khairiyat.core.respond.TextResponder
import app.khairiyat.core.sms.Follow
import app.khairiyat.core.sms.SmsProtocol
import app.khairiyat.data.HelpCall
import app.khairiyat.data.Inbox
import app.khairiyat.data.PrefsRateLog
import app.khairiyat.data.LastHeard
import app.khairiyat.data.SettingsRepository
import app.khairiyat.location.AndroidLocationSource
import app.khairiyat.location.AndroidPlaceNamer
import app.khairiyat.notify.Notifications
import app.khairiyat.service.Following
import app.khairiyat.sms.AndroidTextChannel
import app.khairiyat.sms.SmsSender
import app.khairiyat.widget.Widgets
import app.khairiyat.work.DailyCheckWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

class KhairiyatApp : Application() {
    lateinit var graph: AppGraph
        private set

    override fun onCreate() {
        super.onCreate()
        // Before anything reads numbers: "0300..." means this phone's country.
        Phones.home = app.khairiyat.data.Countries.home(this).code
        graph = AppGraph(this)
        Notifications.createChannels(this)
        DailyCheckWorker.schedule(this)
        // Arrival circles and widgets follow the settings; this also re-adds the circles after a restart.
        // While the app runs, the location switch shows and clears "Location is off" at once.
        androidx.core.content.ContextCompat.registerReceiver(this, object : android.content.BroadcastReceiver() {
            override fun onReceive(c: Context, i: android.content.Intent) = Notifications.checkLocation(c)
        }, android.content.IntentFilter(android.location.LocationManager.PROVIDERS_CHANGED_ACTION), androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
        graph.scope.launch {
            graph.settings.flow.collect {
                app.khairiyat.service.Arrivals.register(this@KhairiyatApp)
                Widgets.refresh(this@KhairiyatApp)
                Notifications.checkLocation(this@KhairiyatApp)
            }
        }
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
    val location = AndroidLocationSource(app)
    /** When asks, follows, buttons and texts happened, for the limits. */
    val rateLog = PrefsRateLog(app)
    val smsSender = SmsSender(app, rateLog) { settings.flow.value.simId }
    /** Requests go out in this phone's own language, so the answer comes back in it. */
    val texts = AndroidTextChannel(smsSender, inbox) { settings.flow.value.replyLanguage }


    val naming = PlaceNaming(AndroidPlaceNamer(app))

    val asker = AskCoordinator(texts, now)

    suspend fun responderSettings(): ResponderSettings {
        val s = settings.current()
        return ResponderSettings(s.myName, s.people, s.places, s.pausedUntil, s.replyLanguage, zone, matchAsker = s.matchAsker)
    }

    val textResponder = TextResponder(::responderSettings, location, naming, now, log = rateLog)

    /** A silent follow text arrived: a stop for this phone, or an update for the asking screen. */
    fun onFollowText(from: String, msg: Follow.Msg) {
        if (msg == Follow.Stop) settings.flow.value.people.firstOrNull { Phones.same(it.phone, from) }?.let(Following::stop)
        else {
            inbox.onFollow(from, msg)
            // Silent texts from them get through: no need for normal ones next time.
            if (msg is Follow.Update) scope.launch {
                settings.update { s -> s.copy(people = s.people.map { if (Phones.same(it.phone, from) && it.silentTexts != true) it.copy(silentTexts = true) else it }) }
            }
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
                when (reply.kind) {
                    SmsProtocol.Kind.REACHED, SmsProtocol.Kind.LOW_BATTERY -> Notifications.update(app, person, reply)
                    SmsProtocol.Kind.HERE, SmsProtocol.Kind.LAST_KNOWN -> Notifications.answered(app, person, reply)
                    SmsProtocol.Kind.PAUSED -> Notifications.paused(app, person, reply)
                    else -> Unit
                }
                Widgets.refresh(app)
            }
        }
    }

    fun person(id: String): Person? = settings.flow.value.people.firstOrNull { it.id == id }
}
