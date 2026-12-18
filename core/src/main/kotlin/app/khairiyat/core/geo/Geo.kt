package app.khairiyat.core.geo

import app.khairiyat.core.model.LatLng
import app.khairiyat.core.model.ReplyLanguage
import app.khairiyat.core.model.SavedPlace
import app.khairiyat.core.sms.Phrasebook
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** All worked out on the phone: no map or address service is needed for any of this. */
object Geo {
    private const val EARTH_M = 6_371_000.0

    fun distanceM(a: LatLng, b: LatLng): Double {
        val dLat = Math.toRadians(b.lat - a.lat)
        val dLng = Math.toRadians(b.lng - a.lng)
        val h = sin(dLat / 2).let { it * it } +
            cos(Math.toRadians(a.lat)) * cos(Math.toRadians(b.lat)) * sin(dLng / 2).let { it * it }
        return 2 * EARTH_M * atan2(sqrt(h), sqrt(1 - h))
    }

    /** Degrees clockwise from north, 0 until 360. */
    fun bearingDeg(from: LatLng, to: LatLng): Double {
        val f1 = Math.toRadians(from.lat)
        val f2 = Math.toRadians(to.lat)
        val dl = Math.toRadians(to.lng - from.lng)
        val y = sin(dl) * cos(f2)
        val x = cos(f1) * sin(f2) - sin(f1) * cos(f2) * cos(dl)
        return (Math.toDegrees(atan2(y, x)) + 360) % 360
    }

    enum class Compass { N, NE, E, SE, S, SW, W, NW }

    fun compass(bearing: Double): Compass = Compass.entries[(((bearing + 22.5) % 360) / 45).toInt()]

    fun compassWords(c: Compass, lang: ReplyLanguage): String = Phrasebook.of(lang).compass[c.ordinal]

    /** "350 m" or "1.2 km". */
    fun distanceText(m: Double): String = when {
        m < 1000 -> "${(m / 10).roundToInt() * 10} m"
        m < 10_000 -> "%.1f km".format(java.util.Locale.ROOT, m / 1000)
        else -> "${(m / 1000).roundToInt()} km"
    }

    /** "1.2 km north-east" from the asker to the person. */
    fun relative(from: LatLng, to: LatLng, lang: ReplyLanguage = ReplyLanguage.ENGLISH): String {
        val d = distanceM(from, to)
        if (d < 30) return Phrasebook.of(lang).rightHere
        return "${distanceText(d)} ${compassWords(compass(bearingDeg(from, to)), lang)}"
    }

    enum class Precision { VERY_CLOSE, ROUGH, WIDE }

    /** "Very close, within a street" and so on, from the GPS accuracy radius. */
    fun precision(accuracyM: Float): Precision = when {
        accuracyM <= 60 -> Precision.VERY_CLOSE
        accuracyM <= 300 -> Precision.ROUGH
        else -> Precision.WIDE
    }

    /** The smallest saved place whose circle holds [at], so "Home" wins over "the whole street". */
    fun matchPlace(at: LatLng, places: List<SavedPlace>): SavedPlace? =
        places.filter { distanceM(at, it.center) <= it.radiusM }.minByOrNull { it.radiusM }
}
