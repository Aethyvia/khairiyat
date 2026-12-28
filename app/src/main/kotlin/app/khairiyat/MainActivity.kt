package app.khairiyat

import app.khairiyat.notify.Notifications
import app.khairiyat.location.LocationSwitch
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.khairiyat.ui.AskViewModel
import app.khairiyat.ui.screens.AccessScreen
import app.khairiyat.ui.screens.AddPersonScreen
import app.khairiyat.ui.screens.AskFlow
import app.khairiyat.ui.screens.AnswerScreen
import app.khairiyat.ui.screens.FindListScreen
import app.khairiyat.ui.screens.AskerHome
import app.khairiyat.ui.screens.AwakeScreen
import app.khairiyat.ui.screens.CheckScreen
import app.khairiyat.ui.screens.CountdownScreen
import app.khairiyat.ui.screens.FinishSetup
import app.khairiyat.ui.screens.HelpAlertScreen
import app.khairiyat.ui.screens.HelpSentScreen
import app.khairiyat.ui.screens.LanguageScreen
import app.khairiyat.ui.screens.LaunchScreen
import app.khairiyat.ui.screens.PrivacyScreen
import app.khairiyat.ui.screens.PickPersonScreen
import app.khairiyat.ui.screens.WidgetsScreen
import app.khairiyat.ui.screens.pin
import app.khairiyat.widget.PersonWidget
import app.khairiyat.ui.screens.MumHome
import app.khairiyat.ui.screens.PauseScreen
import app.khairiyat.ui.screens.PeopleScreen
import app.khairiyat.ui.screens.PermsScreen
import app.khairiyat.ui.screens.PlacesScreen
import app.khairiyat.ui.screens.ReplyTextScreen
import app.khairiyat.ui.screens.RoleScreen
import app.khairiyat.ui.screens.SettingsScreen
import app.khairiyat.ui.screens.TestScreen
import app.khairiyat.ui.screens.WelcomeScreen
import app.khairiyat.ui.theme.KhairiyatTheme

class MainActivity : AppCompatActivity() {
    private val route = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handle(intent)
        setContent {
            val settings by graph.settings.flow.collectAsStateWithLifecycle()
            KhairiyatTheme(settings.access) { AppNav(route.value) { route.value = null } }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(i: Intent?) {
        val r = i?.getStringExtra(EXTRA_ROUTE) ?: return
        if (r == Notifications.LOCATION_ROUTE) { LocationSwitch.turnOn(this); return }
        // Only a help alarm opens over the lock screen; Pause and Stop ask to unlock first.
        val help = r.startsWith("help/")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(help)
            setTurnScreenOn(help)
        } else {
            @Suppress("DEPRECATION")
            val flags = WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            if (help) window.addFlags(flags) else window.clearFlags(flags)
        }
        route.value = r
    }

    companion object {
        const val EXTRA_ROUTE = "route"
    }
}

@Composable
fun AppNav(deepLink: String?, consumed: () -> Unit) {
    val nav = rememberNavController()
    val ask: AskViewModel = viewModel()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(deepLink) {
        // Opening from a notification or widget skips the opening screen. Home goes underneath, so Back lands there.
        if (deepLink != null) {
            val role = ctx.graph.settings.current().role
            // Both: the tab the link belongs to, so Back from an answer lands on Find family.
            val finding = listOf("home", "ask/", "follow/", "answer/", "help/").any { deepLink.startsWith(it) }
            val home = if (role == app.khairiyat.data.Role.FIND || (role == app.khairiyat.data.Role.BOTH && finding)) "home" else "mum_home"
            runCatching {
                nav.navigate(home) { popUpTo(nav.graph.id) { inclusive = true } }
                if (deepLink != home) nav.navigate(deepLink)
            }
            consumed()
        }
    }
    NavHost(nav, startDestination = "launch") {
        // 1. Setup
        composable("launch") { LaunchScreen(nav) }
        composable("welcome") { WelcomeScreen(nav) }
        composable("language") { LanguageScreen(nav) }
        composable("role") { RoleScreen(nav) }
        composable("people") { PeopleScreen(nav) }
        composable("perms") { PermsScreen(nav) }
        composable("awake") { AwakeScreen(nav) }
        composable("test") { TestScreen(nav) }
        composable("finish") { FinishSetup(nav) }
        // 2. Your phone
        composable("home") { AskerHome(nav, ask) }
        composable("add_person?setup={setup}", listOf(navArgument("setup") { type = NavType.BoolType; defaultValue = false })) {
            AddPersonScreen(nav, it.arguments?.getBoolean("setup") ?: false)
        }
        composable("edit_person/{id}") { AddPersonScreen(nav, setup = false, editId = it.arguments?.getString("id")) }
        composable("ask/{id}") { AskFlow(nav, it.arguments?.getString("id") ?: "", ask, follow = false) }
        composable("follow/{id}") { AskFlow(nav, it.arguments?.getString("id") ?: "", ask, follow = true) }
        composable("answer/{id}") { AnswerScreen(nav, it.arguments?.getString("id") ?: "", ask) }
        composable("help/{id}") { HelpAlertScreen(nav, it.arguments?.getString("id") ?: "") }
        // 3. Mum's phone
        composable("mum_home") { MumHome(nav) }
        composable("countdown") { CountdownScreen(nav) }
        composable("help_sent") { HelpSentScreen(nav) }
        composable("pause") { PauseScreen(nav) }
        composable("places") { PlacesScreen(nav) }
        composable("check") { CheckScreen(nav) }
        composable("perms_fix") { PermsScreen(nav) }
        // 4. Settings
        composable("settings") { SettingsScreen(nav) }
        composable("access") { AccessScreen(nav) }
        composable("reply_text") { ReplyTextScreen(nav) }
        composable("privacy") { PrivacyScreen(nav) }
        composable("widgets") { WidgetsScreen(nav) }
        composable("widget_pick") {
            val ctx = androidx.compose.ui.platform.LocalContext.current
            PickPersonScreen({ nav.popBackStack() }, null) { p -> pin(ctx, PersonWidget::class.java, p.id); nav.popBackStack() }
        }
        composable("people_edit") { PeopleScreen(nav, inSettings = true) }
        composable("find_list") { FindListScreen(nav) }
        composable("role_edit") { RoleScreen(nav, inSettings = true) }
        composable("language_edit") { LanguageScreen(nav, inSettings = true) }
        composable("awake_edit") { AwakeScreen(nav, inSettings = true) }
    }
}
