package com.iroluma.core

import com.iroluma.core.look.FilmLook
import com.iroluma.core.model.AspectFormat
import com.iroluma.core.render.*
import kotlin.math.abs
import kotlin.test.*

class RenderTest {
    private val worn = FilmLook(weave = 1f, flicker = 1f, dust = 1f, scratches = 1f, lightLeaks = 1f, visualFps = 18)

    @Test fun dynamicsAreDeterministic() {
        val a = FrameDynamics(); val b = FrameDynamics()
        b.update(99_000_000_000, worn)
        a.update(5_123_000_000, worn); b.update(5_123_000_000, worn)
        assertEquals(a.weaveX, b.weaveX); assertEquals(a.flicker, b.flicker)
        assertContentEquals(a.dust, b.dust); assertContentEquals(a.scratches, b.scratches)
    }

    @Test fun visualCadenceIsIndependentFromCaptureRate() {
        for (fps in listOf(24, 30, 60)) {
            val slots = (0 until fps * 10).map { FrameDynamics.slotFor(it * 1_000_000_000L / fps, 18) }.distinct()
            assertEquals(180, slots.size, "capture $fps")
        }
    }

    @Test fun weaveNeverShowsABorder() {
        val d = FrameDynamics()
        for (ratio in listOf(2.39f, 16 / 9f, 1f, 9 / 16f)) for (i in 0..4000) {
            d.update(i * 55_000_000L, worn)
            for (sx in listOf(-.5f, .5f)) for (sy in listOf(-.5f, .5f)) {
                val cx = sx * ratio; val c = kotlin.math.cos(d.weaveRot); val s = kotlin.math.sin(d.weaveRot)
                val u = (c * cx - s * sy) / d.weaveZoom / ratio + d.weaveX; val v = (s * cx + c * sy) / d.weaveZoom + d.weaveY
                assertTrue(abs(u) <= .5f && abs(v) <= .5f, "bord visible t=$i ratio=$ratio u=$u v=$v")
            }
        }
    }

    @Test fun leaksAreRareAndBounded() {
        val d = FrameDynamics(); var lit = 0
        for (i in 0 until 6000) { d.update(i * 55_000_000L, FilmLook(lightLeaks = .3f)); if (d.leakIntensity > 0.01f) lit++; assertTrue(d.leakIntensity <= .3f) }
        assertTrue(lit in 60..2400, "fuites visibles sur $lit images")
    }

    @Test fun grainTileIsCentredAndRepeatable() {
        val a = GrainTexture.generate(64); assertContentEquals(a, GrainTexture.generate(64))
        assertTrue(abs(a.map { it.toInt() and 255 }.average() - 127) < 3)
    }

    private fun rot(deg: Int): FloatArray = when (deg) {
        0 -> floatArrayOf(1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f)
        90 -> floatArrayOf(0f, 1f, 0f, 0f, -1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f, 1f, 0f, 0f, 1f)
        180 -> floatArrayOf(-1f, 0f, 0f, 0f, 0f, -1f, 0f, 0f, 0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f)
        else -> floatArrayOf(0f, -1f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 1f, 0f, 1f)
    }
    private fun map(m: FloatArray, x: Float, y: Float) = m[0] * x + m[4] * y + m[12] to m[1] * x + m[5] * y + m[13]

    @Test fun sceneMatrixMatchesUprightPreviewForEveryRotation() {
        for (p in listOf(0, 90, 180, 270)) for (v in listOf(0, 90, 180, 270)) {
            val up = rot(p); val buf = rot(v)
            val o = FloatArray(4); val scene = FloatArray(16)
            Orientation.bufferToScene(up, buf, o); Orientation.sceneTextureMatrix(buf, o, scene)
            for ((x, y) in listOf(.1f to .2f, .9f to .3f)) {
                val a = map(up, x, y); val b = map(scene, x, y)
                assertEquals(a.first, b.first, 1e-5f, "$p/$v"); assertEquals(a.second, b.second, 1e-5f, "$p/$v")
            }
            assertEquals((p - v) % 180 != 0, Orientation.swapsAxes(o))
        }
    }

    /** Tampon que CameraX retournera ensuite : la scène est celle de l'image finale. */
    @Test fun laterMirrorIsAnticipated() {
        for (p in listOf(0, 90, 180, 270)) for (v in listOf(0, 90, 180, 270)) {
            val up = rot(p); val buf = rot(v); val o = FloatArray(4); val scene = FloatArray(16)
            Orientation.bufferToScene(up, buf, o, flipped = true); Orientation.sceneTextureMatrix(buf, o, scene)
            for ((x, y) in listOf(.1f to .2f, .9f to .3f)) {
                val a = map(up, 1 - x, y); val b = map(scene, x, y)
                assertEquals(a.first, b.first, 1e-5f, "$p/$v"); assertEquals(a.second, b.second, 1e-5f, "$p/$v")
            }
        }
    }

    @Test fun mirroredBufferKeepsUprightEffects() {
        val mirror = floatArrayOf(-1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f, 0f, 1f, 0f, 0f, 1f)
        val o = FloatArray(4); Orientation.bufferToScene(rot(0), mirror, o)
        assertContentEquals(floatArrayOf(1f, 0f, 0f, 1f), o)
    }

    @Test fun cropsKeepRatioInsideSource() {
        for (f in AspectFormat.entries) for ((w, h) in listOf(1080 to 1920, 1920 to 1080, 1440 to 1080, 3840 to 2160)) {
            val s = Framing.outputSize(w, h, f)
            assertTrue(s.width <= w && s.height <= h && s.width % 2 == 0 && s.height % 2 == 0)
            assertEquals(f.ratio, s.width.toFloat() / s.height, f.ratio * .01f)
        }
        assertEquals(PixelSize(1080, 1920), Framing.rotated(1920, 1080, 90)); assertEquals(PixelSize(1920, 1080), Framing.rotated(1920, 1080, 180))
        assertEquals(PixelSize(1080, 608).height, Framing.outputSize(1080, 1920, AspectFormat.R16_9).height)
    }
}

class WearTest {
    private fun at(ms: Long, look: FilmLook) = FrameDynamics().also { it.update(ms * 1_000_000, look) }

    @Test fun wearChangesFromFrameToFrameButReplaysIdentically() {
        val worn = FilmLook(dust = 1f, sparkle = 1f, scratches = 1f, visualFps = 18)
        val seeds = (0 until 60).map { at(1_010L + it * 1000 / 18, worn).wearSeed }
        assertTrue(seeds.toSet().size > 55, "les particules se répètent")
        assertContentEquals(at(5_000, worn).hairs, at(5_000, worn).hairs)
        val frames = (0 until 600).map { at(it * 56L, worn) }
        assertTrue(frames.any { it.hairs[3] != 0f } && frames.any { it.hairs[7] != 0f } && frames.any { it.hairs[3] == 0f })
        // Des bouffées de saleté, pas un brouillard constant.
        assertTrue(frames.maxOf { it.dirt } > frames.minOf { it.dirt } * 2.5f)
    }

    @Test fun cleanFilmStaysClean() {
        for (ms in 0L..20_000L step 137) { val d = at(ms, FilmLook()); assertEquals(0f, d.dirt); assertEquals(0f, d.hairs[3]); assertEquals(0f, d.hairs[7]); assertEquals(0f, d.scratches[2]) }
    }
}
