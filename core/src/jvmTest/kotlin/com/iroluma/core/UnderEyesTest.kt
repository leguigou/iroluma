package com.iroluma.core

import com.iroluma.core.render.UnderEyes
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class UnderEyesTest {
    private val w = 440; private val h = 290; private val d = 200f; private val mx = 220f; private val my = 90f
    /** Visage dessiné : peau, deux yeux, deux sourcils, et sous chaque œil un cerne plus sombre et plus bleu. */
    private fun face(r: Int, g: Int, b: Int) = IntArray(w * h) { i ->
        val x = i % w; val y = i / w; val u = (if (x < mx) x - (mx - d / 2) else x - (mx + d / 2)) / d; val v = (y - my) / d
        val k = when {
            hypot(u / .16f, v / .07f) < 1 -> floatArrayOf(.25f, .25f, .25f)
            hypot(u / .22f, (v + .27f) / .05f) < 1 -> floatArrayOf(.2f, .2f, .2f)
            hypot(u / .2f, (v - .2f) / .09f) < 1 -> floatArrayOf(.72f, .74f, .84f)
            else -> floatArrayOf(1f, 1f, 1f)
        }
        (255 shl 24) or ((r * k[0]).toInt() shl 16) or ((g * k[1]).toInt() shl 8) or (b * k[2]).toInt()
    }
    private fun IntArray.at(u: Float, v: Float) = this[(my + v * d).toInt() * w + (mx - d / 2 + u * d).toInt()].let { intArrayOf(it shr 16 and 255, it shr 8 and 255, it and 255) }

    @Test fun darkCirclesComeCloserToTheCheekForEveryTone() {
        for ((r, g, b) in listOf(Triple(236, 198, 172), Triple(160, 110, 80), Triple(92, 60, 46))) {
            val before = face(r, g, b); val cheek = before.at(0f, .55f); val first = before.at(0f, .22f)
            // Le repérage du téléphone n'est pas précis : le résultat ne doit pas en dépendre.
            for ((ox, oy, k) in listOf(Triple(0f, 0f, 1f), Triple(10f, -18f, 1.08f), Triple(-10f, 14f, .93f))) {
                val px = before.copyOf(); assertTrue(UnderEyes.soften(px, w, h, mx + ox, my + oy, d * k, .6f))
                val now = px.at(0f, .22f)
                for (c in 0..1) assertTrue(now[c] > first[c] + (cheek[c] - first[c]) * .35f && now[c] < cheek[c], "teint $r, décalage $ox $oy : ${first.toList()} puis ${now.toList()}, joue ${cheek.toList()}")
                // Moins bleu qu'avant, en proportion.
                assertTrue(now[2] / now[0].toFloat() < first[2] / first[0].toFloat() - .02f, "teinte : ${first.toList()} puis ${now.toList()}")
                for ((u, v) in listOf(0f to 0f, .1f to 0f, 0f to -.27f, 0f to .6f, .5f to .2f)) assertTrue(before.at(u, v).zip(px.at(u, v)).all { (a, e) -> abs(a - e) <= 1 }, "touché hors du cerne en $u, $v (teint $r)")
            }
        }
    }

    @Test fun anythingElseIsLeftAlone() {
        val blue = face(70, 100, 170); assertFalse(UnderEyes.soften(blue, w, h, mx, my, d, 1f)); assertEquals(face(70, 100, 170).toList(), blue.toList())
        val none = face(236, 198, 172); assertFalse(UnderEyes.soften(none, w, h, mx, my, d, 0f))
        // Visage trop petit, ou coupé par le bord : aucune erreur.
        assertFalse(UnderEyes.soften(none, w, h, mx, my, 12f, 1f)); UnderEyes.soften(none, w, h, 4f, 286f, d, 1f)
    }
}
