package app.khairiyat.location

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.location.Address
import android.location.Geocoder
import android.os.BatteryManager
import android.os.Build
import app.khairiyat.core.model.Fix
import app.khairiyat.core.model.LatLng
import app.khairiyat.core.respond.LocationSource
import app.khairiyat.core.respond.PlaceNamer
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.time.Duration
import kotlin.coroutines.resume
import java.time.Instant

/** Location from the phone's own GPS. Works with no internet. */
class AndroidLocationSource(private val context: Context) : LocationSource {
    private val client = LocationServices.getFusedLocationProviderClient(context)

    override fun enabled() = LocationSwitch.isOn(context)

    @SuppressLint("MissingPermission")
    override suspend fun current(timeout: Duration): Fix? = runCatching {
        val cts = CancellationTokenSource()
        val req = CurrentLocationRequest.Builder()
            .setPriority(Priority.PRIORITY_HIGH_ACCURACY)
            .setDurationMillis(timeout.toMillis())
            .setMaxUpdateAgeMillis(15_000)
            .build()
        withTimeoutOrNull(timeout.toMillis() + 2_000) {
            client.getCurrentLocation(req, cts.token).await()
        }.also { if (it == null) cts.cancel() }
    }.getOrNull()?.let { loc ->
        Fix(LatLng(loc.latitude, loc.longitude), loc.accuracy, Instant.ofEpochMilli(loc.time), battery(context), fresh = true)
    }

    @SuppressLint("MissingPermission")
    override suspend fun lastKnown(): Fix? = runCatching { client.lastLocation.await() }.getOrNull()?.let { loc ->
        Fix(LatLng(loc.latitude, loc.longitude), loc.accuracy, Instant.ofEpochMilli(loc.time), battery(context), fresh = false)
    }
}

fun battery(context: Context): Int? {
    val i = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return null
    val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
    val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
    return if (level < 0 || scale <= 0) null else level * 100 / scale
}

/**
 * "Liberty Market": the area or street name from the phone's own free lookup (no key, no
 * account). Needs some internet on this phone; without it the text just has no name.
 */
class AndroidPlaceNamer(private val context: Context) : PlaceNamer {
    override suspend fun nameFor(at: LatLng): String? {
        if (!Geocoder.isPresent()) return null
        val g = Geocoder(context)
        val found: Address? = withTimeoutOrNull(8_000) {
            if (Build.VERSION.SDK_INT >= 33) suspendCancellableCoroutine { c ->
                g.getFromLocation(at.lat, at.lng, 1, object : Geocoder.GeocodeListener {
                    override fun onGeocode(list: MutableList<Address>) { if (c.isActive) c.resume(list.firstOrNull()) }
                    override fun onError(message: String?) { if (c.isActive) c.resume(null) }
                })
            } else withContext(Dispatchers.IO) {
                @Suppress("DEPRECATION")
                runCatching { g.getFromLocation(at.lat, at.lng, 1)?.firstOrNull() }.getOrNull()
            }
        }
        // Most specific first. The feature is often just a house number ("65B"), which means nothing in a text.
        return found?.let { a -> listOf(a.featureName?.takeIf { n -> n.none(Char::isDigit) }, a.subLocality, a.thoroughfare, a.locality) }
            ?.firstOrNull { !it.isNullOrBlank() && !it.contains('+') }
    }
}
