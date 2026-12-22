package app.khairiyat.ui.components

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Looper
import android.view.Surface
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import app.khairiyat.core.model.LatLng
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority

/** This phone's position, kept up to date every few seconds while the screen is showing. Null until the first fix. */
@SuppressLint("MissingPermission")
@Composable
fun rememberMyPosition(): LatLng? {
    val ctx = LocalContext.current
    var me by remember { mutableStateOf<LatLng?>(null) }
    DisposableEffect(Unit) {
        val client = LocationServices.getFusedLocationProviderClient(ctx)
        val cb = object : LocationCallback() {
            override fun onLocationResult(r: LocationResult) { r.lastLocation?.let { me = LatLng(it.latitude, it.longitude) } }
        }
        runCatching {
            client.lastLocation.addOnSuccessListener { l -> if (me == null && l != null) me = LatLng(l.latitude, l.longitude) }
            val req = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 3_000).setMinUpdateDistanceMeters(5f).build()
            client.requestLocationUpdates(req, cb, Looper.getMainLooper())
        }
        onDispose { client.removeLocationUpdates(cb) }
    }
    return me
}

/** Which way the top of the phone points, in degrees from north. Null on phones without a compass sensor. */
@Composable
fun rememberHeading(): Float? {
    val ctx = LocalContext.current
    var heading by remember { mutableStateOf<Float?>(null) }
    DisposableEffect(Unit) {
        val sm = ctx.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val sensor = sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        val rot = FloatArray(9); val remapped = FloatArray(9); val o = FloatArray(3)
        val l = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                SensorManager.getRotationMatrixFromVector(rot, e.values)
                val (x, y) = when (displayRotation(ctx)) {
                    Surface.ROTATION_90 -> SensorManager.AXIS_Y to SensorManager.AXIS_MINUS_X
                    Surface.ROTATION_180 -> SensorManager.AXIS_MINUS_X to SensorManager.AXIS_MINUS_Y
                    Surface.ROTATION_270 -> SensorManager.AXIS_MINUS_Y to SensorManager.AXIS_X
                    else -> SensorManager.AXIS_X to SensorManager.AXIS_Y
                }
                SensorManager.remapCoordinateSystem(rot, x, y, remapped)
                SensorManager.getOrientation(remapped, o)
                // shortcut: magnetic north, not true north (a few degrees off in most places); add GeomagneticField if users notice.
                val now = ((Math.toDegrees(o[0].toDouble()) + 360) % 360).toFloat()
                heading = heading?.let { smooth(it, now) } ?: now
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
        if (sensor != null) sm.registerListener(l, sensor, SensorManager.SENSOR_DELAY_UI)
        onDispose { sm.unregisterListener(l) }
    }
    return heading
}

@Suppress("DEPRECATION")
private fun displayRotation(ctx: Context) = (ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.rotation

/** Eases from [old] toward [new] the short way round, so the dial doesn't jitter or spin through 0/360. */
internal fun smooth(old: Float, new: Float, k: Float = 0.15f): Float {
    val d = ((new - old + 540) % 360) - 180
    return (old + d * k + 360) % 360
}
