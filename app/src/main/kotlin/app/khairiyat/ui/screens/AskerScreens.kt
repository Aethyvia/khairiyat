package app.khairiyat.ui.screens

import androidx.core.content.edit
import app.khairiyat.data.dropFrom
import android.content.Intent
import android.net.Uri
import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import app.khairiyat.sms.Delivery
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import app.khairiyat.R
import app.khairiyat.core.geo.Geo
import app.khairiyat.core.model.LatLng
import app.khairiyat.core.model.Person
import app.khairiyat.core.sms.SmsProtocol
import app.khairiyat.graph
import app.khairiyat.notify.ActionReceiver
import app.khairiyat.notify.Notifications
import app.khairiyat.service.MumActions
import app.khairiyat.ui.AskViewModel
import app.khairiyat.ui.Phase
import app.khairiyat.ui.components.rememberMyPosition
import app.khairiyat.ui.components.Avatar
import app.khairiyat.ui.components.BigButton
import app.khairiyat.ui.components.Card
import app.khairiyat.ui.components.Fact
import app.khairiyat.ui.components.KScreen
import app.khairiyat.ui.components.ListenButton
import app.khairiyat.ui.components.Logo
import app.khairiyat.ui.components.Note
import app.khairiyat.ui.components.Pill
import app.khairiyat.ui.components.Radar
import app.khairiyat.ui.components.Step
import app.khairiyat.ui.components.SideTabs
import app.khairiyat.ui.components.SideBySide
import app.khairiyat.ui.components.TopBar
import app.khairiyat.ui.theme.K
import app.khairiyat.ui.theme.KIcons
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant

@Composable
fun precisionText(acc: Float?): Pair<String, String> = when (acc?.let(Geo::precision)) {
    Geo.Precision.VERY_CLOSE -> stringResource(R.string.very_close) to stringResource(R.string.within_street)
    Geo.Precision.ROUGH -> stringResource(R.string.rough) to stringResource(R.string.within_few_streets)
    else -> stringResource(R.string.wide) to stringResource(R.string.within_area)
}

/** 2.1 Your home: one card per person, whoever needs you first. */
@Composable
fun AskerHome(nav: NavController, vm: AskViewModel) {
    val ctx = LocalContext.current
    val g = ctx.graph
    val s by g.settings.flow.collectAsStateWithLifecycle()
    val heard by g.inbox.last.collectAsStateWithLifecycle()
    val help by g.inbox.help.collectAsStateWithLifecycle()
    val asks by vm.all.collectAsStateWithLifecycle()
    // Answers run out after 10 minutes and "Expires in" counts down, so the cards redraw on their own.
    var nowT by remember { mutableStateOf(Instant.now()) }
    LaunchedEffect(Unit) { while (true) { delay(15_000); nowT = Instant.now() } }
    val prefs = remember { ctx.getSharedPreferences("ui", android.content.Context.MODE_PRIVATE) }
    LaunchedEffect(Unit) { prefs.edit { putString("last_home", "home") } }
    var explain by remember { mutableStateOf<Person?>(null) }
    val follow = { p: Person -> if (prefs.getBoolean("follow_explained", false)) vm.ask(p, true) else explain = p }
    val urgent = help?.takeIf { Duration.between(it.receivedAt, nowT) < Duration.ofHours(2) }
    KScreen {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Logo(); Box(Modifier.weight(1f))
            Pill(stringResource(R.string.settings), KIcons.Sliders, { nav.navigate("settings") }, bg = K.c.paleYellow)
        }
        if (s.role.shares) SideTabs(sharing = false, paused = s.pausedUntil?.isAfter(Instant.now()) == true) {
            nav.navigate("mum_home") { popUpTo("home") { inclusive = true }; launchSingleTop = true }
        }
        if (s.finds.isEmpty()) {
            Text(stringResource(R.string.add_first), style = K.t.hero, color = K.c.navy)
            Text(stringResource(R.string.add_first_sub), style = K.t.body1, color = K.c.navy)
            BigButton(stringResource(R.string.add_first_person), KIcons.Plus, { nav.navigate("add_person") })
        } else {
            Text(stringResource(R.string.where_are_they), style = K.t.hero, color = K.c.navy)
            val rank = { p: Person ->
                when {
                    p.id == urgent?.personId -> 0
                    asks[p.id]?.phase == Phase.LIVE -> 1
                    app.khairiyat.widget.Widgets.shown(heard[p.id], nowT)?.at != null -> 2
                    else -> 3
                }
            }
            s.finds.sortedBy(rank).forEach { p ->
                PersonCard(nav, vm, p, asks[p.id], heard[p.id], urgent?.takeIf { it.personId == p.id }, nowT, follow)
            }
            AddSomeone { nav.navigate("add_person") }
        }
    }
    explain?.let { p ->
        androidx.compose.ui.window.Dialog({ explain = null }) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(K.c.white).padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(stringResource(R.string.follow_q, p.name), style = K.t.h2, color = K.c.navy)
                Text(stringResource(R.string.follow_sheet, p.name), style = K.t.body1, color = K.c.navy)
                BigButton(stringResource(R.string.start_following), KIcons.Directions, {
                    prefs.edit { putBoolean("follow_explained", true) }; explain = null; vm.ask(p, true)
                }, height = 60.dp)
                BigButton(stringResource(R.string.cancel), null, { explain = null }, bg = K.c.lilac, fg = K.c.navy, height = 56.dp)
            }
        }
    }
}

/** One person on the home screen: what's happening with them now, and the buttons for it. */
@Composable
private fun PersonCard(nav: NavController, vm: AskViewModel, p: Person, u: app.khairiyat.ui.AskUi?, last: app.khairiyat.data.LastHeard?,
                       help: app.khairiyat.data.HelpCall?, nowT: Instant, follow: (Person) -> Unit) {
    val ctx = LocalContext.current
    val status = ctx.graph.smsSender.status.collectAsStateWithLifecycle().value["ask:${p.id}"]
    val haptics = LocalHapticFeedback.current
    val ask = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); vm.ask(p, false) }
    val call = { MumActions.call(ctx, p.phone) }
    val h = app.khairiyat.widget.Widgets.shown(last, nowT)
    val shownFor = app.khairiyat.widget.Widgets.SHOWN_FOR
    val battery = { pct: Int? -> pct?.let { ctx.getString(R.string.battery_x, it) } }
    if (help != null) {
        PersonBox(K.c.crimson) {
            CardHead(p.name, stringResource(R.string.needs_you, p.name), help.reply.timeText?.let { stringResource(R.string.pressed_at, it) },
                urgent = true)
            help.reply.placeName?.let { Text(it.replaceFirstChar { c -> c.uppercase() }, style = K.t.h1, color = K.c.white) }
            SideBySide {
                BigButton(stringResource(R.string.call_x, p.name), KIcons.Call, call, bg = K.c.white, fg = K.c.crimson, height = 60.dp)
                BigButton(stringResource(R.string.view), KIcons.Eye, { nav.navigate("help/${p.id}") }, bg = K.c.white, fg = K.c.crimson, height = 60.dp)
            }
        }
        return
    }
    val paused = u?.phase != Phase.LIVE && u?.phase != Phase.ASKING && h?.kind == SmsProtocol.Kind.PAUSED
    PersonBox(if (paused) K.c.lilac else K.c.white) {
        when {
            u?.phase == Phase.LIVE -> {
                val left = u.liveEndsAt?.let { Duration.between(nowT, it).toMinutes().coerceAtLeast(1) } ?: 0
                val ago = u.fix?.time?.let { Duration.between(it, nowT).toMinutes() } ?: 0
                CardHead(p.name, null, listOfNotNull(
                    if (ago < 1) stringResource(R.string.updated_now) else stringResource(R.string.updated_ago, ago.toInt()), battery(u.fix?.batteryPct),
                ).joinToString(" · "))
                Text(u.placeName?.replaceFirstChar { it.uppercase() } ?: stringResource(R.string.place_on_map), style = K.t.h1, color = K.c.navy)
                Chip(stringResource(R.string.live_left, left.toInt()), KIcons.Directions, K.c.lilac)
                SideBySide {
                    BigButton(stringResource(R.string.view), KIcons.Eye, { nav.navigate("follow/${p.id}") }, height = 60.dp)
                    BigButton(stringResource(R.string.stop_watching), null, { vm.stop(p.id) }, bg = K.c.lilac, fg = K.c.navy, height = 60.dp)
                }
            }
            u?.phase == Phase.ASKING && status == Delivery.FAILED -> {
                CardHead(p.name, stringResource(R.string.not_sent_short), stringResource(R.string.check_signal), warn = true)
                BigButton(stringResource(R.string.try_again), KIcons.Send, { vm.ask(p, u.follow) }, height = 60.dp)
            }
            u?.phase == Phase.ASKING -> {
                CardHead(p.name, stringResource(R.string.asking_x, p.name), null)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(20.dp), color = K.c.navy, strokeWidth = 2.dp)
                    Text(stringResource(R.string.can_take_minute), style = K.t.small, color = K.c.muted)
                }
                Text(when (status) {
                    Delivery.DELIVERED -> stringResource(R.string.delivered_to, p.name)
                    Delivery.SENT -> stringResource(R.string.sent_at, Notifications.time(ctx, u.startedAt))
                    else -> stringResource(R.string.sending_now)
                }, style = K.t.small, color = K.c.navy)
            }
            // No reply in 5 minutes: shown as long as an answer would be, then back to Ask.
            u?.phase == Phase.NO_REPLY && u.startedAt.plus(Duration.ofMinutes(5)).plus(shownFor).isAfter(nowT) -> {
                CardHead(p.name, stringResource(R.string.no_answer_yet),
                    stringResource(R.string.asked_ago, Duration.between(u.startedAt, nowT).toMinutes().toInt()))
                SideBySide {
                    BigButton(stringResource(R.string.call_x, p.name), KIcons.Call, call, height = 60.dp)
                    BigButton(stringResource(R.string.ask_again), null, ask, bg = K.c.lilac, fg = K.c.navy, height = 60.dp)
                }
            }
            paused && h != null -> {
                CardHead(p.name, stringResource(R.string.paused_sharing), h.backAt?.let { stringResource(R.string.back_at, it) })
                Text(stringResource(R.string.paused_explain), style = K.t.body1, color = K.c.navy)
                BigButton(stringResource(R.string.call_x, p.name), KIcons.Call, call, height = 60.dp)
                // Not in the mockup: without it, asking again waits 10 minutes for the card to clear.
                BigButton(stringResource(R.string.ask_again), null, ask, bg = K.c.white, fg = K.c.navy, height = 56.dp)
            }
            h != null && h.at == null && (h.kind == SmsProtocol.Kind.HERE || h.kind == SmsProtocol.Kind.LAST_KNOWN) -> {
                CardHead(p.name, stringResource(R.string.their_location_off, p.name), null)
                BigButton(stringResource(R.string.call_x, p.name), KIcons.Call, call, height = 60.dp)
            }
            h?.at != null -> {
                CardHead(p.name, null, listOfNotNull(app.khairiyat.widget.Widgets.since(ctx, h.time), battery(h.batteryPct)).joinToString(" · "))
                Text(h.placeName?.replaceFirstChar { it.uppercase() } ?: stringResource(R.string.place_on_map), style = K.t.h1, color = K.c.navy)
                val secs = Duration.between(nowT, h.time.plus(shownFor)).seconds
                Chip(stringResource(R.string.expires_in, ((secs + 59) / 60).toInt().coerceAtLeast(1)), KIcons.Clock, Color(0xFFFFF1C2), big = true)
                BigButton(stringResource(R.string.view), KIcons.Eye, { nav.navigate("answer/${p.id}") }, height = 60.dp)
                SideBySide {
                    BigButton(stringResource(R.string.ask_again), null, ask, bg = K.c.lilac, fg = K.c.navy, height = 60.dp)
                    BigButton(stringResource(R.string.follow), null, { follow(p) }, bg = K.c.lilac, fg = K.c.navy, height = 60.dp)
                }
            }
            else -> {
                // The answer ran out: back to Ask, with where they were last time.
                val was = last?.takeIf { it.at != null }
                CardHead(p.name, stringResource(if (was != null) R.string.not_asked_recently else R.string.not_asked_yet),
                    was?.let { stringResource(R.string.last_x, it.placeName ?: stringResource(R.string.place_on_map), Notifications.time(ctx, it.time)) })
                SideBySide {
                    BigButton(stringResource(R.string.ask), KIcons.Send, ask, height = 60.dp)
                    BigButton(stringResource(R.string.follow), KIcons.Directions, { follow(p) }, bg = K.c.lilac, fg = K.c.navy, height = 60.dp)
                }
            }
        }
    }
}

/** Add someone: full width, outlined with a dashed line, under the cards. */
@Composable
private fun AddSomeone(onClick: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    val line = K.c.navy
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(shape)
        .drawBehind {
            val w = 2.dp.toPx()
            drawRoundRect(line, topLeft = androidx.compose.ui.geometry.Offset(w / 2, w / 2),
                size = androidx.compose.ui.geometry.Size(size.width - w, size.height - w),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(20.dp.toPx() - w / 2),
                style = androidx.compose.ui.graphics.drawscope.Stroke(w,
                    pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))))
        }
        .clickable(onClick = onClick).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
        Icon(KIcons.Plus, null, tint = K.c.navy, modifier = Modifier.size(24.dp))
        Text(stringResource(R.string.add_person), style = K.t.title, color = K.c.navy)
    }
}

/** A card shaped like a speech bubble, as in the design. */
@Composable
private fun PersonBox(bg: Color, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp, 28.dp, 28.dp, 8.dp)).background(bg).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp), content = content)

@Composable
private fun Chip(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, bg: Color, big: Boolean = false) {
    Row(Modifier.clip(RoundedCornerShape(14.dp)).background(bg).padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = K.c.navy, modifier = Modifier.size(24.dp))
        Text(text, style = if (big) K.t.title.copy(fontSize = 20.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold) else K.t.small, color = K.c.navy)
    }
}

/** Their initial, their name (or "Ali needs you"), what's happening, and a smaller line under it. */
@Composable
private fun CardHead(name: String, line: String?, sub: String?, urgent: Boolean = false, warn: Boolean = false) {
    val fg = if (urgent) K.c.white else K.c.navy
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Avatar(name, bg = if (urgent) K.c.white else K.c.yellow, size = 56.dp)
        Column(Modifier.weight(1f)) {
            if (urgent) Text(line ?: name, style = K.t.h2, color = fg)
            else {
                Text(name, style = K.t.title, color = fg)
                line?.let { Text(it, style = K.t.body1, color = if (warn) K.c.crimson else fg) }
            }
            sub?.let { Text(it, style = K.t.small, color = if (urgent) Color(0xFFFFE3EC) else K.c.muted) }
        }
    }
}

/** Settings > People you ask: the list, with Add. */
@Composable
fun FindListScreen(nav: NavController) {
    val g = LocalContext.current.graph
    val s by g.settings.flow.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val title = stringResource(R.string.people_you_ask)
    KScreen {
        TopBar({ nav.popBackStack() }, title)
        Text(title, style = K.t.h1, color = K.c.navy)
        s.finds.forEach { p ->
            PersonRow(p.name, p.phone, { nav.navigate("edit_person/${p.id}") }) {
                // Still on your other list: only stops you asking them.
                scope.launch { g.settings.update { st -> st.dropFrom(p.id) { it.copy(findable = false) } } }
            }
        }
        Pill(stringResource(R.string.add_person), KIcons.Plus, { nav.navigate("add_person") }, bg = K.c.white)
    }
}

/** Add someone to ask: their name and number. With [editId], changes someone already saved, on either list. */
@Composable
fun AddPersonScreen(nav: NavController, setup: Boolean, editId: String? = null) {
    val g = LocalContext.current.graph
    val scope = rememberCoroutineScope()
    val editing = editId?.let { id -> g.settings.flow.value.people.firstOrNull { it.id == id } }
    var name by remember { mutableStateOf(editing?.name ?: "") }
    var phone by remember { mutableStateOf(editing?.phone ?: "") }
    var error by remember { mutableStateOf<String?>(null) }
    val badInput = stringResource(R.string.add_error)
    val ctx = LocalContext.current
    val pick = rememberContactPicker { n, p -> name = n; phone = app.khairiyat.core.model.Phones.full(p) ?: p }
    val title = stringResource(if (editing != null) R.string.edit_person else R.string.add_person)
    KScreen {
        TopBar({ nav.popBackStack() }, title)
        Text(title, style = K.t.h1, color = K.c.navy)
        Pill(stringResource(R.string.add_from_contacts), KIcons.Plus, pick, bg = K.c.white)
        KField(name, { name = it }, stringResource(R.string.their_name))
        Text(stringResource(R.string.their_number), style = K.t.body1, color = K.c.navy)
        PhoneField(phone) { phone = it }
        error?.let { Note(it, KIcons.Warning) }
        BigButton(stringResource(R.string.save), KIcons.Check, {
            val full = app.khairiyat.core.model.Phones.full(phone)
            if (name.isBlank() || full == null) { error = badInput; return@BigButton }
            val st0 = g.settings.flow.value
            if (editing != null) {
                // Two people on one number would get each other's answers.
                st0.people.firstOrNull { it.id != editing.id && app.khairiyat.core.model.Phones.same(it.phone, full) }
                    ?.let { error = ctx.getString(R.string.number_taken, it.name); return@BigButton }
            }
            scope.launch {
                g.settings.update { st ->
                    if (editing != null) st.copy(people = st.people.map {
                        if (it.id != editing.id) it
                        // A new number may be a new phone: what was learned about the old one (its language, silent texts) starts over.
                        else if (app.khairiyat.core.model.Phones.same(it.phone, full)) it.copy(name = name.trim())
                        else it.copy(name = name.trim(), phone = full, language = null, silentTexts = null)
                    })
                    else {
                        val same = st.people.firstOrNull { app.khairiyat.core.model.Phones.same(it.phone, phone) }
                        st.copy(people = if (same != null) st.people.map {
                            if (it.id == same.id) it.copy(findable = true) else it
                        } else st.people + Person(java.util.UUID.randomUUID().toString(), name.trim(), full, canAsk = false,
                            findable = true))
                    }
                }
                if (setup) nav.navigate("perms") else nav.popBackStack()
            }
        })
    }
}

/** 2.2 to 2.6: one ask, from "Asking" to her answer, whichever way it comes. */
@Composable
fun AskFlow(nav: NavController, personId: String, vm: AskViewModel, follow: Boolean) {
    val g = LocalContext.current.graph
    val person = g.person(personId) ?: run { nav.popBackStack(); return }
    val all by vm.all.collectAsStateWithLifecycle()
    val ui = all[personId]
    // Every way here is an Ask button: carry on with one still running, otherwise ask afresh (never show an old answer).
    // While following, Ask just opens the live screen: it already has their latest place.
    LaunchedEffect(personId, follow) {
        val u = vm.all.value[personId]
        val running = u != null && (u.phase == Phase.LIVE || (u.phase == Phase.ASKING && u.follow == follow))
        if (!running) vm.ask(person, follow)
    }
    val u = ui ?: return
    when (u.phase) {
        Phase.ASKING -> AskingScreen(nav, u, vm)
        Phase.LIVE -> LiveScreen(nav, u, vm)
        Phase.HERE, Phase.LIVE_ENDED -> if (u.fix != null) ReplyScreen(nav, u, vm) else AskingScreen(nav, u, vm)
        Phase.LAST_KNOWN -> if (u.fix != null) ReplyScreen(nav, u, vm) else NoPlaceScreen(nav, u, vm)
        Phase.PAUSED -> PausedScreen(nav, u)
        Phase.NO_REPLY -> NoReplyScreen(nav, u, vm)
    }
}

/** The last answer from someone, in full: opened from the home card or the "answered" notification. */
@Composable
fun AnswerScreen(nav: NavController, personId: String, vm: AskViewModel) {
    val g = LocalContext.current.graph
    val person = g.person(personId) ?: run { nav.popBackStack(); return }
    val h = g.inbox.last.collectAsStateWithLifecycle().value[personId]
    val me = rememberMyPosition()
    val at = h?.at ?: run { nav.popBackStack(); return }
    val u = app.khairiyat.ui.AskUi(person, phase = if (h.kind == SmsProtocol.Kind.LAST_KNOWN) Phase.LAST_KNOWN else Phase.HERE,
        fix = app.khairiyat.core.model.Fix(at, h.accuracyM ?: 0f, h.time, h.batteryPct), placeName = h.placeName, repliedAt = h.time, me = me)
    ReplyScreen(nav, u, vm) { vm.ask(person, false); nav.navigate("home") { popUpTo("home") { inclusive = true }; launchSingleTop = true } }
}

/** 2.2 Asking: the text as it went out, its real status, then the wait for the reply. */
@Composable
private fun AskingScreen(nav: NavController, u: app.khairiyat.ui.AskUi, vm: AskViewModel) {
    val ctx = LocalContext.current
    val g = ctx.graph
    val s by g.settings.flow.collectAsStateWithLifecycle()
    val statuses by g.smsSender.status.collectAsStateWithLifecycle()
    val status = statuses["ask:${u.person.id}"] ?: Delivery.SENDING
    val out = status == Delivery.SENT || status == Delivery.DELIVERED
    // A buzz the moment the phone has actually sent it: the "it went" feeling.
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(out) { if (out) haptics.performHapticFeedback(HapticFeedbackType.LongPress) }
    val text = SmsProtocol.requestText(s.replyLanguage, u.follow)
    KScreen {
        TopBar({ nav.popBackStack() }, stringResource(R.string.to_x, u.person.name))
        Card {
            Text(stringResource(R.string.to_x, u.person.name), style = K.t.small, color = K.c.muted)
            // The text itself, as a sent message bubble.
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                Text(text, style = K.t.title, color = K.c.navy, modifier = Modifier
                    .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 6.dp))
                    .background(if (status == Delivery.FAILED) K.c.lilac else K.c.yellow).padding(horizontal = 16.dp, vertical = 12.dp))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                when (status) {
                    Delivery.SENDING -> {
                        CircularProgressIndicator(Modifier.size(18.dp), color = K.c.navy, strokeWidth = 2.dp)
                        Text(stringResource(R.string.sending_now), style = K.t.small, color = K.c.navy)
                    }
                    Delivery.SENT -> {
                        Icon(KIcons.Check, null, tint = K.c.navy, modifier = Modifier.size(20.dp))
                        Text(stringResource(R.string.sent_at, Notifications.time(ctx, u.startedAt)), style = K.t.small, color = K.c.navy)
                    }
                    Delivery.DELIVERED -> {
                        Icon(KIcons.Check, null, tint = K.c.navy, modifier = Modifier.size(20.dp))
                        Text(stringResource(R.string.delivered_to, u.person.name), style = K.t.small, color = K.c.navy)
                    }
                    Delivery.FAILED -> {
                        Icon(KIcons.Warning, null, tint = K.c.crimson, modifier = Modifier.size(20.dp))
                        Text(stringResource(R.string.not_sent), style = K.t.small, color = K.c.crimson)
                    }
                }
            }
            if (out) Text(stringResource(R.string.in_messages), style = K.t.small, color = K.c.muted)
        }
        if (status == Delivery.FAILED) {
            BigButton(stringResource(R.string.try_again), KIcons.Send, { vm.ask(u.person, u.follow) }, holdable = false)
        } else {
            Note(stringResource(R.string.asking_x, u.person.name) + "\n" + stringResource(R.string.can_take_minute), KIcons.Clock, bg = K.c.white)
        }
    }
}

@Composable
private fun LiveScreen(nav: NavController, u: app.khairiyat.ui.AskUi, vm: AskViewModel) {
    val ctx = LocalContext.current
    val fix = u.fix ?: return
    var nowT by remember { mutableStateOf(Instant.now()) }
    LaunchedEffect(Unit) { while (true) { delay(1000); nowT = Instant.now() } }
    val minsLeft = u.liveEndsAt?.let { Duration.between(nowT, it).toMinutes().coerceAtLeast(0) } ?: 0
    val ago = Duration.between(fix.time, nowT).seconds.coerceAtLeast(0)
    val me = rememberMyPosition() ?: u.me
    Column(Modifier.fillMaxSize().background(K.c.white).verticalScroll(rememberScrollState())) {
        Column(Modifier.fillMaxWidth().background(K.c.radar1)) {
            Row(Modifier.fillMaxWidth().safeDrawingPadding().padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                Pill(stringResource(R.string.back), KIcons.Back, { nav.popBackStack() }, bg = K.c.white)
                Box(Modifier.weight(1f))
                Pill(stringResource(R.string.live_left, minsLeft), null, {}, bg = K.c.navy, fg = K.c.white)
            }
            Radar(u.person.name, me?.let { Geo.bearingDeg(it, fix.at) }, me?.let { Geo.distanceM(it, fix.at) }, Modifier.height(280.dp))
        }
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(u.placeName ?: me?.let { Geo.relative(it, fix.at) } ?: stringResource(R.string.place_on_map), style = K.t.h1, color = K.c.navy)
            Text(if (ago < 60) stringResource(R.string.updated_now) else stringResource(R.string.updated_ago, ago / 60), style = K.t.small, color = K.c.muted)
            Row {
                me?.let { Fact(KIcons.Pin, Geo.distanceText(Geo.distanceM(it, fix.at)), stringResource(R.string.from_you), Modifier.weight(1f)) }
                fix.batteryPct?.let { Fact(KIcons.Battery, "$it%", stringResource(R.string.her_battery), Modifier.weight(1f)) }
            }
            BigButton(stringResource(R.string.open_google_maps), KIcons.Pin, { openMap(ctx, fix.at, u.person.name) })
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BigButton(stringResource(R.string.directions), KIcons.Directions, { openDirections(ctx, fix.at) }, Modifier.weight(1f), height = 64.dp)
                BigButton(stringResource(R.string.call), KIcons.Call, { MumActions.call(ctx, u.person.phone) }, Modifier.weight(0.7f),
                    bg = K.c.yellow, fg = K.c.navy, height = 64.dp)
            }
            BigButton(stringResource(R.string.stop_watching), KIcons.Close, { vm.stop(u.person.id); nav.popBackStack() }, bg = K.c.lilac, fg = K.c.navy, height = 56.dp)
        }
    }
}

/** Opens their position in Google Maps (or any map app). */
fun openMap(ctx: android.content.Context, at: LatLng, name: String) {
    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:${at.lat},${at.lng}?q=${at.lat},${at.lng}(${Uri.encode(name)})"))) }
        .onFailure { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/search/?api=1&query=${at.lat},${at.lng}"))) } }
}

/** Turn-by-turn in Google Maps; the web link if it isn't installed. */
fun openDirections(ctx: android.content.Context, at: LatLng) {
    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=${at.lat},${at.lng}"))) }
        .onFailure { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/dir/?api=1&destination=${at.lat},${at.lng}"))) } }
}

/** 2.3 / 2.4 Her reply by text: compass worked out on this phone, and a link that opens any map. */
@Composable
private fun ReplyScreen(nav: NavController, u: app.khairiyat.ui.AskUi, vm: AskViewModel, askAgain: () -> Unit = { vm.ask(u.person, u.follow) }) {
    val ctx = LocalContext.current
    val timeText = u.reply?.timeText ?: u.repliedAt?.let { Notifications.time(ctx, it) }
    val fix = u.fix ?: return
    val old = u.phase == Phase.LAST_KNOWN
    val me = rememberMyPosition() ?: u.me
    val (prec, precSub) = precisionText(fix.accuracyM)
    val place = u.placeName
    val title = if (old) stringResource(R.string.last_seen_at, place ?: stringResource(R.string.place_on_map))
    else place ?: stringResource(R.string.place_on_map)
    val listen = title
    Column(Modifier.fillMaxSize().background(K.c.white).verticalScroll(rememberScrollState())) {
        // Top bar above the radar, so the pin is never hidden behind a button.
        Column(Modifier.fillMaxWidth().background(K.c.radar1)) {
            Row(Modifier.fillMaxWidth().safeDrawingPadding().padding(20.dp)) {
                Pill(stringResource(R.string.back), KIcons.Back, { nav.popBackStack() }, bg = K.c.white)
                Box(Modifier.weight(1f)); ListenButton(listen)
            }
            Radar(u.person.name, me?.let { Geo.bearingDeg(it, fix.at) }, me?.let { Geo.distanceM(it, fix.at) }, Modifier.height(320.dp))
        }
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(title, style = K.t.h1, color = K.c.navy)
            if (u.reply?.locationOff == true) {
                Note(stringResource(R.string.their_location_off, u.person.name), KIcons.Warning)
                BigButton(stringResource(R.string.call_x, u.person.name), KIcons.Call, { MumActions.call(ctx, u.person.phone) })
            } else if (old) Text(stringResource(R.string.no_gps_explain), style = K.t.body1, color = K.c.navy)
            val rel = me?.let { Geo.relative(it, fix.at) }
            Text(listOfNotNull(rel, timeText?.let { stringResource(R.string.texted_at, it) }).joinToString(" · "),
                style = K.t.small, color = K.c.muted)
            Row {
                val seenAt = timeText
                if (old && seenAt != null) Fact(KIcons.Clock, seenAt, stringResource(R.string.last_seen), Modifier.weight(1f))
                Fact(KIcons.Pin, prec, precSub, Modifier.weight(1f))
                fix.batteryPct?.let { Fact(KIcons.Battery, "$it%", stringResource(R.string.her_battery), Modifier.weight(1f)) }
            }
            if (old && u.reply != null) Card(bg = K.c.lilac) {
                Text(stringResource(R.string.the_text_she_sent), style = K.t.small, color = K.c.muted)
                Text(u.reply.raw, style = K.t.small, color = K.c.navy)
            }
            BigButton(stringResource(R.string.open_google_maps), KIcons.Pin, { openMap(ctx, fix.at, u.person.name) })
            BigButton(stringResource(R.string.directions), KIcons.Directions, { openDirections(ctx, fix.at) }, bg = K.c.white, fg = K.c.navy, height = 60.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BigButton(stringResource(R.string.ask_again), KIcons.Send, askAgain, Modifier.weight(1f), bg = K.c.yellow, fg = K.c.navy, height = 60.dp)
                BigButton(stringResource(R.string.call), KIcons.Call, { MumActions.call(ctx, u.person.phone) }, Modifier.weight(1f), bg = K.c.lilac, fg = K.c.navy, height = 60.dp)
            }
        }
    }
}

/** 2.5 No reply after 5 minutes. Calm: here's what might have happened. */
@Composable
private fun NoReplyScreen(nav: NavController, u: app.khairiyat.ui.AskUi, vm: AskViewModel) {
    val ctx = LocalContext.current
    val last = ctx.graph.inbox.last.collectAsStateWithLifecycle().value[u.person.id]
    val title = stringResource(R.string.no_reply_title)
    KScreen {
        TopBar({ nav.popBackStack() }, title)
        Text(title, style = K.t.h1, color = K.c.navy)
        Text(stringResource(R.string.might_have_happened), style = K.t.body1, color = K.c.navy)
        Card {
            Fact(KIcons.Battery, stringResource(R.string.phone_off),
                last?.batteryPct?.let { stringResource(R.string.last_battery, it, Notifications.time(ctx, last.time)) } ?: "")
            Fact(KIcons.Wifi, stringResource(R.string.no_signal), stringResource(R.string.no_signal_sub))
            Fact(KIcons.Sms, stringResource(R.string.no_balance), stringResource(R.string.no_balance_sub))
        }
        BigButton(stringResource(R.string.call_x, u.person.name), KIcons.Call, { MumActions.call(ctx, u.person.phone) })
        BigButton(stringResource(R.string.ask_again), KIcons.Send, { vm.ask(u.person, u.follow) }, bg = K.c.white, fg = K.c.navy)
    }
}

/** Their reply had no place: no reading and none remembered, often because location is off. */
@Composable
private fun NoPlaceScreen(nav: NavController, u: app.khairiyat.ui.AskUi, vm: AskViewModel) {
    val ctx = LocalContext.current
    val title = if (u.reply?.locationOff == true) stringResource(R.string.their_location_off, u.person.name) else stringResource(R.string.no_gps_explain)
    KScreen {
        TopBar({ nav.popBackStack() }, title)
        Text(title, style = K.t.h2, color = K.c.navy)
        u.reply?.let { r ->
            Card(bg = K.c.lilac) {
                Text(stringResource(R.string.the_text_she_sent), style = K.t.small, color = K.c.muted)
                Text(r.raw, style = K.t.small, color = K.c.navy)
            }
        }
        BigButton(stringResource(R.string.call_x, u.person.name), KIcons.Call, { MumActions.call(ctx, u.person.phone) })
        BigButton(stringResource(R.string.ask_again), KIcons.Send, { vm.ask(u.person, u.follow) }, bg = K.c.white, fg = K.c.navy)
    }
}

/** 2.6 She paused: her choice, not an emergency. */
@Composable
private fun PausedScreen(nav: NavController, u: app.khairiyat.ui.AskUi) {
    val ctx = LocalContext.current
    val title = stringResource(R.string.not_sharing_title, u.person.name)
    KScreen {
        TopBar({ nav.popBackStack() }, title)
        Text(title, style = K.t.h1, color = K.c.navy)
        Text(stringResource(R.string.paused_explain), style = K.t.body1, color = K.c.navy)
        Card {
            Text(stringResource(R.string.her_reply), style = K.t.small, color = K.c.muted)
            Text(stringResource(R.string.not_sharing_back, u.backAt ?: "…"), style = K.t.title, color = K.c.navy)
        }
        BigButton(stringResource(R.string.call_x, u.person.name), KIcons.Call, { MumActions.call(ctx, u.person.phone) })
        BigButton(stringResource(R.string.send_message), KIcons.Sms, {
            runCatching { ctx.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${u.person.phone}"))) }
        }, bg = K.c.white, fg = K.c.navy)
    }
}

/** 2.7 She needs help. Opens over the lock screen with an alarm. */
@Composable
fun HelpAlertScreen(nav: NavController, personId: String) {
    val ctx = LocalContext.current
    val g = ctx.graph
    val call by g.inbox.help.collectAsStateWithLifecycle()
    val person: Person = g.person(personId) ?: run { nav.popBackStack(); return }
    val r = call?.reply
    val me = rememberMyPosition()
    var coming by remember { mutableStateOf(false) }
    val title = stringResource(R.string.needs_you, person.name)
    KScreen(bg = K.c.crimson) {
        TopBar(null, title, onDark = true, leading = { Logo(onDark = true) })
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(KIcons.Warning, null, tint = K.c.white, modifier = Modifier.size(52.dp))
            Text(title, style = K.t.hero, color = K.c.white)
        }
        Text(stringResource(R.string.pressed_help, r?.timeText ?: ""), style = K.t.body1, color = K.c.white)
        val at = r?.at
        if (r != null && at != null) Card(padding = androidx.compose.foundation.layout.PaddingValues(8.dp)) {
            Radar(person.name, me?.let { Geo.bearingDeg(it, at) }, me?.let { Geo.distanceM(it, at) }, Modifier.height(240.dp))
            val (p, _) = precisionText(r.accuracyM)
            Fact(KIcons.Clinic, r.placeName ?: stringResource(R.string.place_on_map), listOfNotNull(p, r.batteryPct?.let { stringResource(R.string.battery_x, it) }).joinToString(" · "), Modifier.padding(10.dp))
        }
        BigButton(stringResource(R.string.call_x_now, person.name), KIcons.Call, { MumActions.call(ctx, person.phone) }, bg = K.c.yellow, fg = K.c.navy)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BigButton(stringResource(R.string.directions), KIcons.Directions, { r?.at?.let { openDirections(ctx, it) } }, Modifier.weight(1f),
                bg = K.c.white, fg = K.c.navy, height = 60.dp)
            BigButton(stringResource(if (coming) R.string.sent else R.string.im_coming), KIcons.Send, {
                if (!coming) { ActionReceiver.iAmComing(ctx, person.id); coming = true }
            }, Modifier.weight(1f), bg = K.c.white, fg = K.c.navy, height = 60.dp)
        }
        Text(stringResource(R.string.coming_tells_all), style = K.t.small, color = K.c.white)
    }
}
