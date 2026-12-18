package app.khairiyat.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.ContactsContract
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import app.khairiyat.BuildConfig
import app.khairiyat.R
import app.khairiyat.core.mode.Plan
import app.khairiyat.core.model.Person
import app.khairiyat.core.model.ReplyLanguage
import app.khairiyat.core.sms.SmsProtocol
import app.khairiyat.data.Role
import app.khairiyat.graph
import app.khairiyat.notify.Speaker
import app.khairiyat.service.SharingService
import app.khairiyat.ui.components.Avatar
import app.khairiyat.ui.components.BigButton
import app.khairiyat.ui.components.Card
import app.khairiyat.ui.components.ChoiceCard
import app.khairiyat.ui.components.KScreen
import app.khairiyat.ui.components.ListenButton
import app.khairiyat.ui.components.Logo
import app.khairiyat.ui.components.Note
import app.khairiyat.ui.components.Pill
import app.khairiyat.ui.components.Step
import app.khairiyat.ui.components.ToggleRow
import app.khairiyat.ui.components.TopBar
import app.khairiyat.ui.theme.K
import app.khairiyat.ui.theme.KIcons
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.UUID

/** 1.1 Opening screen. */
@Composable
fun LaunchScreen(nav: NavController) {
    val s by LocalContext.current.graph.settings.flow.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) {
        delay(1200)
        val next = when {
            !s.setupDone -> "welcome"
            s.role == Role.FIND -> "home"
            else -> "mum_home"
        }
        nav.navigate(next) { popUpTo("launch") { inclusive = true } }
    }
    Box(Modifier.fillMaxSize().background(K.c.yellow), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Logo()
            Text("خیریت", style = K.t.h1, color = K.c.navy)
            Text(stringResource(R.string.tagline), style = K.t.body1, color = K.c.navy)
        }
    }
}

private val liveOffered get() = BuildConfig.HAS_FIREBASE

/** 1.2 Welcome. */
@Composable
fun WelcomeScreen(nav: NavController) {
    val title = stringResource(if (liveOffered) R.string.welcome_title_live else R.string.welcome_title_texts)
    KScreen {
        Row(Modifier.fillMaxWidth()) { Spacer(Modifier.weight(1f)); ListenButton(title) }
        Logo()
        Text("خیریت", style = K.t.h2, color = K.c.navy)
        Text(title, style = K.t.hero, color = K.c.navy)
        Spacer(Modifier.heightIn(min = 8.dp))
        Card {
            Bullet(KIcons.Wifi.takeIf { liveOffered } ?: KIcons.Sms, stringResource(if (liveOffered) R.string.feat_live else R.string.feat_no_internet))
            Bullet(KIcons.Heart, stringResource(R.string.feat_mum_knows))
            Bullet(KIcons.Check, stringResource(if (liveOffered) R.string.feat_free_start else R.string.feat_free_forever))
        }
        BigButton(stringResource(R.string.start), KIcons.ArrowRight, { nav.navigate("language") })
        Text(stringResource(R.string.welcome_note), style = K.t.small, color = K.c.navy, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun Bullet(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = K.c.navy, modifier = Modifier.size(26.dp))
        Text(text, style = K.t.title, color = K.c.navy)
    }
}

/** 1.3 Language and text size, first, so everything after is readable. */
@Composable
fun LanguageScreen(nav: NavController, inSettings: Boolean = false) {
    val g = LocalContext.current.graph
    val s by g.settings.flow.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val title = stringResource(R.string.lang_title)
    KScreen {
        TopBar(if (inSettings) ({ nav.popBackStack() }) else null, title, leading = if (inSettings) null else ({ Logo() }))
        Text(title, style = K.t.hero, color = K.c.navy)
        Text(stringResource(if (liveOffered) R.string.lang_sub_live else R.string.lang_sub_texts), style = K.t.body1, color = K.c.navy)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(KIcons.Globe, null, tint = K.c.navy, modifier = Modifier.size(28.dp))
            Text(stringResource(R.string.choose_language), style = K.t.title, color = K.c.navy)
        }
        // The app's screens and the texts it sends, in the same language. Texts can be changed
        // separately in Settings > Reply text (Roman Urdu fits in one text, so costs least).
        ReplyLanguage.entries.forEach { lang ->
            val on = s.language == lang.tag
            Row(
                Modifier.fillMaxWidth().heightIn(min = 66.dp).clip(RoundedCornerShape(22.dp))
                    .background(if (on) K.c.navy else K.c.white).clickable {
                        scope.launch {
                            g.settings.update { it.copy(language = lang.tag, replyLanguage = lang) }
                            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(lang.tag))
                        }
                    }.padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(if (on) K.c.yellow else K.c.lilac), contentAlignment = Alignment.Center) {
                    Text(lang.nativeName.take(2), style = K.t.title, color = K.c.navy)
                }
                Text(lang.nativeName, style = K.t.button, color = if (on) K.c.white else K.c.navy, modifier = Modifier.weight(1f))
                if (lang.tag != "en" && lang.tag != "ur-Latn") Text(lang.tag, style = K.t.small, color = if (on) K.c.white else K.c.muted)
            }
        }
        ToggleRow(stringResource(R.string.bigger_text), stringResource(R.string.change_later), s.access.textSize == 2, {
            scope.launch { g.settings.update { it.copy(access = it.access.copy(textSize = if (it.access.textSize == 2) 1 else 2)) } }
        }, icon = KIcons.TextSize)
        if (!inSettings) BigButton(stringResource(R.string.start), KIcons.ArrowRight, { nav.navigate("role") })
    }
}

/** 1.4 Whose phone. */
@Composable
fun RoleScreen(nav: NavController) {
    val g = LocalContext.current.graph
    val s by g.settings.flow.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val title = stringResource(R.string.role_title)
    KScreen {
        TopBar({ nav.popBackStack() }, title)
        Text(title, style = K.t.h1, color = K.c.navy)
        listOf(
            Triple(Role.FIND, R.string.role_find, R.string.role_find_sub),
            Triple(Role.SHARE, R.string.role_share, R.string.role_share_sub),
            Triple(Role.BOTH, R.string.role_both, R.string.role_both_sub),
        ).forEach { (r, t, sub) ->
            ChoiceCard(stringResource(t), stringResource(sub), s.role == r, { scope.launch { g.settings.update { it.copy(role = r) } } })
        }
        Note(stringResource(R.string.role_note), KIcons.Heart)
        BigButton(stringResource(R.string.next), KIcons.ArrowRight, {
            nav.navigate(if (s.role.shares) "people" else "add_person?setup=true")
        })
    }
}

/** Picks a phone number from contacts. Returns name and number. */
@Composable
fun rememberContactPicker(onPicked: (String, String) -> Unit): () -> Unit {
    val ctx = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.PickContact()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        val id = ctx.contentResolver.query(uri, arrayOf(ContactsContract.Contacts._ID, ContactsContract.Contacts.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) to it.getString(1) else null
        } ?: return@rememberLauncherForActivityResult
        ctx.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI, arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
            "${ContactsContract.CommonDataKinds.Phone.CONTACT_ID} = ?", arrayOf(id.first), null,
        )?.use { if (it.moveToFirst()) onPicked(id.second ?: "", it.getString(0)) }
    }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) launcher.launch(null) }
    return {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) launcher.launch(null)
        else perm.launch(Manifest.permission.READ_CONTACTS)
    }
}

@Composable
fun KField(value: String, onChange: (String) -> Unit, label: String, number: Boolean = false) {
    OutlinedTextField(
        value, onChange, label = { Text(label, style = K.t.small) }, textStyle = K.t.title, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = if (number) KeyboardType.Number else KeyboardType.Text),
        modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = K.c.white, unfocusedContainerColor = K.c.white,
            focusedBorderColor = K.c.navy, unfocusedBorderColor = K.c.white, focusedTextColor = K.c.navy, unfocusedTextColor = K.c.navy,
        ),
    )
}

/** 1.5 Who can ask (Mum's phone). Only these people get an answer. */
@Composable
fun PeopleScreen(nav: NavController, inSettings: Boolean = false) {
    val g = LocalContext.current.graph
    val s by g.settings.flow.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val pick = rememberContactPicker { name, phone ->
        scope.launch { g.settings.update { it.copy(people = it.people + Person(UUID.randomUUID().toString(), name, phone)) } }
    }
    val title = stringResource(R.string.people_title)
    KScreen {
        TopBar({ nav.popBackStack() }, title)
        Text(title, style = K.t.h1, color = K.c.navy)
        Text(stringResource(R.string.people_sub), style = K.t.body1, color = K.c.navy)
        KField(s.myName, { v -> scope.launch { g.settings.update { it.copy(myName = v) } } }, stringResource(R.string.your_name))
        s.people.forEach { p ->
            ToggleRow(p.name, stringResource(if (p.canAsk) R.string.can_ask else R.string.cant_ask), p.canAsk, {
                scope.launch { g.settings.update { st -> st.copy(people = st.people.map { if (it.id == p.id) it.copy(canAsk = !it.canAsk) else it }) } }
            }, bg = if (p.canAsk) K.c.white else K.c.lilac)
        }
        Pill(stringResource(R.string.add_from_contacts), KIcons.Plus, pick, bg = K.c.white)
        Card(bg = K.c.navy) {
            Text(stringResource(R.string.they_text), style = K.t.small, color = K.c.white)
            Text(SmsProtocol.requestText(s.familyCode, s.replyLanguage), style = K.t.h2, color = K.c.yellow)
            Text(stringResource(R.string.code_note, s.familyCode), style = K.t.small, color = K.c.white)
        }
        if (!inSettings) BigButton(stringResource(R.string.next), KIcons.ArrowRight, {
            nav.navigate(if (liveOffered && s.plan == Plan.LIVE_UNTIL_LIMIT) "pair" else "perms")
        })
    }
}

/** 1.5 (live) Link phones. Needs the internet once; texts work without it. */
@Composable
fun PairScreen(nav: NavController, inSettings: Boolean = false) {
    val g = LocalContext.current.graph
    val s by g.settings.flow.collectAsStateWithLifecycle()
    val online by g.connectivity.online.collectAsStateWithLifecycle()
    var code by remember { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(online) {
        if (!online || code != null) return@LaunchedEffect
        val fb = g.firebase ?: return@LaunchedEffect
        // Mum's own number isn't needed: her list matches linked phones by their numbers.
        runCatching { fb.createPairCode(s.familyId, s.myName.ifBlank { "Mum" }, "") }
            .onSuccess { (c, fid) -> code = c; g.settings.update { it.copy(familyId = fid) } }
            .onFailure { failed = true }
    }
    val title = stringResource(R.string.pair_title)
    KScreen {
        TopBar({ nav.popBackStack() }, title)
        Text(title, style = K.t.h1, color = K.c.navy)
        Text(stringResource(R.string.pair_sub), style = K.t.body1, color = K.c.navy)
        Card {
            Text(stringResource(R.string.type_this_code), style = K.t.small, color = K.c.muted)
            Text(
                code?.let { it.take(3) + " " + it.drop(3) } ?: if (!online || failed) "—" else "…",
                style = K.t.hero.copy(fontSize = 52.sp), color = K.c.navy,
            )
        }
        Note(stringResource(if (!online || failed) R.string.pair_offline else R.string.pair_note), if (!online) KIcons.Sms else KIcons.Wifi)
        BigButton(stringResource(R.string.next), KIcons.ArrowRight, { if (inSettings) nav.popBackStack() else nav.navigate("perms") })
        if (!inSettings) Pill(stringResource(R.string.texts_only_skip), KIcons.Sms, {
            g.scope.launch { g.settings.update { it.copy(plan = Plan.TEXTS_ONLY) } }
            nav.navigate("perms")
        }, bg = K.c.white)
    }
}

/** 1.6 Permissions, each with its reason. */
@Composable
fun PermsScreen(nav: NavController) {
    val ctx = LocalContext.current
    val s by ctx.graph.settings.flow.collectAsStateWithLifecycle()
    var tick by remember { mutableIntStateOf(0) }
    fun has(p: String) = ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED
    val textsOk = remember(tick) { has(Manifest.permission.RECEIVE_SMS) && has(Manifest.permission.SEND_SMS) }
    val fineOk = remember(tick) { has(Manifest.permission.ACCESS_FINE_LOCATION) }
    val bgOk = remember(tick) { Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || has(Manifest.permission.ACCESS_BACKGROUND_LOCATION) }
    val alertsOk = remember(tick) { Build.VERSION.SDK_INT < 33 || has(Manifest.permission.POST_NOTIFICATIONS) }
    val multi = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { tick++ }
    val single = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }
    val title = stringResource(if (s.role.shares) R.string.perms_title_share else R.string.perms_title_find)
    LaunchedEffect(Unit) { while (true) { delay(1500); tick++ } }
    KScreen {
        TopBar({ nav.popBackStack() }, title)
        Text(title, style = K.t.h1, color = K.c.navy)
        PermRow(stringResource(R.string.perm_texts), stringResource(if (s.role.shares) R.string.perm_texts_why_share else R.string.perm_texts_why_find), textsOk) {
            multi.launch(arrayOf(Manifest.permission.RECEIVE_SMS, Manifest.permission.SEND_SMS, Manifest.permission.READ_PHONE_STATE, Manifest.permission.CALL_PHONE))
        }
        PermRow(stringResource(if (s.role.shares) R.string.perm_location_always else R.string.perm_location), stringResource(
            if (!fineOk) R.string.perm_location_why else R.string.perm_location_settings), fineOk && (bgOk || !s.role.shares)) {
            if (!fineOk) multi.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            else single.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        }
        PermRow(stringResource(R.string.perm_alerts), stringResource(R.string.perm_alerts_why), alertsOk) {
            if (Build.VERSION.SDK_INT >= 33) single.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        BigButton(stringResource(R.string.next), KIcons.ArrowRight, { nav.navigate(if (s.role.shares) "awake" else "finish") })
    }
}

@Composable
private fun PermRow(title: String, why: String, ok: Boolean, ask: () -> Unit) {
    Card {
        Text(title, style = K.t.title, color = K.c.navy)
        Text(why, style = K.t.small, color = K.c.muted)
        BigButton(stringResource(if (ok) R.string.allowed else R.string.allow), if (ok) KIcons.Check else null, { if (!ok) ask() },
            bg = if (ok) K.c.yellow else K.c.navy, fg = if (ok) K.c.navy else K.c.white, height = 56.dp)
    }
}

/** 1.7 Stop the phone putting Khairiyat to sleep. Steps depend on the maker. */
@Composable
fun AwakeScreen(nav: NavController, inSettings: Boolean = false) {
    val ctx = LocalContext.current
    val maker = Build.MANUFACTURER.replaceFirstChar { it.uppercase() }
    val (app, step2) = when (maker.lowercase()) {
        "infinix", "tecno", "itel" -> "Phone Master" to R.string.awake_step2_transsion
        "xiaomi", "redmi", "poco" -> "Security" to R.string.awake_step2_xiaomi
        "oppo", "realme", "oneplus" -> "Phone Manager" to R.string.awake_step2_oppo
        "vivo" -> "i Manager" to R.string.awake_step2_vivo
        "samsung" -> "Device care" to R.string.awake_step2_samsung
        "huawei", "honor" -> "Phone Manager" to R.string.awake_step2_oppo
        else -> "Battery" to R.string.awake_step2_other
    }
    val pm = ctx.getSystemService(PowerManager::class.java)
    var ok by remember { mutableStateOf(pm.isIgnoringBatteryOptimizations(ctx.packageName)) }
    LaunchedEffect(Unit) { while (true) { delay(1500); ok = pm.isIgnoringBatteryOptimizations(ctx.packageName) } }
    val title = stringResource(R.string.awake_title)
    KScreen {
        TopBar({ nav.popBackStack() }, title)
        Text(title, style = K.t.h1, color = K.c.navy)
        Text(stringResource(R.string.awake_sub), style = K.t.body1, color = K.c.navy)
        Card {
            Text(stringResource(R.string.your_phone, maker), style = K.t.small, color = K.c.muted)
            Step("1", stringResource(R.string.awake_step1), stringResource(R.string.awake_step1_sub), ok, !ok)
            Step("2", stringResource(R.string.awake_step2_title, app), stringResource(step2), false, ok)
            Step("3", stringResource(R.string.awake_step3), stringResource(R.string.awake_step3_sub), false, false)
        }
        BigButton(stringResource(if (ok) R.string.open_x else R.string.allow_running, app), null, {
            @SuppressLint("BatteryLife")
            val i = if (!ok) Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + ctx.packageName))
            else Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName))
            runCatching { ctx.startActivity(i) }
        }, bg = K.c.white, fg = K.c.navy)
        BigButton(stringResource(R.string.done_next), KIcons.ArrowRight, { if (inSettings) nav.popBackStack() else nav.navigate("test") })
    }
}

/** 1.8 Test it: builds the exact text the family would get, and tries the voice. */
@Composable
fun TestScreen(nav: NavController) {
    val ctx = LocalContext.current
    val g = ctx.graph
    val s by g.settings.flow.collectAsStateWithLifecycle()
    var body by remember { mutableStateOf<String?>(null) }
    var ms by remember { mutableStateOf(0L) }
    var run by remember { mutableIntStateOf(0) }
    LaunchedEffect(run) {
        body = null
        val t0 = System.currentTimeMillis()
        body = g.textResponder.answer(g.responderSettings())
        ms = System.currentTimeMillis() - t0
    }
    val first = s.helpers.firstOrNull()
    val title = stringResource(R.string.test_title)
    KScreen {
        TopBar({ nav.popBackStack() }, title)
        Text(title, style = K.t.h1, color = K.c.navy)
        val b = body
        if (b == null) Note(stringResource(R.string.test_finding), KIcons.Clock)
        else {
            Card(bg = K.c.navy) {
                Text(stringResource(R.string.it_worked), style = K.t.h2, color = K.c.yellow)
                Text(stringResource(R.string.test_took, (ms / 1000).coerceAtLeast(1)), style = K.t.body1, color = K.c.white)
            }
            Card {
                val len = SmsProtocol.length(b)
                Text(stringResource(R.string.test_what, first?.name ?: stringResource(R.string.family), len.texts), style = K.t.small, color = K.c.muted)
                Text(b, style = K.t.body1, color = K.c.navy)
            }
            if (first != null) Pill(stringResource(R.string.test_send, first.name), KIcons.Send, {
                g.smsSender.send(first.phone, b, tag = "test:${first.id}")
            }, bg = K.c.white)
        }
        Pill(stringResource(R.string.voice_check), KIcons.Listen, { Speaker.get(ctx).speak(ctx.getString(R.string.voice_check_say)) }, bg = K.c.white)
        BigButton(stringResource(R.string.finish), KIcons.Check, { nav.navigate("finish") })
        Pill(stringResource(R.string.test_again), null, { run++ }, bg = K.c.lilac)
    }
}

/** Not a screen: marks setup done, starts sharing, and goes home. */
@Composable
fun FinishSetup(nav: NavController) {
    val ctx = LocalContext.current
    val g = ctx.graph
    LaunchedEffect(Unit) {
        g.settings.update { it.copy(setupDone = true) }
        val s = g.settings.current()
        if (s.role.shares) SharingService.start(ctx)
        nav.navigate(if (s.role == Role.FIND) "home" else "mum_home") { popUpTo(0) }
    }
    KScreen { Text("…", style = K.t.h1, color = K.c.navy) }
}
