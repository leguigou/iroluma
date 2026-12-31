package com.iroluma.core

import com.iroluma.core.data.AppSettings
import com.iroluma.core.data.IrolumaJson
import com.iroluma.core.look.Finder
import com.iroluma.core.look.FinderScale
import com.iroluma.core.look.MeterLights
import kotlin.test.*

class FinderTest {
    @Test fun speedsReadLikeTheCamera() {
        assertEquals("125", FinderScale.dialSpeed(8_333_333)); assertEquals("60", FinderScale.dialSpeed(20_000_000)); assertEquals("4000", FinderScale.dialSpeed(1)); assertEquals("1", FinderScale.dialSpeed(5_000_000_000))
        assertEquals("125", FinderScale.digitalSpeed(8_333_333)); assertEquals("50", FinderScale.digitalSpeed(20_000_000)); assertEquals("0\"5", FinderScale.digitalSpeed(500_000_000)); assertEquals("1\"", FinderScale.digitalSpeed(1_000_000_000))
        assertEquals("1.8", FinderScale.aperture(1.8f)); assertEquals("2", FinderScale.aperture(2f)); assertEquals("11", FinderScale.aperture(11.2f))
    }
    @Test fun lightsFollowTheCorrection() {
        assertEquals(MeterLights(false, true, false), FinderScale.lights(0f)); assertEquals(MeterLights(true, true, false), FinderScale.lights(.5f)); assertEquals(MeterLights(true, false, false), FinderScale.lights(1f))
        assertEquals(MeterLights(false, true, true), FinderScale.lights(-.7f)); assertEquals(MeterLights(false, false, true), FinderScale.lights(-2f))
    }
    /** Un cadre montre ce que donnerait sa focale : jamais plus large que l'image, jamais une focale déjà dépassée. */
    @Test fun framesFollowTheZoom() {
        assertEquals(listOf(28, 90), FinderScale.frames(25f).map { it.first }); assertEquals(25f / 90, FinderScale.frames(25f)[1].second)
        assertEquals(listOf(35, 135), FinderScale.frames(28f).map { it.first }); assertEquals(listOf(50, 75), FinderScale.frames(40f).map { it.first })
        assertEquals(listOf(75), FinderScale.frames(52f).map { it.first }); assertEquals(listOf(90), FinderScale.frames(80f).map { it.first }); assertEquals(listOf(135), FinderScale.frames(100f).map { it.first })
        assertTrue(FinderScale.frames(250f).isEmpty())
        for (f in 10..200) assertTrue(FinderScale.frames(f.toFloat()).all { it.second < 1f }, "$f mm")
    }
    @Test fun onlyATouchedPointLights() {
        assertEquals(2, FinderScale.point(0f, 0f)); assertEquals(4, FinderScale.point(.36f, -.03f)); assertNull(FinderScale.point(0f, .3f)); assertNull(FinderScale.point(.48f, 0f))
    }
    @Test fun settingsKeepTheFinder() {
        val s = AppSettings(finder = Finder.REFLEX_76)
        assertEquals(s, IrolumaJson.decodeFromString(AppSettings.serializer(), IrolumaJson.encodeToString(AppSettings.serializer(), s)))
        assertEquals(Finder.NONE, IrolumaJson.decodeFromString(AppSettings.serializer(), """{"finder":"PLUS_TARD"}""").finder); assertEquals(Finder.NONE, AppSettings().finder)
    }

    /** Le posemètre suit ce qui est au centre : le reste de l'image compte peu. */
    @Test fun meterFollowsTheCentreOfTheScene() {
        fun scene(centre: Int, around: Int) = ByteArray(32 * 32 * 4) { i -> val p = i / 4; val x = p % 32 - 16; val y = p / 32 - 16; (if (x * x + y * y < 81) centre else around).toByte() }
        val even = FinderScale.meter(scene(117, 117), 32); assertTrue(even in -.1f..(.1f), "gris moyen : $even")
        val window = FinderScale.meter(scene(250, 117), 32); val corner = FinderScale.meter(scene(35, 117), 32)
        assertTrue(window > 1.2f, "$window"); assertTrue(corner < -1f, "$corner"); assertTrue(FinderScale.lights(window).over && !FinderScale.lights(window).even); assertTrue(FinderScale.lights(corner).under)
        assertTrue(FinderScale.meter(scene(117, 250), 32) < window / 2, "les bords pèsent trop")
        assertTrue(FinderScale.meter(ByteArray(32 * 32 * 4), 32) < -4f)
    }
    /** L'aiguille regarde ce qu'il y a derrière elle, et ne clignote pas entre deux couleurs. */
    @Test fun needleContrastsWithItsBackground() {
        val right = ByteArray(32 * 32 * 4) { (if (it / 4 % 32 >= 28) 230 else 10).toByte() }; assertEquals(230 / 255f, FinderScale.edge(right, 32), .01f)
        assertEquals(10 / 255f, FinderScale.edge(right.reversedArray(), 32), .01f)
        assertTrue(FinderScale.inked(.9f, false)); assertTrue(!FinderScale.inked(.1f, true)); for (was in listOf(true, false)) { assertEquals(was, FinderScale.inked(.5f, was)); assertEquals(was, FinderScale.inked(null, was)) }
    }
    @Test fun lampLightsWhenHandsWouldShake() {
        assertTrue(FinderScale.dim(40_000_000, 0f)); assertTrue(FinderScale.dim(8_000_000, -1.5f)); assertTrue(!FinderScale.dim(20_000_000, -.5f)); assertTrue(!FinderScale.dim(null, null))
    }
}
