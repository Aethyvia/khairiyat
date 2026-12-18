package app.khairiyat.core.mode

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant

/** What the family picked during setup. */
enum class Plan {
    /** "Free forever": texts only, no server, no map service, no address service. */
    TEXTS_ONLY,

    /** "Free until a limit": live map and street names while the shared allowance lasts. */
    LIVE_UNTIL_LIMIT,
}

enum class Mode { LIVE, TEXTS }

/** Why the app is on texts right now. Shown on the Live map status screen. */
enum class TextsReason { CHOSEN, NOT_LINKED, OFFLINE, LIMIT_REACHED }

data class ModeState(
    val mode: Mode,
    /** Null while live. */
    val reason: TextsReason?,
    /** When the live map comes back by itself, if it is off because of the limit. */
    val liveBackAt: Instant?,
    /** Street names from Google. When off, replies use saved places and a compass direction. */
    val placeNamesOn: Boolean,
    val placeNamesBackAt: Instant?,
) {
    val isLive get() = mode == Mode.LIVE
}

/**
 * Decides, at every moment, whether the app runs live or on texts.
 *
 * Nothing in the app asks the user to switch: callers read [state] when they act, and
 * [app.khairiyat.core.ask.AskCoordinator] and [app.khairiyat.core.respond.LiveResponder]
 * also fall back mid-way if a plugin runs out while they are using it. When the allowance
 * resets, this controller notices on its own and goes back to live.
 */
class ModeController(
    private val quota: QuotaGuard,
    plan: StateFlow<Plan>,
    linked: StateFlow<Boolean>,
    online: StateFlow<Boolean>,
    private val scope: CoroutineScope,
    private val now: () -> Instant,
) {
    val state: StateFlow<ModeState> =
        combine(plan, linked, online, quota.statuses) { p, l, o, s -> decide(p, l, o, s) }
            .stateIn(scope, SharingStarted.Eagerly, decide(plan.value, linked.value, online.value, quota.statuses.value))

    init {
        // Wake up at the next reset and let the quota guard roll over, so live comes back by itself.
        scope.launch {
            quota.statuses.collectLatest {
                val at = quota.nextRecovery() ?: return@collectLatest
                val wait = Duration.between(now(), at).toMillis()
                if (wait > 0) delay(wait)
                quota.refresh()
            }
        }
    }

    private fun decide(plan: Plan, linked: Boolean, online: Boolean, s: Map<Plugin, PluginStatus>): ModeState {
        val sync = s.getValue(Plugin.LIVE_SYNC)
        val names = s.getValue(Plugin.PLACE_NAMES)
        val namesBack = (names as? PluginStatus.Exhausted)?.until
        val (mode, reason) = when {
            plan == Plan.TEXTS_ONLY -> Mode.TEXTS to TextsReason.CHOSEN
            !linked -> Mode.TEXTS to TextsReason.NOT_LINKED
            sync is PluginStatus.Exhausted -> Mode.TEXTS to TextsReason.LIMIT_REACHED
            !online -> Mode.TEXTS to TextsReason.OFFLINE
            else -> Mode.LIVE to null
        }
        return ModeState(
            mode = mode,
            reason = reason,
            liveBackAt = (sync as? PluginStatus.Exhausted)?.until?.takeIf { plan == Plan.LIVE_UNTIL_LIMIT },
            placeNamesOn = plan == Plan.LIVE_UNTIL_LIMIT && online && names is PluginStatus.Available,
            placeNamesBackAt = namesBack.takeIf { plan == Plan.LIVE_UNTIL_LIMIT },
        )
    }
}
