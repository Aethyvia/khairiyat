package app.khairiyat.ui.screens

import app.khairiyat.notify.Ringer
import app.khairiyat.data.Role
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import app.khairiyat.BuildConfig
import app.khairiyat.R
import app.khairiyat.core.mode.Plan
import app.khairiyat.core.mode.Plugin
import app.khairiyat.core.mode.PluginStatus
import app.khairiyat.core.mode.TextsReason
import app.khairiyat.core.model.LatLng
import app.khairiyat.core.model.ReplyLanguage
import app.khairiyat.core.sms.SmsProtocol
import app.khairiyat.data.Accessibility
import app.khairiyat.graph
import app.khairiyat.notify.Notifications
import app.khairiyat.sms.listSims
import app.khairiyat.ui.components.Card
import app.khairiyat.ui.components.ChoiceCard
import app.khairiyat.ui.components.Fact
import app.khairiyat.ui.components.KScreen
import app.khairiyat.ui.components.NavRow
import app.khairiyat.ui.components.Note
import app.khairiyat.ui.components.ToggleRow
import app.khairiyat.ui.components.TopBar
import app.khairiyat.ui.theme.K
import app.khairiyat.ui.theme.KIcons
import kotlinx.coroutines.launch
import java.time.Instant

/** 4.1 Settings. Things set once live here. */
@Composable
fun SettingsScreen(nav: NavController) {
    val ctx = LocalContext.current
    val g = ctx.graph
    val s by g.settings.flow.collectAsStateWithLifecycle()
    val mode by g.mode.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val title = stringResource(R.string.settings)
    val paused = s.pausedUntil?.takeIf { it.isAfter(Instant.now()) }
    KScreen {
        TopBar({ nav.popBackStack() }, title)
        Text(title, style = K.t.h1, color = K.c.navy)
        if (s.role.shares) {
            NavRow(stringResource(R.string.people_who_ask), Notifications.names(ctx, s.helpers.map { it.name }, ""), { nav.navigate("people_edit") }, KIcons.Heart)
            NavRow(stringResource(R.string.saved_places), stringResource(R.string.n_places, s.places.size), { nav.navigate("places") }, KIcons.Pin)
            NavRow(stringResource(R.string.pause_sharing), if (paused != null) stringResource(R.string.paused_until, Notifications.time(ctx, paused))
                else stringResource(R.string.sharing_on), { nav.navigate("pause") }, KIcons.Pause)
        }
        if (s.role.asks) NavRow(stringResource(R.string.people_you_ask), Notifications.names(ctx, s.finds.map { it.name }, ""), { nav.navigate("find_list") }, KIcons.Send)
        NavRow(stringResource(R.string.role_title), stringResource(when (s.role) { Role.FIND -> R.string.role_find; Role.SHARE -> R.string.role_share; Role.BOTH -> R.string.role_both }),
            { nav.navigate("role_edit") }, KIcons.Heart)
        NavRow(stringResource(R.string.accessibility), stringResource(R.string.access_summary), { nav.navigate("access") }, KIcons.TextSize)
        NavRow(stringResource(R.string.language), LangChoice.label(s.language, s.replyLanguage, stringResource(R.string.english_letters)),
            { nav.navigate("language_edit") }, KIcons.Globe)

        Text(stringResource(R.string.for_helper), style = K.t.h2, color = K.c.navy, modifier = Modifier.padding(top = 12.dp))
        Text(stringResource(R.string.for_helper_sub), style = K.t.small, color = K.c.navy)
        Card {
            Text(stringResource(R.string.family_code), style = K.t.title, color = K.c.navy)
            Text(stringResource(R.string.family_code_sub, s.familyCode), style = K.t.small, color = K.c.muted)
        }
        if (s.role.shares) {
            ToggleRow(stringResource(R.string.low_battery_send), stringResource(R.string.at_pct, s.lowBatteryAt), s.lowBatteryAt > 0, {
                scope.launch { g.settings.update { it.copy(lowBatteryAt = if (it.lowBatteryAt > 0) 0 else 10) } }
            })
            ToggleRow(stringResource(R.string.daily_check), stringResource(R.string.daily_check_sub), s.dailyCheck, {
                scope.launch { g.settings.update { it.copy(dailyCheck = !it.dailyCheck) } }
            })
            NavRow(stringResource(R.string.is_it_working), null, { nav.navigate("check") }, KIcons.Check)
        }
        NavRow(stringResource(R.string.reply_text_sim), s.replyLanguage.nativeName, { nav.navigate("reply_text") }, KIcons.Sms)
        NavRow(stringResource(R.string.live_status), stringResource(statusWord(mode.isLive, mode.reason)), { nav.navigate("live_status") }, KIcons.Wifi)
        NavRow(stringResource(R.string.support_title), stringResource(R.string.support_sub), { nav.navigate("support") }, KIcons.Heart)
    }
}

private fun statusWord(live: Boolean, reason: TextsReason?) = when {
    live -> R.string.status_working
    reason == TextsReason.LIMIT_REACHED -> R.string.status_paused
    reason == TextsReason.CHOSEN -> R.string.status_off
    reason == TextsReason.NOT_LINKED -> R.string.status_not_linked
    else -> R.string.status_offline
}

/**
 * 4.3 Live map status (and the free allowance). Explains, in plain words, that the live map
 * uses a free plan everyone shares, pauses when it fills up, comes back by itself, and that
 * texts always work. Also where the family can choose texts only.
 */
@Composable
fun LiveStatusScreen(nav: NavController) {
    val ctx = LocalContext.current
    val g = ctx.graph
    val s by g.settings.flow.collectAsStateWithLifecycle()
    val mode by g.mode.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val title = stringResource(R.string.live_status)
    val word = stringResource(statusWord(mode.isLive, mode.reason))
    KScreen {
        TopBar({ nav.popBackStack() }, title)
        Text(title, style = K.t.h1, color = K.c.navy)
        Card(bg = if (mode.isLive) K.c.navy else K.c.white) {
            Text(word, style = K.t.h2, color = if (mode.isLive) K.c.yellow else K.c.navy)
            Text(
                when {
                    mode.isLive -> stringResource(R.string.live_on_for_family)
                    mode.reason == TextsReason.LIMIT_REACHED -> stringResource(R.string.live_back_at)
                    mode.reason == TextsReason.CHOSEN -> stringResource(R.string.live_chosen_off)
                    mode.reason == TextsReason.NOT_LINKED -> stringResource(R.string.live_not_linked)
                    else -> stringResource(R.string.live_offline)
                },
                style = K.t.body1, color = if (mode.isLive) K.c.white else K.c.navy,
            )
        }
        Text(stringResource(R.string.allowance_explain), style = K.t.body1, color = K.c.navy)
        Note(stringResource(R.string.texts_always_work), KIcons.Sms)
        NavRow(stringResource(R.string.support_title), stringResource(R.string.support_sub), { nav.navigate("support") }, KIcons.Heart)
        if (s.plan == Plan.LIVE_UNTIL_LIMIT && BuildConfig.HAS_FIREBASE && !mode.placeNamesOn && mode.isLive) {
            Note(stringResource(R.string.names_paused), KIcons.Pin, bg = K.c.white)
        }
        if (BuildConfig.HAS_FIREBASE) {
            ToggleRow(stringResource(R.string.use_live_map), stringResource(R.string.use_live_map_sub), s.plan == Plan.LIVE_UNTIL_LIMIT, {
                scope.launch { g.settings.update { it.copy(plan = if (it.plan == Plan.TEXTS_ONLY) Plan.LIVE_UNTIL_LIMIT else Plan.TEXTS_ONLY) } }
            })
            if (s.role.shares && s.plan == Plan.LIVE_UNTIL_LIMIT) NavRow(stringResource(R.string.link_phone), null, { nav.navigate("pair_edit") }, KIcons.Wifi)
            if (s.linked) {
                var confirm by remember { mutableStateOf(false) }
                var failed by remember { mutableStateOf(false) }
                NavRow(stringResource(R.string.unlink_delete), stringResource(R.string.unlink_delete_sub), { confirm = true }, KIcons.Close)
                if (failed) Note(stringResource(R.string.unlink_failed), KIcons.Warning, bg = K.c.white)
                if (confirm) AlertDialog(
                    onDismissRequest = { confirm = false },
                    title = { Text(stringResource(R.string.unlink_delete)) },
                    text = { Text(stringResource(R.string.unlink_confirm)) },
                    confirmButton = {
                        TextButton({
                            confirm = false
                            scope.launch {
                                failed = runCatching { g.firebase?.leaveFamilies(s.families) }.isFailure
                                if (!failed) g.settings.update { st ->
                                    st.copy(familyId = null, plan = Plan.TEXTS_ONLY, people = st.people.map { it.copy(liveMemberId = null, familyId = null) })
                                }
                            }
                        }) { Text(stringResource(R.string.unlink_yes)) }
                    },
                    dismissButton = { TextButton({ confirm = false }) { Text(stringResource(R.string.cancel)) } },
                )
            }
        } else {
            Note(stringResource(R.string.built_texts_only), KIcons.Sms, bg = K.c.white)
        }
    }
}


/** 4.2 Accessibility. */
@Composable
fun AccessScreen(nav: NavController) {
    val g = LocalContext.current.graph
    val s by g.settings.flow.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val a = s.access
    fun set(f: (Accessibility) -> Accessibility) = scope.launch { g.settings.update { it.copy(access = f(it.access)) } }
    val title = stringResource(R.string.access_title)
    KScreen {
        TopBar({ nav.popBackStack() }, title)
        Text(title, style = K.t.h1, color = K.c.navy)
        Text(stringResource(R.string.seeing), style = K.t.h2, color = K.c.navy)
        Card {
            Text(stringResource(R.string.text_size), style = K.t.title, color = K.c.navy)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(R.string.small, R.string.medium, R.string.large).forEachIndexed { i, label ->
                    val on = a.textSize == i
                    Box(Modifier.weight(1f).heightIn(min = 56.dp).clip(RoundedCornerShape(16.dp)).background(if (on) K.c.navy else K.c.lilac)
                        .clickable { set { it.copy(textSize = i) } }, contentAlignment = Alignment.Center) {
                        Text(stringResource(label), style = K.t.title, color = if (on) K.c.white else K.c.navy, textAlign = TextAlign.Center)
                    }
                }
            }
        }
        ToggleRow(stringResource(R.string.high_contrast), stringResource(R.string.high_contrast_sub), a.highContrast, { set { it.copy(highContrast = !it.highContrast) } })
        ToggleRow(stringResource(R.string.bold_text), null, a.bold, { set { it.copy(bold = !it.bold) } })
        Text(stringResource(R.string.hearing), style = K.t.h2, color = K.c.navy)
        ToggleRow(stringResource(R.string.listen_button), stringResource(R.string.listen_button_sub), a.listenButton, { set { it.copy(listenButton = !it.listenButton) } })
        ToggleRow(stringResource(R.string.say_alerts), stringResource(R.string.say_alerts_sub), a.sayAlerts, { set { it.copy(sayAlerts = !it.sayAlerts) } })
        ToggleRow(stringResource(R.string.flash), stringResource(R.string.flash_sub), a.flash, { set { it.copy(flash = !it.flash) } })
        val ctx = LocalContext.current
        ToggleRow(stringResource(R.string.perm_ring), stringResource(R.string.perm_ring_why), a.ringOnSilent, {
            set { it.copy(ringOnSilent = !it.ringOnSilent) }
            // Turning it on needs Do Not Disturb access; send them to Android's page if it isn't given yet.
            if (!a.ringOnSilent && !Ringer.allowed(ctx)) runCatching { ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) }
        })
        Text(stringResource(R.string.touch), style = K.t.h2, color = K.c.navy)
        Card {
            Text(stringResource(R.string.hold_to_press), style = K.t.title, color = K.c.navy)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(R.string.off, R.string.one_sec, R.string.two_sec).forEachIndexed { i, label ->
                    val on = a.holdToPress == i
                    Box(Modifier.weight(1f).heightIn(min = 56.dp).clip(RoundedCornerShape(16.dp)).background(if (on) K.c.navy else K.c.lilac)
                        .clickable { set { it.copy(holdToPress = i) } }, contentAlignment = Alignment.Center) {
                        Text(stringResource(label), style = K.t.title, color = if (on) K.c.white else K.c.navy)
                    }
                }
            }
            Text(stringResource(R.string.hold_sub), style = K.t.small, color = K.c.muted)
        }
        ToggleRow(stringResource(R.string.vibrate), null, a.vibrate, { set { it.copy(vibrate = !it.vibrate) } })
        Text(stringResource(R.string.keep_simple), style = K.t.h2, color = K.c.navy)
        ToggleRow(stringResource(R.string.simple_home), stringResource(R.string.simple_home_sub), a.simpleHome, { set { it.copy(simpleHome = !it.simpleHome) } })
    }
}

/** 4.3 (texts) Reply text and SIM: which SIM pays, which language, and how many texts it costs. */
@Composable
fun ReplyTextScreen(nav: NavController) {
    val ctx = LocalContext.current
    val g = ctx.graph
    val s by g.settings.flow.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val sims = listSims(ctx)
    val sample = SmsProtocol.here(s.replyLanguage, s.places.firstOrNull()?.name ?: "Nani ke ghar", "9:03 pm", 64, LatLng(31.52041, 74.35172), 20f)
    val len = SmsProtocol.length(sample)
    val title = stringResource(R.string.reply_text_sim)
    KScreen {
        TopBar({ nav.popBackStack() }, title)
        Text(title, style = K.t.h1, color = K.c.navy)
        Text(stringResource(R.string.send_from), style = K.t.h2, color = K.c.navy)
        ChoiceCard(stringResource(R.string.phone_default_sim), null, s.simId < 0, { scope.launch { g.settings.update { it.copy(simId = -1) } } })
        sims.forEach { sim ->
            ChoiceCard(sim.label, null, s.simId == sim.id, { scope.launch { g.settings.update { it.copy(simId = sim.id) } } })
        }
        Text(stringResource(R.string.write_in), style = K.t.h2, color = K.c.navy)
        Text(stringResource(R.string.write_in_sub), style = K.t.small, color = K.c.muted)
        ReplyLanguage.entries.forEach { l ->
            ChoiceCard(l.nativeName, stringResource(when {
                l == ReplyLanguage.ROMAN_URDU -> R.string.fits_one_best
                l.latin -> R.string.fits_one
                else -> R.string.needs_two
            }), s.replyLanguage == l, { scope.launch { g.settings.update { it.copy(replyLanguage = l) } } })
        }
        Card {
            Text(stringResource(R.string.what_they_receive), style = K.t.small, color = K.c.muted)
            Text(sample, style = K.t.body1, color = K.c.navy)
            Text(stringResource(R.string.text_count, len.texts, len.used, len.perText * len.texts), style = K.t.small, color = K.c.muted)
        }
        // Families mix languages: a son in English, Mum in Punjabi, Dadi in Urdu.
        ToggleRow(stringResource(R.string.match_asker), stringResource(R.string.match_asker_sub), s.matchAsker,
            { scope.launch { g.settings.update { it.copy(matchAsker = !it.matchAsker) } } })
        if (s.people.isNotEmpty()) {
            Text(stringResource(R.string.each_person_gets), style = K.t.h2, color = K.c.navy)
            s.people.forEach { p ->
                val l = s.languageFor(p)
                Fact(KIcons.Globe, p.name, if (s.matchAsker && p.language == null) stringResource(R.string.lang_until_heard, l.nativeName) else l.nativeName)
            }
        }
    }
}


/** Support Khairiyat: one-time gifts through Google Play. Nothing is unlocked. */
@Composable
fun SupportScreen(nav: NavController) {
    val ctx = LocalContext.current
    val support = ctx.graph.support
    val state by support.state.collectAsStateWithLifecycle()
    val thanks by support.thanks.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { support.load() }
    val title = stringResource(R.string.support_title)
    KScreen {
        TopBar({ nav.popBackStack() }, title)
        Text(title, style = K.t.h1, color = K.c.navy)
        Text(stringResource(R.string.support_explain), style = K.t.body1, color = K.c.navy)
        if (thanks) Note(stringResource(R.string.support_thanks), KIcons.Heart)
        when (val st = state) {
            app.khairiyat.billing.Support.State.Loading -> {}
            app.khairiyat.billing.Support.State.Unavailable -> Note(stringResource(R.string.support_unavailable), KIcons.Warning, bg = K.c.white)
            is app.khairiyat.billing.Support.State.Ready -> st.options.forEach { o ->
                NavRow(o.name, o.oneTimePurchaseOfferDetails?.formattedPrice, {
                    var c = ctx
                    while (c is android.content.ContextWrapper && c !is android.app.Activity) c = c.baseContext
                    (c as? android.app.Activity)?.let { support.thanked(); support.give(it, o) }
                }, KIcons.Heart)
            }
        }
    }
}
