package app.khairiyat.core.sms

import app.khairiyat.core.model.LatLng
import java.time.Instant
import java.util.Locale

/**
 * Follow updates: while someone follows Mum, her phone sends her position about every minute as
 * silent data texts to Khairiyat's own [PORT]. They never show in the Messages app and never buzz.
 * Tiny plain-ASCII lines, so one text each:
 *
 *   "KF1 U 31.52041 74.35172 20 64 1797666386 1797668186"   position, accuracy m, battery %, time, ends (epoch s)
 *   "KF1 S"   the follower stopped (follower to Mum)
 *   "KF1 E"   Mum's phone ended it early (Mum to follower)
 */
object Follow {
    const val PORT: Short = 6747

    sealed interface Msg
    data class Update(val at: LatLng, val accuracyM: Float, val batteryPct: Int?, val time: Instant, val endsAt: Instant) : Msg
    data object Stop : Msg
    data object End : Msg

    private const val HEAD = "KF1"

    fun encode(m: Msg): ByteArray = when (m) {
        is Update -> "%s U %.5f %.5f %d %d %d %d".format(
            Locale.ROOT, HEAD, m.at.lat, m.at.lng, m.accuracyM.toInt(), m.batteryPct ?: -1, m.time.epochSecond, m.endsAt.epochSecond,
        )
        Stop -> "$HEAD S"
        End -> "$HEAD E"
    }.toByteArray(Charsets.US_ASCII)

    /** Null for anything that isn't a Khairiyat follow text. */
    fun decode(bytes: ByteArray): Msg? = runCatching {
        val p = String(bytes, Charsets.US_ASCII).trim().split(' ')
        if (p.firstOrNull() != HEAD) return null
        when (p.getOrNull(1)) {
            "U" -> Update(
                LatLng(p[2].toDouble(), p[3].toDouble()), p[4].toFloat(), p[5].toInt().takeIf { it in 0..100 },
                Instant.ofEpochSecond(p[6].toLong()), Instant.ofEpochSecond(p[7].toLong()),
            )
            "S" -> Stop
            "E" -> End
            else -> null
        }
    }.getOrNull()
}
