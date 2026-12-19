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
     * written in it, so a son set to English and a mother set to Punjabi each read their own.
     */
    val language: ReplyLanguage? = null,
    val findable: Boolean = false,
    /** The family code on their phone, for asking them. Null on old setups: then the phone's own code. */
    val code: String? = null,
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
    URDU("ur", "اردو", false),
    PUNJABI("pa-Arab", "پنجابی", false),
    SINDHI("sd", "سنڌي", false),
    PASHTO("ps", "پښتو", false),
    HINDI("hi", "हिन्दी", false),
    BENGALI("bn", "বাংলা", false),
    ARABIC("ar", "العربية", false),
    // The same languages in English letters, for texts. Screens stay in their own script.
    ROMAN_PUNJABI("pa-Latn", "Roman Punjabi", true),
    ROMAN_SINDHI("sd-Latn", "Roman Sindhi", true),
    ROMAN_PASHTO("ps-Latn", "Roman Pashto", true);

    companion object {
        fun forTag(tag: String): ReplyLanguage = entries.firstOrNull { it.tag == tag } ?: ROMAN_URDU
    }
}

object Phones {
    /** Compares numbers by their last 10 digits, so +92 300 1234567 matches 0300-1234567. */
    fun same(a: String, b: String): Boolean {
        val da = a.filter(Char::isDigit).takeLast(10)
        val db = b.filter(Char::isDigit).takeLast(10)
        return da.isNotEmpty() && da == db
    }
}
