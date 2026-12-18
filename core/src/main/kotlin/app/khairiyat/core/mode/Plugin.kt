package app.khairiyat.core.mode

/**
 * The paid-for-by-quota services ("plugins") the live mode leans on. Each has a free allowance
 * that every Khairiyat user shares. When one runs out, only the features that need it switch
 * off, until its allowance resets. Texts never depend on any of them.
 *
 * Google Maps on the phone (the map tiles) has no charge, so it is not listed.
 */
enum class Plugin(
    val label: String,
    /** The provider's free allowance per period. */
    val freeLimit: Long,
    val period: ResetPeriod,
) {
    /** Firestore on the free (Spark) plan: about 20,000 writes a day, reset at midnight Pacific. */
    LIVE_SYNC("Live map (Firebase)", 20_000, ResetPeriod.DAILY),

    /** Google street and area names (Geocoding API): 10,000 free requests a month. */
    PLACE_NAMES("Street names (Google)", 10_000, ResetPeriod.MONTHLY),
}

enum class ResetPeriod { DAILY, MONTHLY }

/** Thrown by any plugin client when the provider says the allowance is used up. */
class QuotaExceededException(val plugin: Plugin, cause: Throwable? = null) :
    Exception("${plugin.label}: free allowance used up", cause)
