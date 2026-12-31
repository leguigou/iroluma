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

    /** Chaque feuille tient ses images et ses filets, sans que deux images se touchent. */
    @Test fun everySheetHoldsItsPictures() {
        for (f in PrintFrame.entries.filter { it.paper && it != PrintFrame.CARD }) for ((w, h) in listOf(3f to 4f, 4f to 3f, 1f to 1f)) {
            val l = PrintLayout.of(f, w, h); val u = minOf(w, h) / 1000f
            assertEquals(if (f == PrintFrame.PASSPORT) 6 else f.shots, l.cells.size, "$f")
            for (p in l.cells) assertTrue(p.x > 0 && p.y > 0 && p.x + p.w < l.width && p.y + p.h < l.height, "$f")
            for (a in l.cells) for (b in l.cells) if (a !== b) assertTrue(a.x + a.w <= b.x || b.x + b.w <= a.x || a.y + a.h <= b.y || b.y + b.h <= a.y, "$f")
            for (m in l.marks) for (n in Regex("M(-?[0-9.E-]+) (-?[0-9.E-]+)").findAll(m.data)) assertTrue(n.groupValues[1].toFloat() * u in 0f..l.width && n.groupValues[2].toFloat() * u in 0f..l.height, "$f ${n.value}")
        }
        // Un demi-format garde ses vues verticales côte à côte ; la bande de souvenirs descend.
        val half = PrintLayout.of(PrintFrame.HALF, 3f, 4f); assertEquals(half.cells[0].y, half.cells[1].y); assertTrue(half.cells[1].x - half.cells[0].x - 3f < .12f)
        val strip = PrintLayout.of(PrintFrame.MEMORY, 1f, 1f); assertTrue(strip.ratio < .3f && strip.cells.map { it.x }.distinct().size == 1)
    }

    @Test fun eachMemoryKeepsItsOwnDate() {
        val l = PrintLayout.of(PrintFrame.MEMORY, 500f, 500f); val days = List(4) { OsdClock(2026, 12, 28 + it, 10, 0, 0) }
        val d = l.dates(days, DateOrder.DMY); assertEquals(4, d.size); assertEquals(4, d.map { it.data }.toSet().size)
        for ((c, p) in l.cells.zip(d)) for (n in Regex("[ML](-?[0-9.E-]+) (-?[0-9.E-]+)").findAll(p.data)) {
            val x = n.groupValues[1].toFloat() / 2; val y = n.groupValues[2].toFloat() / 2
            assertTrue(x > c.x && x < c.x + c.w && y > c.y + c.h && y < l.height, "$x $y")
        }
        assertEquals(2, l.dates(days.take(2), DateOrder.YMD).size)
    }

    @Test fun negativesAlwaysShowTheirPerforations() {
        val film = FilmProfile(id = "n", name = "N", description = com.iroluma.core.model.LocalizedText(mapOf("en" to "x")), cartridge = Cartridge("#000000", "#FFFFFF"), frame = PrintFrame.NEGATIVE, look = FilmLook(ColorLook(negative = listOf(.97f, .63f, .37f))))
        for (o in listOf(Overlay(), Overlay(border = FilmBorder(BorderKind.GATE)))) { val b = o.on(film).border; assertEquals(BorderKind.PERFORATED, b.kind); assertTrue(o.on(film).baked); assertEquals(2, b.draw(1000f, 1333f).size) }
        fun seen(r: Float, g: Float, b: Float) = floatArrayOf(r, g, b).also { LutBaker.apply(LookResolver.resolve(film, LookAdjustments()), it) }
        val black = seen(0f, 0f, 0f); val white = seen(1f, 1f, 1f); val red = seen(1f, .1f, .1f)
        // Le noir de la scène laisse voir le support orangé ; le blanc est opaque ; un rouge vire au cyan.
        assertTrue(black[0] > .9f && black[0] > black[1] && black[1] > black[2]); assertTrue(LutBaker.luma(white) < .1f); assertTrue(red[0] < red[1])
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

    private val sizes = listOf(1000f to 1000f, 1000f to 1333f, 1000f to 1778f, 1778f to 1000f, 2390f to 1000f)
    private fun Osd.Block.inside(l: Float, t: Float, r: Float, b: Float) = x >= l && y >= t && x + w <= r + .01f && y + h <= b + .01f

    /** Où que le doigt la lâche, avec chaque police et chaque bordure, la date reste entière et n'atteint ni la bordure ni la signature. */
    @Test fun aHandPlacedDateIsAlwaysWhole() {
        val state = OsdState(OsdClock(2026, 12, 30, 23, 59, 59), 5025, 100)
        for (style in DisplayStyle.entries - DisplayStyle.AUTO) for (font in StampFont.entries) for (kind in BorderKind.entries) for (dir in Direction.entries) for (mark in listOf(true, false)) for ((w, h) in sizes)
            for (sx in listOf(0f, .5f, 1f)) for (sy in listOf(0f, .5f, 1f)) {
                val o = Overlay(style, date = true, time = true, counter = true, font = font, direction = dir, spot = Spot(sx, sy), border = FilmBorder(kind, 1f), indicators = Indicators.VIDEO)
                val i = o.border.insets(w, h); val b = Osd.block(o, state, w, h, mark)!!
                assertTrue(b.inside(i.left, i.top, w - i.right, h - i.bottom), "$style $font $kind $dir $sx $sy ${w}x$h : ${b.x} ${b.y} ${b.w} ${b.h}")
                if (mark) assertFalse(b.x + b.w > w - i.right - 260f && b.y + b.h > h - i.bottom - 80f, "$style $font $kind $dir $sx $sy ${w}x$h : sur la signature")
            }
    }

    /** Le rectangle annoncé est bien celui de l'encre : c'est lui que l'éditeur encadre et que le zoom évite. */
    @Test fun theBlockIsWhereTheInkIs() {
        for (font in StampFont.entries) for (dir in Direction.entries) for (corner in Corner.entries) for (spot in listOf(null, Spot(.3f, .6f))) {
            val o = Overlay(DisplayStyle.MINIDV, date = true, time = true, counter = true, font = font, direction = dir, corner = corner, spot = spot, border = FilmBorder(BorderKind.SUPER8))
            val b = Osd.block(o, OsdState(morning, 12, null), 1000f, 1333f, false)!!
            for (p in Osd.draw(o, OsdState(morning, 12, null), 1000f, 1333f, true, false, false)) for (m in Regex("[ML](-?[0-9.E-]+) (-?[0-9.E-]+)").findAll(p.data)) {
                val c = m.groupValues[1].toFloat(); val d = m.groupValues[2].toFloat()
                val x = p.x + when (p.angle) { 0f -> c; 90f -> -d; else -> d }; val y = p.y + when (p.angle) { 0f -> d; 90f -> c; else -> -c }
                assertTrue(x in b.x - 4..b.x + b.w + 4 && y in b.y - 4..b.y + b.h + 4, "$font $dir $corner $spot : $x $y hors de ${b.x} ${b.y} ${b.w} ${b.h}")
            }
        }
    }

    @Test fun aChosenDateReplacesTheRealOne() {
        val o = Overlay(DisplayStyle.CAMCORDER, date = true, order = DateOrder.MDY, year = 1987, month = 2, day = 31)
        assertEquals(listOf("FEB.28 1987"), line(o)); assertEquals(listOf("FEB.29 1988"), line(o.copy(year = 1988)))
        assertEquals(listOf("JUL.04 1987"), line(o.copy(month = null, day = null)))
        assertEquals(listOf("'87  2 28"), line(o.copy(font = StampFont.FILM, order = DateOrder.YMD))); assertEquals(listOf("02/28/1987"), line(o.copy(font = StampFont.DIGITAL)))
    }

    @Test fun counterIsWrittenOnceAndNeverOnPhotos() {
        val vhs = FilmProfile(id = "vhs", name = "VHS", description = com.iroluma.core.model.LocalizedText(mapOf("en" to "x")), cartridge = Cartridge("#000000", "#FFFFFF"), display = DisplayStyle.CAMCORDER, dated = true)
        val o = Overlay(counter = true, indicators = Indicators.VIDEO, border = FilmBorder(BorderKind.GATE)).on(vhs)
        assertEquals(listOf("AM  12:05", "JUL.04 1998", "1:01:05"), Osd.stampLines(o.copy(order = DateOrder.MDY), morning, 3665))
        assertFalse(o.still.counter); assertTrue(o.still.date && o.still.border.visible)
        assertTrue(Overlay(counter = true).baked); assertTrue(Overlay(border = FilmBorder(BorderKind.PAPER)).baked)
        for (style in listOf(DisplayStyle.CAMCORDER, DisplayStyle.MINIDV, DisplayStyle.DIGITAL)) {
            fun drawn(counter: Boolean) = Osd.draw(Overlay(style, counter = counter, indicators = Indicators.VIDEO), OsdState(morning, 65, null), 1000f, 1333f, false, true, false).size
            assertTrue(drawn(true) < drawn(false), "$style répète le compteur")
        }
        assertFalse(o.on(vhs.copy(frame = PrintFrame.INSTANT)).border.visible)
    }

    @Test fun customColourIsAPlainHue() {
        assertEquals(0xFFFF0000.toInt(), Osd.tint(0, 100)); assertEquals(0xFF00FF00.toInt(), Osd.tint(120, 100)); assertEquals(0xFF0000FF.toInt(), Osd.tint(240, 100)); assertEquals(-1, Osd.tint(77, 0)); assertEquals(Osd.tint(0, 60), Osd.tint(360, 60))
    }

    /** Réglages d'une version précédente : rien ne bouge. */
    @Test fun olderSettingsKeepTheirDisplay() {
        val o = com.iroluma.core.data.IrolumaJson.decodeFromString<Overlay>("""{"style":"CINE","date":true,"color":"RED","corner":"TOP_LEFT","year":1982}""")
        assertEquals(Overlay(DisplayStyle.CINE, date = true, color = DisplayColor.RED, corner = Corner.TOP_LEFT, year = 1982), o)
        assertTrue(o.spot == null && !o.border.visible && o.opacity == 1f)
    }
}
