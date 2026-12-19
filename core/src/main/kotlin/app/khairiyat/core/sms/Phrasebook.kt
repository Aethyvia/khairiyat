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
 * Translations other than English and Urdu should be checked by a native speaker before release.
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
    /** Words that, followed by the family code, ask "where are you?". */
    val whereWords: List<String>,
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
        ),
        ReplyLanguage.URDU to Phrases(
            prefix = "خیریت:", stop = "۔", battery = "بیٹری %d%%", noGps = "جی پی ایس نہیں", locationOff = "لوکیشن بند ہے",
            lastSeen = "آخری بار %1\$s", lastSeenPlace = "آخری بار %1\$s %2\$s",
            notSharing = "ابھی شیئر نہیں", backAt = "%s تک واپس", help = "مدد!", comeGetMe = "مجھے لینے آؤ",
            reached = "پہنچ گئے", batteryLow = "بیٹری کم (%d%%)", comingTail = " آ رہے ہیں",
            mistake = "میں ٹھیک ہوں، غلطی سے ہوا", pleaseCall = "کال کریں",
            needsFixing = "%s کا فون ٹھیک کرنا ہے۔ اس پر خیریت کھولیں",
            compass = urduCompass, rightHere = "بالکل پاس", whereWords = listOf("کہاں", "کدھر"),
        ),
        ReplyLanguage.PUNJABI to Phrases(
            prefix = "خیریت:", stop = "۔", battery = "بیٹری %d%%", noGps = "جی پی ایس نئیں", locationOff = "لوکیشن بند اے",
            lastSeen = "آخری وار %1\$s", lastSeenPlace = "آخری وار %1\$s %2\$s",
            notSharing = "ہنے شیئر نئیں", backAt = "%s تک واپس", help = "مدد!", comeGetMe = "مینوں لین آؤ",
            reached = "اپڑ گئے", batteryLow = "بیٹری گھٹ (%d%%)", comingTail = " آ رہے نیں",
            mistake = "میں ٹھیک آں، غلطی نال ہویا", pleaseCall = "فون کرو",
            needsFixing = "%s دا فون ٹھیک کرنا اے۔ اوہدے تے خیریت کھولو",
            compass = urduCompass, rightHere = "بالکل کول", whereWords = listOf("کتھے"),
        ),
        ReplyLanguage.SINDHI to Phrases(
            prefix = "خیریت:", stop = "۔", battery = "بيٽري %d%%", noGps = "جي پي ايس ناهي", locationOff = "لوڪيشن بند آهي",
            lastSeen = "آخري ڀيرو %1\$s", lastSeenPlace = "آخري ڀيرو %1\$s %2\$s",
            notSharing = "هن وقت شيئر ناهي", backAt = "%s تائين واپس", help = "مدد!", comeGetMe = "مونکي وٺڻ اچو",
            reached = "پهچي ويا", batteryLow = "بيٽري گهٽ (%d%%)", comingTail = " اچي رهيا آهن",
            mistake = "مان ٺيڪ آهيان، غلطيءَ سان ٿيو", pleaseCall = "فون ڪريو",
            needsFixing = "%s جو فون ٺيڪ ڪرڻو آهي۔ ان تي خيريت کوليو",
            compass = listOf("اتر", "اتر اوڀر", "اوڀر", "ڏکڻ اوڀر", "ڏکڻ", "ڏکڻ اولهه", "اولهه", "اتر اولهه"),
            rightHere = "بلڪل ويجهو", whereWords = listOf("ڪٿي", "کٿي"),
        ),
        ReplyLanguage.PASHTO to Phrases(
            prefix = "خیریت:", stop = ".", battery = "بیټرۍ %d%%", noGps = "جي پي ایس نشته", locationOff = "لوکیشن بند دی",
            lastSeen = "وروستی ځل %1\$s", lastSeenPlace = "وروستی ځل %1\$s %2\$s",
            notSharing = "اوس شریکول نشته", backAt = "تر %s پورې بېرته", help = "مرسته!", comeGetMe = "ما پسې راشئ",
            reached = "ورسېدل", batteryLow = "بیټرۍ کمه ده (%d%%)", comingTail = " راروان دي",
            mistake = "زه ښه یم، په غلطۍ وشو", pleaseCall = "زنګ ووهئ",
            needsFixing = "د %s ټیلیفون جوړول غواړي. په هغه خیریت پرانیزئ",
            compass = listOf("شمال", "شمال ختیځ", "ختیځ", "سویل ختیځ", "سویل", "سویل لویدیځ", "لویدیځ", "شمال لویدیځ"),
            rightHere = "همدلته نږدې", whereWords = listOf("چیرته", "چېرته", "کوم ځای"),
        ),
        ReplyLanguage.HINDI to Phrases(
            prefix = "ख़ैरियत:", stop = "।", battery = "बैटरी %d%%", noGps = "GPS नहीं", locationOff = "लोकेशन बंद है",
            lastSeen = "आख़िरी बार %1\$s", lastSeenPlace = "आख़िरी बार %1\$s %2\$s",
            notSharing = "अभी शेयर नहीं", backAt = "%s तक वापस", help = "मदद!", comeGetMe = "मुझे लेने आओ",
            reached = "पहुँच गए", batteryLow = "बैटरी कम (%d%%)", comingTail = " आ रहे हैं",
            mistake = "मैं ठीक हूँ, ग़लती से हुआ", pleaseCall = "कॉल करें",
            needsFixing = "%s का फ़ोन ठीक करना है। उस पर ख़ैरियत खोलें",
            compass = listOf("उत्तर", "उत्तर-पूर्व", "पूर्व", "दक्षिण-पूर्व", "दक्षिण", "दक्षिण-पश्चिम", "पश्चिम", "उत्तर-पश्चिम"),
            rightHere = "बिल्कुल पास", whereWords = listOf("कहाँ", "कहां"),
        ),
        ReplyLanguage.BENGALI to Phrases(
            prefix = "খয়রিয়ত:", stop = "।", battery = "ব্যাটারি %d%%", noGps = "GPS নেই", locationOff = "লোকেশন বন্ধ",
            lastSeen = "শেষবার %1\$s", lastSeenPlace = "শেষবার %1\$s %2\$s",
            notSharing = "এখন শেয়ার করছি না", backAt = "%s-এ ফিরব", help = "সাহায্য!", comeGetMe = "আমাকে নিতে এসো",
            reached = "পৌঁছে গেছি", batteryLow = "ব্যাটারি কম (%d%%)", comingTail = " আসছে",
            mistake = "আমি ঠিক আছি, ভুল করে হয়েছে", pleaseCall = "ফোন করুন",
            needsFixing = "%s-এর ফোন ঠিক করতে হবে। সেখানে খয়রিয়ত খুলুন",
            compass = listOf("উত্তর", "উত্তর-পূর্ব", "পূর্ব", "দক্ষিণ-পূর্ব", "দক্ষিণ", "দক্ষিণ-পশ্চিম", "পশ্চিম", "উত্তর-পশ্চিম"),
            rightHere = "একদম কাছে", whereWords = listOf("কোথায়"),
        ),
        ReplyLanguage.ARABIC to Phrases(
            prefix = "خيريت:", stop = ".", atPrefix = "في ", battery = "البطارية %d%%", noGps = "لا يوجد GPS", locationOff = "الموقع مغلق",
            lastSeen = "آخر ظهور %1\$s", lastSeenPlace = "آخر ظهور %1\$s في %2\$s",
            notSharing = "لا أشارك الآن", backAt = "أعود الساعة %s", help = "النجدة!", comeGetMe = "تعال خذني",
            reached = "وصلت", batteryLow = "البطارية منخفضة (%d%%)", comingTail = " قادم",
            mistake = "أنا بخير، كان خطأ", pleaseCall = "اتصل بي",
            needsFixing = "هاتف %s يحتاج إصلاح. افتح خيريت عليه",
            compass = listOf("شمال", "شمال شرق", "شرق", "جنوب شرق", "جنوب", "جنوب غرب", "غرب", "شمال غرب"),
            rightHere = "قريب جدا", whereWords = listOf("أين", "وين", "اين"),
        ),
        ReplyLanguage.ROMAN_PUNJABI to Phrases(
            prefix = "Khairiyat:", stop = ".", battery = "Battery %d%%", noGps = "GPS nai", locationOff = "Location band ae",
            lastSeen = "Akhri vaar %1\$s", lastSeenPlace = "Akhri vaar %1\$s %2\$s",
            notSharing = "Hune share nai", backAt = "%s tak wapas", help = "MADAD KARO!", comeGetMe = "Mainu lain aao",
            reached = "Appar gaye", batteryLow = "Battery ghatt (%d%%)", comingTail = " aa rahe ne",
            mistake = "Main theek aan, ghalti naal hoya", pleaseCall = "Phone karo",
            needsFixing = "%s da phone theek karna ae. Ohde te Khairiyat kholo",
            compass = listOf("shumal", "shumal-mashriq", "mashriq", "junoob-mashriq", "junoob", "junoob-maghrib", "maghrib", "shumal-maghrib"),
            rightHere = "bilkul kol", whereWords = listOf("kithe", "kithay", "kitthe"),
        ),
        ReplyLanguage.ROMAN_SINDHI to Phrases(
            prefix = "Khairiyat:", stop = ".", battery = "Battery %d%%", noGps = "GPS na aahe", locationOff = "Location band aahe",
            lastSeen = "Aakhri dafo %1\$s", lastSeenPlace = "Aakhri dafo %1\$s %2\$s",
            notSharing = "Hin waqt share na", backAt = "%s taain wapas", help = "MADAD KAYO!", comeGetMe = "Mukhe watan acho",
            reached = "Pahuchi viya", batteryLow = "Battery ghat aahe (%d%%)", comingTail = " achi rahiya aahin",
            mistake = "Maan theek aahiyan, ghalti saan thiyo", pleaseCall = "Phone kayo",
            needsFixing = "%s jo phone theek karno aahe. Un te Khairiyat kholyo",
            compass = listOf("utar", "utar-obhar", "obhar", "dakhan-obhar", "dakhan", "dakhan-olah", "olah", "utar-olah"),
            rightHere = "bilkul wejho", whereWords = listOf("kithi", "kitthi"),
        ),
        ReplyLanguage.ROMAN_PASHTO to Phrases(
            prefix = "Khairiyat:", stop = ".", battery = "Battery %d%%", noGps = "GPS nishta", locationOff = "Location band di",
            lastSeen = "Wrusti zal %1\$s", lastSeenPlace = "Wrusti zal %1\$s %2\$s",
            notSharing = "Os sharikawal nishta", backAt = "Tar %s pore berta", help = "MARASTA!", comeGetMe = "Ma pase rasha",
            reached = "Wraseydal", batteryLow = "Battery kama da (%d%%)", comingTail = " rawan di",
            mistake = "Za kha yam, pa ghalti wesho", pleaseCall = "Zang wawaha",
            needsFixing = "Da %s telephone jorawal ghwari. Pa hagha Khairiyat pranize",
            compass = listOf("shamal", "shamal-khatiz", "khatiz", "sweil-khatiz", "sweil", "sweil-lwediz", "lwediz", "shamal-lwediz"),
            rightHere = "hamdalta nizde", whereWords = listOf("cherta", "chirta", "charta"),
        ),
    )

    fun of(lang: ReplyLanguage): Phrases = all.getValue(lang)
}
