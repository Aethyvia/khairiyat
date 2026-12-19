package app.khairiyat.ui.screens

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.text.format.DateUtils
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import app.khairiyat.R
import app.khairiyat.core.model.Person
import app.khairiyat.graph
import app.khairiyat.notify.ActionReceiver
import app.khairiyat.ui.components.BigButton
import app.khairiyat.ui.components.Card
import app.khairiyat.ui.components.ChoiceCard
import app.khairiyat.ui.components.KScreen
import app.khairiyat.ui.components.Note
import app.khairiyat.ui.components.TopBar
import app.khairiyat.ui.theme.K
import app.khairiyat.ui.theme.KIcons
import app.khairiyat.widget.AskerWidget
import app.khairiyat.widget.CompassWidget
import app.khairiyat.widget.MumWidget
import app.khairiyat.widget.PersonWidget

/** Settings › Widgets: each widget this phone's role uses, with Add to home screen. */
@Composable
fun WidgetsScreen(nav: NavController) {
    val ctx = LocalContext.current
    val s by ctx.graph.settings.flow.collectAsStateWithLifecycle()
    val canPin = AppWidgetManager.getInstance(ctx).isRequestPinAppWidgetSupported
    val title = stringResource(R.string.widgets)
    KScreen {
        TopBar({ nav.popBackStack() }, title)
        Text(title, style = K.t.h1, color = K.c.navy)
        Text(stringResource(R.string.widgets_sub), style = K.t.body1, color = K.c.navy)
        if (!canPin) Note(stringResource(R.string.add_by_hand), KIcons.Check, bg = K.c.white)
        @Composable
        fun WidgetCard(label: Int, sub: Int, add: () -> Unit) = Card {
            // The widget list name is "Khairiyat: latest answer"; here the app name is already clear.
            Text(stringResource(label).substringAfter(": ").replaceFirstChar { it.uppercase() }, style = K.t.h2, color = K.c.navy)
            Text(stringResource(sub), style = K.t.small, color = K.c.muted)
            if (canPin) BigButton(stringResource(R.string.add_home), KIcons.Check, add, height = 56.dp)
        }
        if (s.role.asks) {
            WidgetCard(R.string.w_person, R.string.w_person_sub) { nav.navigate("widget_pick") }
            WidgetCard(R.string.w_answer, R.string.w_answer_sub) { pin(ctx, AskerWidget::class.java) }
            WidgetCard(R.string.w_compass, R.string.w_compass_sub) { pin(ctx, CompassWidget::class.java) }
        }
        if (s.role.shares) WidgetCard(R.string.widget_mum, R.string.w_mum_sub) { pin(ctx, MumWidget::class.java) }
    }
}


/** The phone asks where to put it. [personId]: the tile's person, saved once it's placed. */
fun pin(c: Context, k: Class<out AppWidgetProvider>, personId: String? = null) {
    val done = personId?.let {
        // Mutable: the system adds the new widget's id to it.
        PendingIntent.getBroadcast(c, 950, Intent(c, ActionReceiver::class.java).setAction(ActionReceiver.PINNED).putExtra("arg", it),
            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }
    AppWidgetManager.getInstance(c).requestPinAppWidget(ComponentName(c, k), null, done)
}

/** "Who should this widget ask?" From Settings › Widgets, or when a person tile is added or held. */
@Composable
fun PickPersonScreen(onBack: () -> Unit, current: String?, onPick: (Person) -> Unit) {
    val ctx = LocalContext.current
    val g = ctx.graph
    val s by g.settings.flow.collectAsStateWithLifecycle()
    val last by g.inbox.last.collectAsStateWithLifecycle()
    var picked by remember { mutableStateOf(current ?: s.finds.firstOrNull()?.id) }
    KScreen(bottom = {
        s.finds.firstOrNull { it.id == picked }?.let { p ->
            BigButton(stringResource(R.string.add_widget), KIcons.Check, { onPick(p) })
        }
    }) {
        TopBar(onBack, stringResource(R.string.who_widget))
        Text(stringResource(R.string.who_widget), style = K.t.h1, color = K.c.navy)
        s.finds.forEach { p ->
            val h = last[p.id]
            val sub = h?.let { listOfNotNull(it.placeName, DateUtils.getRelativeTimeSpanString(it.time.toEpochMilli()).toString()).joinToString(" · ") }
                ?: stringResource(R.string.not_asked_yet)
            ChoiceCard(p.name, sub, p.id == picked, { picked = p.id })
        }
    }
}
