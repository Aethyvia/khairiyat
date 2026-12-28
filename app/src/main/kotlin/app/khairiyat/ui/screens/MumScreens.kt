package app.khairiyat.ui.screens

import androidx.core.content.edit
import app.khairiyat.location.LocationSwitch
import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import app.khairiyat.R
import app.khairiyat.core.model.SavedPlace
import app.khairiyat.core.sms.SmsProtocol
import app.khairiyat.data.Role
import app.khairiyat.graph
import app.khairiyat.notify.Notifications
import app.khairiyat.service.MumActions
import app.khairiyat.sms.Delivery
import app.khairiyat.ui.components.Avatar
import app.khairiyat.ui.components.BigButton
import app.khairiyat.ui.components.SideTabs
import app.khairiyat.ui.components.Card
import app.khairiyat.ui.components.ChoiceCard
import app.khairiyat.ui.components.KScreen
import app.khairiyat.ui.components.ListenButton
import app.khairiyat.ui.components.Logo
import app.khairiyat.ui.components.Note
import app.khairiyat.ui.components.Pill
import app.khairiyat.ui.components.ToggleRow
import app.khairiyat.ui.components.TopBar
import app.khairiyat.ui.theme.K
import app.khairiyat.ui.theme.KIcons
import app.khairiyat.work.Checks
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZonedDateTime
import java.util.UUID

private tailrec fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}

/** Pause and Stop ask to unlock the phone first, so a stranger holding it can't turn sharing off. */
private fun whenUnlocked(ctx: Context, then: () -> Unit) {
    val act = ctx.activity()
    val km = ctx.getSystemService(KeyguardManager::class.java)
    if (act == null || !km.isKeyguardLocked) { then(); return }
    km.requestDismissKeyguard(act, object : KeyguardManager.KeyguardDismissCallback() {
        override fun onDismissSucceeded() = then()
    })
}

/** 3.1 Mum's home: the two buttons she uses most. */
@Composable
fun MumHome(nav: NavController) {
    val ctx = LocalContext.current
    val g = ctx.graph
    val s by g.settings.flow.collectAsStateWithLifecycle()
    var sent by remember { mutableStateOf(false) }
    LaunchedEffect(sent) { if (sent) { delay(6000); sent = false } }
    val first = Notifications.names(ctx, s.helpers.map { it.name })
    val paused = s.pausedUntil?.takeIf { it.isAfter(Instant.now()) }
    LaunchedEffect(Unit) { ctx.getSharedPreferences("ui", Context.MODE_PRIVATE).edit { putString("last_home", "mum_home") } }
    val title = if (paused != null) stringResource(R.string.paused_until, Notifications.time(ctx, paused))
        else stringResource(R.string.can_find_you, first).replaceFirstChar { it.uppercase() }
    KScreen {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Logo(); Spacer(Modifier.weight(1f))
            Pill(stringResource(R.string.settings), KIcons.Sliders, { nav.navigate("settings") }, bg = K.c.white)
        }
        if (s.role == Role.BOTH) SideTabs(sharing = true, paused = paused != null) {
            nav.navigate("home") { popUpTo("mum_home") { inclusive = true }; launchSingleTop = true }
        }
        var locationOn by remember { mutableStateOf(true) }
        LaunchedEffect(Unit) { while (true) { locationOn = LocationSwitch.isOn(ctx); delay(2000) } }
        if (!locationOn) Card(bg = K.c.crimson) {
            Text(stringResource(R.string.location_off_title), style = K.t.h2, color = K.c.white)
            Text(stringResource(R.string.location_off_sub), style = K.t.body1, color = K.c.white)
            BigButton(stringResource(R.string.turn_on_location), KIcons.Pin, { LocationSwitch.turnOn(ctx) }, bg = K.c.white, fg = K.c.navy)
        }
        val asked by g.inbox.asked.collectAsStateWithLifecycle()
        Card {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(if (paused != null) title else stringResource(R.string.sharing_on),
                        style = if (s.role == Role.SHARE) K.t.h1 else K.t.h2, color = K.c.navy)
                    Text(if (paused != null) stringResource(R.string.help_still_works)
                        else stringResource(R.string.can_find_you, first).replaceFirstChar { it.uppercase() }, style = K.t.small, color = K.c.muted)
                }
                if (!s.access.simpleHome) Pill(stringResource(if (paused != null) R.string.resume else R.string.pause),
                    if (paused != null) KIcons.Check else KIcons.Pause, { nav.navigate("pause") }, bg = K.c.lilac)
            }
            asked?.let { a ->
                Text(stringResource(R.string.last_activity, a.name, Notifications.time(ctx, a.time), a.place ?: stringResource(R.string.your_place)),
                    style = K.t.small, color = K.c.navy)
            }
        }
        BigTile(
            if (sent) stringResource(R.string.sent) else stringResource(R.string.reached),
            if (sent) stringResource(R.string.reached_sent, first) else stringResource(R.string.reached_sub, first),
            KIcons.Check, K.c.navy, K.c.yellow,
        ) { MumActions.reached(ctx); sent = true }
        // The only button that always needs a hold: it texts everyone and can't be pressed by a pocket.
        BigTile(stringResource(R.string.come_get_me), stringResource(R.string.texts_everyone), KIcons.Warning, K.c.crimson, K.c.white, minHoldMs = 2000) {
            nav.navigate("countdown")
        }
    }
}

@Composable
private fun BigTile(title: String, sub: String, icon: androidx.compose.ui.graphics.vector.ImageVector, bg: androidx.compose.ui.graphics.Color,
                    badge: androidx.compose.ui.graphics.Color, minHoldMs: Long = 0L, onClick: () -> Unit) {
    val fg = K.c.white
    Box(Modifier.fillMaxWidth().heightIn(min = 150.dp)) {
        BigButton("", null, onClick, Modifier.heightIn(min = 150.dp), bg = bg, fg = fg, height = 150.dp, holdable = true, minHoldMs = minHoldMs)
        Row(Modifier.padding(20.dp).fillMaxWidth().heightIn(min = 110.dp), horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(64.dp).clip(CircleShape).background(badge), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = if (badge == K.c.white) bg else K.c.navy, modifier = Modifier.size(34.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = K.t.h2.copy(fontSize = 30.sp, lineHeight = 32.sp), color = fg)
                Text(sub, style = K.t.small, color = fg)
            }
        }
    }
}

/** 3.2 Help countdown: 5 seconds, then texts everyone and calls. Cancel stops everything. */
@Composable
fun CountdownScreen(nav: NavController) {
    val ctx = LocalContext.current
    val s by ctx.graph.settings.flow.collectAsStateWithLifecycle()
    var left by remember { mutableIntStateOf(5) }
    LaunchedEffect(Unit) {
        while (left > 0) { delay(1000); left-- }
        MumActions.help(ctx)
        nav.navigate("help_sent") { popUpTo("countdown") { inclusive = true } }
    }
    val names = s.helpers.map { it.name }
    val first = names.firstOrNull() ?: stringResource(R.string.family)
    val title = stringResource(R.string.asking_help_in)
    KScreen(bg = K.c.crimson) {
        Row(Modifier.fillMaxWidth()) { Spacer(Modifier.weight(1f)); ListenButton(title, onDark = true) }
        Text(title, style = K.t.h1, color = K.c.white, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        val ring = K.c.crimsonDeep
        Box(Modifier.fillMaxWidth().height(240.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(210.dp)) {
                drawArc(ring, 0f, 360f, false, style = Stroke(16.dp.toPx()))
                drawArc(androidx.compose.ui.graphics.Color.White, -90f, 360f * left / 5f, false,
                    style = Stroke(16.dp.toPx(), cap = StrokeCap.Round), topLeft = Offset.Zero, size = Size(size.width, size.height))
            }
            Text("$left", style = K.t.hero.copy(fontSize = 96.sp, lineHeight = 96.sp), color = K.c.white)
        }
        Text(stringResource(R.string.will_text, Notifications.names(ctx, names, first), first), style = K.t.body1, color = K.c.white,
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.weight(1f))
        BigButton(stringResource(R.string.cancel), KIcons.Close, { nav.popBackStack() }, bg = K.c.white, fg = K.c.navy, height = 100.dp,
            style = K.t.h2)
        Text(stringResource(R.string.cancel_stops), style = K.t.small, color = K.c.white, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    }
}

/** 3.3 Help is on the way: who was texted, who got it, who said they're coming. */
@Composable
fun HelpSentScreen(nav: NavController) {
    val ctx = LocalContext.current
    val g = ctx.graph
    val s by g.settings.flow.collectAsStateWithLifecycle()
    val status by g.smsSender.status.collectAsStateWithLifecycle()
    val coming by g.inbox.coming.collectAsStateWithLifecycle()
    val who = s.helpers.firstOrNull { it.id in coming }
    val title = stringResource(R.string.help_on_way)
    KScreen {
        TopBar({ nav.navigate("mum_home") { popUpTo("mum_home") { inclusive = true } } }, title)
        Text(title, style = K.t.h1, color = K.c.navy)
        if (who != null) Card(bg = K.c.navy) {
            Text(stringResource(R.string.is_coming, who.name), style = K.t.h2, color = K.c.yellow)
            Text(stringResource(R.string.saw_it_at, who.name, Notifications.time(ctx, coming.getValue(who.id))), style = K.t.small, color = K.c.white)
        }
        Card {
            s.helpers.forEach { p ->
                val state = when {
                    p.id in coming -> stringResource(R.string.said_coming)
                    status["help:${p.id}"] == Delivery.DELIVERED -> stringResource(R.string.delivered)
                    status["help:${p.id}"] == Delivery.SENT -> stringResource(R.string.sent)
                    status["help:${p.id}"] == Delivery.FAILED -> stringResource(R.string.not_sent)
                    else -> stringResource(R.string.sending)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Avatar(p.name, bg = K.c.lilac, size = 48.dp)
                    Text(p.name, style = K.t.title, color = K.c.navy, modifier = Modifier.weight(1f))
                    Text(state, style = K.t.small, color = if (status["help:${p.id}"] == Delivery.FAILED) K.c.crimson else K.c.muted)
                }
            }
        }
        s.helpers.firstOrNull()?.let { p -> BigButton(stringResource(R.string.call_x, p.name), KIcons.Call, { MumActions.call(ctx, p.phone) }) }
        BigButton(stringResource(R.string.it_was_mistake), null, {
            MumActions.mistake(ctx); nav.navigate("mum_home") { popUpTo("mum_home") { inclusive = true } }
        }, bg = K.c.white, fg = K.c.navy)
    }
}

/** 3.5 Pause sharing: never an off switch, always an end time. Help still works. */
@Composable
fun PauseScreen(nav: NavController) {
    val ctx = LocalContext.current
    val g = ctx.graph
    val s by g.settings.flow.collectAsStateWithLifecycle()
    val now = ZonedDateTime.now(g.zone)
    val options = listOf(
        R.string.pause_1h to now.plusHours(1),
        R.string.pause_tonight to now.with(LocalTime.of(23, 0)).let { if (it.isAfter(now)) it else it.plusDays(1) },
        R.string.pause_morning to now.plusDays(1).with(LocalTime.of(8, 0)),
    )
    var pick by remember { mutableIntStateOf(0) }
    val until = options[pick].second.toInstant()
    val first = Notifications.names(ctx, s.helpers.map { it.name })
    val paused = s.pausedUntil?.takeIf { it.isAfter(Instant.now()) }
    val title = stringResource(R.string.pause_sharing)
    KScreen {
        TopBar({ nav.popBackStack() }, title)
        Text(title, style = K.t.h1, color = K.c.navy)
        if (paused != null) {
            Note(stringResource(R.string.paused_until, Notifications.time(ctx, paused)), KIcons.Pause, bg = K.c.white)
            BigButton(stringResource(R.string.resume_sharing), KIcons.Check, {
                whenUnlocked(ctx) { g.scope.launch { g.settings.update { it.copy(pausedUntil = null) } }; nav.popBackStack() }
            })
        }
        options.forEachIndexed { i, (label, at) ->
            ChoiceCard(stringResource(label), stringResource(R.string.back_at, Notifications.time(ctx, at.toInstant())), pick == i, { pick = i })
        }
        Card {
            Text(stringResource(R.string.what_x_sees, first), style = K.t.small, color = K.c.muted)
            Text(SmsProtocol.paused(s.replyLanguage, Notifications.time(ctx, until)), style = K.t.body1, color = K.c.navy)
        }
        Note(stringResource(R.string.pause_note), KIcons.Heart)
        BigButton(stringResource(R.string.pause_now), KIcons.Pause, {
            whenUnlocked(ctx) { g.scope.launch { g.settings.update { it.copy(pausedUntil = until) } }; nav.popBackStack() }
        })
    }
}

/** 3.6 Saved places: replies say "At Home", worked out on this phone. */
@Composable
fun PlacesScreen(nav: NavController) {
    val g = LocalContext.current.graph
    val s by g.settings.flow.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var adding by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var big by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val title = stringResource(R.string.saved_places)
    KScreen {
        TopBar({ nav.popBackStack() }, title)
        Text(title, style = K.t.h1, color = K.c.navy)
        Text(stringResource(R.string.places_sub), style = K.t.body1, color = K.c.navy)
        s.places.forEach { p ->
            Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(p.name, style = K.t.title, color = K.c.navy)
                        Text(stringResource(if (p.radiusM <= 80) R.string.small_circle else R.string.big_circle), style = K.t.small, color = K.c.muted)
                    }
                    Pill(stringResource(R.string.remove), KIcons.Close, {
                        scope.launch { g.settings.update { it.copy(places = it.places.filterNot { x -> x.id == p.id }) } }
                    })
                }
            }
        }
        ToggleRow(stringResource(R.string.tell_on_arrive, Notifications.names(LocalContext.current, s.helpers.map { it.name })),
            stringResource(R.string.tell_on_arrive_sub), s.tellOnArrive, {
                scope.launch { g.settings.update { it.copy(tellOnArrive = !it.tellOnArrive) } }
            })
        BigButton(stringResource(R.string.save_here), KIcons.Pin, { adding = true })
    }
    if (adding) AlertDialog(
        onDismissRequest = { adding = false },
        title = { Text(stringResource(R.string.save_here), style = K.t.title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                KField(name, { name = it }, stringResource(R.string.place_name))
                ChoiceCard(stringResource(R.string.small_circle), null, !big, { big = false })
                ChoiceCard(stringResource(R.string.big_circle), null, big, { big = true })
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank() && !busy, onClick = {
                busy = true
                scope.launch {
                    val fix = g.location.current(Duration.ofSeconds(30)) ?: g.location.lastKnown()
                    if (fix != null) g.settings.update {
                        it.copy(places = it.places + SavedPlace(UUID.randomUUID().toString(), name.trim(), fix.at, if (big) 250.0 else 60.0))
                    }
                    busy = false; adding = false; name = ""
                }
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = { adding = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

/** 3.7 Is it working: the silent morning check, shown. */
@Composable
fun CheckScreen(nav: NavController) {
    val ctx = LocalContext.current
    val s by ctx.graph.settings.flow.collectAsStateWithLifecycle()
    var checks by remember { mutableStateOf(Checks.run(ctx)) }
    LaunchedEffect(Unit) { while (true) { delay(2000); checks = Checks.run(ctx) } }
    val bad = checks.count { !it.ok }
    val title = if (bad == 0) stringResource(R.string.all_working) else stringResource(R.string.needs_fixing, bad)
    KScreen {
        TopBar({ nav.popBackStack() }, title)
        Text(title, style = K.t.h1, color = K.c.navy)
        Text(stringResource(R.string.check_sub), style = K.t.body1, color = K.c.navy)
        checks.forEach { c ->
            val (t, okSub, badSub) = when (c.key) {
                "texts" -> Triple(R.string.chk_texts, R.string.checked_today, R.string.chk_texts_bad)
                "location" -> Triple(R.string.chk_location, R.string.checked_today, R.string.chk_location_bad)
                "delivered" -> Triple(R.string.chk_delivered, R.string.checked_today, R.string.chk_delivered_bad)
                else -> Triple(R.string.chk_awake, R.string.checked_today, R.string.chk_awake_bad)
            }
            Card(bg = if (c.ok) K.c.white else K.c.paleYellow) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(if (c.ok) KIcons.Check else KIcons.Warning, null, tint = if (c.ok) K.c.green else K.c.crimson)
                    Column {
                        Text(stringResource(t), style = K.t.title, color = K.c.navy)
                        Text(stringResource(if (c.ok) okSub else badSub), style = K.t.small, color = K.c.muted)
                    }
                }
            }
        }
        if (bad > 0) {
            s.helpers.firstOrNull()?.let { p -> BigButton(stringResource(R.string.call_to_fix, p.name), KIcons.Call, { MumActions.call(ctx, p.phone) }) }
            BigButton(stringResource(R.string.fix_myself), null, { nav.navigate("perms_fix") }, bg = K.c.white, fg = K.c.navy)
        }
    }
}
