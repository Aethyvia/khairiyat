package app.khairiyat.core.model

import java.time.Instant

data class LatLng(val lat: Double, val lng: Double)

/** One position reading from a phone. */
data class Fix(
    val at: LatLng,
    val accuracyM: Float,
    val time: Instant,
    val batteryPct: Int? = null,
    /** False when this came from the phone's last known position, not a new GPS reading. */
    val fresh: Boolean = true,
)

/**
 * Someone in the family. One person can be on both lists: [canAsk] (they can find you) and
 * [findable] (you can find them).
 */
data class Person(
    val id: String,
    val name: String,
    val phone: String,
    val canAsk: Boolean = true,
    /**
     * The language this person's own phone uses, learned from their requests. Texts to them are
     * written in it, so a son set to English and a mother set to Urdu each read their own.
     */
    val language: ReplyLanguage? = null,
    val findable: Boolean = false,
    /** Whether silent follow updates from them reach this phone: null until tried. False: ask for normal texts. */
    val silentTexts: Boolean? = null,
)

data class SavedPlace(
    val id: String,
    val name: String,
    val center: LatLng,
    val radiusM: Double,
)

/**
 * Languages for the texts Khairiyat sends. [tag] is the matching app language (BCP 47).
 * [latin] languages fit a reply in one text; the others take two.
 */
enum class ReplyLanguage(val tag: String, val nativeName: String, val latin: Boolean) {
    ROMAN_URDU("ur-Latn", "Roman Urdu", true),
    ENGLISH("en", "English", true),
    URDU("ur", "اردو", false);

}

object Phones {
    /** This phone's country calling code ("92"), for numbers written the local way (0300...). Set from the SIM at start. */
    @Volatile var home: String = "92"

    /**
     * The full international number ("+923001234567") however it's written: +92 300..., 0092..., 0300..., 300...
     * Null when it's too short or long to be a phone number (short codes, typos).
     */
    fun full(raw: String, cc: String = home): String? {
        val t = raw.trim()
        val d = t.filter(Char::isDigit)
        val n = when {
            t.startsWith("+") -> d
            d.startsWith("00") -> d.drop(2)
            d.startsWith("0") -> cc + d.drop(1)
            // Written with the country code but no "+": 923001234567.
            d.startsWith(cc) && d.length >= cc.length + 9 -> d
            else -> cc + d
        }
        return if (n.length in 8..15) "+$n" else null
    }

    /** The whole number must match, country code included; a short or partial number never matches. */
    fun same(a: String, b: String): Boolean {
        val x = full(a) ?: return false
        return x == full(b)
    }
}
