package com.iroluma.core

import com.iroluma.core.render.PhotoZoom
import kotlin.test.*

class PhotoZoomTest {
    @Test fun thePointUnderTheFingersStays() {
        // Point de l'image sous (100, 50) : (100 - x) / échelle.
        val a = PhotoZoom(2f, 30f, -20f); val b = a.by(1.5f, 100f, 50f)
        assertEquals((100 - a.x) / a.scale, (100 - b.x) / b.scale, .001f); assertEquals((50 - a.y) / a.scale, (50 - b.y) / b.scale, .001f)
        assertEquals(a.x + 7, a.by(1f, 100f, 50f, dx = 7f).x)
    }
    @Test fun limitsHold() {
        assertEquals(1f, PhotoZoom().by(.2f).scale); assertEquals(PhotoZoom.MAX, PhotoZoom().by(50f).scale)
        assertEquals(PhotoZoom(), PhotoZoom(1f, 90f, 90f).within(1000f, 1300f, 1000f, 1600f), "image entière : toujours centrée")
        val z = PhotoZoom(2f, 9000f, -9000f).within(1000f, 1300f, 1000f, 1600f); assertEquals(500f, z.x); assertEquals(-500f, z.y)
        assertEquals(0f, PhotoZoom(1.1f, 0f, 80f).within(1000f, 1300f, 1000f, 1600f).y, "une image plus basse que l'écran reste centrée")
    }
    @Test fun doubleTapGoesAndComesBack() {
        val z = PhotoZoom().toggled(100f, 0f); assertEquals(PhotoZoom.TAP, z.scale); assertEquals(-150f, z.x); assertEquals(PhotoZoom(), z.toggled(0f, 0f))
        assertEquals(z, PhotoZoom().towards(z, 1f))
    }
}
