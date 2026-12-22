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
import app.khairiyat.R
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
        NavRow(stringResource(R.string.widgets), null, { nav.navigate("widgets") }, KIcons.Pin)
        NavRow(stringResource(R.string.accessibility), stringResource(R.string.access_summary), { nav.navigate("access") }, KIcons.TextSize)
        val lang = LangChoice.of(s.language)
        NavRow(stringResource(R.string.language), lang.name, { nav.navigate("language_edit") }, KIcons.Globe)
        if (lang.latinTag != null) {
            val letters = s.language == lang.latinTag
            ToggleRow(stringResource(R.string.english_letters), stringResource(R.string.english_letters_all), letters, {
                scope.launch { LangChoice.set(g.settings, lang, !letters) }
            })
        }

        Text(stringResource(R.string.for_helper), style = K.t.h2, color = K.c.navy, modifier = Modifier.padding(top = 12.dp))
        Text(stringResource(R.string.for_helper_sub), style = K.t.small, color = K.c.navy)
        if (s.role.shares) {
            ToggleRow(stringResource(R.string.low_battery_send), stringResource(R.string.at_pct, s.lowBatteryAt), s.lowBatteryAt > 0, {
                scope.launch { g.settings.update { it.copy(lowBatteryAt = if (it.lowBatteryAt > 0) 0 else 10) } }
            })
            ToggleRow(stringResource(R.string.daily_check), stringResource(R.string.daily_check_sub), s.dailyCheck, {
                scope.launch { g.settings.update { it.copy(dailyCheck = !it.dailyCheck) } }
            })
            NavRow(stringResource(R.string.is_it_working), null, { nav.navigate("check") }, KIcons.Check)
        }
        NavRow(stringResource(R.string.reply_text_sim), LangChoice.replyLabel(s.replyLanguage, stringResource(R.string.english_letters)), { nav.navigate("reply_text") }, KIcons.Sms)
        if (SHOW_SUPPORT) NavRow(stringResource(R.string.support_title), stringResource(R.string.support_sub), { nav.navigate("support") }, KIcons.Heart)
        NavRow(stringResource(R.string.privacy_policy), null, { nav.navigate("privacy") }, KIcons.Check)
    }
}

/** The privacy policy: the website's page, bundled in the app so it opens with no internet. */
@Composable
fun PrivacyScreen(nav: NavController) {
    val ctx = LocalContext.current
    val s by ctx.graph.settings.flow.collectAsStateWithLifecycle()
    val zoom = listOf(100, 115, 135)[s.access.textSize.coerceIn(0, 2)]
    val title = stringResource(R.string.privacy_policy)
    KScreen(scroll = false) {
        TopBar({ nav.popBackStack() }, title)
        androidx.compose.ui.viewinterop.AndroidView({ c ->
            android.webkit.WebView(c).apply {
                settings.textZoom = zoom
                webViewClient = object : android.webkit.WebViewClient() {
                    // Links (email, Google's policy) open in their own apps; the page itself stays here.
                    override fun shouldOverrideUrlLoading(v: android.webkit.WebView, r: android.webkit.WebResourceRequest): Boolean {
                        if (r.url.scheme == "file") return false
                        runCatching { c.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, r.url)) }
                        return true
                    }
                }
                loadUrl("file:///android_asset/privacy.html")
            }
        }, Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(20.dp)))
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
        // Only a phone with two SIMs has a choice. Until one is picked, the phone's usual texting SIM is shown as picked.
        if (sims.size > 1) {
            Text(stringResource(R.string.send_from), style = K.t.h2, color = K.c.navy)
            val usual = android.telephony.SubscriptionManager.getDefaultSmsSubscriptionId()
            sims.forEach { sim ->
                ChoiceCard(stringResource(R.string.sim_n, sim.slot), null, s.simId == sim.id || (s.simId < 0 && sim.id == usual),
                    { scope.launch { g.settings.update { it.copy(simId = sim.id) } } })
            }
        }
        Text(stringResource(R.string.write_in), style = K.t.h2, color = K.c.navy)
        Text(stringResource(R.string.write_in_sub), style = K.t.small, color = K.c.muted)
        // Each language once; English letters is one switch for the languages that have them.
        val cur = LangChoice.forReply(s.replyLanguage)
        val letters = s.replyLanguage == cur.latinReply
        fun setReply(l: ReplyLanguage) { scope.launch { g.settings.update { it.copy(replyLanguage = l) } } }
        LangChoice.all.forEach { c ->
            ChoiceCard(c.name, c.english, c == cur, { setReply(if (letters && c.latinReply != null) c.latinReply else c.reply) })
        }
        cur.latinReply?.let { latin ->
            ToggleRow(stringResource(R.string.english_letters), stringResource(R.string.fits_one_best), letters,
                { setReply(if (letters) cur.reply else latin) })
        }
        Note(stringResource(R.string.texts_cost_note), KIcons.Sms, bg = K.c.white)
        Card {
            Text(stringResource(R.string.what_they_receive), style = K.t.small, color = K.c.muted)
            Text(sample, style = K.t.body1, color = K.c.navy)
            Text(stringResource(R.string.text_count, len.texts, len.used, len.perText * len.texts), style = K.t.small, color = K.c.muted)
        }
        // Families mix languages: a son in English, Mum in Roman Urdu, Dadi in Urdu.
        ToggleRow(stringResource(R.string.match_asker), stringResource(R.string.match_asker_sub), s.matchAsker,
            { scope.launch { g.settings.update { it.copy(matchAsker = !it.matchAsker) } } })
        if (s.people.isNotEmpty()) {
            Text(stringResource(R.string.each_person_gets), style = K.t.h2, color = K.c.navy)
            s.people.forEach { p ->
                val l = s.languageFor(p)
                val name = LangChoice.replyLabel(l, stringResource(R.string.english_letters))
                Fact(KIcons.Globe, p.name, if (s.matchAsker && p.language == null) stringResource(R.string.lang_until_heard, name) else name)
            }
        }
    }
}


/** Gifts are hidden until the Play payments profile and products exist; set to true to bring back Settings → Support. */
const val SHOW_SUPPORT = false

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
        Card {
            Text(stringResource(R.string.next_title), style = K.t.h2, color = K.c.navy)
            listOf(R.string.next_map, R.string.next_online, R.string.next_help).forEach {
                Text("• " + stringResource(it), style = K.t.body1, color = K.c.navy)
            }
        }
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
