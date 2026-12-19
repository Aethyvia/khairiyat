package app.khairiyat.location

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.location.LocationManager
import android.provider.Settings
import androidx.core.location.LocationManagerCompat
import com.google.android.gms.common.api.ResolvableApiException
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.LocationSettingsRequest
import com.google.android.gms.location.Priority

/** The phone's location switch. Android lets an app ask, never flip it by itself. */
object LocationSwitch {
    fun isOn(c: Context) = LocationManagerCompat.isLocationEnabled(c.getSystemService(LocationManager::class.java))

    /** Google's one-tap "Turn on location?" box, or Android's location page where that box isn't offered. */
    fun turnOn(c: Context) {
        val a = generateSequence(c) { (it as? ContextWrapper)?.baseContext }.filterIsInstance<Activity>().firstOrNull()
            ?: return openSettings(c)
        val req = LocationSettingsRequest.Builder()
            .addLocationRequest(LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 10_000).build()).build()
        LocationServices.getSettingsClient(a).checkLocationSettings(req).addOnFailureListener { e ->
            if (e is ResolvableApiException) runCatching { e.startResolutionForResult(a, 7) }.onFailure { openSettings(a) }
            else openSettings(a)
        }
    }

    private fun openSettings(c: Context) {
        runCatching { c.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}
