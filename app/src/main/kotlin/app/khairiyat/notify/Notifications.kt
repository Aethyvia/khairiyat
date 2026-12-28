package app.khairiyat.notify

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.speech.tts.TextToSpeech
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.khairiyat.MainActivity
import app.khairiyat.R
import app.khairiyat.core.model.Person
import app.khairiyat.core.sms.SmsProtocol
import app.khairiyat.data.AppSettings
import app.khairiyat.graph
import app.khairiyat.service.MumActions
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.format.DateTimeFormatter
import java.util.Locale

object Notifications {
    const val SHARING_ID = 1
    private const val LOCATION_ID = 4
    private const val HELP_ID = 2
    private const val CH_SHARING = "sharing"
    private const val CH_ALERTS = "alerts"
    private const val CH_HELP = "help"

    fun createChannels(c: Context) {
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_SHARING, c.getString(R.string.ch_sharing), NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel(CH_ALERTS, c.getString(R.string.ch_alerts), NotificationManager.IMPORTANCE_HIGH))
        nm.createNotificationChannel(NotificationChannel(CH_HELP, c.getString(R.string.ch_help), NotificationManager.IMPORTANCE_HIGH).apply {
            setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
            enableVibration(true)
            setBypassDnd(true)
        })
    }

    private fun open(c: Context, route: String, req: Int) = PendingIntent.getActivity(
        c, req, Intent(c, MainActivity::class.java).putExtra(MainActivity.EXTRA_ROUTE, route)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun action(c: Context, action: String, req: Int, extra: String? = null) = PendingIntent.getBroadcast(
        c, req, Intent(c, ActionReceiver::class.java).setAction(action).putExtra("arg", extra),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** Their initial on a yellow circle, so it's clear at a glance who it's about. */
    private fun face(name: String): android.graphics.Bitmap {
        val b = android.graphics.Bitmap.createBitmap(128, 128, android.graphics.Bitmap.Config.ARGB_8888)
        val cv = android.graphics.Canvas(b)
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFC629.toInt() }
        cv.drawCircle(64f, 64f, 64f, p)
        p.apply { color = 0xFF1B2260.toInt(); textSize = 60f; typeface = android.graphics.Typeface.DEFAULT_BOLD; textAlign = android.graphics.Paint.Align.CENTER }
        cv.drawText(name.take(1).uppercase(), 64f, 64f - (p.descent() + p.ascent()) / 2, p)
        return b
    }

    /** Who it's about. */
    private fun NotificationCompat.Builder.about(who: Person) = apply { setLargeIcon(face(who.name)) }

    /** Listen: says the notification again. */
    private fun listen(c: Context, text: String, req: Int) = action(c, ActionReceiver.LISTEN, req, text)

    private fun dial(c: Context, phone: String, req: Int) = PendingIntent.getActivity(
        c, req, Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phone")), PendingIntent.FLAG_IMMUTABLE,
    )

    private fun post(c: Context, id: Int, n: Notification) {
        if (ContextCompat.checkSelfPermission(c, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED ||
            android.os.Build.VERSION.SDK_INT < 33) NotificationManagerCompat.from(c).notify(id, n)
    }

    private fun base(c: Context, channel: String, title: String, text: String) =
        NotificationCompat.Builder(c, channel).setSmallIcon(R.drawable.ic_khairiyat)
            .setContentTitle(title).setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setColor(0xFF1B2260.toInt())
            // Tapping opens the app and clears it from the bar.
            .setAutoCancel(true)

    /** Mum's ongoing notification: only Khairiyat's own buttons, no Help (that stays behind the countdown). */
    fun sharing(c: Context, s: AppSettings): Notification {
        followedBy?.let { return followed(c, it) }
        val who = names(c, s.helpers.map { it.name })
        val paused = s.pausedUntil?.takeIf { it.isAfter(java.time.Instant.now()) }
        val text = if (paused != null) c.getString(R.string.paused_until, time(c, paused)) else c.getString(R.string.n_sharing_text, who).replaceFirstChar { it.uppercase() }
        return base(c, CH_SHARING, c.getString(R.string.n_sharing_title), text)
            .setOngoing(true).setSilent(true).setAutoCancel(false)
            .setContentIntent(open(c, "mum_home", 10))
            .addAction(0, c.getString(R.string.reached), action(c, ActionReceiver.REACHED, 11))
            .addAction(0, c.getString(R.string.pause), open(c, "pause", 12))
            .build()
    }


    /** "Noor asked where you are. Noor now knows: Nani's house." Said out loud if turned on. */
    fun located(c: Context, asker: Person, reply: SmsProtocol.Reply?) {
        val where = reply?.placeName ?: c.getString(R.string.your_place)
        val title = c.getString(R.string.n_asked, asker.name)
        val text = if (reply?.kind == SmsProtocol.Kind.PAUSED) c.getString(R.string.n_told_paused, asker.name)
        else c.getString(R.string.n_now_knows, asker.name, where)
        post(c, askedId(asker), base(c, CH_ALERTS, title, text).about(asker)
            .setContentIntent(open(c, "mum_home", 20))
            .addAction(0, c.getString(R.string.listen), listen(c, "$title. $text", 23))
            .addAction(0, c.getString(R.string.call_x, asker.name), dial(c, asker.phone, 21))
            .addAction(0, c.getString(R.string.pause), open(c, "pause", 22))
            .build())
        say(c, "$title. $text")
    }

    /** Who is following her (the newest), until when, and the last place sent: shown on the Sharing notification. */
    private data class Followed(val asker: Person, val until: java.time.Instant, val place: String? = null, val sentAt: java.time.Instant? = null)
    @Volatile private var followedBy: Followed? = null

    private fun lastSent(c: Context, f: Followed) =
        f.sentAt?.let { c.getString(R.string.last_sent, f.place ?: c.getString(R.string.your_place), time(c, it)) }

    private fun followed(c: Context, f: Followed): Notification {
        val title = c.getString(R.string.n_live_title, f.asker.name)
        val text = listOfNotNull(c.getString(R.string.until_x, time(c, f.until)), lastSent(c, f)).joinToString(" ")
        // Stop asks to unlock first, so someone else holding the phone can't end it.
        val stop = NotificationCompat.Action.Builder(0, c.getString(R.string.stop), action(c, ActionReceiver.STOP_SHARE, 32, f.asker.id))
            .setAuthenticationRequired(true).build()
        // The alerts channel, made silent: it shows with other alerts, not down in the quiet section.
        return base(c, CH_ALERTS, title, text).about(f.asker)
            .setOngoing(true).setSilent(true).setAutoCancel(false).setContentIntent(open(c, "mum_home", 30))
            .addAction(stop)
            .addAction(0, c.getString(R.string.call_x, f.asker.name), dial(c, f.asker.phone, 31))
            .build()
    }

    /** Being followed: the "asked" notification turns into the Sharing one, which says who and until when. */
    fun beingWatched(c: Context, asker: Person, until: java.time.Instant) {
        followedBy = Followed(asker, until)
        NotificationManagerCompat.from(c).cancel(askedId(asker))
        post(c, SHARING_ID, sharing(c, c.graph.settings.flow.value))
        say(c, c.getString(R.string.n_live_title, asker.name) + ". " + c.getString(R.string.n_live_text, time(c, until)))
    }

    /** Each text sent while followed: "Last sent: Gulberg V at 3:05 pm". */
    fun followSent(c: Context, asker: Person, place: String?, at: java.time.Instant) {
        val f = followedBy?.takeIf { it.asker.id == asker.id } ?: return
        followedBy = f.copy(place = place, sentAt = at)
        post(c, SHARING_ID, sharing(c, c.graph.settings.flow.value))
    }

    // shortcut: with two people following at once, the notification names only the newest; fine until families do that often.
    fun watchEnded(c: Context, asker: Person) {
        val f = followedBy?.takeIf { it.asker.id == asker.id }
        if (f != null) followedBy = null
        // "Following ended", quietly, in the place the "asked" notification was.
        post(c, askedId(asker), base(c, CH_ALERTS, c.getString(R.string.following_ended), f?.let { lastSent(c, it) } ?: asker.name)
            .about(asker).setSilent(true).setTimeoutAfter(Duration.ofHours(1).toMillis()).setContentIntent(open(c, "mum_home", 34)).build())
        // Still followed by someone: show plain sharing. Otherwise the service stops and takes the notification with it.
        if (app.khairiyat.service.Following.active()) post(c, SHARING_ID, sharing(c, c.graph.settings.flow.value))
    }

    private fun askedId(asker: Person) = 100 + asker.id.hashCode() % 1000

    fun tooManyAsks(c: Context, asker: Person) {
        post(c, 300 + asker.id.hashCode() % 1000, base(c, CH_ALERTS, c.getString(R.string.n_many_title, asker.name), c.getString(R.string.n_many_text))
            .setContentIntent(open(c, "pause", 40)).build())
    }

    /** Your phone: someone pressed Come and get me. Loud, full screen, over the lock screen. */
    fun helpAlarm(c: Context, who: Person, reply: SmsProtocol.Reply) {
        Ringer.loud(c)
        val title = c.getString(R.string.needs_you, who.name)
        val text = c.getString(R.string.pressed_help, reply.timeText ?: "") + (reply.placeName?.let { " ${it.replaceFirstChar { ch -> ch.uppercase() }}." } ?: "")
        val full = open(c, "help/${who.id}", 50)
        post(c, HELP_ID, base(c, CH_HELP, title, text).about(who).setColor(0xFFC9205A.toInt())
            .setPriority(NotificationCompat.PRIORITY_MAX).setCategory(NotificationCompat.CATEGORY_ALARM)
            // Can't be swiped away by accident: tapping it, I'm coming, or 2 hours clear it.
            .setFullScreenIntent(full, true).setContentIntent(full).setOngoing(true).setTimeoutAfter(Duration.ofHours(2).toMillis())
            .addAction(0, c.getString(R.string.call_x, who.name), dial(c, who.phone, 51))
            .apply { maps(c, who, reply)?.let { addAction(0, c.getString(R.string.map), it) } }
            .addAction(0, c.getString(R.string.im_coming), action(c, ActionReceiver.COMING, 52, who.id))
            .build())
        flash(c)
        say(c, "$title. $text")
    }

    fun cancelHelp(c: Context) = NotificationManagerCompat.from(c).cancel(HELP_ID)

    /** Mum's phone: stays up while location is off, since nobody can find her then. Clears when it's back on. */
    fun locationOff(c: Context) = app.khairiyat.work.LocationCheckWorker.start(c).also { locationOffPost(c) }

    private fun locationOffPost(c: Context) = post(c, LOCATION_ID, base(c, CH_ALERTS, c.getString(R.string.location_off_title), c.getString(R.string.location_off_sub))
        .setOngoing(true).setAutoCancel(false).setOnlyAlertOnce(true).setContentIntent(open(c, LOCATION_ROUTE, 70))
        .addAction(0, c.getString(R.string.turn_on_location), open(c, LOCATION_ROUTE, 71)).build())

    fun locationOn(c: Context) {
        NotificationManagerCompat.from(c).cancel(LOCATION_ID)
        app.khairiyat.work.LocationCheckWorker.stop(c)
    }

    /** Shows or clears [locationOff] to match the switch, on the phone that is found. */
    fun checkLocation(c: Context) {
        val s = c.graph.settings.flow.value
        if (s.setupDone && s.role.shares && !app.khairiyat.location.LocationSwitch.isOn(c)) locationOff(c) else locationOn(c)
    }

    /** Not a screen: opening the app with it shows the "Turn on location?" box. */
    const val LOCATION_ROUTE = "location_on"

    fun someoneComing(c: Context, who: Person) {
        val text = c.getString(R.string.is_coming, who.name)
        val more = c.getString(R.string.n_coming_text, who.name)
        post(c, 400 + who.id.hashCode() % 1000, base(c, CH_ALERTS, text, more).about(who)
            .setContentIntent(open(c, "help_sent", 60))
            .addAction(0, c.getString(R.string.listen), listen(c, "$text. $more", 62))
            .addAction(0, c.getString(R.string.call_x, who.name), dial(c, who.phone, 61)).build())
        say(c, text)
    }

    /** Your phone: their answer came. Opens the app on them; Open in Maps goes straight to the pin. */
    fun answered(c: Context, who: Person, reply: SmsProtocol.Reply) {
        val title = c.getString(R.string.n_answered, who.name)
        val detail = listOfNotNull(reply.placeName, reply.timeText, reply.batteryPct?.let { c.getString(R.string.battery_x, it) }).joinToString(" · ")
        // One per person, updated in place, so updates by text don't stack up or buzz each minute.
        // "Asking…" is replaced by the answer; cancelled first so the answer still makes a sound.
        // While following, the following notification already shows each update.
        if (who.id in followingNow) return
        if (asking.remove(who.id)) NotificationManagerCompat.from(c).cancel(answerId(who))
        val n = base(c, CH_ALERTS, title, detail).about(who).setOnlyAlertOnce(true).setContentIntent(open(c, "answer/${who.id}", 80 + who.id.hashCode()))
        maps(c, who, reply)?.let { n.addAction(0, c.getString(R.string.open_maps), it) }
        n.addAction(0, c.getString(R.string.call), dial(c, who.phone, 82))
        post(c, answerId(who), n.build())
    }

    private fun answerId(who: Person) = 600 + who.id.hashCode() % 1000
    private val asking = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private val followingNow = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    /** Your phone, after Ask: "Asking Mum…", then "Delivered", then it turns into the answer. Quiet. */
    fun asking(c: Context, who: Person, delivered: Boolean) {
        if (!delivered) asking += who.id else if (who.id !in asking) return
        val text = if (delivered) c.getString(R.string.delivered_to, who.name) + ". " + c.getString(R.string.waiting_answer) else c.getString(R.string.sending_now)
        post(c, answerId(who), base(c, CH_ALERTS, c.getString(R.string.asking_x, who.name), text).about(who)
            .setSilent(true).setContentIntent(open(c, "home", 83 + who.id.hashCode())).build())
    }

    /** No answer, or not sent: the screen says why; the notification just goes. */
    fun askEnded(c: Context, who: Person) { if (asking.remove(who.id)) NotificationManagerCompat.from(c).cancel(answerId(who)) }

    /** Your phone: they paused sharing. Calm, since it's their choice. */
    fun paused(c: Context, who: Person, reply: SmsProtocol.Reply) {
        asking.remove(who.id)
        val text = reply.backAt?.let { c.getString(R.string.n_paused_text, it) } ?: c.getString(R.string.n_paused_text2)
        post(c, answerId(who), base(c, CH_ALERTS, c.getString(R.string.n_paused, who.name), text).about(who)
            .setContentIntent(open(c, "home", 84)).addAction(0, c.getString(R.string.call_x, who.name), dial(c, who.phone, 85)).build())
    }

    /** Your phone, while following: stays up with the time left, Directions, Call and Stop. */
    fun following(c: Context, who: Person, at: app.khairiyat.core.model.LatLng, place: String?, me: app.khairiyat.core.model.LatLng?,
                  updated: java.time.Instant, endsAt: java.time.Instant, length: Duration) {
        val left = Duration.between(java.time.Instant.now(), endsAt).coerceAtLeast(Duration.ZERO)
        val used = (length - left).toMinutes().toInt().coerceIn(0, length.toMinutes().toInt())
        val text = listOfNotNull(me?.let { app.khairiyat.core.geo.Geo.relative(it, at) }, place,
            c.getString(R.string.updated_at, time(c, updated))).joinToString(" · ")
        val go = PendingIntent.getActivity(c, 86, Intent(Intent.ACTION_VIEW,
            Uri.parse("https://www.google.com/maps/dir/?api=1&destination=${at.lat},${at.lng}")), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        followingNow += who.id
        post(c, answerId(who), base(c, CH_ALERTS, c.getString(R.string.following_x, who.name), text).about(who)
            .setOngoing(true).setSilent(true).setAutoCancel(false).setTimeoutAfter(left.plusMinutes(5).toMillis()).setProgress(length.toMinutes().toInt(), used, false)
            .setContentIntent(open(c, "follow/${who.id}", 87 + who.id.hashCode()))
            .addAction(0, c.getString(R.string.directions), go)
            .addAction(0, c.getString(R.string.call), dial(c, who.phone, 88))
            .addAction(0, c.getString(R.string.stop), action(c, ActionReceiver.STOP_FOLLOW, 89, who.id))
            .build())
    }

    fun followEnded(c: Context, who: Person) { if (followingNow.remove(who.id)) NotificationManagerCompat.from(c).cancel(answerId(who)) }

    /** Arrived, low battery: only told when something changes. */
    fun update(c: Context, who: Person, reply: SmsProtocol.Reply) {
        val text = when (reply.kind) {
            SmsProtocol.Kind.REACHED -> c.getString(R.string.n_reached, who.name, reply.placeName ?: "")
            SmsProtocol.Kind.LOW_BATTERY -> c.getString(R.string.n_low_battery, who.name, reply.batteryPct ?: 0)
            else -> return
        }
        // Shown in this phone's language, whatever language the text arrived in.
        val detail = listOfNotNull(reply.timeText, reply.batteryPct?.let { c.getString(R.string.battery_x, it) }).joinToString(" · ")
        val n = base(c, CH_ALERTS, text, detail)
            .setContentIntent(open(c, if (reply.at != null) "answer/${who.id}" else "home", 90 + who.id.hashCode()))
        maps(c, who, reply)?.let { n.addAction(0, c.getString(R.string.open_maps), it) }
        followingNow.remove(who.id)
        post(c, answerId(who), n.addAction(0, c.getString(R.string.call), dial(c, who.phone, 71)).build())
    }

    /** Opens the map app at their pin, named after them. */
    private fun maps(c: Context, who: Person, reply: SmsProtocol.Reply): PendingIntent? = reply.at?.let { at ->
        val geo = Intent(Intent.ACTION_VIEW, Uri.parse("geo:${at.lat},${at.lng}?q=${at.lat},${at.lng}(${Uri.encode(who.name)})"))
        PendingIntent.getActivity(c, 81, geo, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    /** "Ali", "Ali and Sana", or "Ali, Sana and 3 more": never a long list of names. */
    fun names(c: Context, names: List<String>, none: String = c.getString(R.string.family)): String = when (names.size) {
        0 -> none
        1 -> names[0]
        2 -> c.getString(R.string.names_two, names[0], names[1])
        else -> c.getString(R.string.names_more, names[0], names[1], names.size - 2)
    }

    fun time(c: Context, t: java.time.Instant): String =
        DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH).format(t.atZone(c.graph.zone)).lowercase(Locale.ENGLISH)

    // ---- Out loud, and light ---------------------------------------------------------------

    fun say(c: Context, text: String) {
        val s = c.graph.settings.flow.value.access
        if (s.sayAlerts) Speaker.get(c).speak(text)
    }

    private fun flash(c: Context) {
        if (!c.graph.settings.flow.value.access.flash) return
        val cm = c.getSystemService(CameraManager::class.java) ?: return
        val id = runCatching { cm.cameraIdList.firstOrNull() }.getOrNull() ?: return
        c.graph.scope.launch {
            repeat(6) { i -> runCatching { cm.setTorchMode(id, i % 2 == 0) }; kotlinx.coroutines.delay(400) }
            runCatching { cm.setTorchMode(id, false) }
        }
    }
}

/** Buttons on notifications. */
class ActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            REACHED -> MumActions.reached(context)
            COMING -> intent.getStringExtra("arg")?.let { iAmComing(context, it) }
            LISTEN -> intent.getStringExtra("arg")?.let { Speaker.get(context).speak(it) }
            STOP_FOLLOW -> intent.getStringExtra("arg")?.let { stopFollow.tryEmit(it) }
            STOP_SHARE -> context.graph.person(intent.getStringExtra("arg") ?: "")?.let { app.khairiyat.service.Following.stopByMe(context, it) }
            PINNED -> {
                val id = intent.getIntExtra(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_ID, -1)
                val person = intent.getStringExtra("arg")
                if (id != -1 && person != null) app.khairiyat.widget.PersonWidget.setPerson(context, id, person)
            }
        }
    }

    companion object {
        const val REACHED = "app.khairiyat.REACHED"
        const val COMING = "app.khairiyat.COMING"
        const val LISTEN = "app.khairiyat.LISTEN"
        const val STOP_FOLLOW = "app.khairiyat.STOP_FOLLOW"
        const val STOP_SHARE = "app.khairiyat.STOP_SHARE"
        const val PINNED = "app.khairiyat.PINNED"

        /** Stop on the following notification: the ask screens listen for it. */
        val stopFollow = kotlinx.coroutines.flow.MutableSharedFlow<String>(extraBufferCapacity = 8)

        /** "I'm coming" goes to the person who needs help and to everyone else on the list. */
        fun iAmComing(context: Context, personId: String) {
            val g = context.graph
            Notifications.cancelHelp(context)
            // Once per 2 minutes: it texts everyone on the list.
            if (!g.rateLog.allow("coming", java.time.Duration.ofMinutes(2), 1, g.now())) return
            g.scope.launch {
                val s = g.settings.current()
                val me = s.myName.ifBlank { "Family" }
                s.people.forEach { g.smsSender.send(it.phone, SmsProtocol.coming(s.languageFor(it), me), tag = "coming:${it.id}") }
                Notifications.cancelHelp(context)
            }
        }
    }
}

/** Text to speech for the Listen button and spoken alerts. Urdu where the phone has the voice. */
class Speaker private constructor(context: Context) : TextToSpeech.OnInitListener {
    private val tts = TextToSpeech(context.applicationContext, this)
    private var ready = false
    private var pending: String? = null
    private val lang = context.graph.settings.flow.value.language

    override fun onInit(status: Int) {
        ready = status == TextToSpeech.SUCCESS
        if (ready) {
            // Roman Urdu is read with the Urdu voice.
            val wants = when (lang) {
                "ur-Latn" -> listOf(Locale("ur", "PK"))
                else -> listOf(Locale.forLanguageTag(lang))
            }
            val ok = wants.any { tts.setLanguage(it) >= TextToSpeech.LANG_AVAILABLE }
            if (!ok) tts.setLanguage(Locale.ENGLISH)
            pending?.let { speak(it) }
        }
    }

    fun speak(text: String) {
        if (!ready) { pending = text; return }
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "khairiyat")
    }

    fun stop() = tts.stop()

    companion object {
        @Volatile private var instance: Speaker? = null
        fun get(c: Context) = instance ?: synchronized(this) { instance ?: Speaker(c).also { instance = it } }
    }
}
