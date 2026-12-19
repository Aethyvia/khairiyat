package app.khairiyat.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.text.format.DateUtils
import android.widget.RemoteViews
import app.khairiyat.MainActivity
import app.khairiyat.R
import app.khairiyat.graph
import app.khairiyat.notify.ActionReceiver
import app.khairiyat.notify.Notifications

object Widgets {
    fun refresh(c: Context) {
        val m = AppWidgetManager.getInstance(c)
        MumWidget().onUpdate(c, m, m.getAppWidgetIds(ComponentName(c, MumWidget::class.java)))
        AskerWidget().onUpdate(c, m, m.getAppWidgetIds(ComponentName(c, AskerWidget::class.java)))
    }

    internal fun open(c: Context, route: String, req: Int): PendingIntent = PendingIntent.getActivity(
        c, req, Intent(c, MainActivity::class.java).putExtra(MainActivity.EXTRA_ROUTE, route)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
}

/** Mum's widget: I've reached, and Come and get me (which opens the 5-second countdown). */
class MumWidget : AppWidgetProvider() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) {
        val s = c.graph.settings.flow.value
        val who = Notifications.names(c, s.helpers.map { it.name })
        ids.forEach { id ->
            val v = RemoteViews(c.packageName, R.layout.widget_mum)
            v.setTextViewText(R.id.w_status, c.getString(R.string.can_find_you, who).replaceFirstChar { it.uppercase() })
            v.setOnClickPendingIntent(R.id.w_reached, PendingIntent.getBroadcast(
                c, 900, Intent(c, ActionReceiver::class.java).setAction(ActionReceiver.REACHED), PendingIntent.FLAG_IMMUTABLE))
            v.setOnClickPendingIntent(R.id.w_help, Widgets.open(c, "countdown", 901))
            v.setOnClickPendingIntent(R.id.w_status, Widgets.open(c, "mum_home", 902))
            m.updateAppWidget(id, v)
        }
    }
}

/** Your widget: whoever answered last, where they were, and Ask again. */
class AskerWidget : AppWidgetProvider() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) {
        val g = c.graph
        val last = g.inbox.last.value
        val finds = g.settings.flow.value.finds
        val p = finds.maxByOrNull { last[it.id]?.time ?: java.time.Instant.MIN }
        val heard = p?.let { last[it.id] }
        ids.forEach { id ->
            val v = RemoteViews(c.packageName, R.layout.widget_you)
            v.setTextViewText(R.id.w_name, p?.name ?: c.getString(R.string.app_name))
            v.setTextViewText(R.id.w_place, heard?.placeName ?: if (heard?.at != null) c.getString(R.string.place_on_map) else c.getString(R.string.not_asked_yet))
            v.setTextViewText(R.id.w_ago, heard?.let { DateUtils.getRelativeTimeSpanString(it.time.toEpochMilli()) } ?: "")
            if (p != null) v.setOnClickPendingIntent(R.id.w_ask, Widgets.open(c, "ask/${p.id}", 910))
            v.setOnClickPendingIntent(R.id.w_name, Widgets.open(c, "home", 911))
            v.setOnClickPendingIntent(R.id.w_place, Widgets.open(c, if (p != null && heard?.at != null) "answer/${p.id}" else "home", 912))
            v.setOnClickPendingIntent(R.id.w_ago, Widgets.open(c, if (p != null && heard?.at != null) "answer/${p.id}" else "home", 912))
            m.updateAppWidget(id, v)
        }
    }
}
