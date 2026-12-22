package app.khairiyat.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import android.text.format.DateUtils
import android.view.View
import android.widget.RemoteViews
import app.khairiyat.MainActivity
import app.khairiyat.R
import app.khairiyat.core.geo.Geo
import app.khairiyat.core.model.LatLng
import app.khairiyat.core.model.Person
import app.khairiyat.data.LastHeard
import app.khairiyat.graph
import app.khairiyat.notify.ActionReceiver
import app.khairiyat.notify.Notifications
import kotlinx.coroutines.launch
import java.time.Instant
import kotlin.math.cos
import kotlin.math.sin

object Widgets {
    private val all = listOf(MumWidget::class.java, AskerWidget::class.java, CompassWidget::class.java, PersonWidget::class.java)

    fun refresh(c: Context) {
        val m = AppWidgetManager.getInstance(c)
        all.forEach { k ->
            val ids = m.getAppWidgetIds(ComponentName(c, k))
            if (ids.isNotEmpty()) c.sendBroadcast(Intent(c, k).setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids))
        }
    }

    internal fun open(c: Context, route: String, req: Int): PendingIntent = PendingIntent.getActivity(
        c, req, Intent(c, MainActivity::class.java).putExtra(MainActivity.EXTRA_ROUTE, route)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** Opens the map app at their pin, named after them. */
    internal fun maps(c: Context, name: String, at: LatLng, req: Int): PendingIntent = PendingIntent.getActivity(
        c, req, Intent(Intent.ACTION_VIEW, Uri.parse("geo:${at.lat},${at.lng}?q=${at.lat},${at.lng}(${Uri.encode(name)})")),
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
        return p to p?.let { last[it.id] }
    }

    /** Name, place, time, Ask again, and Open in Maps once there is a location. */
    internal fun answerCard(c: Context, layout: Int, p: Person?, heard: LastHeard?): RemoteViews {
        val v = RemoteViews(c.packageName, layout)
        v.setTextViewText(R.id.w_name, p?.name ?: c.getString(R.string.app_name))
        v.setTextViewText(R.id.w_place, heard?.placeName?.replaceFirstChar { it.uppercase() } ?: if (heard?.at != null) c.getString(R.string.place_on_map) else c.getString(R.string.not_asked_yet))
        v.setTextViewText(R.id.w_ago, heard?.let { ago(c, it) } ?: "")
        val answer = if (p != null && heard?.at != null) "answer/${p.id}" else "home"
        v.setOnClickPendingIntent(R.id.w_root, open(c, answer, 912))
        v.setOnClickPendingIntent(R.id.w_ask, open(c, if (p != null) "ask/${p.id}" else "home", 910))
        val at = heard?.at
        v.setViewVisibility(R.id.w_map, if (p != null && at != null) View.VISIBLE else View.GONE)
        if (p != null && at != null) v.setOnClickPendingIntent(R.id.w_map, maps(c, p.name, at, 913))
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
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) {
        val (p, heard) = Widgets.latest(c)
        ids.forEach { m.updateAppWidget(it, Widgets.answerCard(c, R.layout.widget_you, p, heard)) }
    }
}

/** The latest answer with a compass picture: how far and which way from this phone's last known place. */
class CompassWidget : AppWidgetProvider() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) {
        val (p, heard) = Widgets.latest(c)
        val done = goAsync()
        c.graph.scope.launch {
            try {
                val me = runCatching { c.graph.location.lastKnown() }.getOrNull()?.at
                val them = heard?.at
                ids.forEach { id ->
                    val v = Widgets.answerCard(c, R.layout.widget_compass, p, heard)
                    if (me != null && them != null && p != null) {
                        v.setImageViewBitmap(R.id.w_compass, compass(me, them, p.name))
                        v.setTextViewText(R.id.w_dist, Geo.relative(me, them))
                    } else {
                        v.setImageViewResource(R.id.w_compass, R.drawable.widget_face)
                        v.setTextViewText(R.id.w_dist, "")
                    }
                    m.updateAppWidget(id, v)
                }
            } finally {
                done.finish()
            }
        }
    }

    /** North is up. A picture redrawn on each answer; it doesn't turn with the phone. */
    private fun compass(me: LatLng, them: LatLng, name: String): Bitmap {
        val s = 300f
        val b = Bitmap.createBitmap(s.toInt(), s.toInt(), Bitmap.Config.ARGB_8888)
        val cv = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        fun fill(color: Long) = p.apply { style = Paint.Style.FILL; this.color = color.toInt(); pathEffect = null }
        cv.drawRoundRect(RectF(0f, 0f, s, s), 34f, 34f, fill(0xFFCBD6FB))
        val cx = s / 2; val cy = s / 2 + 8
        listOf(128f to 0xFFD6DFFCL, 90f to 0xFFE1E8FDL, 50f to 0xFFFFFFFFL).forEach { (r, col) -> cv.drawCircle(cx, cy, r, fill(col)) }
        p.textAlign = Paint.Align.CENTER; p.typeface = Typeface.DEFAULT_BOLD
        cv.drawText("N", cx, 30f, fill(0xFF1B2260).apply { textSize = 24f })
        val a = Math.toRadians(Geo.bearingDeg(me, them))
        val far = Geo.distanceM(me, them) >= 30
        val tx = cx + (if (far) 100f else 0f) * sin(a).toFloat()
        val ty = cy - (if (far) 100f else 0f) * cos(a).toFloat()
        p.apply { style = Paint.Style.STROKE; strokeWidth = 5f; color = 0xFF1B2260.toInt(); strokeCap = Paint.Cap.ROUND; pathEffect = DashPathEffect(floatArrayOf(10f, 10f), 0f) }
        cv.drawLine(cx, cy, tx, ty, p)
        cv.drawCircle(cx, cy, 13f, fill(0xFFFFFFFF)); cv.drawCircle(cx, cy, 9f, fill(0xFF2F6BFF))
        cv.drawCircle(tx, ty, 14f, fill(0xFF1B2260)); cv.drawCircle(tx, ty, 9f, fill(0xFFFFC629))
        // Their name in a yellow tag above (or below, near the top edge) their dot.
        fill(0xFF1B2260).textSize = 22f
        val w = p.measureText(name).coerceAtMost(150f) + 24
        val ly = if (ty < 70) ty + 26 else ty - 52
        val lx = tx.coerceIn(w / 2 + 4, s - w / 2 - 4)
        cv.drawRoundRect(RectF(lx - w / 2, ly, lx + w / 2, ly + 32), 12f, 12f, fill(0xFFFFC629))
        cv.drawText(name.take(12), lx, ly + 23, fill(0xFF1B2260).apply { textSize = 22f })
        return b
    }
}

/** A small tile that asks one person. The person is picked when it's added, and can be changed by holding it. */
class PersonWidget : AppWidgetProvider() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) {
        val g = c.graph
        val finds = g.settings.flow.value.finds
        val last = g.inbox.last.value
        ids.forEach { id ->
            val p = finds.firstOrNull { it.id == personFor(c, id) } ?: finds.singleOrNull()
            val heard = p?.let { last[it.id] }
            val v = RemoteViews(c.packageName, R.layout.widget_person)
            v.setTextViewText(R.id.w_face, p?.name?.take(1)?.uppercase() ?: "?")
            v.setTextViewText(R.id.w_name, p?.name ?: c.getString(R.string.pick_person))
            v.setTextViewText(R.id.w_place, heard?.let { h ->
                listOfNotNull(h.placeName, Widgets.since(c, h.time)).joinToString(" · ")
            } ?: if (p != null) c.getString(R.string.not_asked_yet) else "")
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
