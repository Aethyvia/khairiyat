package app.khairiyat.core

import app.khairiyat.core.ask.AskCoordinator
import app.khairiyat.core.ask.AskEvent
import app.khairiyat.core.ask.FallbackReason
import app.khairiyat.core.ask.LiveChannel
import app.khairiyat.core.ask.LiveUpdate
import app.khairiyat.core.ask.TextChannel
import app.khairiyat.core.ask.Via
import app.khairiyat.core.mode.InMemoryQuotaStore
import app.khairiyat.core.mode.Mode
import app.khairiyat.core.mode.ModeController
import app.khairiyat.core.mode.Plan
import app.khairiyat.core.mode.Plugin
import app.khairiyat.core.mode.QuotaExceededException
import app.khairiyat.core.mode.QuotaGuard
import app.khairiyat.core.model.Fix
import app.khairiyat.core.model.LatLng
import app.khairiyat.core.model.Person
import app.khairiyat.core.model.ReplyLanguage
import app.khairiyat.core.respond.LiveOutcome
import app.khairiyat.core.respond.LiveRequest
import app.khairiyat.core.respond.LiveResponder
import app.khairiyat.core.respond.LiveUplink
import app.khairiyat.core.respond.LocationSource
import app.khairiyat.core.respond.PlaceNaming
import app.khairiyat.core.respond.RemotePlaceNamer
import app.khairiyat.core.respond.ResponderSettings
import app.khairiyat.core.respond.TextDecision
import app.khairiyat.core.respond.TextResponder
import app.khairiyat.core.sms.Phrasebook
import app.khairiyat.core.sms.SmsProtocol
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

@OptIn(ExperimentalCoroutinesApi::class)
class FallbackTest {
    private val start = Instant.parse("2026-12-18T16:00:00Z")
    private val mumPos = LatLng(31.52041, 74.35172)
    private val mum = Person("mum", "Mum", "+923001112222", liveMemberId = "m-mum")
    private val noor = Person("noor", "Noor", "+923003334444", liveMemberId = "m-noor")

    private fun TestScope.clock(): () -> Instant = { start.plusMillis(testScheduler.currentTime) }

    /** A Mum's phone that answers texts the way the real one does. */
    private inner class FakeTexts(private val replyAfterMs: Long = 20_000, private val reply: String? =
        SmsProtocol.here(ReplyLanguage.ENGLISH, "Nani's house", "9:03 pm", 64, mumPos, 20f)) : TextChannel {
        val sent = mutableListOf<String>()
        val inbox = MutableSharedFlow<String>(extraBufferCapacity = 8)
        lateinit var scope: TestScope
        override suspend fun sendRequest(person: Person, code: String) {
            sent += SmsProtocol.requestText(code)
            if (reply != null) scope.launch { delay(replyAfterMs); inbox.emit(reply) }
        }
        override fun replies(person: Person): Flow<SmsProtocol.Reply> = inbox.mapNotNull { SmsProtocol.parse(it) }
    }

    private class ScriptedLive(val onRequest: () -> Unit = {}, val script: suspend kotlinx.coroutines.flow.FlowCollector<LiveUpdate>.() -> Unit) : LiveChannel {
        var stopped = false
        override suspend fun requestLive(person: Person): String { onRequest(); return "s1" }
        override fun updates(person: Person, sessionId: String) = flow(script)
        override suspend fun stopLive(person: Person, sessionId: String) { stopped = true }
    }

    private fun TestScope.setup(live: LiveChannel, texts: FakeTexts): Triple<AskCoordinator, QuotaGuard, ModeController> {
        texts.scope = this
        val now = clock()
        val q = QuotaGuard(InMemoryQuotaStore(), now)
        val mc = ModeController(q, MutableStateFlow(Plan.LIVE_UNTIL_LIMIT), MutableStateFlow(true), MutableStateFlow(true), backgroundScope, now)
        return Triple(AskCoordinator(mc, q, live, texts, now), q, mc)
    }

    private fun pos(sec: Long) = LiveUpdate.Position(Fix(mumPos, 15f, start.plusSeconds(sec), 64), "Near Liberty Market", start.plusSeconds(1800))

    @Test
    fun liveWorksAndNoTextIsSent() = runTest {
        val texts = FakeTexts()
        val live = ScriptedLive { emit(pos(5)); delay(10_000); emit(pos(15)); emit(LiveUpdate.Ended) }
        val (ask) = setup(live, texts)
        val events = ask.ask(mum, "4821").toList()
        assertEquals(AskEvent.Asking(Via.LIVE, start), events[0])
        assertEquals(2, events.count { it is AskEvent.Live })
        assertEquals(AskEvent.LiveEnded, events.last())
        assertTrue("no SMS spent", texts.sent.isEmpty())
        assertTrue(live.stopped)
    }

    @Test
    fun limitHitWhenAskingGoesStraightToTexts() = runTest {
        val texts = FakeTexts()
        val live = ScriptedLive(onRequest = { throw QuotaExceededException(Plugin.LIVE_SYNC) }) { }
        val (ask, q, mc) = setup(live, texts)
        val events = ask.ask(mum, "4821").toList()
        assertEquals(AskEvent.SwitchedToTexts(FallbackReason.LIMIT_REACHED), events[1])
        assertEquals(listOf("Location 4821"), texts.sent)
        val reply = (events.last() as AskEvent.TextReply).reply
        assertEquals("Nani's house", reply.placeName)
        // And the whole app is now on texts until the reset.
        runCurrent()
        assertEquals(Mode.TEXTS, mc.state.value.mode)
        assertTrue(!q.canSpend(Plugin.LIVE_SYNC))
        // The next ask does not even try live.
        val next = ask.ask(mum, "4821").toList()
        assertEquals(AskEvent.Asking(Via.TEXT, next[0].let { (it as AskEvent.Asking).at }), next[0])
    }

    @Test
    fun limitHitPartWayThroughALiveSession() = runTest {
        val texts = FakeTexts()
        val live = ScriptedLive { emit(pos(5)); delay(10_000); throw QuotaExceededException(Plugin.LIVE_SYNC) }
        val (ask) = setup(live, texts)
        val events = ask.ask(mum, "4821").toList()
        assertTrue(events[1] is AskEvent.Live)
        assertEquals(AskEvent.SwitchedToTexts(FallbackReason.LIMIT_REACHED), events[2])
        assertTrue(events.last() is AskEvent.TextReply)
        assertTrue(live.stopped)
    }

    @Test
    fun nearlyFullDoesNotStartASession() = runTest {
        var tried = false
        val texts = FakeTexts()
        val live = ScriptedLive(onRequest = { tried = true }) { }
        val (ask, q) = setup(live, texts)
        q.reportShared(Plugin.LIVE_SYNC, 19_000 - AskCoordinator.LIVE_SESSION_COST + 1)
        val events = ask.ask(mum, "4821").toList()
        assertTrue(!tried)
        assertEquals(AskEvent.SwitchedToTexts(FallbackReason.LIMIT_REACHED), events[1])
        assertTrue(events.last() is AskEvent.TextReply)
    }

    @Test
    fun mumsPhoneSilentOnlineThenTexts() = runTest {
        val texts = FakeTexts()
        val live = ScriptedLive { delay(Long.MAX_VALUE) }
        val (ask) = setup(live, texts)
        val events = ask.ask(mum, "4821").toList()
        assertEquals(AskEvent.SwitchedToTexts(FallbackReason.NO_LIVE_ANSWER), events[1])
        assertTrue(events.last() is AskEvent.TextReply)
    }

    @Test
    fun noReplyAtAll() = runTest {
        val texts = FakeTexts(reply = null)
        val live = ScriptedLive { delay(Long.MAX_VALUE) }
        val (ask) = setup(live, texts)
        assertEquals(AskEvent.NoReply, ask.ask(mum, "4821").toList().last())
    }

    // ---- Mum's side ----

    private fun TestScope.mumSide(uplink: LiveUplink, sentTexts: MutableList<Pair<Person, String>>, q: QuotaGuard, mc: ModeController): LiveResponder {
        val now = clock()
        val settings = ResponderSettings("Mum", listOf(noor), "4821", emptyList(), null, ReplyLanguage.ENGLISH, ZoneId.of("Asia/Karachi"))
        val loc = object : LocationSource {
            override suspend fun current(timeout: Duration) = Fix(mumPos, 15f, now(), 64)
            override suspend fun lastKnown() = null
        }
        val names = object : RemotePlaceNamer { override suspend fun nameFor(at: LatLng) = "Near Liberty Market" }
        val naming = PlaceNaming(mc, q, names)
        val tr = TextResponder({ settings }, loc, naming, now)
        return LiveResponder({ settings }, uplink, loc, naming, q, tr, { p, b -> sentTexts += p to b }, now)
    }

    @Test
    fun mumsPhoneTextsWhenFirebaseRefuses() = runTest {
        val now = clock()
        val q = QuotaGuard(InMemoryQuotaStore(), now)
        val mc = ModeController(q, MutableStateFlow(Plan.LIVE_UNTIL_LIMIT), MutableStateFlow(true), MutableStateFlow(true), backgroundScope, now)
        val published = mutableListOf<Fix>()
        var movedFlag = false
        val uplink = object : LiveUplink {
            override suspend fun publish(sessionId: String, fix: Fix, placeName: String?, endsAt: Instant) {
                if (published.size == 3) throw QuotaExceededException(Plugin.LIVE_SYNC)
                published += fix
            }
            override suspend fun publishPaused(sessionId: String, backAt: String) {}
            override suspend fun publishMovedToTexts(sessionId: String) { movedFlag = true }
            override suspend fun isStopped(sessionId: String) = false
            override suspend fun end(sessionId: String) {}
        }
        val texts = mutableListOf<Pair<Person, String>>()
        val outcome = mumSide(uplink, texts, q, mc).serve(LiveRequest("s1", "m-noor"))
        assertEquals(LiveOutcome.MOVED_TO_TEXTS, outcome)
        assertEquals(3, published.size)
        assertTrue(movedFlag)
        assertEquals(noor, texts.single().first)
        assertEquals(SmsProtocol.Kind.HERE, SmsProtocol.parse(texts.single().second)!!.kind)
        runCurrent()
        assertEquals(Mode.TEXTS, mc.state.value.mode)
    }

    /** Location switched off: the asker gets "Location is off" by text at once, not a silent live map. */
    @Test
    fun locationOffMovesLiveToTextsAtOnce() = runTest {
        val now = clock()
        val q = QuotaGuard(InMemoryQuotaStore(), now)
        val mc = ModeController(q, MutableStateFlow(Plan.LIVE_UNTIL_LIMIT), MutableStateFlow(true), MutableStateFlow(true), backgroundScope, now)
        var moved = false
        val uplink = object : LiveUplink {
            override suspend fun publish(sessionId: String, fix: Fix, placeName: String?, endsAt: Instant) = error("nothing to publish")
            override suspend fun publishPaused(sessionId: String, backAt: String) {}
            override suspend fun publishMovedToTexts(sessionId: String) { moved = true }
            override suspend fun isStopped(sessionId: String) = false
            override suspend fun end(sessionId: String) {}
        }
        val loc = object : LocationSource {
            override suspend fun current(timeout: Duration): Fix = error("no reading while off")
            override suspend fun lastKnown() = null
            override fun enabled() = false
        }
        val texts = mutableListOf<Pair<Person, String>>()
        val settings = ResponderSettings("Mum", listOf(noor), "4821", emptyList(), null, ReplyLanguage.ENGLISH, ZoneId.of("Asia/Karachi"))
        val naming = PlaceNaming(mc, q, null)
        val r = LiveResponder({ settings }, uplink, loc, naming, q, TextResponder({ settings }, loc, naming, now), { p, t -> texts += p to t }, now)
        assertEquals(LiveOutcome.MOVED_TO_TEXTS, r.serve(LiveRequest("s1", "m-noor")))
        assertTrue(moved)
        assertTrue(SmsProtocol.parse(texts.single().second)!!.locationOff)
    }

    /** Moving: every 30 seconds. Still: every 2 minutes. After "Come and get me": every 20 seconds. */
    @Test
    fun liveUpdatesFollowMovement() = runTest {
        val now = clock()
        val q = QuotaGuard(InMemoryQuotaStore(), now)
        val mc = ModeController(q, MutableStateFlow(Plan.LIVE_UNTIL_LIMIT), MutableStateFlow(true), MutableStateFlow(true), backgroundScope, now)
        fun count(helpAt: Instant?): Int {
            val times = mutableListOf<Long>()
            val uplink = object : LiveUplink {
                override suspend fun publish(sessionId: String, fix: Fix, placeName: String?, endsAt: Instant) { times += testScheduler.currentTime }
                override suspend fun publishPaused(sessionId: String, backAt: String) {}
                override suspend fun publishMovedToTexts(sessionId: String) {}
                override suspend fun isStopped(sessionId: String) = false
                override suspend fun end(sessionId: String) {}
            }
            // Walks ~40 m every 30 seconds for the first 10 minutes, then stays put.
            val loc = object : LocationSource {
                override suspend fun current(timeout: Duration): Fix {
                    val min = minOf(testScheduler.currentTime / 60_000.0, 10.0)
                    return Fix(LatLng(mumPos.lat + min * 0.0007, mumPos.lng), 15f, now(), 64)
                }
                override suspend fun lastKnown() = null
            }
            val settings = ResponderSettings("Mum", listOf(noor), "4821", emptyList(), null, ReplyLanguage.ENGLISH, ZoneId.of("Asia/Karachi"), helpAt = helpAt)
            val naming = PlaceNaming(mc, q, null)
            val r = LiveResponder({ settings }, uplink, loc, naming, q, TextResponder({ settings }, loc, naming, now), { _, _ -> }, now)
            val t0 = testScheduler.currentTime
            var out: LiveOutcome? = null
            backgroundScope.launch { out = r.serve(LiveRequest("s1", "m-noor")) }
            testScheduler.advanceTimeBy(31 * 60_000L); runCurrent()
            assertEquals(LiveOutcome.FINISHED, out)
            return times.count { it >= t0 }
        }
        val normal = count(null)
        // 20 moving updates in the first 10 minutes, then 10 still ones in the next 20.
        assertTrue("normal session sent $normal", normal in 28..32)
        val help = count(start.plusMillis(testScheduler.currentTime))
        assertEquals(90, help)
    }

    @Test
    fun placeNamesRunOutButLiveCarriesOn() = runTest {
        val now = clock()
        val q = QuotaGuard(InMemoryQuotaStore(), now)
        val mc = ModeController(q, MutableStateFlow(Plan.LIVE_UNTIL_LIMIT), MutableStateFlow(true), MutableStateFlow(true), backgroundScope, now)
        val names = object : RemotePlaceNamer { override suspend fun nameFor(at: LatLng): String = throw QuotaExceededException(Plugin.PLACE_NAMES) }
        val naming = PlaceNaming(mc, q, names)
        assertEquals(null, naming.name(mumPos, emptyList()))
        runCurrent()
        assertEquals(Mode.LIVE, mc.state.value.mode)
        assertTrue(!mc.state.value.placeNamesOn)
    }

    @Test
    fun textResponderRules() = runTest {
        val now = clock()
        val q = QuotaGuard(InMemoryQuotaStore(), now)
        val mc = ModeController(q, MutableStateFlow(Plan.TEXTS_ONLY), MutableStateFlow(false), MutableStateFlow(false), backgroundScope, now)
        var paused: Instant? = null
        val settings = { ResponderSettings("Mum", listOf(noor), "4821", emptyList(), paused, ReplyLanguage.ENGLISH, ZoneId.of("Asia/Karachi")) }
        val loc = object : LocationSource {
            override suspend fun current(timeout: Duration) = Fix(mumPos, 15f, now(), 64)
            override suspend fun lastKnown() = null
        }
        val tr = TextResponder({ settings() }, loc, PlaceNaming(mc, q, null), now)
        assertEquals(TextDecision.Ignore, tr.onText("+923009999999", "Location 4821"))
        assertEquals(TextDecision.Ignore, tr.onText(noor.phone, "Location 1111"))
        val ok = tr.onText("03003334444", "kahan 4821") as TextDecision.Reply
        assertEquals("Khairiyat: 9:00 pm. Battery 64%. maps.google.com/?q=31.52041,74.35172 (15m)", ok.body)
        paused = start.plusSeconds(3780)
        val p = tr.onText(noor.phone, "Location 4821") as TextDecision.Reply
        assertEquals("Khairiyat: Not sharing right now. Back at 10:03 pm.", p.body)
        tr.onText(noor.phone, "Location 4821")
        assertTrue((tr.onText(noor.phone, "Location 4821") as TextDecision.Reply).tooManyAsks)
    }

    /** Kids on English, Mum on Punjabi, Dadi on Urdu: everyone reads their own language. */
    @Test
    fun eachPersonGetsTheirOwnLanguage() = runTest {
        val now = clock()
        val q = QuotaGuard(InMemoryQuotaStore(), now)
        val mc = ModeController(q, MutableStateFlow(Plan.TEXTS_ONLY), MutableStateFlow(false), MutableStateFlow(false), backgroundScope, now)
        val dadi = Person("dadi", "Dadi", "+923005556666")
        var people = listOf(noor, dadi)
        var match = true
        val settings = { ResponderSettings("Mum", people, "4821", emptyList(), null, ReplyLanguage.PUNJABI, ZoneId.of("Asia/Karachi"), matchAsker = match) }
        val loc = object : LocationSource {
            override suspend fun current(timeout: Duration) = Fix(mumPos, 15f, now(), 64)
            override suspend fun lastKnown() = null
        }
        val tr = TextResponder({ settings() }, loc, PlaceNaming(mc, q, null), now)

        // Noor's phone is in English, so her request is "Location 4821": the answer is English.
        val toNoor = tr.onText(noor.phone, SmsProtocol.requestText("4821", ReplyLanguage.ENGLISH)) as TextDecision.Reply
        assertEquals(ReplyLanguage.ENGLISH, SmsProtocol.parse(toNoor.body)!!.language)
        assertEquals(ReplyLanguage.ENGLISH, toNoor.learned)

        // Dadi's phone is in Urdu.
        val urduAsk = SmsProtocol.requestText("4821", ReplyLanguage.URDU)
        assertEquals(ReplyLanguage.URDU, SmsProtocol.requestLanguage(urduAsk))
        val toDadi = tr.onText(dadi.phone, urduAsk) as TextDecision.Reply
        assertEquals(ReplyLanguage.URDU, SmsProtocol.parse(toDadi.body)!!.language)

        // Once learned, texts Mum starts herself (Help, I've reached) go out in Noor's language.
        people = listOf(noor.copy(language = ReplyLanguage.ENGLISH), dadi)
        val s = settings()
        assertEquals(ReplyLanguage.ENGLISH, s.languageFor(s.people[0]))
        assertEquals(ReplyLanguage.PUNJABI, s.languageFor(dadi))
        val again = tr.onText(noor.phone, "Location 4821") as TextDecision.Reply
        assertEquals(null, again.learned)

        // Every request word in every language is understood, and matched.
        for (lang in ReplyLanguage.entries) {
            val ask = SmsProtocol.requestText("4821", lang)
            assertEquals(ask, "4821", SmsProtocol.requestCode(ask))
            assertEquals(ask, lang, SmsProtocol.requestLanguage(ask))
        }

        // Mum can turn matching off: then everyone gets Punjabi.
        match = false
        val fixed = tr.onText(noor.phone, "Location 4821") as TextDecision.Reply
        // (A plain "here" text reads the same in Punjabi and Urdu, so check the words, not the guess.)
        assertEquals(tr.answer(settings(), ReplyLanguage.PUNJABI), fixed.body)
        assertTrue(fixed.body.startsWith(Phrasebook.of(ReplyLanguage.PUNJABI).prefix))
        assertEquals(ReplyLanguage.PUNJABI, settings().languageFor(noor.copy(language = ReplyLanguage.ENGLISH)))
    }

    @Test
    fun liveOnlyWhenLinkedToTheirPhone() {
        assertTrue("old setup, one family", mum.liveToThem)
        assertTrue("linked to their family", mum.copy(code = "1234", familyId = "f1").liveToThem)
        // They linked to this phone to find it; this phone never linked to theirs.
        assertFalse("other direction only", mum.copy(code = "1234").liveToThem)
    }
}
