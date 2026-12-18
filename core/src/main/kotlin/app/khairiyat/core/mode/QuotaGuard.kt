package app.khairiyat.core.mode

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/** What is stored for one plugin. */
data class QuotaRecord(
    /** Which allowance period these numbers belong to, e.g. "2026-12-18" or "2026-12". */
    val periodKey: String,
    /** Units this phone spent this period. */
    val usedHere: Long = 0,
    /** Latest shared count seen from the server, for every user together. */
    val usedShared: Long = 0,
    /** Set when the provider refused us: off until this moment. */
    val exhaustedUntil: Instant? = null,
)

interface QuotaStore {
    fun load(): Map<Plugin, QuotaRecord>
    fun save(records: Map<Plugin, QuotaRecord>)
}

class InMemoryQuotaStore : QuotaStore {
    private var data: Map<Plugin, QuotaRecord> = emptyMap()
    override fun load() = data
    override fun save(records: Map<Plugin, QuotaRecord>) { data = records }
}

sealed interface PluginStatus {
    val plugin: Plugin

    data class Available(override val plugin: Plugin, val remaining: Long) : PluginStatus
    data class Exhausted(override val plugin: Plugin, val until: Instant) : PluginStatus
}

/**
 * Keeps track of each plugin's free allowance and decides whether it can still be used.
 *
 * Two signals switch a plugin off:
 *  1. Ahead of time: the shared count, plus what we are about to spend, would pass
 *     [safetyMargin] of the free limit. This stops a live session starting that could not finish.
 *  2. When it happens: the provider refuses a call ([markExhausted]). This is the final word,
 *     because the shared count is only an estimate.
 *
 * Either way the plugin comes back by itself at the next reset (midnight Pacific for daily
 * allowances, the 1st of the month for monthly ones), which is when Google resets them.
 */
class QuotaGuard(
    private val store: QuotaStore,
    private val now: () -> Instant,
    private val safetyMargin: Double = 0.95,
    private val resetZone: ZoneId = PACIFIC,
) {
    private var records: Map<Plugin, QuotaRecord> = store.load()
    private val _statuses = MutableStateFlow(computeAll())

    /** Every plugin's status. Re-emits whenever a status changes, including at resets via [refresh]. */
    val statuses: StateFlow<Map<Plugin, PluginStatus>> = _statuses.asStateFlow()

    fun status(plugin: Plugin): PluginStatus {
        refresh()
        return _statuses.value.getValue(plugin)
    }

    /** True if [units] more can be spent without going over the limit. */
    fun canSpend(plugin: Plugin, units: Long = 1): Boolean = when (val s = status(plugin)) {
        is PluginStatus.Exhausted -> false
        is PluginStatus.Available -> units <= s.remaining
    }

    @Synchronized
    fun recordSpend(plugin: Plugin, units: Long) = update(plugin) {
        it.copy(usedHere = it.usedHere + units, usedShared = it.usedShared + units)
    }

    /** The server's shared count for everyone. Only ever moves the count up. */
    @Synchronized
    fun reportShared(plugin: Plugin, used: Long) = update(plugin) {
        it.copy(usedShared = maxOf(it.usedShared, used))
    }

    /** The provider refused a call: switch the plugin off until its next reset. */
    @Synchronized
    fun markExhausted(plugin: Plugin) = update(plugin) {
        it.copy(exhaustedUntil = nextReset(plugin))
    }

    /** Rolls any plugin whose period has ended into a fresh period. Call it at the reset moment. */
    @Synchronized
    fun refresh() {
        val rolled = Plugin.entries.associateWith { recordFor(it) }
        if (rolled != records) {
            records = rolled
            store.save(records)
        }
        val all = computeAll()
        if (all != _statuses.value) _statuses.value = all
    }

    /** When the allowance of [plugin] next resets. */
    fun nextReset(plugin: Plugin): Instant {
        val local = ZonedDateTime.ofInstant(now(), resetZone).toLocalDate()
        val next: LocalDate = when (plugin.period) {
            ResetPeriod.DAILY -> local.plusDays(1)
            ResetPeriod.MONTHLY -> local.withDayOfMonth(1).plusMonths(1)
        }
        return next.atStartOfDay(resetZone).toInstant()
    }

    /** The soonest moment an exhausted plugin comes back, or null if none is off. */
    fun nextRecovery(): Instant? =
        _statuses.value.values.filterIsInstance<PluginStatus.Exhausted>().minOfOrNull { it.until }

    private fun update(plugin: Plugin, change: (QuotaRecord) -> QuotaRecord) {
        records = records + (plugin to change(recordFor(plugin)))
        store.save(records)
        _statuses.value = computeAll()
    }

    private fun periodKey(plugin: Plugin): String {
        val d = ZonedDateTime.ofInstant(now(), resetZone).toLocalDate()
        return when (plugin.period) {
            ResetPeriod.DAILY -> d.toString()
            ResetPeriod.MONTHLY -> d.toString().substring(0, 7)
        }
    }

    private fun recordFor(plugin: Plugin): QuotaRecord {
        val key = periodKey(plugin)
        val r = records[plugin]
        return if (r == null || r.periodKey != key) QuotaRecord(periodKey = key) else r
    }

    private fun computeAll(): Map<Plugin, PluginStatus> = Plugin.entries.associateWith { p ->
        val r = recordFor(p)
        val t = now()
        val until = r.exhaustedUntil
        val budget = (p.freeLimit * safetyMargin).toLong()
        when {
            until != null && t.isBefore(until) -> PluginStatus.Exhausted(p, until)
            r.usedShared >= budget -> PluginStatus.Exhausted(p, nextReset(p))
            else -> PluginStatus.Available(p, budget - r.usedShared)
        }
    }

    companion object {
        val PACIFIC: ZoneId = ZoneId.of("America/Los_Angeles")
    }
}
