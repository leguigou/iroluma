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
        for (style in DisplayStyle.entries - DisplayStyle.AUTO) for (corner in Corner.entries) for (direction in Direction.entries) for (mark in listOf(true, false)) for ((w, h) in listOf(1000f to 1000f, 1000f to 1333f, 1000f to 1778f, 1778f to 1000f, 2390f to 1000f)) {
            val o = Overlay(style, date = true, time = true, corner = corner, direction = direction, indicators = Indicators.VIDEO)
            for (p in Osd.draw(o, OsdState(OsdClock(2026, 12, 30, 23, 59, 59), 5025, 100), w, h, true, true, mark)) {
                assertTrue(p.data.isNotEmpty())
                for (m in Regex("[ML](-?[0-9.E-]+) (-?[0-9.E-]+)").findAll(p.data)) {
                    val a = m.groupValues[1].toFloat(); val b = m.groupValues[2].toFloat()
                    val x = p.x + when (p.angle) { 0f -> a; 90f -> -b; else -> b }; val y = p.y + when (p.angle) { 0f -> b; 90f -> a; else -> -a }
                    assertTrue(x in 0f..w && y in 0f..h, "$style $corner ${w}x$h : $x $y")
                }
            }
        }
    }

    @Test fun dateNeverCoversTheSignature() {
        for (style in DisplayStyle.entries) for (corner in Corner.entries) for (direction in Direction.entries) for ((w, h) in listOf(1000f to 1333f, 1778f to 1000f))
            assertNotEquals(Corner.BOTTOM_RIGHT, Osd.place(Overlay(style, true, corner = corner, direction = direction), w, h, true).corner)
        val cine = Overlay(DisplayStyle.CINE, true)
        assertEquals(Osd.Place(Corner.TOP_RIGHT, true), Osd.place(cine, 1000f, 1333f, true))
        assertEquals(Osd.Place(Corner.BOTTOM_RIGHT, true), Osd.place(cine, 1000f, 1333f, false))
        assertEquals(Osd.Place(Corner.BOTTOM_LEFT, false), Osd.place(cine, 1778f, 1000f, true))
        assertEquals(Corner.BOTTOM_RIGHT, Osd.place(cine.copy(corner = Corner.BOTTOM_RIGHT), 1000f, 1333f, false).corner)
    }

    @Test fun viewfinderIndicatorsNeverReachTheFile() {
        assertFalse(Overlay(indicators = Indicators.VIEWFINDER).baked); assertTrue(Overlay(indicators = Indicators.VIDEO).baked); assertTrue(Overlay(time = true).baked)
        assertTrue(Osd.draw(Overlay(indicators = Indicators.VIDEO), OsdState(morning, null, null), 1000f, 1000f, true, false, false).isEmpty())
    }
}
