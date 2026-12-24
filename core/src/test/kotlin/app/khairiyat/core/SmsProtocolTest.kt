package app.khairiyat.core

import app.khairiyat.core.geo.Geo
import app.khairiyat.core.model.LatLng
import app.khairiyat.core.model.Phones
import app.khairiyat.core.model.ReplyLanguage
import app.khairiyat.core.model.SavedPlace
import app.khairiyat.core.sms.SmsProtocol
import app.khairiyat.core.sms.SmsProtocol.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SmsProtocolTest {
    private val nani = LatLng(31.52041, 74.35172)

    @Test
    fun requests() {
        for (t in listOf("Khairiyat: Location?", "Location", "  kahan? ", "کہاں", "خیریت: کہاں؟", "Khairiyat: Location? Live 30 min"))
            assertTrue(t, SmsProtocol.isRequest(t))
        assertFalse(SmsProtocol.isRequest("Where are you? lol"))
        assertFalse(SmsProtocol.isRequest("Khairiyat: Location is off"))
        assertTrue(SmsProtocol.isStop("Khairiyat: Stop") && SmsProtocol.isStop("stop"))
        assertFalse(SmsProtocol.isStop("Stop the car"))
        // Old texts still read: the accuracy used to follow the link in brackets.
        assertEquals(20f, SmsProtocol.parse("Khairiyat: At Home. 9:03 pm. Battery 64%. maps.google.com/?q=31.52041,74.35172 (20m)")!!.accuracyM)
    }

    @Test
    fun hereReplyFitsOneTextAndReadsBack() {
        for (lang in listOf(ReplyLanguage.ENGLISH, ReplyLanguage.ROMAN_URDU)) {
            val body = SmsProtocol.here(lang, "Nani\u2019s house", "9:03 pm", 64, nani, 20f)
            assertEquals(body, 1, SmsProtocol.length(body).texts)
            val r = SmsProtocol.parse(body)!!
            assertEquals(Kind.HERE, r.kind)
            assertEquals("Nani's house", r.placeName)
            assertEquals("9:03 pm", r.timeText)
            assertEquals(64, r.batteryPct)
            assertEquals(nani, r.at)
            assertEquals(20f, r.accuracyM)
        }
        assertEquals(
            "Khairiyat: At Nani's house\n9:03 pm\nBattery 64%\nhttps://maps.google.com/?q=31.52041,74.35172#20m",
            SmsProtocol.here(ReplyLanguage.ENGLISH, "Nani's house", "9:03 pm", 64, nani, 20f),
        )
        // Full and short links both read, with nothing of the link left in the place name.
        for (link in listOf("https://maps.google.com/?q=", "http://www.maps.google.com/?q=", "maps.google.com/?q=")) {
            val r = SmsProtocol.parse("Khairiyat: At Home\n9:03 pm\n${link}31.52041,74.35172#20m")!!
            assertEquals(link, "Home", r.placeName)
            assertEquals(link, nani, r.at)
        }
        // Every language still fits: English and Roman Urdu in one text, Urdu in two.
        for (lang in ReplyLanguage.entries) {
            val body = SmsProtocol.here(lang, "Nani ke ghar", "9:03 pm", 64, nani, 20f)
            assertTrue("$lang: ${body.length}", body.length <= if (lang.latin) 160 else 134)
        }
    }

    @Test
    fun urduScriptCostsTwoTexts() {
        val body = SmsProtocol.here(ReplyLanguage.URDU, "نانی کے گھر", "9:03 pm", 64, nani, 20f)
        assertEquals(2, SmsProtocol.length(body).texts)
        val r = SmsProtocol.parse(body)!!
        assertEquals(Kind.HERE, r.kind)
        assertEquals("نانی کے گھر", r.placeName)
        assertEquals(64, r.batteryPct)
    }

    @Test
    fun everyKindReadsBack() {
        for (lang in ReplyLanguage.entries) {
            assertEquals(lang.name, Kind.LAST_KNOWN, SmsProtocol.parse(SmsProtocol.lastKnown(lang, "Nani ke ghar", "8:22 pm", 58, nani, 120f))!!.kind)
            val p = SmsProtocol.parse(SmsProtocol.paused(lang, "10:03 pm"))!!
            assertEquals(Kind.PAUSED, p.kind); assertEquals("10:03 pm", p.backAt)
            val h = SmsProtocol.parse(SmsProtocol.help(lang, "Mum", "Clinic", "9:14 pm", 22, nani, 15f))!!
            assertEquals(Kind.HELP, h.kind); assertEquals("Mum", h.who); assertEquals(22, h.batteryPct)
            // No name set: no blank "name:" in the text, and the time isn't read as a name.
            val nameless = SmsProtocol.help(lang, "", null, "9:14 pm", 22, nani, 15f)
            assertEquals(lang.name, 1, Regex(Regex.escape(app.khairiyat.core.sms.Phrasebook.of(lang).prefix)).findAll(nameless).count())
            val hn = SmsProtocol.parse(nameless)!!
            assertEquals(Kind.HELP, hn.kind); assertEquals(null, hn.who); assertEquals(22, hn.batteryPct)
            val c = SmsProtocol.parse(SmsProtocol.coming(lang, "Noor"))!!
            assertEquals(Kind.COMING, c.kind); assertEquals("Noor", c.who)
            assertEquals(Kind.MISTAKE, SmsProtocol.parse(SmsProtocol.mistake(lang))!!.kind)
            assertEquals(Kind.REACHED, SmsProtocol.parse(SmsProtocol.reached(lang, "Home", "6:10 pm", 80, nani, 10f))!!.kind)
            assertEquals(Kind.LOW_BATTERY, SmsProtocol.parse(SmsProtocol.lowBattery(lang, null, "6:10 pm", 10, nani, 10f))!!.kind)
        }
        // Every language reads back its own place names and tells which language it was.
        for (lang in ReplyLanguage.entries) {
            val r = SmsProtocol.parse(SmsProtocol.here(lang, "Clinic", "9:03 pm", 64, nani, 20f))!!
            assertEquals(lang.name, "Clinic", r.placeName)
            val lk = SmsProtocol.parse(SmsProtocol.lastKnown(lang, "Clinic", "8:22 pm", 58, nani, 120f))!!
            assertEquals(lang.name, "Clinic", lk.placeName)
            assertEquals(lang.name, lang, lk.language)
            assertTrue(lang.name, SmsProtocol.length(SmsProtocol.here(lang, "Home", "9:03 pm", 64, nani, 20f)).texts <= if (lang.latin) 1 else 2)
        }
        val lk = SmsProtocol.parse(SmsProtocol.lastKnown(ReplyLanguage.ENGLISH, "Nani's house", "8:22 pm", 58, nani, 120f))!!
        assertEquals("Nani's house", lk.placeName)
        assertEquals("8:22 pm", lk.timeText)
        assertNull(SmsProtocol.parse("Hello, are you coming?"))
    }

    @Test
    fun compassAndPlaces() {
        val me = LatLng(31.5126, 74.3436)
        val there = Geo.relative(me, nani)
        assertTrue(there, there.endsWith("north-east"))
        assertEquals("1.2 km north-east", there)
        val home = SavedPlace("h", "Home", nani, 40.0)
        val street = SavedPlace("s", "Our street", nani, 300.0)
        assertEquals("Home", Geo.matchPlace(LatLng(31.52045, 74.35175), listOf(street, home))!!.name)
        assertTrue(Phones.same("+92 300 1234567", "0300-1234567"))
        assertTrue(Phones.same("00923001234567", "3001234567"))
        assertTrue(Phones.same("923001234567", "+923001234567"))
        assertEquals("+923001234567", Phones.full("0300 1234567"))
        // The whole number counts: same last digits in another country, or a short code, never match.
        assertTrue(!Phones.same("+44 300 1234567", "0300-1234567"))
        assertTrue(!Phones.same("8080", "8080"))
        assertEquals(null, Phones.full("12345"))
    }

    @Test
    fun locationOffIsToldApartFromNoSignal() {
        for (lang in ReplyLanguage.entries) {
            val off = SmsProtocol.parse(SmsProtocol.lastKnown(lang, "Clinic", "8:22 pm", 58, nani, 120f, locationOff = true))!!
            assertEquals(lang.name, Kind.LAST_KNOWN, off.kind)
            assertTrue(lang.name, off.locationOff)
            assertEquals(lang.name, "Clinic", off.placeName)
            assertFalse(lang.name, SmsProtocol.parse(SmsProtocol.lastKnown(lang, "Clinic", "8:22 pm", 58, nani, 120f))!!.locationOff)
            val none = SmsProtocol.parse(SmsProtocol.noPlace(lang, true))!!
            assertEquals(lang.name, Kind.LAST_KNOWN, none.kind)
            assertTrue(lang.name, none.locationOff)
        }
    }

    @Test fun placeStartsWithCapital() {
        val r = SmsProtocol.parse(SmsProtocol.here(ReplyLanguage.ENGLISH, "the clinic", "10:24 pm", 58, LatLng(31.5, 74.3), 20f))!!
        assertEquals("The clinic", r.placeName)
    }
}
