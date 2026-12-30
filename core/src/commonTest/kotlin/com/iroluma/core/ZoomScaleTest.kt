package com.iroluma.core

import com.iroluma.core.camera.ZoomScale
import kotlin.test.*

class ZoomScaleTest {
    @Test fun offersOnlyWhatTheCameraCanDo() {
        assertEquals(listOf(.5f, 1f, 2f, 3f), ZoomScale(.5f, 10f).stops)
        assertEquals(listOf(1f, 2f), ZoomScale(1f, 2.5f).stops)
        assertEquals(listOf(1f), ZoomScale(1f, 1f).stops)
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
