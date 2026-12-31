package com.iroluma.core

import com.iroluma.core.look.*
import kotlin.math.abs
import kotlin.test.*

class DistanceTest {
    @Test fun marksAreEvenlySpaced() {
        Distance.MARKS.forEachIndexed { i, m -> assertTrue(abs(Distance.at(m) - i / 5f) < .001f, "$m m : ${Distance.at(m)}") }
        assertEquals(0f, Distance.at(.05f))
    }
    @Test fun lensTellsItsDistance() {
        assertEquals(.5f, Distance.of(2f, 10f, true)!!.metres); assertTrue(Distance.of(0f, 10f, true)!!.metres!!.isInfinite()); assertEquals(1f, Distance.of(0f, 10f, true)!!.at)
        // Mise au point fixe : elle annonce toujours l'infini, ce qui ne veut rien dire.
        assertNull(Distance.of(0f, 0f, true)); assertNull(Distance.of(1f, null, true)); assertNull(Distance.of(null, 10f, true))
        // Non étalonnée : plus près ou plus loin, sans mètres.
        val d = Distance.of(5f, 10f, false)!!; assertEquals(.5f, d.at); assertNull(d.metres); assertNull(d.text)
    }
    @Test fun wordsClaimNoFalsePrecision() {
        fun t(m: Float) = Distance(0f, m).text
        assertEquals("about 35 cm", t(.342f)); assertEquals("about 1.5 m", t(1.42f)); assertEquals("more than 5 m", t(12f)); assertEquals("more than 5 m", t(Float.POSITIVE_INFINITY)); assertEquals("about 1.0 m", t(1f))
    }
    /** La réserve de film reste en vidéo, « m » compris, et s'efface en photo. */
    @Test fun filmGaugeOnlyWhenFilming() {
        val o = Overlay(DisplayStyle.CINE, indicators = Indicators.VIEWFINDER); val s = OsdState(OsdClock(2026, 1, 1, 0, 0, 0), null, null)
        fun n(photo: Boolean) = Osd.draw(o, s.copy(photo = photo), 1000f, 1333f, false, true, false).size
        assertEquals(1, n(true)); assertEquals(8, n(false))
    }
}
