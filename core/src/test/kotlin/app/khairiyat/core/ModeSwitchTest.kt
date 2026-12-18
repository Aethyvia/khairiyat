package app.khairiyat.core

import app.khairiyat.core.mode.InMemoryQuotaStore
import app.khairiyat.core.mode.Mode
import app.khairiyat.core.mode.ModeController
import app.khairiyat.core.mode.Plan
import app.khairiyat.core.mode.Plugin
import app.khairiyat.core.mode.PluginStatus
import app.khairiyat.core.mode.QuotaGuard
import app.khairiyat.core.mode.TextsReason
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class ModeSwitchTest {
    // 18 Dec 2026, 9:00 pm in Lahore = 8:00 am Pacific.
    private val start = Instant.parse("2026-12-18T16:00:00Z")

    private fun TestScope.clock(): () -> Instant = { start.plusMillis(testScheduler.currentTime) }

    @Test
    fun quotaRunsOutAheadOfTimeThenResetsAtMidnightPacific() = runTest {
        val now = clock()
        val q = QuotaGuard(InMemoryQuotaStore(), now)
        assertTrue(q.canSpend(Plugin.LIVE_SYNC, 182))
        q.reportShared(Plugin.LIVE_SYNC, 18_900) // 95% of 20,000 is 19,000
        assertTrue(q.canSpend(Plugin.LIVE_SYNC, 100))
        assertFalse("a 182-write session would pass the limit", q.canSpend(Plugin.LIVE_SYNC, 182))
        q.recordSpend(Plugin.LIVE_SYNC, 100)
        assertTrue(q.status(Plugin.LIVE_SYNC) is PluginStatus.Exhausted)

        // Midnight Pacific on 19 Dec is 08:00Z: 16 hours later.
        advanceTimeBy(16 * 3600_000L + 1)
        q.refresh()
        assertTrue(q.canSpend(Plugin.LIVE_SYNC, 182))
    }

    @Test
    fun monthlyPluginResetsOnTheFirst() = runTest {
        val q = QuotaGuard(InMemoryQuotaStore(), clock())
        q.markExhausted(Plugin.PLACE_NAMES)
        val s = q.status(Plugin.PLACE_NAMES) as PluginStatus.Exhausted
        assertEquals(Instant.parse("2027-01-01T08:00:00Z"), s.until)
        // The daily one is untouched.
        assertTrue(q.status(Plugin.LIVE_SYNC) is PluginStatus.Available)
    }

    @Test
    fun switchesToTextsAtTheLimitAndBackByItself() = runTest {
        val now = clock()
        val q = QuotaGuard(InMemoryQuotaStore(), now)
        val plan = MutableStateFlow(Plan.LIVE_UNTIL_LIMIT)
        val linked = MutableStateFlow(true)
        val online = MutableStateFlow(true)
        val mc = ModeController(q, plan, linked, online, backgroundScope, now)
        runCurrent()
        assertEquals(Mode.LIVE, mc.state.value.mode)

        q.markExhausted(Plugin.LIVE_SYNC)
        runCurrent()
        assertEquals(Mode.TEXTS, mc.state.value.mode)
        assertEquals(TextsReason.LIMIT_REACHED, mc.state.value.reason)
        assertEquals(Instant.parse("2026-12-19T08:00:00Z"), mc.state.value.liveBackAt)
        // Street names have their own allowance and are still on... but live is off.
        assertTrue(mc.state.value.placeNamesOn)

        // No-one calls refresh(): the controller wakes itself at the reset.
        advanceTimeBy(16 * 3600_000L + 1000)
        runCurrent()
        assertEquals(Mode.LIVE, mc.state.value.mode)
        assertNull(mc.state.value.liveBackAt)
    }

    @Test
    fun reasonsForTexts() = runTest {
        val now = clock()
        val q = QuotaGuard(InMemoryQuotaStore(), now)
        val plan = MutableStateFlow(Plan.TEXTS_ONLY)
        val linked = MutableStateFlow(false)
        val online = MutableStateFlow(false)
        val mc = ModeController(q, plan, linked, online, backgroundScope, now)
        runCurrent()
        assertEquals(TextsReason.CHOSEN, mc.state.value.reason)
        assertFalse(mc.state.value.placeNamesOn)
        plan.value = Plan.LIVE_UNTIL_LIMIT; runCurrent()
        assertEquals(TextsReason.NOT_LINKED, mc.state.value.reason)
        linked.value = true; runCurrent()
        assertEquals(TextsReason.OFFLINE, mc.state.value.reason)
        online.value = true; runCurrent()
        assertEquals(Mode.LIVE, mc.state.value.mode)
    }
}
