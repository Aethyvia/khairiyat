package app.khairiyat.service

import app.khairiyat.notify.Ringer
import app.khairiyat.location.LocationSwitch
import android.location.LocationManager
import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.net.Uri
import android.os.BatteryManager
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import app.khairiyat.core.mode.Mode
import app.khairiyat.core.respond.LiveOutcome
import app.khairiyat.core.respond.TextDecision
import app.khairiyat.core.sms.SmsProtocol
import app.khairiyat.graph
import app.khairiyat.notify.Notifications
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.time.Duration

/**
 * Runs all the time on the phone that is found (Mum's). It shows the "Sharing" notification
 * with I've reached and Pause, answers text requests, and in live mode also listens for
 * requests over the internet. When the mode changes, it simply starts or stops the live part;
 * the text part never stops.
 */
class SharingService : LifecycleService() {
    private var liveJob: Job? = null
    private var lastBattery = 100
    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) * 100 / i.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
            val limit = graph.settings.flow.value.lowBatteryAt
            if (lastBattery > limit && level in 0..limit) MumActions.lowBattery(this@SharingService, level)
            if (level >= 0) lastBattery = level
        }
    }

    override fun onCreate() {
        super.onCreate()
        // Android 14+ refuses a location service started in the background (at boot, say) unless
        // location is allowed all the time. Then just stop: the next request or app open starts it again.
        val started = runCatching {
            ServiceCompat.startForeground(
                this, Notifications.SHARING_ID, Notifications.sharing(this, graph.settings.flow.value),
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0,
            )
        }.isSuccess
        if (!started) { stopSelf(); return }
        ContextCompat.registerReceiver(this, batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED)
        ContextCompat.registerReceiver(this, locationReceiver, IntentFilter(LocationManager.PROVIDERS_CHANGED_ACTION), ContextCompat.RECEIVER_NOT_EXPORTED)
        showLocationSwitch()

        // Keep the notification and arrival circles up to date.
        lifecycleScope.launch {
            graph.settings.flow.collectLatest { s ->
                Notifications.refreshSharing(this@SharingService, s)
                registerGeofences()
            }
        }

        // The live part: on while the mode is live and this phone is linked, off otherwise.
        lifecycleScope.launch {
            combine(graph.mode.state.map { it.mode }, graph.settings.flow.map { it.familyId }) { m, f -> m to f }
                .distinctUntilChanged()
                .collectLatest { (m, fid) ->
                    liveJob?.cancel()
                    if (m == Mode.LIVE && fid != null) liveJob = launch { serveLive(fid) }
                }
        }
    }

    private suspend fun serveLive(fid: String) {
        val fb = graph.firebase ?: return
        val responder = graph.liveResponder ?: return
        val me = runCatching { fb.uid() }.getOrNull() ?: return
        // Match linked phones to people on Mum's list, by phone number.
        lifecycleScope.launch {
            fb.members(fid).catch { }.collect { members ->
                graph.settings.update { s ->
                    s.copy(people = s.people.map { p ->
                        // Newest first: a reinstalled phone joins again and leaves its old record behind.
                        val m = members.filter { app.khairiyat.core.model.Phones.same(it.phone, p.phone) }.maxByOrNull { it.joinedAt }
                        if (m != null && m.memberId != me) p.copy(liveMemberId = m.memberId) else p
                    })
                }
            }
        }
        fb.requests(fid, me)
            .catch { e -> if (e is app.khairiyat.core.mode.QuotaExceededException) graph.quota.markExhausted(e.plugin) }
            .collect { req ->
                lifecycleScope.launch {
                    val asker = graph.settings.flow.value.people.firstOrNull { it.liveMemberId == req.fromMemberId }
                    if (asker != null) { Ringer.loud(this@SharingService); Notifications.beingWatched(this@SharingService, asker, Duration.ofMinutes(30)) }
                    val outcome = responder.serve(req)
                    if (asker != null && outcome != LiveOutcome.IGNORED) Notifications.watchEnded(this@SharingService, asker, outcome)
                }
            }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        if (intent?.action == ACTION_TEXT_REQUEST) {
            val from = intent.getStringExtra(EXTRA_FROM) ?: return START_STICKY
            val body = intent.getStringExtra(EXTRA_BODY) ?: return START_STICKY
            // App-wide scope: the answer goes out even if this service is stopped meanwhile.
            graph.scope.launch { answerText(applicationContext, from, body) }
        }
        return START_STICKY
    }

    @SuppressLint("MissingPermission")
    private fun registerGeofences() {
        val s = graph.settings.flow.value
        val client = LocationServices.getGeofencingClient(this)
        val pi = PendingIntent.getBroadcast(
            this, 7, Intent(this, GeofenceReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )
        client.removeGeofences(pi)
        if (!s.tellOnArrive || s.places.isEmpty() || !hasLocation(this)) return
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

    private val locationReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) = showLocationSwitch()
    }

    private fun showLocationSwitch() = if (LocationSwitch.isOn(this)) Notifications.locationOn(this) else Notifications.locationOff(this)

    override fun onDestroy() {
        runCatching { unregisterReceiver(batteryReceiver) }
        runCatching { unregisterReceiver(locationReceiver) }
        Notifications.locationOn(this)
        super.onDestroy()
    }

    companion object {
        private const val ACTION_TEXT_REQUEST = "app.khairiyat.TEXT_REQUEST"
        private const val EXTRA_FROM = "from"
        private const val EXTRA_BODY = "body"

        fun stop(context: Context) {
            context.stopService(Intent(context, SharingService::class.java))
        }

        fun start(context: Context) {
            if (!hasLocation(context)) return
            runCatching { ContextCompat.startForegroundService(context, Intent(context, SharingService::class.java)) }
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
                is TextDecision.Reply -> {
                    Ringer.loud(c) // so she hears them if they call next
                    graph.smsSender.send(d.to.phone, d.body, tag = "reply:${d.to.id}")
                    // Remember their language, so Help and "I've reached" reach them in it too.
                    d.learned?.let { lang -> graph.settings.update { it.withLanguage(d.to.id, lang) } }
                    Notifications.located(c, d.to, SmsProtocol.parse(d.body))
                    if (d.tooManyAsks) Notifications.tooManyAsks(c, d.to)
                }
            }
        }

        fun hasLocation(c: Context) =
            ContextCompat.checkSelfPermission(c, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val s = context.graph.settings.flow.value
        if (s.setupDone && s.role.shares) SharingService.start(context)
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
        g.scope.launch {
            val s = g.settings.current()
            val fix = g.location.current(Duration.ofSeconds(30)) ?: g.location.lastKnown() ?: return@launch
            val name = s.places.firstOrNull { it.id == placeId }?.name ?: g.naming.name(fix.at, s.places)
            s.helpers.forEach {
                val body = SmsProtocol.reached(s.languageFor(it), name, SmsProtocol.clock(fix.time, g.zone), fix.batteryPct, fix.at, fix.accuracyM)
                g.smsSender.send(it.phone, body, tag = "reached:${it.id}")
            }
        }
    }

    fun lowBattery(context: Context, level: Int) {
        val g = context.graph
        g.scope.launch {
            val s = g.settings.current()
            if (!s.role.shares) return@launch
            val fix = g.location.current(Duration.ofSeconds(20)) ?: g.location.lastKnown() ?: return@launch
            val name = g.naming.name(fix.at, s.places)
            s.helpers.forEach {
                val body = SmsProtocol.lowBattery(s.languageFor(it), name, SmsProtocol.clock(fix.time, g.zone), level, fix.at, fix.accuracyM)
                g.smsSender.send(it.phone, body, tag = "lowbat:${it.id}")
            }
        }
    }

    /**
     * "Come and get me", after the 5-second countdown. Texts everyone first, with the best
     * position it can get in 20 seconds, then calls the first person. Works when paused,
     * and never needs the internet.
     */
    fun help(context: Context) {
        val g = context.graph
        g.inbox.clearComing()
        g.helpAt = g.now()
        g.scope.launch {
            val s = g.settings.current()
            val t = g.now()
            val fix = g.location.current(Duration.ofSeconds(20)) ?: g.location.lastKnown()
            val name = fix?.let { g.naming.name(it.at, s.places, allowRemote = false) }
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
        g.helpAt = null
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
