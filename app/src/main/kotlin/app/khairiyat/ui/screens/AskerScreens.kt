package app.khairiyat.ui.screens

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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import app.khairiyat.R
import app.khairiyat.core.ask.FallbackReason
import app.khairiyat.core.ask.Via
import app.khairiyat.core.geo.Geo
import app.khairiyat.core.mode.ModeState
import app.khairiyat.core.mode.TextsReason
import app.khairiyat.core.model.LatLng
import app.khairiyat.core.model.Person
import app.khairiyat.core.sms.SmsProtocol
import app.khairiyat.core.mode.Plan
import app.khairiyat.graph
import app.khairiyat.notify.ActionReceiver
import app.khairiyat.notify.Notifications
import app.khairiyat.service.MumActions
import app.khairiyat.ui.AskViewModel
import app.khairiyat.ui.Phase
import app.khairiyat.ui.components.Avatar
import app.khairiyat.ui.components.BigButton
import app.khairiyat.ui.components.Card
import app.khairiyat.ui.components.Fact
import app.khairiyat.ui.components.KScreen
import app.khairiyat.ui.components.ListenButton
import app.khairiyat.ui.components.Logo
import app.khairiyat.ui.components.Note
import app.khairiyat.ui.components.Pill
import app.khairiyat.ui.components.PinBubble
import app.khairiyat.ui.components.Radar
import app.khairiyat.ui.components.Step
import app.khairiyat.ui.components.TopBar
import app.khairiyat.ui.theme.K
import app.khairiyat.ui.theme.KIcons
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.maps.android.compose.Circle
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.MarkerComposable
import com.google.maps.android.compose.MarkerState
import com.google.maps.android.compose.rememberCameraPositionState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant
import com.google.android.gms.maps.model.LatLng as GLatLng

private fun GLL(p: LatLng) = GLatLng(p.lat, p.lng)

@Composable
fun precisionText(acc: Float?): Pair<String, String> = when (acc?.let(Geo::precision)) {
    Geo.Precision.VERY_CLOSE -> stringResource(R.string.very_close) to stringResource(R.string.within_street)
    Geo.Precision.ROUGH -> stringResource(R.string.rough) to stringResource(R.string.within_few_streets)
    else -> stringResource(R.string.wide) to stringResource(R.string.within_area)
}

/** One calm line on how this phone is asking right now. Never an alarm: texts always work. */
@Composable
fun ModeLine(m: ModeState) {
    val ctx = LocalContext.current
    val text = when {
        m.isLive -> stringResource(R.string.mode_live)
        m.reason == TextsReason.LIMIT_REACHED -> stringResource(R.string.mode_limit)
        m.reason == TextsReason.OFFLINE -> stringResource(R.string.mode_offline)
        else -> stringResource(R.string.mode_texts)
    }
    Note(text, if (m.isLive) KIcons.Wifi else KIcons.Sms, bg = K.c.paleYellow)
}

/** 2.1 Your home: Where's Mum? */
@Composable
fun AskerHome(nav: NavController) {
    val g = LocalContext.current.graph
    val s by g.settings.flow.collectAsStateWithLifecycle()
    val heard by g.inbox.last.collectAsStateWithLifecycle()
    val mode by g.mode.state.collectAsStateWithLifecycle()
    var me by remember { mutableStateOf<LatLng?>(null) }
    LaunchedEffect(Unit) { me = g.location.lastKnown()?.at }
    val first = s.finds.firstOrNull()
    if (first == null) {
        KScreen {
            TopBar(null, stringResource(R.string.add_first), leading = { Logo() })
            Text(stringResource(R.string.add_first), style = K.t.h1, color = K.c.navy)
            BigButton(stringResource(R.string.add_person), KIcons.Plus, { nav.navigate("add_person") })
        }
        return
    }
    val h = heard[first.id]
    val live = mode.isLive && first.liveToThem
    KScreen {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Logo(); Box(Modifier.weight(1f))
            Pill(stringResource(R.string.settings), KIcons.Sliders, { nav.navigate("settings") }, bg = K.c.paleYellow)
        }
        Text(stringResource(R.string.wheres_x, first.name), style = K.t.hero, color = K.c.navy)
        Card(padding = androidx.compose.foundation.layout.PaddingValues(8.dp)) {
            val at = h?.at
            Radar(first.name, if (me != null && at != null) Geo.bearingDeg(me!!, at) else null,
                if (me != null && at != null) Geo.distanceM(me!!, at) else null, Modifier.height(300.dp))
            Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Fact(KIcons.Pin, h?.placeName ?: if (at != null) stringResource(R.string.place_on_map) else stringResource(R.string.not_asked_yet),
                    h?.let { DateUtils.getRelativeTimeSpanString(it.time.toEpochMilli()).toString() } ?: "", Modifier.weight(1f))
                h?.batteryPct?.let { Fact(KIcons.Battery, "$it%", "") }
            }
        }
        ModeLine(mode)
        BigButton(stringResource(if (live) R.string.see_x_live else R.string.ask_where_x, first.name), KIcons.Send,
            { nav.navigate("ask/${first.id}") }, holdable = false)
        // Scrolls sideways, so a big family never pushes the buttons off screen.
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            s.finds.drop(1).forEach { p ->
                Column(Modifier.clickable { nav.navigate("ask/${p.id}") }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Avatar(p.name); Text(stringResource(R.string.ask_x, p.name), style = K.t.small, color = K.c.navy)
                }
            }
            Column(Modifier.clickable { nav.navigate("add_person") }, horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(56.dp).clip(CircleShape).background(K.c.paleYellow), contentAlignment = Alignment.Center) {
                    Icon(KIcons.Plus, null, tint = K.c.navy)
                }
                Text(stringResource(R.string.add), style = K.t.small, color = K.c.navy)
            }
        }
        if (s.role.shares) Pill(stringResource(R.string.my_sharing), KIcons.Heart, { nav.navigate("mum_home") }, bg = K.c.white)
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
            PersonRow(p.name, p.phone) {
                // Still on your other list: only stops you asking them.
                scope.launch { g.settings.update { st -> st.dropFrom(p.id) { it.copy(findable = false, code = null, familyId = null) } } }
            }
        }
        Pill(stringResource(R.string.add_person), KIcons.Plus, { nav.navigate("add_person") }, bg = K.c.white)
    }
}

/** Add someone to ask: their number, the family code, and (optional) the link code for the live map. */
@Composable
fun AddPersonScreen(nav: NavController, setup: Boolean) {
    val g = LocalContext.current.graph
    val s by g.settings.flow.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var link by remember { mutableStateOf("") }
    var myPhone by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<Int?>(null) }
    var busy by remember { mutableStateOf(false) }
    val pick = rememberContactPicker { n, p -> name = n; phone = p }
    val title = stringResource(R.string.add_person)
    KScreen {
        TopBar({ nav.popBackStack() }, title)
        Text(title, style = K.t.h1, color = K.c.navy)
        Pill(stringResource(R.string.add_from_contacts), KIcons.Plus, pick, bg = K.c.white)
        KField(name, { name = it }, stringResource(R.string.their_name))
        KField(phone, { phone = it }, stringResource(R.string.their_number), number = true)
        KField(code, { code = it.filter(Char::isDigit).take(4) }, stringResource(R.string.family_code_4), number = true)
        if (g.firebase != null) {
            Card {
                Text(stringResource(R.string.link_live_title), style = K.t.title, color = K.c.navy)
                Text(stringResource(R.string.link_live_sub), style = K.t.small, color = K.c.muted)
                KField(link, { link = it.filter(Char::isDigit).take(6) }, stringResource(R.string.link_code_6), number = true)
                if (link.isNotEmpty()) KField(myPhone, { myPhone = it }, stringResource(R.string.your_number), number = true)
            }
        }
        error?.let { Note(stringResource(it), KIcons.Warning) }
        BigButton(stringResource(R.string.save), KIcons.Check, {
            if (name.isBlank() || phone.filter(Char::isDigit).length < 7 || code.length != 4) { error = R.string.add_error; return@BigButton }
            // Mum's phone matches a linked phone to her list by its number: without it, live requests are ignored.
            if (link.isNotEmpty() && myPhone.filter(Char::isDigit).length < 7) { error = R.string.add_error_my_number; return@BigButton }
            busy = true
            scope.launch {
                var liveId: String? = null
                var fid: String? = null
                if (link.length == 6) {
                    val r = runCatching { g.firebase?.joinWithCode(link, s.myName.ifBlank { "Family" }, myPhone) }.getOrNull()
                    if (r == null) { error = R.string.link_failed } else { liveId = r.memberId; fid = r.familyId }
                }
                // Their code and live family stay with them: asking several people never mixes them up,
                // and this phone's own code (for those who find it) is left alone.
                g.settings.update { st ->
                    val same = st.people.firstOrNull { app.khairiyat.core.model.Phones.same(it.phone, phone) }
                    st.copy(people = if (same != null) st.people.map {
                        if (it.id == same.id) it.copy(findable = true, code = code, familyId = fid ?: it.familyId, liveMemberId = liveId ?: it.liveMemberId) else it
                    } else st.people + Person(java.util.UUID.randomUUID().toString(), name.trim(), phone.trim(), canAsk = false,
                        liveMemberId = liveId, findable = true, code = code, familyId = fid))
                }
                busy = false
                if (setup) nav.navigate("perms") else nav.popBackStack()
            }
        })
    }
}

/** 2.2 to 2.6: one ask, from "Asking" to her answer, whichever way it comes. */
@Composable
fun AskFlow(nav: NavController, personId: String, vm: AskViewModel) {
    val g = LocalContext.current.graph
    val person = g.person(personId) ?: run { nav.popBackStack(); return }
    val ui by vm.ui.collectAsStateWithLifecycle()
    // Every way here is an Ask button: carry on with one still running, otherwise ask afresh (never show an old answer).
    LaunchedEffect(personId) { if (ui?.person?.id != personId || ui?.phase !in listOf(Phase.ASKING, Phase.LIVE)) vm.ask(person) }
    val u = ui ?: return
    when (u.phase) {
        Phase.ASKING -> AskingScreen(nav, u)
        Phase.LIVE -> LiveScreen(nav, u, vm)
        Phase.HERE, Phase.LIVE_ENDED -> if (u.fix != null) ReplyScreen(nav, u, vm) else AskingScreen(nav, u)
        Phase.LAST_KNOWN -> if (u.fix != null) ReplyScreen(nav, u, vm) else NoPlaceScreen(nav, u, vm)
        Phase.PAUSED -> PausedScreen(nav, u)
        Phase.NO_REPLY -> NoReplyScreen(nav, u, vm)
    }
}

/** 2.2 Asking. In live mode step 1 says "Asked over the internet"; if it moves to texts, step 1 says so. */
@Composable
private fun AskingScreen(nav: NavController, u: app.khairiyat.ui.AskUi) {
    val ctx = LocalContext.current
    val s by ctx.graph.settings.flow.collectAsStateWithLifecycle()
    val sent = Notifications.time(ctx, u.startedAt)
    val viaLive = u.via == Via.LIVE
    val code = u.person.code ?: s.familyCode
    val title = SmsProtocol.requestText(code, s.replyLanguage).substringBeforeLast(' ')
    KScreen {
        TopBar({ nav.popBackStack() }, title)
        Card(bg = K.c.navy) {
            Text(title, style = K.t.h1, color = K.c.yellow)
            Text(stringResource(R.string.sent_with_code, sent, code), style = K.t.small, color = K.c.white)
        }
        u.switched?.let { SwitchedNote(nav, it) }
        Card {
            Step("1", stringResource(if (viaLive) R.string.asked_internet else R.string.text_sent),
                stringResource(if (viaLive) R.string.texts_ready else R.string.no_internet_needed), true, false)
            Step("2", stringResource(R.string.checking, u.person.name), stringResource(R.string.can_take_minute), false, true)
            Step("3", stringResource(if (viaLive) R.string.live_opens else R.string.answer_comes),
                stringResource(if (viaLive) R.string.shows_30 else R.string.as_normal_text), false, false)
        }
        Note(stringResource(R.string.waiting_note), KIcons.Clock, bg = K.c.white)
    }
}

/** Why this ask went by text. At the daily limit, also why there is one and the way to texts only. */
@Composable
private fun SwitchedNote(nav: NavController, r: FallbackReason) {
    Note(stringResource(switchedText(r)), KIcons.Sms)
    if (r != FallbackReason.LIMIT_REACHED) return
    val g = LocalContext.current.graph
    val s by g.settings.flow.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    Text(stringResource(R.string.limit_why), style = K.t.small, color = K.c.navy)
    if (s.plan == Plan.LIVE_UNTIL_LIMIT) Pill(stringResource(R.string.texts_only_button), KIcons.Sms, {
        scope.launch { g.settings.update { it.copy(plan = Plan.TEXTS_ONLY) } }
    }, bg = K.c.white)
    Pill(stringResource(R.string.support_title), KIcons.Heart, { nav.navigate("support") }, bg = K.c.white)
}

private fun switchedText(r: FallbackReason) = when (r) {
    FallbackReason.LIMIT_REACHED -> R.string.switched_limit
    FallbackReason.TOO_SOON -> R.string.switched_too_soon
    FallbackReason.NO_LIVE_ANSWER -> R.string.switched_no_answer
    FallbackReason.LIVE_WENT_QUIET -> R.string.switched_quiet
    FallbackReason.THEY_MOVED_TO_TEXTS -> R.string.switched_they_texts
    FallbackReason.LIVE_ERROR -> R.string.switched_error
}

/** 2.3 (live) Her place on a live map, for 30 minutes. */
@Composable
private fun LiveScreen(nav: NavController, u: app.khairiyat.ui.AskUi, vm: AskViewModel) {
    val ctx = LocalContext.current
    val fix = u.fix ?: return
    var nowT by remember { mutableStateOf(Instant.now()) }
    LaunchedEffect(Unit) { while (true) { delay(1000); nowT = Instant.now() } }
    val minsLeft = u.liveEndsAt?.let { Duration.between(nowT, it).toMinutes().coerceAtLeast(0) } ?: 0
    val ago = Duration.between(fix.time, nowT).seconds.coerceAtLeast(0)
    val cam = rememberCameraPositionState { position = CameraPosition.fromLatLngZoom(GLL(fix.at), 15f) }
    LaunchedEffect(fix.at) { cam.animate(CameraUpdateFactory.newLatLng(GLL(fix.at)), 600) }
    val marker = remember { MarkerState(GLL(fix.at)) }
    SideEffect { marker.position = GLL(fix.at) }
    Box(Modifier.fillMaxSize().background(K.c.white)) {
        GoogleMap(Modifier.fillMaxSize(), cameraPositionState = cam, uiSettings = MapUiSettings(zoomControlsEnabled = false)) {
            Circle(center = GLL(fix.at), radius = fix.accuracyM.toDouble(), fillColor = K.c.blue.copy(alpha = 0.15f), strokeColor = K.c.blue.copy(alpha = 0.4f))
            MarkerComposable(fix.at, u.person.name, state = marker) { PinBubble(u.person.name) }
        }
        Row(Modifier.fillMaxWidth().safeDrawingPadding().padding(24.dp), verticalAlignment = Alignment.CenterVertically) {
            Pill(stringResource(R.string.back), KIcons.Back, { nav.popBackStack() }, bg = K.c.white)
            Box(Modifier.weight(1f))
            Pill(stringResource(R.string.live_left, minsLeft), null, {}, bg = K.c.navy, fg = K.c.white)
        }
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                .background(K.c.white).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(u.placeName ?: stringResource(R.string.on_the_map), style = K.t.h1, color = K.c.navy)
            Text(stringResource(R.string.updated_ago, ago), style = K.t.small, color = K.c.muted)
            Row {
                u.me?.let { Fact(KIcons.Pin, Geo.distanceText(Geo.distanceM(it, fix.at)), stringResource(R.string.from_you), Modifier.weight(1f)) }
                fix.batteryPct?.let { Fact(KIcons.Battery, "$it%", stringResource(R.string.her_battery), Modifier.weight(1f)) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BigButton(stringResource(R.string.directions), KIcons.Directions, { openDirections(ctx, fix.at) }, Modifier.weight(1f), height = 64.dp)
                BigButton(stringResource(R.string.call), KIcons.Call, { MumActions.call(ctx, u.person.phone) }, Modifier.weight(0.7f),
                    bg = K.c.yellow, fg = K.c.navy, height = 64.dp)
            }
            BigButton(stringResource(R.string.stop_watching), KIcons.Close, { vm.stop(); nav.popBackStack() }, bg = K.c.lilac, fg = K.c.navy, height = 56.dp)
        }
    }
}

fun openDirections(ctx: android.content.Context, at: LatLng) {
    val i = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/dir/?api=1&destination=${at.lat},${at.lng}"))
    runCatching { ctx.startActivity(i) }
}

/** 2.3 / 2.4 Her reply by text: compass worked out on this phone, and a link that opens any map. */
@Composable
private fun ReplyScreen(nav: NavController, u: app.khairiyat.ui.AskUi, vm: AskViewModel) {
    val ctx = LocalContext.current
    val fix = u.fix ?: return
    val old = u.phase == Phase.LAST_KNOWN
    val me = u.me
    val (prec, precSub) = precisionText(fix.accuracyM)
    val place = u.placeName
    val title = if (old) stringResource(R.string.last_seen_at, place ?: stringResource(R.string.place_on_map))
    else place ?: stringResource(R.string.place_on_map)
    val listen = title
    Column(Modifier.fillMaxSize().background(K.c.white).verticalScroll(rememberScrollState())) {
        Box(Modifier.fillMaxWidth().height(380.dp)) {
            Radar(u.person.name, me?.let { Geo.bearingDeg(it, fix.at) }, me?.let { Geo.distanceM(it, fix.at) }, Modifier.fillMaxSize())
            Row(Modifier.fillMaxWidth().safeDrawingPadding().padding(20.dp)) {
                Pill(stringResource(R.string.back), KIcons.Back, { nav.popBackStack() }, bg = K.c.white)
                Box(Modifier.weight(1f)); ListenButton(listen)
            }
        }
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(title, style = K.t.h1, color = K.c.navy)
            if (u.reply?.locationOff == true) {
                Note(stringResource(R.string.their_location_off, u.person.name), KIcons.Warning)
                BigButton(stringResource(R.string.call_x, u.person.name), KIcons.Call, { MumActions.call(ctx, u.person.phone) })
            } else if (old) Text(stringResource(R.string.no_gps_explain), style = K.t.body1, color = K.c.navy)
            val rel = me?.let { Geo.relative(it, fix.at) }
            Text(listOfNotNull(rel, u.reply?.timeText?.let { stringResource(R.string.texted_at, it) }).joinToString(" · "),
                style = K.t.small, color = K.c.muted)
            u.switched?.let { SwitchedNote(nav, it) }
            Row {
                val seenAt = u.reply?.timeText
                if (old && seenAt != null) Fact(KIcons.Clock, seenAt, stringResource(R.string.last_seen), Modifier.weight(1f))
                Fact(KIcons.Pin, prec, precSub, Modifier.weight(1f))
                fix.batteryPct?.let { Fact(KIcons.Battery, "$it%", stringResource(R.string.her_battery), Modifier.weight(1f)) }
            }
            if (old && u.reply != null) Card(bg = K.c.lilac) {
                Text(stringResource(R.string.the_text_she_sent), style = K.t.small, color = K.c.muted)
                Text(u.reply.raw, style = K.t.small, color = K.c.navy)
            }
            BigButton(stringResource(R.string.open_google_maps), KIcons.Directions, {
                runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:${fix.at.lat},${fix.at.lng}?q=${fix.at.lat},${fix.at.lng}(${Uri.encode(u.person.name)})"))) }
            })
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BigButton(stringResource(R.string.ask_again), KIcons.Send, { vm.ask(u.person) }, Modifier.weight(1f), bg = K.c.yellow, fg = K.c.navy, height = 60.dp)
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
        BigButton(stringResource(R.string.ask_again), KIcons.Send, { vm.ask(u.person) }, bg = K.c.white, fg = K.c.navy)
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
        BigButton(stringResource(R.string.ask_again), KIcons.Send, { vm.ask(u.person) }, bg = K.c.white, fg = K.c.navy)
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
    var me by remember { mutableStateOf<LatLng?>(null) }
    LaunchedEffect(Unit) { me = g.location.lastKnown()?.at }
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
