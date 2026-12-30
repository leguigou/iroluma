package com.iroluma.core

import com.iroluma.core.look.*
import kotlin.test.*

class OverlayTest {
    private val morning = OsdClock(1998, 7, 4, 0, 5, 9)
    private fun line(o: Overlay) = Osd.stampLines(o, morning)

    @Test fun datesAreWrittenLikeTheirCamera() {
        val o = Overlay(DisplayStyle.CINE, date = true, time = true)
        assertEquals(listOf("'98  7  4  00:05"), line(o))
        assertEquals(listOf("4  7 '98"), line(o.copy(time = false, order = DateOrder.DMY)))
        assertEquals(listOf("AM 12:05", "JUL  4 1998"), line(o.copy(style = DisplayStyle.CAMCORDER, order = DateOrder.MDY)))
        assertEquals(listOf("0:05", "4 JUL 1998"), line(o.copy(style = DisplayStyle.CAMCORDER, order = DateOrder.DMY)))
        assertEquals(listOf("1998/07/04"), line(o.copy(style = DisplayStyle.DIGITAL, time = false)))
        assertEquals(listOf("00:05:09"), line(o.copy(style = DisplayStyle.MINIDV, date = false)))
        assertEquals(listOf("'75  7  4"), line(o.copy(time = false, year = 1975)))
    }

    /** Rien ne sort de l'image, dans tous les formats et tous les coins. */
    @Test fun everythingStaysInsideTheFrame() {
        for (style in DisplayStyle.entries - DisplayStyle.AUTO) for (corner in Corner.entries) for ((w, h) in listOf(1000f to 1000f, 1000f to 1333f, 1000f to 1778f, 1778f to 1000f, 2390f to 1000f)) {
            val o = Overlay(style, date = true, time = true, corner = corner, indicators = Indicators.VIDEO)
            for (p in Osd.draw(o, OsdState(OsdClock(2026, 12, 30, 23, 59, 59), 5025, 100), w, h, true, true, true)) {
                assertTrue(p.data.isNotEmpty())
                for (m in Regex("[ML](-?[0-9.E-]+) (-?[0-9.E-]+)").findAll(p.data)) {
                    val x = m.groupValues[1].toFloat(); val y = m.groupValues[2].toFloat()
                    assertTrue(x in 0f..w && y in 0f..h, "$style $corner ${w}x$h : $x $y")
                }
            }
        }
    }

    @Test fun viewfinderIndicatorsNeverReachTheFile() {
        assertFalse(Overlay(indicators = Indicators.VIEWFINDER).baked); assertTrue(Overlay(indicators = Indicators.VIDEO).baked); assertTrue(Overlay(time = true).baked)
        assertTrue(Osd.draw(Overlay(indicators = Indicators.VIDEO), OsdState(morning, null, null), 1000f, 1000f, true, false, false).isEmpty())
    }
}
