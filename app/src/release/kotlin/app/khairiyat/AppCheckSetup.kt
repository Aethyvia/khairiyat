package app.khairiyat

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory

/**
 * Release builds: only the real Khairiyat app, installed from Play, can use the family's Firebase.
 * This stops anyone else from using up the shared free allowance.
 */
object AppCheckSetup {
    fun install(c: Context) {
        if (!BuildConfig.HAS_FIREBASE) return
        FirebaseApp.initializeApp(c)
        FirebaseAppCheck.getInstance().installAppCheckProviderFactory(PlayIntegrityAppCheckProviderFactory.getInstance())
    }
}
