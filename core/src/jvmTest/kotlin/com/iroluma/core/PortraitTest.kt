package com.iroluma.core

import com.iroluma.core.render.Portrait
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PortraitTest {
    private val w = 540; private val h = 640; private val d = 200f; private val mx = 270f; private val my = 220f
    private val tones = listOf(Triple(222, 186, 162), Triple(160, 110, 80), Triple(92, 60, 46))
    /** Dents : moitié moins colorées que la peau, comme mesuré sur des portraits. Visage dessiné : peau, yeux, sourcils, cernes, une rougeur sur la joue gauche, lèvres et dents. */
    private fun face(r: Int, g: Int, b: Int) = IntArray(w * h) { i ->
        val x = i % w; val y = i / w; val u = (x - mx) / d; val v = (y - my) / d; val e = abs(u) - .5f
        val k = when {
            hypot(e / .16f, v / .07f) < 1 -> floatArrayOf(.25f, .25f, .25f)
            hypot(e / .22f, (v + .27f) / .05f) < 1 -> floatArrayOf(.2f, .2f, .2f)
            hypot(e / .2f, (v - .2f) / .09f) < 1 -> floatArrayOf(.72f, .74f, .84f)
            hypot((u + .55f) / .06f, (v - .7f) / .06f) < 1 -> floatArrayOf(1f, .88f, .88f)
            hypot(u / .2f, (v - 1.15f) / .035f) < 1 -> (.3f * r + .59f * g + .11f * b).let { l -> floatArrayOf(.45f + .55f * l / r, .45f + .55f * l / g, .45f + .55f * l / b) }
            hypot(u / .34f, (v - 1.15f) / .12f) < 1 -> floatArrayOf(.88f, .62f, .74f)
            else -> floatArrayOf(1f, 1f, 1f)
        }
        (255 shl 24) or ((r * k[0]).toInt().coerceAtMost(255) shl 16) or ((g * k[1]).toInt().coerceAtMost(255) shl 8) or (b * k[2]).toInt().coerceAtMost(255)
    }
    private fun IntArray.at(u: Float, v: Float) = this[(my + v * d).toInt() * w + (mx + u * d).toInt()].let { intArrayOf(it shr 16 and 255, it shr 8 and 255, it and 255) }
    private fun red(c: IntArray) = (c[0] - c[1]) / c.sum().toFloat()
    private fun IntArray.done(care: Float, makeup: Float, ox: Float = 0f, oy: Float = 0f, k: Float = 1f, rows: Int = h): IntArray? {
        val p = Portrait.plan(w, h, mx + ox, my + oy, d * k, care, makeup) { y, n, into -> copyInto(into, 0, y * w, (y + n) * w) } ?: return null
        return copyOf().also { out -> for (y in 0 until h step rows) { val n = minOf(rows, h - y); val px = out.copyOfRange(y * w, (y + n) * w); p.apply(px, w, y, n); px.copyInto(out, y * w) } }
    }

    @Test fun everyToneIsCaredForInTheSameWay() {
        for ((r, g, b) in tones) {
            val before = face(r, g, b); val cheek = before.at(.5f, .6f); val dark = before.at(.5f, .22f)
            // Le repérage du téléphone n'est pas précis : le résultat ne doit pas en dépendre.
            for ((ox, oy, k) in listOf(Triple(0f, 0f, 1f), Triple(10f, -16f, 1.07f), Triple(-10f, 12f, .94f))) {
                val now = assertNotNullAt(before.done(.8f, 0f, ox, oy, k), "teint $r, décalage $ox")
                for (c in 0..1) assertTrue(now.at(.5f, .22f)[c] in dark[c] + (cheek[c] - dark[c]) / 4..cheek[c], "cerne, teint $r, décalage $ox : ${dark.toList()} puis ${now.at(.5f, .22f).toList()}")
                assertTrue(red(now.at(-.55f, .7f)) - red(cheek) < (red(before.at(-.55f, .7f)) - red(cheek)) * .8f, "rougeur, teint $r")
                // Une joue sans défaut garde sa couleur : aucun teint n'est éclairci ni réchauffé.
                for ((u, v) in listOf(.5f to .65f, 0f to .5f)) before.at(u, v).zip(now.at(u, v)).forEach { (a, e) -> assertTrue(abs(a - e) <= 4, "peau changée en $u $v, teint $r : $a puis $e") }
            }
        }
    }

    @Test fun makeupOnlyComesWithMakeup() {
        for ((r, g, b) in tones) {
            val before = face(r, g, b); val care = before.done(.9f, 0f)!!; val glam = before.done(.9f, .9f)!!
            assertTrue(abs(red(care.at(0f, 1.24f)) - red(before.at(0f, 1.24f))) < .012f, "lèvres maquillées sans maquillage, teint $r")
            assertTrue(red(glam.at(0f, 1.24f)) > red(before.at(0f, 1.24f)) + .02f, "lèvres, teint $r : ${before.at(0f, 1.24f).toList()} puis ${glam.at(0f, 1.24f).toList()}")
            assertTrue(red(glam.at(.62f, .58f)) > red(care.at(.62f, .58f)) + .01f, "joues, teint $r")
            // Le fond, hors du visage, ne bouge pas.
            for ((u, v) in listOf(-1.3f to -1f, 1.3f to 2f)) assertEquals(before.at(u, v).toList(), glam.at(u, v).toList())
        }
    }

    @Test fun teethTurnWhiteAndLipsDoNot() {
        for ((r, g, b) in tones) {
            val before = face(r, g, b); val now = before.done(.75f, 0f)!!; val a = before.at(0f, 1.15f); val e = now.at(0f, 1.15f)
            assertTrue(e.sum() > a.sum() * 1.06f, "dents pas plus claires, teint $r : ${a.toList()} puis ${e.toList()}")
            assertTrue(e[0] - e[2] < (a[0] - a[2]) * .5f, "dents encore jaunes, teint $r : ${a.toList()} puis ${e.toList()}")
            for ((u, v) in listOf(0f to 1.24f, 0f to 1.06f, 0f to 1.36f, .45f to 1.15f)) before.at(u, v).zip(now.at(u, v)).forEach { (x, y) -> assertTrue(abs(x - y) <= 6, "blanchi hors des dents en $u $v, teint $r : $x puis $y") }
        }
    }

    @Test fun workingInStripsChangesNothing() { val f = face(160, 110, 80); assertTrue(f.done(.9f, .9f)!!.contentEquals(f.done(.9f, .9f, rows = 64)!!)) }

    @Test fun anythingElseIsLeftAlone() {
        assertNull(face(70, 100, 170).done(1f, 1f)); assertNull(face(222, 186, 162).done(0f, 1f)); assertNull(face(222, 186, 162).done(1f, 1f, k = .1f))
        assertNull(IntArray(w * h) { 0xFFC09070.toInt() }.done(1f, 1f)?.takeIf { o -> o.any { it != 0xFFC09070.toInt() } })
        // Visage coupé par le bord : aucune erreur.
        face(222, 186, 162).done(1f, 1f, ox = -260f, oy = -210f); face(222, 186, 162).done(1f, 1f, ox = 260f, oy = 400f)
    }
    private fun assertNotNullAt(a: IntArray?, why: String): IntArray { assertTrue(a != null, why); return a }
}
