package app.khairiyat

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory

/**
 * Debug builds: App Check debug provider. The first run logs a debug token (search Logcat for
 * "DebugAppCheckProvider"); add it in Firebase console → App Check → Manage debug tokens.
 */
object AppCheckSetup {
    fun install(c: Context) {
        if (!BuildConfig.HAS_FIREBASE) return
        FirebaseApp.initializeApp(c)
        FirebaseAppCheck.getInstance().installAppCheckProviderFactory(DebugAppCheckProviderFactory.getInstance())
    }
}
