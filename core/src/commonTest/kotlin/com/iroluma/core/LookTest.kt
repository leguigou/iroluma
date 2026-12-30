package com.iroluma.core

import com.iroluma.core.look.*
import com.iroluma.core.model.LocalizedText
import kotlin.math.abs
import kotlin.test.*

class LookTest {
    private fun profile(look: FilmLook) = FilmProfile(
        id = "t", name = "T", description = LocalizedText(mapOf("en" to "x")), cartridge = Cartridge("#000000", "#FFFFFF"), look = look,
    )
    private fun apply(look: FilmLook, r: Float, g: Float, b: Float, a: LookAdjustments = LookAdjustments(), lut: CubeLut? = null) =
        floatArrayOf(r, g, b).also { LutBaker.apply(LookResolver.resolve(profile(look), a, lut), it) }

    @Test fun neutralLookIsIdentity() {
        val lut = LutBaker.bake(LookResolver.resolve(profile(FilmLook()), LookAdjustments()), 9)
        val out = FloatArray(3)
        for (v in listOf(0f, .13f, .5f, .77f, 1f)) { lut.sample(v, 1 - v, v / 2, out); assertEquals(v, out[0], 1e-4f); assertEquals(1 - v, out[1], 1e-4f); assertEquals(v / 2, out[2], 1e-4f) }
    }

    @Test fun zeroIntensityRemovesTheFilm() {
        val look = FilmLook(color = ColorLook(contrast = .8f, saturation = .2f), halation = 1f, weave = 1f, grain = Grain(.8f))
        val c = apply(look, .3f, .6f, .1f, LookAdjustments(intensity = 0f))
        assertEquals(.3f, c[0], 1e-5f); assertEquals(.6f, c[1], 1e-5f)
        val r = LookResolver.resolve(profile(look), LookAdjustments(intensity = 0f)).effects
        assertEquals(0f, r.halation); assertEquals(0f, r.weave); assertEquals(0f, r.grain.amount)
    }

    @Test fun intensityInterpolates() {
        val look = FilmLook(color = ColorLook(monoMix = listOf(1f, 1f, 1f)))
        val full = apply(look, .9f, .3f, .1f); val half = apply(look, .9f, .3f, .1f, LookAdjustments(intensity = .5f))
        assertEquals((.9f + full[0]) / 2, half[0], 1e-4f)
        assertEquals(full[0], full[2], 1e-5f)
    }

    @Test fun adjustmentsOverrideFilmValues() {
        val r = LookResolver.resolve(profile(FilmLook(grain = Grain(.5f), dust = .5f)), LookAdjustments(grain = .1f, imperfections = 0f)).effects
        assertEquals(.1f, r.grain.amount); assertEquals(0f, r.dust)
    }

    @Test fun sCurveIsMonotonicAndAnchored() {
        for (k in listOf(-1f, -.4f, .3f, 1f)) {
            assertEquals(0f, LutBaker.sCurve(0f, k), 1e-5f); assertEquals(1f, LutBaker.sCurve(1f, k), 1e-5f)
            var prev = -1f
            for (i in 0..100) { val v = LutBaker.sCurve(i / 100f, k); assertTrue(v >= prev); prev = v }
        }
    }

    @Test fun overexposureKeepsWhiteAndOrder() {
        val look = FilmLook(color = ColorLook(exposure = 1f))
        assertEquals(1f, apply(look, 1f, 1f, 1f)[0], 1e-3f)
        assertTrue(apply(look, .9f, .9f, .9f)[0] < 1f)
    }

    @Test fun parsesCube() {
        val text = buildString {
            append("TITLE \"Invert\"\n# c\nLUT_3D_SIZE 2\n")
            for (b in 0..1) for (g in 0..1) for (r in 0..1) append("${1 - r} ${1 - g} ${1 - b}\n")
        }
        val lut = CubeLut.parse(text)
        assertEquals("Invert", lut.title)
        val c = apply(FilmLook(), .25f, .5f, 1f, lut = lut)
        assertTrue(abs(c[0] - .75f) < 1e-4f && abs(c[1] - .5f) < 1e-4f && c[2] < 1e-4f)
    }

    @Test fun rejectsBrokenCubes() {
        listOf("", "LUT_1D_SIZE 4", "LUT_3D_SIZE 2\n0 0 0", "LUT_3D_SIZE 900", "0 0 0", "LUT_3D_SIZE 2\n" + "NaN 0 0\n".repeat(8)).forEach {
            assertFailsWith<IllegalArgumentException>(it) { CubeLut.parse(it) }
        }
    }
}
