package app.khairiyat.service

import app.khairiyat.notify.Ringer
import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.net.Uri
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import app.khairiyat.core.respond.TextDecision
import app.khairiyat.core.sms.SmsProtocol
import app.khairiyat.graph
import app.khairiyat.notify.Notifications
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices
import kotlinx.coroutines.launch
import java.time.Duration

/**
 * Runs only while answering a text request or while someone follows her, so the "Sharing"
 * notification shows only then. A text wakes it; it stops once the answer is out and no follow is running.
 */
class SharingService : LifecycleService() {
    override fun onCreate() {
        super.onCreate()
        val started = runCatching {
            ServiceCompat.startForeground(
                this, Notifications.SHARING_ID, Notifications.sharing(this, graph.settings.flow.value),
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0,
            )
        }.isSuccess
        if (!started) stopSelf()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        val from = intent?.getStringExtra(EXTRA_FROM)
        val body = intent?.getStringExtra(EXTRA_BODY)
        if (intent?.action != ACTION_TEXT_REQUEST || from == null || body == null) { stopIfIdle(this); return START_NOT_STICKY }
        busy.incrementAndGet()
        // App-wide scope: the answer goes out even if this service is stopped meanwhile.
        graph.scope.launch {
            try { answerText(applicationContext, from, body) } finally { busy.decrementAndGet(); stopIfIdle(applicationContext) }
        }
        return START_NOT_STICKY
    }

    companion object {
        private const val ACTION_TEXT_REQUEST = "app.khairiyat.TEXT_REQUEST"
        private const val EXTRA_FROM = "from"
        private const val EXTRA_BODY = "body"

        private val busy = java.util.concurrent.atomic.AtomicInteger()

        /** Stops once no answer is being sent and nobody is following her. */
        fun stopIfIdle(context: Context) {
            if (busy.get() == 0 && !Following.active()) context.stopService(Intent(context, SharingService::class.java))
        }

        fun handleTextRequest(context: Context, from: String, body: String) {
            val ok = runCatching {
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, SharingService::class.java).setAction(ACTION_TEXT_REQUEST)
                        .putExtra(EXTRA_FROM, from).putExtra(EXTRA_BODY, body),
                )
            }.isSuccess
            // If Android won't start the service right now, answer anyway: a request is never dropped.
            if (!ok) context.graph.scope.launch { answerText(context.applicationContext, from, body) }
        }

        internal suspend fun answerText(c: Context, from: String, body: String) {
            val graph = c.graph
            if (!graph.settings.current().role.shares) return
            when (val d = graph.textResponder.onText(from, body)) {
                TextDecision.Ignore -> Unit
                is TextDecision.Stop -> Following.stop(d.from)
                is TextDecision.Reply -> {
                    Ringer.loud(c) // so she hears them if they call next
                    graph.smsSender.send(d.to.phone, d.body, tag = "reply:${d.to.id}")
                    // Remember their language, so Help and "I've reached" reach them in it too.
                    d.learned?.let { lang -> graph.settings.update { it.withLanguage(d.to.id, lang) } }
                    Notifications.located(c, d.to, SmsProtocol.parse(d.body))
                    SmsProtocol.parse(d.body)?.takeIf { it.kind != SmsProtocol.Kind.PAUSED }?.let {
                        graph.inbox.noteAsked(app.khairiyat.data.Asked(d.to.name, graph.now(), it.placeName))
                    }
                    if (d.tooManyAsks) Notifications.tooManyAsks(c, d.to)
                    val p = SmsProtocol.parse(d.body)
                    // Paused or location off: the reply said so, and there is nothing to follow.
                    if (d.follow && p != null && p.kind != SmsProtocol.Kind.PAUSED && !p.locationOff) Following.start(c, d.to, d.plain)
                }
            }
        }

        fun hasLocation(c: Context) =
            ContextCompat.checkSelfPermission(c, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    }
}

/** After a restart Android forgets arrival circles: starting the app adds them back (see [Arrivals]). */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Unit
}

/** "Tell Noor when I arrive": the circles around saved places. Kept up to date by the app, no service needed. */
object Arrivals {
    @SuppressLint("MissingPermission")
    fun register(c: Context) {
        val s = c.graph.settings.flow.value
        val client = LocationServices.getGeofencingClient(c)
        val pi = PendingIntent.getBroadcast(
            c, 7, Intent(c, GeofenceReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )
        client.removeGeofences(pi)
        if (!s.setupDone || !s.role.shares || !s.tellOnArrive || s.places.isEmpty() || !SharingService.hasLocation(c)) return
        val fences = s.places.take(90).map {
            Geofence.Builder().setRequestId(it.id)
                .setCircularRegion(it.center.lat, it.center.lng, it.radiusM.toFloat().coerceAtLeast(80f))
                .setExpirationDuration(Geofence.NEVER_EXPIRE)
                .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER)
                .setLoiteringDelay(60_000)
                .build()
        }
        runCatching {
            client.addGeofences(
                GeofencingRequest.Builder().setInitialTrigger(0).addGeofences(fences).build(), pi,
            )
        }
    }
}

/** "Tell Noor when I arrive": entering a saved place sends "Pahunch gaye". */
class GeofenceReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val event = GeofencingEvent.fromIntent(intent) ?: return
        if (event.hasError() || event.geofenceTransition != Geofence.GEOFENCE_TRANSITION_ENTER) return
        val placeId = event.triggeringGeofences?.firstOrNull()?.requestId ?: return
        val pending = goAsync()
        context.graph.scope.launch {
            try { MumActions.reached(context, placeId) } finally { pending.finish() }
        }
    }
}

/** What Mum can do, from her home screen, the notification or a widget. */
object MumActions {
    fun reached(context: Context, placeId: String? = null) {
        val g = context.graph
        // Once per 2 minutes, however often it's pressed (button, widget, notification or arriving).
        if (!g.rateLog.allow("reached", Duration.ofMinutes(2), 1, g.now())) return
        g.scope.launch {
            val s = g.settings.current()
            val fix = g.location.current(Duration.ofSeconds(30)) ?: g.location.lastKnown() ?: return@launch
            val name = s.places.firstOrNull { it.id == placeId }?.name ?: g.naming.name(fix.at, s.places)
            s.helpers.forEach {
                val body = SmsProtocol.reached(s.languageFor(it), name, SmsProtocol.clock(fix.time, g.zone), fix.batteryPct, fix.at, fix.accuracyM)
                g.smsSender.send(it.phone, body, tag = "reached:${it.id}")
            }
            Following.stopAll()
        }
    }


    /**
     * "Come and get me", after the 5-second countdown. Texts everyone first, with the best
     * position it can get in 20 seconds, then calls the first person. Works when paused,
     * and never needs the internet.
     */
    fun help(context: Context) {
        val g = context.graph
        // The countdown already guards a slip; this stops a second send within a minute.
        if (!g.rateLog.allow("help", Duration.ofMinutes(1), 1, g.now())) return
        g.inbox.clearComing()
        g.scope.launch {
            val s = g.settings.current()
            val t = g.now()
            val fix = g.location.current(Duration.ofSeconds(20)) ?: g.location.lastKnown()
            val name = fix?.let { g.naming.name(it.at, s.places, allowLookup = false) }
            s.helpers.forEach {
                val body = SmsProtocol.help(
                    s.languageFor(it), s.myName, name, SmsProtocol.clock(fix?.time ?: t, g.zone),
                    fix?.batteryPct, fix?.at, fix?.accuracyM,
                )
                g.smsSender.send(it.phone, body, tag = "help:${it.id}")
            }
            s.helpers.firstOrNull()?.let { call(context, it.phone) }
        }
    }

    fun mistake(context: Context) {
        val g = context.graph
        g.scope.launch {
            val s = g.settings.current()
            s.helpers.forEach { g.smsSender.send(it.phone, SmsProtocol.mistake(s.languageFor(it)), tag = "mistake:${it.id}") }
        }
    }

    fun call(context: Context, phone: String) {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
        val i = Intent(if (granted) Intent.ACTION_CALL else Intent.ACTION_DIAL, Uri.parse("tel:$phone"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(i) }
    }
}
