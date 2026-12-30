package com.iroluma.core

import com.iroluma.core.camera.*
import com.iroluma.core.model.*
import kotlin.test.*

class CameraLogicTest {
    private val caps = CameraCapabilities(frameRates = mapOf(VideoResolution.HD720 to listOf(24, 30, 60), VideoResolution.FHD1080 to listOf(24, 30)))

    @Test fun clampNeverPromisesMoreThanHardware() {
        val c = caps.clamp(CaptureConfig(resolution = VideoResolution.UHD4K, fps = 60, stabilization = true))
        assertEquals(VideoResolution.FHD1080, c.resolution); assertEquals(30, c.fps); assertFalse(c.stabilization)
        assertEquals(24, caps.clamp(CaptureConfig(fps = 25)).fps)
    }

    @Test fun shutterRespectsFrameDuration() {
        val s = Scales.shutter(100_000L..1_000_000_000L, 30)
        assertTrue(s.all { it >= 30 }); assertEquals(60, Scales.naturalShutter(s, 30)); assertEquals("1/50", Scales.shutterLabel(20_000_000))
    }

    @Test fun timecode() { assertEquals("00:00:00", formatTimecode(0)); assertEquals("01:02:03", formatTimecode(3_723_999)) }

    @Test fun warmLightNeedsMoreBlueGain() {
        val id = doubleArrayOf(.9, -.2, -.1, -.4, 1.2, .2, -.05, .2, .6)
        val warm = assertNotNull(ColorTemperature.gains(2800.0, id)); val cool = assertNotNull(ColorTemperature.gains(8000.0, id))
        assertTrue(warm[2] / warm[0] > cool[2] / cool[0]); assertTrue(warm.all { it >= 1f })
        val (x, y) = ColorTemperature.xy(6500.0); assertEquals(.3135, x, .003); assertEquals(.3237, y, .003)
    }

    @Test fun greyStaysGreyThroughColorTransform() {
        val m = ColorTemperature.cameraToSrgb(doubleArrayOf(.6, .25, .11, .25, .8, -.05, .02, -.1, .9))
        for (r in 0..2) assertEquals(1.0, m[r * 3] + m[r * 3 + 1] + m[r * 3 + 2], 1e-9)
    }
}
