package com.iroluma.core

import com.iroluma.core.render.FaceCrop
import com.iroluma.core.render.FaceFigure
import com.iroluma.core.render.FaceMesh
import com.iroluma.core.render.FaceSet
import com.iroluma.core.render.FaceTrack
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FaceTrackTest {
    private val side = FaceTrack.MESH_SIDE; private val ms = 1_000_000L
    private val pixels = ByteArray(side * side * 4) { (if (it % 4 == 3) 255 else 200 - it % 4 * 40).toByte() }
    private val yes = 20f

    /** Ce que le modèle répond d'un visage posé en ([x], [y]) : des points en ellipse, et les deux yeux à leur place. */
    private fun answer(c: FaceCrop, x: Float, y: Float, size: Float, tilt: Float = 0f, noise: Float = 0f): FloatArray {
        val raw = FloatArray(FaceMesh.POINTS * 3)
        for (i in 0 until FaceMesh.POINTS) {
            val a = i * 2.399963f; val r = .5f * size * kotlin.math.sqrt(i / 477f); var u = cos(a) * r; var v = sin(a) * r
            if (i == 33 || i == 263) { u = (if (i == 33) -.3f else .3f) * size; v = -.1f * size }
            val px = x + cos(tilt) * u - sin(tilt) * v + noise * (i % 3 - 1); val py = y + sin(tilt) * u + cos(tilt) * v - noise * (i % 2 * 2 - 1)
            val dx = px - c.x; val dy = py - c.y
            raw[i * 3] = ((cos(c.angle) * dx + sin(c.angle) * dy) / c.size + .5f) * side; raw[i * 3 + 1] = ((-sin(c.angle) * dx + cos(c.angle) * dy) / c.size + .5f) * side
        }
        return raw
    }
    private val none = FloatArray(FaceTrack.BOXES * 16) to FloatArray(FaceTrack.BOXES) { -9f }
    /** Visage au centre de la case [i]. */
    private fun box(i: Int, size: Float) = (FloatArray(FaceTrack.BOXES * 16).also { b -> b[i * 16 + 2] = size * 128; b[i * 16 + 3] = size * 128; b[i * 16 + 6] = 20f }) to FloatArray(FaceTrack.BOXES) { if (it == i) 3f else -9f }
    private fun centre(s: FaceSet, f: Int = 0, ratio: Float = .75f): Pair<Float, Float> { var x = 0f; var y = 0f; for (i in 0 until FaceMesh.POINTS) { x += s.points[(f * FaceMesh.POINTS + i) * 2]; y += s.points[(f * FaceMesh.POINTS + i) * 2 + 1] }; return x / FaceMesh.POINTS * ratio to 1 - y / FaceMesh.POINTS }

    /** Réponse réelle du modèle sur la photo d'essai de la NASA : 512 × 512, visage en (227, 129), large de 94, penché de 9,5°. */
    @Test fun theModelAnswerIsReadInTheRightPlace() {
        val t = FaceTrack(); val c = FaceCrop(); assertTrue(t.next(0, 1f, c)); assertEquals(-1, c.face)
        val b = FloatArray(FaceTrack.BOXES * 16); floatArrayOf(4.7f, -3.7f, 23.5f, 23.5f, -.9f, -10.4f, 10.4f, -8.5f).copyInto(b, 141 * 16)
        t.detected(c, b, FloatArray(FaceTrack.BOXES) { if (it == 141) 2.47f else -5f }); assertTrue(t.next(ms, 1f, c)); assertEquals(0, c.face)
        assertEquals(227f, c.x * 512, 2f); assertEquals(129f, c.y * 512, 2f); assertEquals(141f, c.size * 512, 2f); assertEquals(.166f, c.angle, .01f)
    }

    /** La matrice donnée au GPU et la relecture des points disent le même endroit. */
    @Test fun theCropComesBackWhereItWasTaken() {
        val c = FaceCrop(); c.set(.3f, .4f, .5f, .35f); val m = FloatArray(16); c.matrix(.75f, m)
        for ((s, t) in listOf(.5f to .5f, .1f to .2f, .9f to .7f)) {
            val x = .3f + .5f * (cos(.35f) * (s - .5f) - sin(.35f) * (t - .5f)); val y = .4f + .5f * (sin(.35f) * (s - .5f) + cos(.35f) * (t - .5f))
            assertEquals(x / .75f, m[0] * s + m[4] * t + m[12], 1e-5f); assertEquals(1 - y, m[1] * s + m[5] * t + m[13], 1e-5f)
        }
    }

    @Test fun aMovingFaceIsFollowedWithoutTrailing() {
        val t = FaceTrack(); val c = FaceCrop(); val out = FaceSet(); val speed = .4f
        fun x(ns: Long) = .2f + speed * ns / 1e9f
        for (n in 0..30) {
            val at = n * 33 * ms
            if (t.next(at, .75f, c)) if (c.face < 0) { if (n == 0) box(2 * (16 * 8 + 5), .3f).let { (b, s) -> t.detected(c, b, s) } else none.let { (b, s) -> t.detected(c, b, s) } } else t.meshed(c, answer(c, x(at), .5f, .3f), yes, pixels, side)
            // L'image montrée a toujours une ou deux images d'avance sur la réponse.
            t.read(at + 50 * ms, .75f, out)
            if (n > 15) { assertEquals(1, out.count); assertTrue(abs(centre(out).first - x(at + 50 * ms)) < .3f * .03f, "traîne de ${centre(out).first - x(at + 50 * ms)} à $n"); assertEquals(1f, out.tone[3]) }
        }
        assertEquals(200 / 255f, out.tone[0], .01f); assertEquals(120 / 255f, out.tone[2], .01f)
    }

    @Test fun noiseIsCalmedAndALostFaceFades() {
        val t = FaceTrack(); val c = FaceCrop(); val out = FaceSet(); t.next(0, .75f, c); box(2 * (16 * 8 + 8), .3f).let { (b, s) -> t.detected(c, b, s) }
        var shake = 0f; var last = 0f
        for (n in 1..40) { val at = n * 33 * ms; if (!t.next(at, .75f, c)) continue; if (c.face < 0) { none.let { (b, s) -> t.detected(c, b, s) }; continue }; t.meshed(c, answer(c, .375f, .5f, .3f, .2f, if (n % 2 == 0) .001f else -.001f), yes, pixels, side); t.read(at, .75f, out); if (n > 20) shake = maxOf(shake, abs(out.points[0] * .75f - last)); last = out.points[0] * .75f }
        assertTrue(shake in 0f..<.0014f, "tremble de $shake pour un bruit de 0,002")
        t.meshed(c.also { it.face = 0; it.timeNs = 1400 * ms }, answer(c, .375f, .5f, .3f), -5f, pixels, side)
        t.read(1420 * ms, .75f, out); val before = out.tone[3]; assertTrue(before in .1f..<1f); for (n in 1..10) t.read((1420 + n * 33) * ms, .75f, out); assertEquals(0, out.count)
        // Et l'on cherche de nouveau.
        assertTrue(t.next(5000 * ms, .75f, c)); assertEquals(-1, c.face)
    }

    /** Vidéo lue ou développée : une image en pause, relue ou atteinte d'un saut porte tout de suite son maquillage. */
    @Test fun aPausedFrameIsMadeUpAtOnce() {
        val t = FaceTrack(); val c = FaceCrop(); val out = FaceSet()
        for (at in longArrayOf(0, 0, 4000 * ms, 1000 * ms)) {
            for (k in 1..2) if (t.next(at, .75f, c)) if (c.face < 0) box(2 * (16 * 8 + 8), .3f).let { (b, s) -> t.detected(c, b, s) } else t.meshed(c, answer(c, .39f, .53f, .3f), yes, pixels, side)
            t.read(at, .75f, out, file = true); assertEquals(1, out.count, "à $at"); assertEquals(1f, out.tone[3], "à $at")
        }
    }

    @Test fun twoFacesAtMostAndNeverTheSameTwice() {
        val t = FaceTrack(); val c = FaceCrop(); val out = FaceSet(); t.next(0, 1f, c)
        val b = FloatArray(FaceTrack.BOXES * 16); val s = FloatArray(FaceTrack.BOXES) { -9f }
        for (i in listOf(2 * (16 * 8 + 3), 2 * (16 * 8 + 3) + 1, 2 * (16 * 8 + 12), 2 * (16 * 2 + 8))) { b[i * 16 + 2] = 30f; b[i * 16 + 3] = 30f; b[i * 16 + 6] = 9f; s[i] = if (i < 128) 2f else 3f }
        t.detected(c, b, s); val seen = ArrayList<Float>()
        repeat(2) { assertTrue(t.next(ms, 1f, c)); assertTrue(c.face >= 0); seen += c.x; t.meshed(c, answer(c, c.x, c.y, .2f), yes, pixels, side) }
        assertTrue(abs(seen[0] - seen[1]) > .4f, "$seen"); t.read(ms, 1f, out, file = true); assertEquals(2, out.count)
        // Les deux suivis glissent sur la même personne : un seul reste.
        t.next(40 * ms, 1f, c); t.meshed(c, answer(c, seen.first { it != c.x && abs(it - c.x) > .1f }, .53f, .2f), yes, pixels, side); t.read(200 * ms, 1f, out, file = true); assertEquals(1, out.count)
    }

    /** La vidéo peut être tournée, retournée et recadrée autrement que le viseur : le maquillage tombe au même endroit de la scène. */
    @Test fun anotherOutputFindsTheSameFace() {
        val set = FaceSet(); set.count = 1; set.tone[3] = 1f
        for (i in 0 until FaceMesh.POINTS) { set.points[i * 2] = .5f; set.points[i * 2 + 1] = .5f }
        fun put(i: Int, x: Float, y: Float) { set.points[i * 2] = x; set.points[i * 2 + 1] = y }
        put(468, .4f, .6f); put(473, .6f, .6f); for (i in listOf(78, 191, 80, 81, 82, 13, 312, 311, 310, 415, 308, 324, 318, 402, 317, 14, 87, 178, 88, 95)) put(i, .5f, .38f)
        val f = FaceFigure(); assertTrue(f.update(set, set.matrix, 1f)); assertEquals(FaceFigure.VERTICES, f.count)
        assertEquals(.5f, f.face[0], 1e-4f); assertEquals(.6f, f.face[1], 1e-4f); assertEquals(1 / .2f, f.face[2], .01f); assertEquals(0f, f.face[3], .01f)
        // Miroir, et zoom de 2 autour du centre : x texture = 0,75 - 0,5 x ; y = 0,25 + 0,5 y.
        val m = FloatArray(16); m[0] = -.5f; m[12] = .75f; m[5] = .5f; m[13] = .25f; m[10] = 1f; m[15] = 1f
        assertTrue(f.update(set, m, 1f)); assertEquals(.5f, f.face[0], 1e-4f); assertEquals(.7f, f.face[1], 1e-4f)
        assertEquals(1 / .4f, f.face[2], .01f) // l'axe garde la bouche en bas
        set.tone[3] = 0f; assertFalse(f.update(set, set.matrix, 1f)); assertTrue(hypot(f.face[2], f.face[3]) == 0f)
    }
}
