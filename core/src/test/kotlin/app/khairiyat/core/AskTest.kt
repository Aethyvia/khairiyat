package app.khairiyat.core

import app.khairiyat.core.ask.AskCoordinator
import app.khairiyat.core.ask.AskEvent
import app.khairiyat.core.ask.TextChannel
import app.khairiyat.core.model.Fix
import app.khairiyat.core.model.LatLng
import app.khairiyat.core.model.Person
import app.khairiyat.core.model.ReplyLanguage
import app.khairiyat.core.respond.FollowSharer
import app.khairiyat.core.respond.LocationSource
import app.khairiyat.core.respond.PlaceNaming
import app.khairiyat.core.respond.ResponderSettings
import app.khairiyat.core.respond.TextDecision
import app.khairiyat.core.respond.TextResponder
import app.khairiyat.core.sms.Follow
import app.khairiyat.core.sms.Phrasebook
import app.khairiyat.core.sms.SmsProtocol
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

@OptIn(ExperimentalCoroutinesApi::class)
class AskTest {
    private val start = Instant.parse("2026-12-18T16:00:00Z")
    private val mumPos = LatLng(31.52041, 74.35172)
    private val mum = Person("mum", "Mum", "+923001112222", findable = true)
    private val noor = Person("noor", "Noor", "+923003334444")

    private fun TestScope.clock(): () -> Instant = { start.plusMillis(testScheduler.currentTime) }

    /** Mum's phone, answering the way the real one does. [updates]: follow updates sent after the reply, as normal texts. */
    private inner class FakeTexts(
        private val scope: TestScope,
        private val reply: String? = SmsProtocol.here(ReplyLanguage.ENGLISH, "Nani's house", "9:03 pm", 64, mumPos, 20f),
        private val updates: List<Pair<Long, Follow.Msg>> = emptyList(),
        private val textUpdates: List<Pair<Long, String>> = emptyList(),
    ) : TextChannel {
        val sent = mutableListOf<String>()
        val inbox = MutableSharedFlow<String>(extraBufferCapacity = 64)
        val silent = MutableSharedFlow<Follow.Msg>(extraBufferCapacity = 64)
        override suspend fun sendRequest(person: Person, follow: Boolean, plain: Boolean) {
            sent += SmsProtocol.requestText(follow = follow, plain = plain)
            if (sent.size > 1) return // only the first request is answered
            scope.launch {
                if (reply != null) { delay(20_000); inbox.emit(reply) }
                updates.forEach { (at, m) -> delay(at); if (m is Follow.Update) inbox.emit(SmsProtocol.here(ReplyLanguage.ENGLISH, null, "9:05 pm", m.batteryPct, m.at, m.accuracyM)) }
            }
            scope.launch { textUpdates.forEach { (at, t) -> delay(at); inbox.emit(t) } }
        }
        override suspend fun sendStop(person: Person, plain: Boolean) { sent += SmsProtocol.stopText() + if (plain) "" else " (silent)" }
        override fun replies(person: Person): Flow<SmsProtocol.Reply> = inbox.mapNotNull { SmsProtocol.parse(it) }
        override fun follow(person: Person): Flow<Follow.Msg> = silent
    }

    private fun update(min: Long) = Follow.Update(LatLng(mumPos.lat + min * 0.001, mumPos.lng), 15f, 64, start.plusSeconds(min * 60), start.plusSeconds(20 + 1800))

    @Test
    fun askOnceGetsTheReply() = runTest {
        val texts = FakeTexts(this)
        val events = AskCoordinator(texts, clock()).ask(mum).toList()
        assertEquals(listOf("Khairiyat: Location?"), texts.sent)
        assertTrue(events[0] is AskEvent.Asking)
        assertEquals("Nani's house", (events[1] as AskEvent.TextReply).reply.placeName)
        assertEquals(2, events.size)
    }

    @Test
    fun noReplyAtAll() = runTest {
        val events = AskCoordinator(FakeTexts(this, reply = null), clock()).ask(mum).toList()
        assertEquals(AskEvent.NoReply, events.last())
        assertEquals(5 * 60_000L, testScheduler.currentTime)
    }

    @Test
    fun pausedSaysWhenBack() = runTest {
        val texts = FakeTexts(this, reply = SmsProtocol.paused(ReplyLanguage.ENGLISH, "10:03 pm"))
        val events = AskCoordinator(texts, clock()).ask(mum, follow = true).toList()
        assertEquals(AskEvent.Paused("10:03 pm"), events.last())
    }

    /** Following: the reply, then each update, until the 30 minutes are up. No stop is sent at the end. */
    @Test
    fun followShowsEachUpdateUntilTheEnd() = runTest {
        val texts = FakeTexts(this, updates = (1L..3).map { 60_000L to update(it) })
        val events = AskCoordinator(texts, clock()).ask(mum, follow = true).toList()
        assertEquals(listOf("Khairiyat: Location? Live 30 min by text"), texts.sent)
        val live = events.filterIsInstance<AskEvent.Live>()
        assertEquals(4, live.size) // the reply's position, then 3 updates
        assertEquals(update(3).at, live.last().fix.at)
        assertEquals(AskEvent.LiveEnded, events.last())
    }

    @Test
    fun leavingEarlyTellsTheirPhoneToStop() = runTest {
        val texts = FakeTexts(this, updates = (1L..20).map { 60_000L to update(it) })
        AskCoordinator(texts, clock()).ask(mum, follow = true).take(4).toList()
        assertEquals(listOf("Khairiyat: Location? Live 30 min by text", "Khairiyat: Stop"), texts.sent)
    }

    /** "Stop following" cancels the screen's job: the stop must still go out. */
    @Test
    fun cancellingTellsTheirPhoneToStop() = runTest {
        val texts = FakeTexts(this, updates = (1L..20).map { 60_000L to update(it) })
        val job = launch { AskCoordinator(texts, clock()).ask(mum, follow = true).collect {} }
        testScheduler.advanceTimeBy(150_000)
        job.cancel()
        testScheduler.runCurrent()
        assertEquals(listOf("Khairiyat: Location? Live 30 min by text", "Khairiyat: Stop"), texts.sent)
    }

    /** A normal "At ..." text during following is shown as live. */
    @Test
    fun updatesByNormalTextStillCount() = runTest {
        val later = SmsProtocol.here(ReplyLanguage.ENGLISH, null, "9:05 pm", 63, LatLng(31.53, 74.36), 15f)
        val texts = FakeTexts(this, textUpdates = listOf(140_000L to later))
        val events = AskCoordinator(texts, clock()).ask(mum, follow = true).take(5).toList()
        assertEquals(LatLng(31.53, 74.36), events.filterIsInstance<AskEvent.Live>().last().fix.at)
    }

    /** "I've reached" during following: their arrival shows, and following ends at once without a Stop. */
    @Test
    fun reachedEndsFollowing() = runTest {
        val home = LatLng(31.53, 74.36)
        val reached = SmsProtocol.reached(ReplyLanguage.ENGLISH, "Home", "9:10 pm", 60, home, 15f)
        val texts = FakeTexts(this, textUpdates = listOf(140_000L to reached))
        val events = AskCoordinator(texts, clock()).ask(mum, follow = true).toList()
        assertEquals(AskEvent.LiveEnded, events.last())
        assertEquals(home, events.filterIsInstance<AskEvent.Live>().last().fix.at)
        assertEquals(140_000L, testScheduler.currentTime)
        assertTrue(texts.sent.none { it.startsWith(SmsProtocol.stopText()) })
    }

    @Test
    fun quietPhoneEndsFollowing() = runTest {
        val texts = FakeTexts(this, updates = listOf(60_000L to update(1)))
        val events = AskCoordinator(texts, clock()).ask(mum, follow = true).toList()
        assertEquals(AskEvent.LiveEnded, events.last())
        assertTrue("ended at ${testScheduler.currentTime}", testScheduler.currentTime < 20 * 60_000L)
    }

    /** Moving: one text a minute. Still: one every 5 minutes. */
    @Test
    fun followSendsByMovement() = runTest {
        val now = clock()
        fun count(moving: Boolean): Int {
            var sends = 0
            val loc = object : LocationSource {
                override suspend fun current(timeout: Duration): Fix {
                    val min = if (moving) testScheduler.currentTime / 60_000.0 else 0.0
                    return Fix(LatLng(mumPos.lat + min * 0.001, mumPos.lng), 15f, now(), 64) // ~110 m a minute
                }
                override suspend fun lastKnown() = if (moving) null else Fix(mumPos, 15f, now(), 64, fresh = false)
            }
            val t0 = now()
            backgroundScope.launch { FollowSharer(loc, now).run({ t0.plusSeconds(1800) }, { false }) { sends++ } }
            testScheduler.advanceTimeBy(31 * 60_000L); testScheduler.runCurrent()
            return sends
        }
        assertEquals(29, count(moving = true))
        assertEquals(5, count(moving = false)) // the reply counts as the first
    }

    @Test
    fun followStopsWhenToldOrLocationOff() = runTest {
        val now = clock()
        var on = true
        var stop = false
        var sends = 0
        val loc = object : LocationSource {
            override suspend fun current(timeout: Duration) = Fix(LatLng(mumPos.lat + testScheduler.currentTime / 6e7, mumPos.lng), 15f, now(), 64)
            override suspend fun lastKnown() = null
            override fun enabled() = on
        }
        val job = launch { FollowSharer(loc, now).run({ start.plusSeconds(1800) }, { stop }) { sends++ } }
        testScheduler.advanceTimeBy(150_000); stop = true
        testScheduler.advanceTimeBy(120_000)
        assertTrue(job.isCompleted)
        assertEquals(2, sends)
        sends = 0; stop = false; on = false
        FollowSharer(loc, now).run({ now().plusSeconds(1800) }, { false }) { sends++ }
        assertEquals(0, sends)
    }

    @Test
    fun textResponderRules() = runTest {
        val now = clock()
        var paused: Instant? = null
        val settings = { ResponderSettings("Mum", listOf(noor), emptyList(), paused, ReplyLanguage.ENGLISH, ZoneId.of("Asia/Karachi")) }
        val loc = object : LocationSource {
            override suspend fun current(timeout: Duration) = Fix(mumPos, 15f, now(), 64)
            override suspend fun lastKnown() = null
        }
        val tr = TextResponder({ settings() }, loc, PlaceNaming(null), now)
        assertEquals(TextDecision.Ignore, tr.onText("+923009999999", "Khairiyat: Location?"))
        // No code: anyone on the list can ask, in any way the request can be worded. Chat is ignored.
        assertEquals(TextDecision.Ignore, tr.onText(noor.phone, "Where are you going?"))
        assertTrue(tr.onText(noor.phone, "Location") is TextDecision.Reply)
        val ok = tr.onText("03003334444", "kahan") as TextDecision.Reply
        assertEquals("Khairiyat: 9:00 pm\nBattery 64%\nhttps://maps.google.com/?q=31.52041,74.35172#15m", ok.body)
        assertTrue(!ok.follow)
        assertTrue((tr.onText(noor.phone, "Khairiyat: Location? Live 30 min") as TextDecision.Reply).follow)
        assertEquals(TextDecision.Stop(noor), tr.onText(noor.phone, "Khairiyat: Stop"))
                paused = start.plusSeconds(3780)
        val p = tr.onText(noor.phone, "Khairiyat: Location?") as TextDecision.Reply
        assertEquals("Khairiyat: Not sharing right now\nBack at 10:03 pm", p.body)
        // 3 asks so far: 3 more are answered, the 7th in the hour gets one "too many" text, then silence.
        repeat(3) { assertTrue(!(tr.onText(noor.phone, "Khairiyat: Location?") as TextDecision.Reply).tooManyAsks) }
        val over = tr.onText(noor.phone, "Khairiyat: Location?") as TextDecision.Reply
        assertTrue(over.tooManyAsks)
        assertEquals("Khairiyat: Too many asks\nNot sharing right now\nBack at 10:00 pm", over.body)
        assertEquals(SmsProtocol.Kind.PAUSED, SmsProtocol.parse(over.body)!!.kind)
        assertEquals(TextDecision.Ignore, tr.onText(noor.phone, "Khairiyat: Location?"))
        // Follows count apart from asks: following straight after is still answered.
        assertTrue((tr.onText(noor.phone, "Khairiyat: Location? Live 30 min") as TextDecision.Reply).follow)
    }

    /** Kids on English, Mum on Roman Urdu, Dadi on Urdu: everyone reads their own language. */
    @Test
    fun eachPersonGetsTheirOwnLanguage() = runTest {
        val now = clock()
        val dadi = Person("dadi", "Dadi", "+923005556666")
        var people = listOf(noor, dadi)
        var match = true
        val settings = { ResponderSettings("Mum", people, emptyList(), null, ReplyLanguage.ROMAN_URDU, ZoneId.of("Asia/Karachi"), matchAsker = match) }
        val loc = object : LocationSource {
            override suspend fun current(timeout: Duration) = Fix(mumPos, 15f, now(), 64)
            override suspend fun lastKnown() = null
        }
        val tr = TextResponder({ settings() }, loc, PlaceNaming(null), now)

        val toNoor = tr.onText(noor.phone, SmsProtocol.requestText(ReplyLanguage.ENGLISH)) as TextDecision.Reply
        assertEquals(ReplyLanguage.ENGLISH, SmsProtocol.parse(toNoor.body)!!.language)
        assertEquals(ReplyLanguage.ENGLISH, toNoor.learned)

        val urduAsk = SmsProtocol.requestText(ReplyLanguage.URDU, follow = true)
        assertEquals(ReplyLanguage.URDU, SmsProtocol.requestLanguage(urduAsk))
        val toDadi = tr.onText(dadi.phone, urduAsk) as TextDecision.Reply
        assertEquals(ReplyLanguage.URDU, SmsProtocol.parse(toDadi.body)!!.language)
        assertTrue(toDadi.follow)

        people = listOf(noor.copy(language = ReplyLanguage.ENGLISH), dadi)
        val s = settings()
        assertEquals(ReplyLanguage.ENGLISH, s.languageFor(s.people[0]))
        assertEquals(ReplyLanguage.ROMAN_URDU, s.languageFor(dadi))

        // Every request word in every language is understood, and matched.
        for (lang in ReplyLanguage.entries) {
            for (follow in listOf(false, true)) {
                val ask = SmsProtocol.requestText(lang, follow)
                assertTrue(ask, SmsProtocol.isRequest(ask))
                assertEquals(ask, lang, SmsProtocol.requestLanguage(ask))
                assertEquals(ask, follow, SmsProtocol.requestFollows(ask))
                val plain = SmsProtocol.requestText(lang, follow = true, plain = true)
                assertEquals(plain, lang, SmsProtocol.requestLanguage(plain))
                assertTrue(plain, SmsProtocol.requestPlain(plain) && SmsProtocol.requestFollows(plain))
            }
        }

        match = false
        val fixed = tr.onText(noor.phone, "Khairiyat: Location?") as TextDecision.Reply
        assertEquals(tr.answer(settings(), ReplyLanguage.ROMAN_URDU), fixed.body)
        assertTrue(fixed.body.startsWith(Phrasebook.of(ReplyLanguage.ROMAN_URDU).prefix))
    }

    @Test
    fun followTextsReadBack() {
        val u = update(7)
        assertEquals(u, Follow.decode(Follow.encode(u)))
        assertTrue(Follow.encode(u).size < 120) // one text
        assertEquals(Follow.Stop, Follow.decode(Follow.encode(Follow.Stop)))
        assertEquals(Follow.End, Follow.decode(Follow.encode(Follow.End)))
        assertEquals(null, Follow.decode("hello".toByteArray()))
    }
}
