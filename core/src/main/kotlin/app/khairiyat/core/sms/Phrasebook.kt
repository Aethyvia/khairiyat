package app.khairiyat.core.sms

import app.khairiyat.core.model.ReplyLanguage

/**
 * Every word Khairiyat puts in a text, per language. Adding a language is one entry here:
 * [SmsProtocol] builds replies from it and reads replies in every language listed.
 *
 * Rules for an entry:
 *  - Times stay as "9:03 pm" and numbers as ASCII digits in every language, so any phone can read them back.
 *  - [comingTail] follows the name ("Noor" + " is coming").
 *  - [mistake]'s first clause (before the comma) must not appear in any other phrase of that language.
 *  - Latin-script entries fit one text (160 letters); other scripts use 70 letters a text, so 2 texts.
 *
 * More languages come back here, one entry each, once a native speaker has written them.
 */
data class Phrases(
    val prefix: String,
    val stop: String,
    /** "At Nani's house". Most languages just use the name. */
    val atPrefix: String = "",
    val battery: String,          // "Battery %d%%"
    val noGps: String,            // "No GPS now"
    val locationOff: String,      // "Location is off": the phone's location switch, not just no signal
    val lastSeen: String,         // "Last seen %1$s at %2$s" or with no place "Last seen %1$s"
    val lastSeenPlace: String,
    val notSharing: String,
    val backAt: String,           // "Back at %s"
    val help: String,             // "HELP!"
    val comeGetMe: String,
    val reached: String,
    val batteryLow: String,       // "Battery low (%d%%)"
    val comingTail: String,
    val mistake: String,
    val pleaseCall: String,
    val needsFixing: String,      // "%s's phone needs fixing. Open Khairiyat on it"
    val compass: List<String>,
    val rightHere: String,
    /** Words that ask "where are you?", alone or after the prefix. */
    val whereWords: List<String>,
    /** Sent once when someone asks more often than allowed. */
    val tooMany: String,
)

object Phrasebook {
    private val urduCompass = listOf("شمال", "شمال مشرق", "مشرق", "جنوب مشرق", "جنوب", "جنوب مغرب", "مغرب", "شمال مغرب")

    val all: Map<ReplyLanguage, Phrases> = mapOf(
        ReplyLanguage.ENGLISH to Phrases(
            prefix = "Khairiyat:", stop = ".", atPrefix = "At ", battery = "Battery %d%%", noGps = "No GPS now", locationOff = "Location is off",
            lastSeen = "Last seen %1\$s", lastSeenPlace = "Last seen %1\$s at %2\$s",
            notSharing = "Not sharing right now", backAt = "Back at %s", help = "HELP!", comeGetMe = "Come and get me",
            reached = "Reached", batteryLow = "Battery low (%d%%)", comingTail = " is coming",
            mistake = "I'm fine, it was a mistake", pleaseCall = "Please call",
            needsFixing = "%s's phone needs fixing. Open Khairiyat on it",
            compass = listOf("north", "north-east", "east", "south-east", "south", "south-west", "west", "north-west"),
            // Bengali and Arabic typed in English letters get an English answer.
            rightHere = "right here", whereWords = listOf("location", "loc", "where", "kothay", "kothai", "wein", "wain", "ayna"),
            tooMany = "Too many asks",
        ),
        ReplyLanguage.ROMAN_URDU to Phrases(
            prefix = "Khairiyat:", stop = ".", battery = "Battery %d%%", noGps = "GPS nahi", locationOff = "Location band hai",
            lastSeen = "Akhri baar %1\$s", lastSeenPlace = "Akhri baar %1\$s %2\$s",
            notSharing = "Abhi share nahi", backAt = "%s tak wapas", help = "MADAD!", comeGetMe = "Mujhe lene aao",
            reached = "Pahunch gaye", batteryLow = "Battery kam (%d%%)", comingTail = " aa rahe hain",
            mistake = "Main theek hoon, ghalti se hua", pleaseCall = "Call karein",
            needsFixing = "%s ka phone theek karna hai. Us par Khairiyat kholen",
            compass = listOf("shumal", "shumal-mashriq", "mashriq", "junoob-mashriq", "junoob", "junoob-maghrib", "maghrib", "shumal-maghrib"),
            rightHere = "bilkul paas", whereWords = listOf("kahan", "kahaan", "kidhar"),
            tooMany = "Bohat zyada baar poocha",
        ),
        ReplyLanguage.URDU to Phrases(
            prefix = "خیریت:", stop = "۔", battery = "بیٹری %d%%", noGps = "جی پی ایس نہیں", locationOff = "لوکیشن بند ہے",
            lastSeen = "آخری بار %1\$s", lastSeenPlace = "آخری بار %1\$s %2\$s",
            notSharing = "ابھی شیئر نہیں", backAt = "%s تک واپس", help = "مدد!", comeGetMe = "مجھے لینے آؤ",
            reached = "پہنچ گئے", batteryLow = "بیٹری کم (%d%%)", comingTail = " آ رہے ہیں",
            mistake = "میں ٹھیک ہوں، غلطی سے ہوا", pleaseCall = "کال کریں",
            needsFixing = "%s کا فون ٹھیک کرنا ہے۔ اس پر خیریت کھولیں",
            compass = urduCompass, rightHere = "بالکل پاس", whereWords = listOf("کہاں", "کدھر"),
            tooMany = "بہت زیادہ بار پوچھا",
        ),
    )

    fun of(lang: ReplyLanguage): Phrases = all.getValue(lang)
}
