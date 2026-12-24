package app.khairiyat.core.sms

import app.khairiyat.core.model.LatLng
import app.khairiyat.core.model.ReplyLanguage
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The texts Khairiyat sends and understands. Each reply is a normal SMS a person can read,
 * and still works if the other phone does not have Khairiyat: the Google Maps link opens anywhere.
 * Only people on Mum's list get an answer, and it always goes back to the number that asked.
 *
 *   Request:  "Khairiyat: Location?"  (or the word for "where" in any supported language; "Kahan" alone works too)
 *   Follow:   "Khairiyat: Location? Live 30 min"  the same answer, then silent updates for 30 minutes (see [Follow])
 *             "... Live 30 min by text"  the same, with updates as normal texts (silent ones don't get through)
 *   Stop:     "Khairiyat: Stop"  ends following, when silent texts don't get through
 *   Reply:    "Khairiyat: At Nani's house\n9:03 pm\nBattery 64%\nhttps://maps.google.com/?q=31.52041,74.35172#20m"
 *             (the #20m is how close the reading is; Google Maps ignores it)
 *
 * The words come from [Phrasebook]. A phone reads replies in every language, whatever its own setting,
 * so Mum can reply in Urdu to a son whose phone is set to English.
 */
object SmsProtocol {
    // Written in full so every messaging app makes it a tappable link (and a preview card where it can).
    private const val LINK = "https://maps.google.com/?q="

    private val PREFIXES = Phrasebook.all.values.map { it.prefix }.distinct().joinToString("|") { Regex.escape(it) }
    private val REQUEST: Regex = run {
        val words = Phrasebook.all.values.flatMap { it.whereWords }.distinct().joinToString("|") { Regex.escape(it) }
        Regex("""^\s*(?:(?:$PREFIXES)\s*)?($words)\s*[?؟]?(\s+live(?:\s+30\s*min)?(\s+(?:by\s+text|sms))?)?\s*[?.!؟]*\s*$""", RegexOption.IGNORE_CASE)
    }
    private val STOP = Regex("""^\s*(?:(?:$PREFIXES)\s*)?stop\s*[.!]*\s*$""", RegexOption.IGNORE_CASE)
    private val COORDS = Regex("""(?:https?://)?(?:www\.)?maps\.google\.com/\?q=(-?\d+(?:\.\d+)?),(-?\d+(?:\.\d+)?)(?:(?:#|\s*\()(\d+)m\)?)?""")
    private val BATTERY = Regex("""(\d{1,3})\s*%""")
    private val TIME = Regex("""(\d{1,2}:\d{2}\s?(?:am|pm))""", RegexOption.IGNORE_CASE)
    private val TIME_FMT = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)
    private val STOPS = charArrayOf('.', '۔', '।')

    enum class Kind { HERE, LAST_KNOWN, PAUSED, HELP, REACHED, COMING, MISTAKE, LOW_BATTERY }

    /** A Khairiyat text, read back into its parts. */
    data class Reply(
        val kind: Kind,
        val placeName: String?,
        val timeText: String?,
        val batteryPct: Int?,
        val at: LatLng?,
        val accuracyM: Float?,
        /** For PAUSED: "10:03 pm". */
        val backAt: String?,
        /** For COMING: who is coming. For HELP: who needs help. */
        val who: String?,
        val raw: String,
        val language: ReplyLanguage? = null,
        /** Their phone's location switch is off: someone needs to call them. */
        val locationOff: Boolean = false,
    )

    fun clock(t: Instant, zone: ZoneId): String = TIME_FMT.format(t.atZone(zone)).lowercase(Locale.ENGLISH)

    /** [body] is a location request. */
    fun isRequest(body: String): Boolean = REQUEST.matches(body.trim())

    /** A request that also asks to be followed for 30 minutes. */
    fun requestFollows(body: String): Boolean = REQUEST.matchEntire(body.trim())?.groupValues?.get(2)?.isNotEmpty() == true

    /** A follow request that wants updates as normal texts. */
    fun requestPlain(body: String): Boolean = REQUEST.matchEntire(body.trim())?.groupValues?.get(3)?.isNotEmpty() == true

    /** [body] asks to stop being followed. */
    fun isStop(body: String): Boolean = STOP.matches(body.trim())

    fun stopText(lang: ReplyLanguage = ReplyLanguage.ENGLISH) = Phrasebook.of(lang).prefix + " Stop"

    /** The request, in the asker's own language, so the reply comes back in it too. */
    fun requestText(lang: ReplyLanguage = ReplyLanguage.ENGLISH, follow: Boolean = false, plain: Boolean = false): String {
        val p = Phrasebook.of(lang)
        val word = p.whereWords.first().replaceFirstChar { it.titlecase(Locale.ROOT) }
        val q = if (word.first() in '\u0600'..'\u06FF') "؟" else "?"
        return "${p.prefix} $word$q" + if (follow) " Live 30 min" + (if (plain) " by text" else "") else ""
    }

    /** Which language a request was written in: the reply is written in the same one. */
    fun requestLanguage(body: String): ReplyLanguage? {
        val word = REQUEST.matchEntire(body.trim())?.groupValues?.get(1) ?: return null
        return Phrasebook.all.entries.firstOrNull { (_, p) -> p.whereWords.any { it.equals(word, ignoreCase = true) } }?.key
    }

    // ---- Writing replies -------------------------------------------------------------------

    fun prefix(lang: ReplyLanguage) = Phrasebook.of(lang).prefix

    /** Curly quotes are outside the plain SMS alphabet and would double the cost of a text. */
    fun clean(s: String) = s.replace('\u2019', '\'').replace('\u2018', '\'').replace('\u201C', '"').replace('\u201D', '"').trim()

    private fun link(at: LatLng, accuracyM: Float?) =
        LINK + "%.5f,%.5f".format(Locale.ROOT, at.lat, at.lng) + (accuracyM?.let { "#${it.toInt()}m" } ?: "")

    private fun ReplyLanguage.p() = Phrasebook.of(this)

    /** One part per line, the first after the prefix. Lines cost less than ". " and read better. */
    private fun compose(lang: ReplyLanguage, vararg parts: String?): String =
        lang.p().prefix + " " + parts.filterNotNull().filter { it.isNotBlank() }.joinToString("\n") { it.trimEnd(*STOPS) }

    private fun at(lang: ReplyLanguage, place: String?) = place?.let { lang.p().atPrefix + clean(it) }
    private fun battery(lang: ReplyLanguage, pct: Int?) = pct?.let { lang.p().battery.format(Locale.ROOT, it) }

    fun here(lang: ReplyLanguage, place: String?, time: String, battery: Int?, at: LatLng, accuracyM: Float?) =
        compose(lang, at(lang, place), time, battery(lang, battery), link(at, accuracyM))

    fun lastKnown(lang: ReplyLanguage, place: String?, seenAt: String, battery: Int?, at: LatLng, accuracyM: Float?, locationOff: Boolean = false): String {
        val p = lang.p()
        val seen = if (place != null) p.lastSeenPlace.format(seenAt, clean(place)) else p.lastSeen.format(seenAt)
        return compose(lang, if (locationOff) p.locationOff else p.noGps, seen, battery(lang, battery), link(at, accuracyM))
    }

    /** No place at all to send: no reading and none remembered. */
    fun noPlace(lang: ReplyLanguage, locationOff: Boolean) = lang.p().let { compose(lang, if (locationOff) it.locationOff else it.noGps, it.pleaseCall) }

    fun paused(lang: ReplyLanguage, backAt: String) = lang.p().let { compose(lang, it.notSharing, it.backAt.format(backAt)) }

    /** Asked more often than allowed. Reads as a pause until [backAt], so older versions understand it too. */
    fun tooMany(lang: ReplyLanguage, backAt: String) = lang.p().let { compose(lang, it.tooMany, it.notSharing, it.backAt.format(backAt)) }

    fun help(lang: ReplyLanguage, name: String, place: String?, time: String, battery: Int?, at: LatLng?, accuracyM: Float?): String {
        val p = lang.p()
        val head = if (name.isBlank()) "${p.help} ${p.comeGetMe}" else "${p.help} ${clean(name)}: ${p.comeGetMe}"
        return compose(lang, head, at(lang, place), time, battery(lang, battery), at?.let { link(it, accuracyM) })
    }

    fun reached(lang: ReplyLanguage, place: String?, time: String, battery: Int?, at: LatLng, accuracyM: Float?) =
        compose(lang, lang.p().reached + (place?.let { " " + clean(it) } ?: ""), time, battery(lang, battery), link(at, accuracyM))

    fun lowBattery(lang: ReplyLanguage, place: String?, time: String, battery: Int, at: LatLng, accuracyM: Float?) =
        compose(lang, lang.p().batteryLow.format(Locale.ROOT, battery), at(lang, place), time, link(at, accuracyM))

    fun coming(lang: ReplyLanguage, name: String) = compose(lang, clean(name) + lang.p().comingTail)

    fun mistake(lang: ReplyLanguage) = compose(lang, lang.p().mistake)

    fun needsFixing(lang: ReplyLanguage, name: String) = compose(lang, lang.p().needsFixing.format(clean(name)))

    // ---- Reading replies -------------------------------------------------------------------

    private fun firstClause(s: String) = s.split(',', '،').first().trim()

    /** The words that mark each kind, for every language. Checked in this order. */
    private val MARKERS: List<Pair<Kind, (Phrases) -> String>> = listOf(
        Kind.HELP to { p -> p.help },
        Kind.MISTAKE to { p -> firstClause(p.mistake) },
        Kind.COMING to { p -> p.comingTail.trim() },
        Kind.PAUSED to { p -> p.notSharing },
        Kind.LAST_KNOWN to { p -> p.noGps },
        Kind.LAST_KNOWN to { p -> p.locationOff },
        Kind.LOW_BATTERY to { p -> p.batteryLow.substringBefore(" (") },
        Kind.REACHED to { p -> p.reached },
    )

    /** Reads a Khairiyat text, in any supported language. Null if [body] is not one. */
    fun parse(body: String): Reply? {
        val text = body.trim()
        val (lang0, rest) = Phrasebook.all.entries.firstOrNull { text.startsWith(it.value.prefix, ignoreCase = true) }
            ?.let { it.key to text.substring(it.value.prefix.length).trim() } ?: return null
        val coords = COORDS.find(rest)
        val at = coords?.let { LatLng(it.groupValues[1].toDouble(), it.groupValues[2].toDouble()) }
        val acc = coords?.groupValues?.get(3)?.takeIf { it.isNotEmpty() }?.toFloat()
        val beforeLink = coords?.let { rest.substring(0, it.range.first) } ?: rest

        // Several languages share a prefix: pick the one whose marker words appear.
        val sharing = Phrasebook.all.filterValues { it.prefix.equals(Phrasebook.of(lang0).prefix, ignoreCase = true) }
        var kind: Kind? = null
        var lang = lang0
        loop@ for ((k, marker) in MARKERS) {
            for ((l, p) in sharing) {
                if (rest.contains(marker(p), ignoreCase = true)) { kind = k; lang = l; break@loop }
            }
        }
        if (kind == null) { if (at == null) return null; kind = Kind.HERE }
        val p = Phrasebook.of(lang)

        val times = TIME.findAll(beforeLink).map { it.groupValues[1].lowercase(Locale.ENGLISH) }.toList()
        val battery = BATTERY.findAll(beforeLink).lastOrNull()?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it in 0..100 }
        val sentences = beforeLink.split(*STOPS, '\n').map { it.trim() }.filter { it.isNotEmpty() }
        fun isNoise(s: String) = TIME.matches(s) || (BATTERY.containsMatchIn(s) && s.length < 24)
        fun stripAt(s: String) = if (p.atPrefix.isNotEmpty()) s.removePrefix(p.atPrefix) else s

        var place: String? = null
        var who: String? = null
        var backAt: String? = null
        when (kind) {
            Kind.HERE -> place = sentences.firstOrNull { !isNoise(it) }?.let(::stripAt)
            Kind.LAST_KNOWN -> {
                val s = sentences.firstOrNull { TIME.containsMatchIn(it) } ?: ""
                val t = TIME.find(s)
                // What follows the time is the place; for "at %2$s" templates drop the joining word.
                val joiner = p.lastSeenPlace.substringAfter("%1\$s").substringBefore("%2\$s").trim()
                place = t?.let { s.substring(it.range.last + 1).trim().removePrefix(joiner).trim().ifEmpty { null } }
            }
            Kind.PAUSED -> backAt = times.lastOrNull()
            Kind.HELP -> {
                // Stop at the sentence end, so a help text with no name doesn't read the time's "9:" as one.
                who = Regex(Regex.escape(p.help) + """\s*([^:.\n${p.stop}]+):""").find(rest)?.groupValues?.get(1)?.trim()
                place = sentences.drop(1).firstOrNull { !isNoise(it) }?.let(::stripAt)
            }
            Kind.REACHED -> place = sentences.firstOrNull()?.removePrefix(p.reached)?.trim()?.ifEmpty { null }
            Kind.COMING -> who = sentences.firstOrNull()?.substringBefore(p.comingTail.trim())?.trim()
            Kind.LOW_BATTERY -> place = sentences.drop(1).firstOrNull { !isNoise(it) }?.let(::stripAt)
            Kind.MISTAKE -> Unit
        }
        // "At the clinic" reads as a heading: show "The clinic". No effect on Urdu script.
        return Reply(kind, place?.replaceFirstChar { it.titlecase(Locale.ROOT) }, times.firstOrNull(), battery, at, acc, backAt, who, body, lang,
            locationOff = kind == Kind.LAST_KNOWN && rest.contains(p.locationOff, ignoreCase = true))
    }

    // ---- Length ----------------------------------------------------------------------------

    private const val GSM7 = "@£\$¥èéùìòÇ\nØø\rÅåΔ_ΦΓΛΩΠΨΣΘΞÆæßÉ !\"#¤%&'()*+,-./0123456789:;<=>?¡ABCDEFGHIJKLMNOPQRSTUVWXYZÄÖÑÜ§¿abcdefghijklmnopqrstuvwxyzäöñüà"
    private const val GSM7_EXT = "^{}\\[~]|€"

    data class Length(val texts: Int, val used: Int, val perText: Int)

    /** How many texts [body] will be sent as: 160 letters each in plain Latin, 70 in other scripts. */
    fun length(body: String): Length {
        val gsm = body.all { it in GSM7 || it in GSM7_EXT }
        return if (gsm) {
            val units = body.sumOf { if (it in GSM7_EXT) 2L else 1L }.toInt()
            if (units <= 160) Length(1, units, 160) else Length((units + 152) / 153, units, 153)
        } else {
            val units = body.length
            if (units <= 70) Length(1, units, 70) else Length((units + 66) / 67, units, 67)
        }
    }
}
