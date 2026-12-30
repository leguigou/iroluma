package com.iroluma.core

import com.iroluma.core.camera.LensOption
import com.iroluma.core.camera.WideLens
import com.iroluma.core.camera.ZoomScale
import com.iroluma.core.model.LensFacing
import kotlin.test.*

class ZoomScaleTest {
    @Test fun offersOnlyWhatTheCameraCanDo() {
        assertEquals(listOf(.5f, 1f, 2f, 3f), ZoomScale(.5f, 10f).stops)
        assertEquals(listOf(1f, 2f), ZoomScale(1f, 2.5f).stops)
        assertEquals(listOf(1f), ZoomScale(1f, 1f).stops)
    }

    @Test fun separateWideLensExtendsTheZoom() {
        val main = LensOption("0", LensFacing.BACK, 24); val wide = LensOption("2", LensFacing.BACK, 12); val macro = LensOption("3", LensFacing.BACK, 27)
        val front = LensOption("1", LensFacing.FRONT, 13); val all = listOf(main, front, wide, macro)
        assertEquals(WideLens("2", .5f), WideLens.of(all, main, 1f))
        assertNull(WideLens.of(all, main, .5f), "la caméra dézoome déjà seule")
        assertNull(WideLens.of(all, wide, 1f), "choisi à la main dans les réglages")
        assertNull(WideLens.of(listOf(main, front, macro), main, 1f)); assertNull(WideLens.of(listOf(main, wide.copy(focalEquivalent = null)), main, 1f))
        assertTrue(WideLens.wanted(.5f, false)); assertFalse(WideLens.wanted(.98f, false)); assertTrue(WideLens.wanted(.98f, true)); assertFalse(WideLens.wanted(1f, true))
    }

    @Test fun positionAndZoomAgree() {
        val s = ZoomScale(.6f, 10f)
        s.stops.forEachIndexed { i, z -> assertEquals(i.toFloat(), s.position(z), 1e-4f); assertEquals(z, s.zoom(i.toFloat())) }
        for (z in listOf(.75f, 1.4f, 2.4f)) assertEquals(z, s.zoom(s.position(z)), 1e-3f)
        assertEquals(3f, s.position(8f)); assertEquals(0f, s.position(.1f)); assertEquals(3f, s.zoom(9f)); assertEquals(.6f, s.zoom(-2f))
        assertEquals(1f, s.zoom(1.05f)); assertEquals(0f, ZoomScale(1f, 1f).position(1f))
    }

    @Test fun textIsShort() = assertEquals(listOf(".5", "1", "1.4", "2", "10"), listOf(.5f, 1f, 1.42f, 1.98f, 10f).map(ZoomScale::text))
}
