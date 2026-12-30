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
        assertEquals(listOf("AM  12:05", "JUL.04 1998"), line(o.copy(style = DisplayStyle.CAMCORDER, order = DateOrder.MDY)))
        assertEquals(listOf("0:05", "04.JUL 1998"), line(o.copy(style = DisplayStyle.CAMCORDER, order = DateOrder.DMY)))
        assertEquals(listOf("1998/07/04"), line(o.copy(style = DisplayStyle.DIGITAL, time = false)))
        assertEquals(listOf("00:05:09"), line(o.copy(style = DisplayStyle.MINIDV, date = false)))
        assertEquals(listOf("CAM 01", "1998-07-04  00:05:09"), line(o.copy(style = DisplayStyle.SURVEILLANCE)))
        assertEquals(listOf("'75  7  4"), line(o.copy(time = false, year = 1975)))
    }

    /** Une pellicule VHS porte d'office la date du moment, jamais une date inventée. */
    @Test fun tapeAlwaysCarriesTheRealDate() {
        val vhs = FilmProfile(id = "vhs", name = "VHS", description = com.iroluma.core.model.LocalizedText(mapOf("en" to "x")), cartridge = Cartridge("#000000", "#FFFFFF"), display = DisplayStyle.CAMCORDER, dated = true)
        val now = OsdClock(2026, 12, 30, 17, 13, 0)
        assertEquals(listOf("PM   5:13", "DEC.30 2026"), Osd.stampLines(Overlay().on(vhs), now))
        assertFalse(Overlay(tape = false).on(vhs).stamped); assertFalse(Overlay().on(vhs.copy(dated = false)).stamped)
        assertEquals(listOf("DEC.30 2026"), Osd.stampLines(Overlay(date = true).on(vhs), now))
    }

    @Test fun printsKeepTheirProportions() {
        val instant = PrintLayout.of(PrintFrame.INSTANT, 300f, 400f); val c = instant.cells.single()
        assertTrue(instant.height - c.y - c.h > 3 * c.y && c.x == c.y && instant.width == c.w + 2 * c.x)
        val booth = PrintLayout.of(PrintFrame.BOOTH, 300f, 400f)
        assertEquals(PrintFrame.BOOTH.shots, booth.cells.size)
        for (p in booth.cells) assertTrue(p.x > 0 && p.y > 0 && p.x + p.w < booth.width && p.y + p.h < booth.height)
        for (a in booth.cells) for (b in booth.cells) if (a !== b) assertTrue(a.x + a.w <= b.x || b.x + b.w <= a.x || a.y + a.h <= b.y || b.y + b.h <= a.y)
        assertEquals(com.iroluma.core.model.AspectFormat.R1_1, PrintFrame.INSTANT.shape(com.iroluma.core.model.AspectFormat.R1_1))
        assertEquals(com.iroluma.core.model.AspectFormat.R3_4, PrintFrame.BOOTH.shape(com.iroluma.core.model.AspectFormat.R9_16))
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
