package app.khairiyat.location

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.BatteryManager
import app.khairiyat.core.model.Fix
import app.khairiyat.core.model.LatLng
import app.khairiyat.core.respond.LocationSource
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Duration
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

/** Whether there is a working internet connection, for deciding live versus texts. */
class Connectivity(context: Context) {
    private val cm = context.getSystemService(ConnectivityManager::class.java)
    private val _online = MutableStateFlow(check())
    val online: StateFlow<Boolean> = _online.asStateFlow()

    init {
        cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { _online.value = check() }
            override fun onLost(network: Network) { _online.value = check() }
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) { _online.value = check() }
        })
    }

    private fun check(): Boolean {
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }
}
