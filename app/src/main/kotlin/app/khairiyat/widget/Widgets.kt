package app.khairiyat.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.format.DateUtils
import android.view.View
import android.widget.RemoteViews
import app.khairiyat.MainActivity
import app.khairiyat.R
import app.khairiyat.core.model.LatLng
import app.khairiyat.core.model.Person
import app.khairiyat.data.LastHeard
import app.khairiyat.graph
import app.khairiyat.notify.ActionReceiver
import app.khairiyat.notify.Notifications
import java.time.Instant

object Widgets {
    private val all = listOf(MumWidget::class.java, AskerWidget::class.java, PersonWidget::class.java)

    /** How long an answer is shown before the app goes back to asking them. */
    val SHOWN_FOR: java.time.Duration = java.time.Duration.ofMinutes(10)
    fun shown(h: LastHeard?, now: Instant = Instant.now()): LastHeard? = h?.takeIf { it.time.plus(SHOWN_FOR).isAfter(now) }

    fun refresh(c: Context) {
        val m = AppWidgetManager.getInstance(c)
        all.forEach { k ->
            val ids = m.getAppWidgetIds(ComponentName(c, k))
            if (ids.isNotEmpty()) c.sendBroadcast(Intent(c, k).setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids))
        }
        // Redraw again when the newest answer on show runs out, so the widgets go back to "Not asked yet".
        val ends = c.graph.inbox.last.value.values.mapNotNull { shown(it)?.time?.plus(SHOWN_FOR) }.minOrNull() ?: return
        val again = PendingIntent.getBroadcast(c, 914, Intent(c, AskerWidget::class.java).setAction(REDRAW),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        // Every 2 minutes until then: Android may delay an inexact timer by up to 75% of its wait, so short waits keep
        // it close to 10 minutes (and keep "6 min ago" current). Exact timers need a permission new installs don't get.
        val at = minOf(ends.toEpochMilli() + 1000, System.currentTimeMillis() + 120_000)
        c.getSystemService(android.app.AlarmManager::class.java).setAndAllowWhileIdle(android.app.AlarmManager.RTC, at, again)
    }
    internal const val REDRAW = "app.khairiyat.widget.REDRAW"
    private const val NAVY = 0xFF1B2260.toInt()

    internal fun open(c: Context, route: String, req: Int): PendingIntent = PendingIntent.getActivity(
        c, req, Intent(c, MainActivity::class.java).putExtra(MainActivity.EXTRA_ROUTE, route)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )


    /** "6 minutes ago · Battery 63%". */
    internal fun ago(c: Context, h: LastHeard): String = listOfNotNull(
        since(c, h.time),
        h.batteryPct?.let { c.getString(R.string.battery_x, it) },
    ).joinToString(" · ")

    /** "Just now", "6 min ago", "2 hr ago", "3 days ago", from the app's own strings (Android's has no Roman Urdu). */
    fun since(c: Context, t: Instant): String {
        val m = java.time.Duration.between(t, Instant.now()).toMinutes()
        return when {
            m < 1 -> c.getString(R.string.just_now)
            m < 60 -> c.getString(R.string.mins_ago, m.toInt())
            m < 24 * 60 -> c.getString(R.string.hours_ago, (m / 60).toInt())
            else -> c.getString(R.string.days_ago, (m / (24 * 60)).toInt())
        }
    }

    /** Whoever answered last, for the two answer widgets. */
    internal fun latest(c: Context): Pair<Person?, LastHeard?> {
        val g = c.graph
        val last = g.inbox.last.value
        val p = g.settings.flow.value.finds.maxByOrNull { last[it.id]?.time ?: Instant.MIN }
        return p to p?.let { shown(last[it.id]) }
    }

    /** "Expires in 6 min": when the answer on show goes back to Ask. */
    // shortcut: redrawn every 2 minutes or so (inexact alarm), so it can lag by a minute or two; exact timers need a permission.
    internal fun expires(c: Context, h: LastHeard): String =
        c.getString(R.string.expires_in, ((java.time.Duration.between(Instant.now(), h.time.plus(SHOWN_FOR)).seconds + 59) / 60).toInt().coerceAtLeast(1))

    /** Name, place, time, expiry, and the two buttons for that state. */
    internal fun answerCard(c: Context, layout: Int, p: Person?, heard: LastHeard?): RemoteViews {
        val v = RemoteViews(c.packageName, layout)
        val paused = heard?.kind == app.khairiyat.core.sms.SmsProtocol.Kind.PAUSED
        v.setTextViewText(R.id.w_name, p?.name ?: c.getString(R.string.app_name))
        v.setTextViewText(R.id.w_place, when {
            p != null && paused -> c.getString(R.string.paused_sharing)
            heard?.at != null -> heard.placeName?.replaceFirstChar { it.uppercase() } ?: c.getString(R.string.place_on_map)
            else -> c.getString(R.string.not_asked_yet)
        })
        v.setTextViewText(R.id.w_ago, when {
            paused -> heard?.backAt?.let { c.getString(R.string.back_at, it) } ?: ""
            heard?.at != null -> ago(c, heard)
            else -> ""
        })
        v.setViewVisibility(R.id.w_ago, if (paused || heard?.at != null) View.VISIBLE else View.GONE)
        v.setViewVisibility(R.id.w_exp, if (heard?.at != null) View.VISIBLE else View.GONE)
        if (heard?.at != null) v.setTextViewText(R.id.w_exp, expires(c, heard))
        v.setOnClickPendingIntent(R.id.w_root, open(c, if (p != null && heard?.at != null) "answer/${p.id}" else "home", 912))
        v.setOnClickPendingIntent(R.id.w_ask, open(c, if (p != null) "ask/${p.id}" else "home", 910))
        val answered = p != null && heard?.at != null
        // Answered: Ask again (light) and View (dark). Before that: Ask (dark) and Follow (light), as on the app's cards.
        v.setTextViewText(R.id.w_ask, c.getString(if (heard != null) R.string.ask_again else R.string.ask))
        v.setInt(R.id.w_ask, "setBackgroundResource", if (answered) R.drawable.widget_btn_lilac else R.drawable.widget_btn_navy)
        v.setTextColor(R.id.w_ask, if (answered) NAVY else android.graphics.Color.WHITE)
        v.setTextViewCompoundDrawablesRelative(R.id.w_ask, if (answered) R.drawable.ic_w_send_navy else R.drawable.ic_w_send, 0, 0, 0)
        v.setTextViewText(R.id.w_map, c.getString(if (answered) R.string.view else R.string.follow))
        v.setInt(R.id.w_map, "setBackgroundResource", if (answered) R.drawable.widget_btn_navy else R.drawable.widget_btn_lilac)
        v.setTextColor(R.id.w_map, if (answered) android.graphics.Color.WHITE else NAVY)
        v.setTextViewCompoundDrawablesRelative(R.id.w_map, if (answered) R.drawable.ic_w_eye else R.drawable.ic_w_map_navy, 0, 0, 0)
        v.setViewVisibility(R.id.w_map, if (p != null) View.VISIBLE else View.GONE)
        // Follow from a widget skips the one-time explanation only once it has been seen in the app.
        val explained = c.getSharedPreferences("ui", Context.MODE_PRIVATE).getBoolean("follow_explained", false)
        if (p != null) v.setOnClickPendingIntent(R.id.w_map,
            open(c, if (answered) "answer/${p.id}" else if (explained) "follow/${p.id}" else "home", 913))
        return v
    }
}

/** Mum's widget: sharing on or paused, Pause, I've reached, and Come and get me (opens the 5-second countdown). */
class MumWidget : AppWidgetProvider() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) {
        val s = c.graph.settings.flow.value
        val paused = s.pausedUntil?.takeIf { it.isAfter(Instant.now()) }
        ids.forEach { id ->
            val v = RemoteViews(c.packageName, R.layout.widget_mum)
            v.setTextViewText(R.id.w_status, if (paused != null) c.getString(R.string.paused_until, Notifications.time(c, paused)) else c.getString(R.string.sharing_on))
            v.setViewVisibility(R.id.w_status_sub, if (paused != null) View.VISIBLE else View.GONE)
            // Both open the Pause screen: it asks to unlock first, so nobody else can switch sharing off.
            v.setTextViewText(R.id.w_pause, c.getString(if (paused != null) R.string.resume else R.string.pause))
            v.setInt(R.id.w_pause, "setBackgroundResource", if (paused != null) R.drawable.widget_btn_yellow else R.drawable.widget_btn_lilac)
            v.setTextViewCompoundDrawablesRelative(R.id.w_pause, if (paused != null) R.drawable.ic_w_check else R.drawable.ic_w_pause, 0, 0, 0)
            v.setOnClickPendingIntent(R.id.w_pause, Widgets.open(c, "pause", 903))
            v.setOnClickPendingIntent(R.id.w_reached, PendingIntent.getBroadcast(
                c, 900, Intent(c, ActionReceiver::class.java).setAction(ActionReceiver.REACHED), PendingIntent.FLAG_IMMUTABLE))
            v.setOnClickPendingIntent(R.id.w_help, Widgets.open(c, "countdown", 901))
            v.setOnClickPendingIntent(R.id.w_status_box, Widgets.open(c, "mum_home", 902))
            m.updateAppWidget(id, v)
        }
    }
}

/** Your large widget: the latest answer as words. */
class AskerWidget : AppWidgetProvider() {
    override fun onReceive(c: Context, i: Intent) = if (i.action == Widgets.REDRAW) Widgets.refresh(c) else super.onReceive(c, i)

    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) {
        val (p, heard) = Widgets.latest(c)
        ids.forEach { m.updateAppWidget(it, Widgets.answerCard(c, R.layout.widget_you, p, heard)) }
    }
}

/** The latest answer with a compass picture: how far and which way from this phone's last known place. */
/** A small tile that asks one person. The person is picked when it's added, and can be changed by holding it. */
class PersonWidget : AppWidgetProvider() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) {
        val g = c.graph
        val finds = g.settings.flow.value.finds
        val last = g.inbox.last.value
        ids.forEach { id ->
            val p = finds.firstOrNull { it.id == personFor(c, id) } ?: finds.singleOrNull()
            val heard = p?.let { Widgets.shown(last[it.id]) }
            val v = RemoteViews(c.packageName, R.layout.widget_person)
            v.setTextViewText(R.id.w_face, p?.name?.take(1)?.uppercase() ?: "?")
            v.setTextViewText(R.id.w_name, p?.name ?: c.getString(R.string.pick_person))
            v.setTextViewText(R.id.w_place, when {
                heard?.kind == app.khairiyat.core.sms.SmsProtocol.Kind.PAUSED -> c.getString(R.string.n_paused_text2)
                heard != null -> listOfNotNull(heard.placeName, Widgets.since(c, heard.time)).joinToString(" · ")
                p != null -> c.getString(R.string.not_asked_yet)
                else -> ""
            })
            if (p != null) {
                v.setOnClickPendingIntent(R.id.w_ask, Widgets.open(c, "ask/${p.id}", 2000 + id))
                v.setOnClickPendingIntent(R.id.w_root, Widgets.open(c, if (heard?.at != null) "answer/${p.id}" else "ask/${p.id}", 3000 + id))
            } else {
                val pick = PendingIntent.getActivity(c, 4000 + id, Intent(c, PickPersonActivity::class.java)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                v.setOnClickPendingIntent(R.id.w_root, pick)
                v.setOnClickPendingIntent(R.id.w_ask, pick)
            }
            m.updateAppWidget(id, v)
        }
    }

    override fun onDeleted(c: Context, ids: IntArray) {
        prefs(c).edit().apply { ids.forEach { remove("$it") } }.apply()
    }

    companion object {
        private fun prefs(c: Context) = c.getSharedPreferences("person_widgets", Context.MODE_PRIVATE)
        fun personFor(c: Context, widgetId: Int): String? = prefs(c).getString("$widgetId", null)
        fun setPerson(c: Context, widgetId: Int, personId: String) {
            prefs(c).edit().putString("$widgetId", personId).apply()
            Widgets.refresh(c)
        }
    }
}
