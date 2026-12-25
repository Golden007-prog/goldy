package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.catalog.Catalog440
import `in`.goldenskaraoke.sankalp.engine.FrameDeltaGate
import `in`.goldenskaraoke.sankalp.engine.PhoneticWordResolver
import `in`.goldenskaraoke.sankalp.engine.ViewportWord
import `in`.goldenskaraoke.sankalp.model.IndicLanguage
import `in`.goldenskaraoke.sankalp.model.TrackRing
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class SankalpCoreTest {

    @Test
    fun catalogHas440Features55PerTrack() {
        assertEquals(440, Catalog440.ALL_FEATURES.size)
        for (track in 1..8) {
            assertEquals(55, Catalog440.byTrack(track).size, "Track $track must have exactly 55 features")
        }
        assertEquals("F-001", Catalog440.ALL_FEATURES.first().id)
        assertEquals("F-440", Catalog440.ALL_FEATURES.last().id)
    }

    @Test
    fun languagesCover22ScheduledPlusEnglish() {
        assertEquals(23, IndicLanguage.ALL.size)
        assertEquals("or-IN", IndicLanguage.byCode("od-IN").dictateCode)
        assertTrue(IndicLanguage.byCode("ur-IN").isRtl)
        assertTrue(IndicLanguage.byCode("ks-IN").isRtl)
        assertTrue(IndicLanguage.byCode("sd-IN").isRtl)
        assertFalse(IndicLanguage.byCode("hi-IN").isRtl)
    }

    @Test
    fun tracksAreAllEqual8Peers() {
        assertEquals(8, TrackRing.ALL.size)
        assertEquals("r01", TrackRing.ALL.first().xpKey)
        assertEquals("r08", TrackRing.ALL.last().xpKey)
    }

    @Test
    fun frameDeltaGateSuppressesSmallNoise() {
        val a = IntArray(64) { if (it < 32) 10 else 200 }
        val b = IntArray(64) { if (it < 32) 12 else 198 }
        val c = IntArray(64) { if (it < 16) 10 else 200 }
        val ha = FrameDeltaGate.compute64BitHash(a)
        val hb = FrameDeltaGate.compute64BitHash(b)
        val hc = FrameDeltaGate.compute64BitHash(c)
        assertFalse(FrameDeltaGate.shouldTransmitFrame(ha, hb))
        assertTrue(FrameDeltaGate.shouldTransmitFrame(ha, hc))
    }

    @Test
    fun phoneticResolverDetectsStumbledWord() {
        val words = listOf(
            ViewportWord("epitome", 0.42f, 0.31f, "This is the epitome of engineering."),
            ViewportWord("clarity", 0.65f, 0.31f, "Built for clarity.")
        )
        val match = PhoneticWordResolver.detectStumbledViewportWord("this is the epi-tome", words)
        assertNotNull(match)
        assertEquals("epitome", match.target.word)
    }
}
