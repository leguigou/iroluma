package com.iroluma.core

import com.iroluma.core.data.*
import com.iroluma.core.look.*
import kotlin.math.abs
import kotlin.test.*

class SignatureTest {
    private val none = FilmBorder().insets(1000f, 1333f)

    @Test fun theShotKeepsItsCorner() {
        // Mêmes cotes qu'avant la place au choix : 23 % du petit côté, à 30 millièmes du bord bas droit.
        assertTrue(abs(Signature.x(Corner.BOTTOM_RIGHT, 1000f, none) - 740f) < .01f)
        assertTrue(abs(1333f - Signature.y(Corner.BOTTOM_RIGHT, 1000f, 1333f, none) - Signature.HEIGHT - 30f) < .01f)
    }

    @Test fun publishedVideoAvoidsTheButtons() {
        val at = Signature.room(Overlay(), 1080, 1920, false); assertEquals(Corner.TOP_LEFT, at)
        assertTrue(Signature.y(at, 1000f, 1778f, none) >= 1778f * .14f - .1f, "sous le bandeau du réseau")
        assertEquals(30f, Signature.y(at, 1000f, 1333f, none)); assertEquals(30f, Signature.y(at, 1778f, 1000f, none))
        assertEquals(Corner.BOTTOM_RIGHT, Signature.room(Overlay(), 3000, 4000, true))
    }

    @Test fun nothingWrittenIsCovered() {
        for (style in DisplayStyle.entries) for (corner in Corner.entries) for (way in Direction.entries) for ((w, h) in listOf(1080 to 1440, 1080 to 1920, 1920 to 1080, 1080 to 1080)) for (photo in listOf(true, false)) {
            val o = Overlay(style, date = true, time = true, corner = corner, direction = way)
            val k = 1000f / minOf(w, h); val at = Signature.room(o, w, h, photo)
            val b = Osd.block(o, OsdState(OsdClock(2026, 12, 31, 23, 59, 59), 0, null), w * k, h * k, false)!!
            val e = o.border.insets(w * k, h * k); val x = Signature.x(at, w * k, e); val y = Signature.y(at, w * k, h * k, e)
            assertFalse(b.x < x + Signature.WIDTH && b.x + b.w > x && b.y < y + Signature.HEIGHT && b.y + b.h > y, "$style $corner $way $w×$h photo=$photo : $at")
        }
    }

    @Test fun recordedLampsKeepTheTop() {
        assertFalse(Signature.top(Signature.room(Overlay(DisplayStyle.CAMCORDER, indicators = Indicators.VIDEO), 1080, 1440, false)))
        assertEquals(Corner.TOP_LEFT, Signature.room(Overlay(DisplayStyle.CAMCORDER, indicators = Indicators.VIEWFINDER), 1080, 1440, false), "le viseur seul n'écrit rien")
    }

    @Test fun olderTakesAreJudgedByTheirKind() {
        fun e(k: MediaKind) = MediaEntry("a", "a", 0, 0, 0, 1080, 1440, k)
        assertTrue(e(MediaKind.DEVELOPED).isSigned); assertFalse(e(MediaKind.ORIGINAL).isSigned); assertFalse(e(MediaKind.IMPORTED).signable)
        assertFalse(e(MediaKind.DEVELOPED).marked(false, Overlay()).isSigned); assertNull(e(MediaKind.DEVELOPED).marked(true, Overlay()).room)
    }
}
