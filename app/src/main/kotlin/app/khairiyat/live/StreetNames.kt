package app.khairiyat.live

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import app.khairiyat.core.mode.Plugin
import app.khairiyat.core.mode.QuotaExceededException
import app.khairiyat.core.model.LatLng
import app.khairiyat.core.respond.RemotePlaceNamer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale

/**
 * "Liberty Market": the area or street name (no "Near", so each language wraps it in its own words) from Google's Geocoding API
 * (10,000 free requests a month). Saved places are always tried first, on the phone.
 */
class GoogleStreetNames(private val context: Context, private val apiKey: String) : RemotePlaceNamer {
    private val certSha1: String? by lazy { signingSha1() }

    override suspend fun nameFor(at: LatLng): String? = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) return@withContext null
        val url = URL(
            "https://maps.googleapis.com/maps/api/geocode/json?latlng=%.6f,%.6f".format(Locale.ROOT, at.lat, at.lng) +
                "&result_type=point_of_interest|neighborhood|sublocality|route&key=$apiKey",
        )
        val conn = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 8_000; readTimeout = 8_000
            // Lets an API key restricted to this Android app work for this call.
            setRequestProperty("X-Android-Package", context.packageName)
            certSha1?.let { setRequestProperty("X-Android-Cert", it) }
        }
        try {
            if (conn.responseCode == 429) throw QuotaExceededException(Plugin.PLACE_NAMES)
            val body = (if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.readText()
                ?: return@withContext null
            val json = JSONObject(body)
            when (json.optString("status")) {
                "OK" -> Unit
                "OVER_QUERY_LIMIT", "OVER_DAILY_LIMIT" -> throw QuotaExceededException(Plugin.PLACE_NAMES)
                else -> return@withContext null
            }
            val results = json.getJSONArray("results")
            if (results.length() == 0) return@withContext null
            val comps = results.getJSONObject(0).getJSONArray("address_components")
            val wanted = listOf("point_of_interest", "neighborhood", "sublocality_level_1", "sublocality", "route")
            for (type in wanted) {
                for (i in 0 until comps.length()) {
                    val c = comps.getJSONObject(i)
                    val types = c.getJSONArray("types")
                    if ((0 until types.length()).any { types.getString(it) == type }) return@withContext c.getString("short_name")
                }
            }
            null
        } finally {
            conn.disconnect()
        }
    }

    @Suppress("DEPRECATION")
    private fun signingSha1(): String? = runCatching {
        val pm = context.packageManager
        val sig = if (Build.VERSION.SDK_INT >= 28) {
            pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo?.apkContentsSigners?.firstOrNull()
        } else {
            pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES).signatures?.firstOrNull()
        } ?: return null
        MessageDigest.getInstance("SHA-1").digest(sig.toByteArray()).joinToString("") { "%02X".format(it) }
    }.getOrNull()
}
