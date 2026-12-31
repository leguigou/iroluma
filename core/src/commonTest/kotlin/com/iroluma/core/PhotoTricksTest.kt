package com.iroluma.core

import com.iroluma.core.render.*
import kotlin.math.abs
import kotlin.math.sin
import kotlin.test.*

class PhotoTricksTest {
    /** Chaque ligne se fige une fois, dans l'ordre, et la dernière arrive à l'heure. */
    @Test fun slitFreezesEveryLineOnce() {
        val s = SlitScan(); val h = 1440; val seen = IntArray(h); var frames = 0
        while (!s.done) { s.step(7_000_000_000L + frames++ * 33_333_333L, h); for (y in s.from until s.to) seen[y]++ }
        assertTrue(seen.all { it == 1 }); assertEquals(SlitScan.SECONDS * 30, frames.toFloat(), 2f)
        // Pressé de nouveau, le déclencheur prend le reste d'un coup.
        val q = SlitScan(); q.step(0, h); q.step(500_000_000, h); q.step(1_000_000_000, h); assertEquals((h / SlitScan.SECONDS).toInt(), q.to); q.hurry = true; q.step(1_033_000_000, h)
        assertTrue(q.done); assertEquals(h, q.to)
        // La caméra cale quatre secondes : aucune image ne remplit plus d'un dixième de la photo, et rien ne manque.
        val slow = SlitScan(); var t = 0L; slow.step(t, h); while (!slow.done) { t += if (slow.to == 0) 4_000_000_000 else 900_000_000; slow.step(t, h); assertTrue(slow.to - slow.from <= h / 10 + 1, "${slow.from}..${slow.to}") }
        assertEquals(h, slow.to)
        // Une image datée d'avant ne fait pas reculer la fente.
        val r = SlitScan(); r.step(0, h); r.step(2_000_000_000, h); val at = r.to; r.step(1_900_000_000, h); assertEquals(at, r.from); assertEquals(at, r.to)
    }

    private fun scene(x: Float, y: Float) = .5f + .2f * sin(x * .11f) * sin(y * .07f + 1f) + .15f * sin(x * .031f + y * .043f) + if (x in 70f..110f && y in 90f..150f) .25f else 0f
    private fun view(dx: Int, dy: Int, light: Float = 0f) = GrayImage(192, 256, FloatArray(192 * 256) { scene((it % 192 - dx).toFloat(), (it / 192 - dy).toFloat()) + light })

    @Test fun stereoViewsAreAligned() {
        for ((dx, dy) in listOf(0 to 0, 14 to -5, -22 to 9, 3 to 1)) {
            val c = StereoMatch.crop(view(0, 0), view(dx, dy, .06f))
            assertTrue(abs((c.rightX - c.leftX) * 192 - dx) < 1.01f && abs((c.rightY - c.leftY) * 256 - dy) < 1.01f, "$dx,$dy : ${(c.rightX - c.leftX) * 192} ${(c.rightY - c.leftY) * 256}")
            for ((x, y) in listOf(c.leftX to c.leftY, c.rightX to c.rightY)) assertTrue(x >= 0 && y >= 0 && x + c.w <= 1.0001f && y + c.h <= 1.0001f)
            assertEquals(c.w, c.h)
        }
        // Un mur uni ne se cale sur rien : les vues restent entières.
        val flat = GrayImage(192, 256, FloatArray(192 * 256) { .4f }); assertEquals(1f, StereoMatch.crop(flat, flat).w)
    }
}
