package app.khairiyat.ui.screens

import app.khairiyat.notify.Ringer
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
import app.khairiyat.R
import app.khairiyat.core.model.Person
import app.khairiyat.core.model.ReplyLanguage
import app.khairiyat.core.sms.SmsProtocol
import app.khairiyat.data.Role
import app.khairiyat.graph
import app.khairiyat.notify.Speaker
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
import app.khairiyat.core.model.Phones
import app.khairiyat.data.dropFrom
import java.util.UUID

/** 1.1 Opening screen. */
@Composable
fun LaunchScreen(nav: NavController) {
    val ctx = LocalContext.current
    val s by ctx.graph.settings.flow.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) {
        delay(1200)
        val next = when {
            !s.setupDone -> "welcome"
            s.role == Role.FIND -> "home"
            s.role == Role.SHARE -> "mum_home"
            // Both: whichever tab was used last.
            else -> ctx.getSharedPreferences("ui", android.content.Context.MODE_PRIVATE).getString("last_home", null) ?: "mum_home"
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

/** 1.2 Welcome. */
@Composable
fun WelcomeScreen(nav: NavController) {
    val title = stringResource(R.string.welcome_title_texts)
    KScreen {
        Row(Modifier.fillMaxWidth()) { Spacer(Modifier.weight(1f)); ListenButton(title) }
        Logo()
        Text("خیریت", style = K.t.h2, color = K.c.navy)
        Text(title, style = K.t.hero, color = K.c.navy)
        Spacer(Modifier.heightIn(min = 8.dp))
        Card {
            Bullet(KIcons.Sms, stringResource(R.string.feat_no_internet))
            Bullet(KIcons.Heart, stringResource(R.string.feat_mum_knows))
            Bullet(KIcons.Check, stringResource(R.string.feat_package))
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

/** A language. [latinTag]/[latinReply]: the same language in English letters, for screens and texts. */
data class LangChoice(
    val name: String, val english: String?, val tag: String, val reply: ReplyLanguage,
    val latinTag: String? = null, val latinReply: ReplyLanguage? = null,
) {
    companion object {
        // More languages come back once a native speaker has translated every screen.
        val all = listOf(
            LangChoice("English", null, "en", ReplyLanguage.ENGLISH),
            LangChoice("اردو", "Urdu", "ur", ReplyLanguage.URDU, "ur-Latn", ReplyLanguage.ROMAN_URDU),
        )

        /** The language saved as [tag] ("ur-Latn" is Urdu); a removed language counts as English. */
        fun of(tag: String) = all.firstOrNull { it.tag == tag || it.latinTag == tag } ?: all[0]

        /** The language a reply language belongs to, in its script or in English letters. */
        fun forReply(r: ReplyLanguage) = all.firstOrNull { it.reply == r || it.latinReply == r } ?: all[0]

        /** Screens and texts in [c], or in its English letters. Texts can still be set alone in Settings > Reply text. */
        suspend fun set(settings: app.khairiyat.data.SettingsRepository, c: LangChoice, latin: Boolean) {
            val tag = if (latin && c.latinTag != null) c.latinTag else c.tag
            settings.update { it.copy(language = tag, replyLanguage = if (latin && c.latinReply != null) c.latinReply else c.reply) }
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag))
        }

        /**
         * The language the screens are really in. Android keeps its own per-app language (and a phone set to Urdu shows
         * Urdu), so the saved setting can disagree; trusting it made a tap on the shown-as-other language do nothing.
         */
        fun shown(ctx: android.content.Context): String = ctx.resources.configuration.locales[0].let {
            if (it.language == "ur" && it.script == "Latn") "ur-Latn" else it.language
        }

        /** "اردو, English letters" rather than a separate "Roman Urdu". */
        fun replyLabel(r: ReplyLanguage, lettersWord: String) = forReply(r).let { if (r == it.latinReply) "${it.name}, $lettersWord" else it.name }
    }
}

/** 1.3 Language, first, so everything after is readable. Also Settings > Language. */
@Composable
fun LanguageScreen(nav: NavController, inSettings: Boolean = false) {
    val g = LocalContext.current.graph
    val s by g.settings.flow.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val shownTag = LangChoice.shown(LocalContext.current)
    val current = LangChoice.of(shownTag)
    // English letters is its own switch on the Settings screen.
    fun apply(c: LangChoice) {
        if (c != current) scope.launch { LangChoice.set(g.settings, c, false) }
    }
    val title = stringResource(if (inSettings) R.string.language else R.string.lang_title)
    KScreen(bottom = if (inSettings) null else ({ BigButton(stringResource(R.string.start), KIcons.ArrowRight, { nav.navigate("role") }) })) {
        TopBar(if (inSettings) ({ nav.popBackStack() }) else null, title, leading = if (inSettings) null else ({ Logo() }))
        Text(title, style = if (inSettings) K.t.h1 else K.t.hero, color = K.c.navy)
        if (!inSettings) Text(stringResource(R.string.lang_sub_texts), style = K.t.body1, color = K.c.navy)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(KIcons.Globe, null, tint = K.c.navy, modifier = Modifier.size(28.dp))
            Text(stringResource(R.string.choose_language), style = K.t.title, color = K.c.navy)
        }
        // The app's screens and the texts it sends, in the same language. Texts can be changed
        // separately in Settings > Reply text.
        LangChoice.all.forEach { c ->
            val on = c == current
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(if (on) K.c.navy else K.c.white),
            ) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 66.dp).clickable { apply(c) }.padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(if (on) K.c.yellow else K.c.lilac), contentAlignment = Alignment.Center) {
                        Text(c.name.take(2), style = K.t.title, color = K.c.navy)
                    }
                    Text(c.name, style = K.t.button, color = if (on) K.c.white else K.c.navy, modifier = Modifier.weight(1f))
                    // Its name in English, for the family member helping with setup.
                    c.english?.let { Text(it, style = K.t.small, color = if (on) K.c.white else K.c.muted) }
                }
            }
        }
        Text(stringResource(R.string.more_languages), style = K.t.body1, color = K.c.navy)
    }
}

/** 1.4 Whose phone. */
@Composable
fun RoleScreen(nav: NavController, inSettings: Boolean = false) {
    val ctx = LocalContext.current
    val g = ctx.graph
    val s by g.settings.flow.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val was = remember { s.role }
    var pick by remember { mutableStateOf(s.role) }
    val title = stringResource(R.string.role_title)
    KScreen(bottom = {
        BigButton(stringResource(if (inSettings) R.string.save else R.string.next), KIcons.ArrowRight, {
            scope.launch {
                g.settings.update { it.copy(role = pick) }
                when {
                    // A new side needs its own setup steps; they end at the right home.
                    !inSettings || (pick.shares && !was.shares) -> nav.navigate(if (pick.shares) "people" else "add_person?setup=true")
                    pick.asks && s.finds.isEmpty() -> nav.navigate("add_person?setup=true")
                    else -> {
                        nav.navigate(if (pick == Role.FIND) "home" else "mum_home") { popUpTo(0) }
                    }
                }
            }
        })
    }) {
        TopBar({ nav.popBackStack() }, title)
        Text(title, style = K.t.h1, color = K.c.navy)
        listOf(
            Triple(Role.FIND, R.string.role_find, R.string.role_find_sub),
            Triple(Role.SHARE, R.string.role_share, R.string.role_share_sub),
            Triple(Role.BOTH, R.string.role_both, R.string.role_both_sub),
        ).forEach { (r, t, sub) ->
            ChoiceCard(stringResource(t), stringResource(sub), pick == r, { pick = r })
        }
        Note(stringResource(R.string.role_note), KIcons.Heart)
    }
}

/** A name on one of the two lists, with Remove behind a second tap, so a stray tap never drops anyone. */
@Composable
fun PersonRow(name: String, sub: String, onEdit: (() -> Unit)? = null, onRemove: () -> Unit) {
    var sure by remember { mutableStateOf(false) }
    Card {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text(name, style = K.t.title, color = K.c.navy)
                Text(if (sure) stringResource(R.string.remove_q, name) else sub, style = K.t.small, color = K.c.muted)
            }
            if (sure) Pill(stringResource(R.string.cancel), null, { sure = false }, bg = K.c.lilac)
            else if (onEdit != null) Pill(stringResource(R.string.edit), null, onEdit, bg = K.c.lilac)
            Pill(stringResource(R.string.remove), KIcons.Close, { if (sure) onRemove() else sure = true }, bg = if (sure) K.c.yellow else K.c.lilac)
        }
    }
}

/**
 * Picks a phone number from contacts. Returns name and number. Uses the system picker, which
 * shares only the chosen number, so the app never needs permission to read all contacts.
 */
@Composable
fun rememberContactPicker(onPicked: (String, String) -> Unit): () -> Unit {
    val ctx = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val uri = result.data?.data ?: return@rememberLauncherForActivityResult
        ctx.contentResolver.query(
            uri, arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER),
            null, null, null,
        )?.use { if (it.moveToFirst()) onPicked(it.getString(0) ?: "", it.getString(1) ?: "") }
    }
    return {
        runCatching {
            launcher.launch(Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI))
        }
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

/**
 * A phone number as country plus number: "🇵🇰 +92" then "3001234567". [value] and [onChange] use the full
 * number ("+923001234567"). A leading 0 or a pasted +92 is taken care of while typing.
 */
@Composable
fun PhoneField(value: String, onChange: (String) -> Unit) {
    val ctx = LocalContext.current
    val home = remember { app.khairiyat.data.Countries.home(ctx) }
    val start = remember(value) { app.khairiyat.data.Countries.split(value, home) }
    var country by remember { mutableStateOf(start?.first ?: home) }
    var number by remember { mutableStateOf(start?.second ?: value.filter(Char::isDigit).trimStart('0')) }
    // A contact picked later replaces what's shown.
    LaunchedEffect(start) { start?.let { country = it.first; number = it.second } }
    var picking by remember { mutableStateOf(false) }
    fun emit() = onChange(if (number.isEmpty()) "" else "+${country.code}$number")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Pill("${country.flag} +${country.code}", null, { picking = true }, bg = K.c.white)
        Box(Modifier.weight(1f)) {
            KField(number, { typed ->
                val full = typed.trim()
                if (full.startsWith("+") || full.startsWith("00")) {
                    // Pasted with a country code: pick the country from it.
                    app.khairiyat.core.model.Phones.full(full, country.code)?.let { f ->
                        app.khairiyat.data.Countries.split(f, home)?.let { (c, n) -> country = c; number = n }
                    }
                } else number = full.filter(Char::isDigit).trimStart('0')
                emit()
            }, stringResource(R.string.number_hint), number = true)
        }
    }
    if (picking) androidx.compose.ui.window.Dialog({ picking = false }) {
        var q by remember { mutableStateOf("") }
        Column(Modifier.fillMaxWidth().heightIn(max = 560.dp).clip(RoundedCornerShape(24.dp)).background(K.c.paleYellow).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.country), style = K.t.h2, color = K.c.navy)
            KField(q, { q = it }, stringResource(R.string.search_country))
            val shown = app.khairiyat.data.Countries.all.filter {
                q.isBlank() || it.name.contains(q.trim(), ignoreCase = true) || it.code.startsWith(q.trim().removePrefix("+"))
            }
            androidx.compose.foundation.lazy.LazyColumn {
                items(shown.size) { i ->
                    val c = shown[i]
                    Text("${c.flag}  ${c.name}  +${c.code}", style = K.t.body1, color = K.c.navy,
                        modifier = Modifier.fillMaxWidth().clickable { country = c; picking = false; emit() }.padding(vertical = 14.dp))
                }
            }
        }
    }
}

/** 1.5 Who can ask (Mum's phone). Only these people get an answer. */
@Composable
fun PeopleScreen(nav: NavController, inSettings: Boolean = false) {
    val g = LocalContext.current.graph
    val s by g.settings.flow.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val pick = rememberContactPicker { name, phone ->
        scope.launch {
            g.settings.update { st ->
                // Someone you already find goes on this list too, not in twice.
                if (st.people.any { Phones.same(it.phone, phone) }) st.copy(people = st.people.map { if (Phones.same(it.phone, phone)) it.copy(canAsk = true) else it })
                else st.copy(people = st.people + Person(UUID.randomUUID().toString(), name, Phones.full(phone) ?: phone))
            }
        }
    }
    val title = stringResource(R.string.people_title)
    KScreen {
        TopBar({ nav.popBackStack() }, title)
        Text(title, style = K.t.h1, color = K.c.navy)
        Text(stringResource(R.string.people_sub), style = K.t.body1, color = K.c.navy)
        // Typed text lives here; saving is async, and showing the saved value back would jumble fast typing.
        var myName by remember { mutableStateOf(s.myName) }
        KField(myName, { v -> myName = v; scope.launch { g.settings.update { it.copy(myName = v) } } }, stringResource(R.string.your_name))
        s.helpers.forEach { p ->
            PersonRow(p.name, stringResource(R.string.can_ask), { nav.navigate("edit_person/${p.id}") }) {
                // Still on your other list: only stops them finding you.
                scope.launch { g.settings.update { st -> st.dropFrom(p.id) { it.copy(canAsk = false) } } }
            }
        }
        Pill(stringResource(R.string.add_from_contacts), KIcons.Plus, pick, bg = K.c.white)
        Card(bg = K.c.navy) {
            Text(stringResource(R.string.they_text), style = K.t.small, color = K.c.white)
            Text(SmsProtocol.requestText(s.replyLanguage), style = K.t.h2, color = K.c.yellow)
            Text(stringResource(R.string.ask_note), style = K.t.small, color = K.c.white)
        }
        if (!inSettings) BigButton(stringResource(R.string.next), KIcons.ArrowRight, {
            nav.navigate("perms")
        })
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
        // Play's prominent disclosure: say plainly, before the prompt, that location is used while the app is closed.
        val locWhy = if (s.role.shares) stringResource(R.string.perm_location_why_share) + if (fineOk) "\n" + stringResource(R.string.perm_location_settings) else ""
            else stringResource(if (!fineOk) R.string.perm_location_why else R.string.perm_location_settings)
        PermRow(stringResource(if (s.role.shares) R.string.perm_location_always else R.string.perm_location), locWhy, fineOk && (bgOk || !s.role.shares)) {
            if (!fineOk) multi.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            else single.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        }
        PermRow(stringResource(R.string.perm_alerts), stringResource(R.string.perm_alerts_why), alertsOk) {
            if (Build.VERSION.SDK_INT >= 33) single.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        val ringOk = remember(tick) { Ringer.allowed(ctx) }
        PermRow(stringResource(R.string.perm_ring), stringResource(R.string.perm_ring_why), ringOk) {
            runCatching { ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) }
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
        nav.navigate(if (s.role == Role.FIND) "home" else "mum_home") { popUpTo(0) }
    }
    KScreen { Text("…", style = K.t.h1, color = K.c.navy) }
}
