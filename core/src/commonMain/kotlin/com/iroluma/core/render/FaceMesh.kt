package com.iroluma.core.render

import kotlin.math.hypot
import kotlin.math.max

/** Visages suivis à un instant : leurs points, et la couleur de leur peau. Ne quitte jamais la mémoire du téléphone. */
class FaceSet {
    var count = 0
    /** Par visage, [FaceMesh.POINTS] couples (x, y) dans la scène où ils ont été repérés, de 0 à 1, origine en bas à gauche. */
    val points = FloatArray(FaceMesh.MAX * FaceMesh.POINTS * 2)
    /** Par visage : rouge, vert, bleu de la peau, et présence de 0 à 1, qui monte et descend en douceur. */
    val tone = FloatArray(FaceMesh.MAX * 4)
    /** Matrice de texture de cette scène : une autre sortie, cadrée autrement, retrouve les points par elle. */
    val matrix = FloatArray(16).also { it[0] = 1f; it[5] = 1f; it[10] = 1f; it[15] = 1f }
}

/** Les points du modèle de visage de MediaPipe, et les contours qu'ils dessinent. */
object FaceMesh {
    const val MAX = 2
    const val POINTS = 478
    internal val LIPS = intArrayOf(61, 185, 40, 39, 37, 0, 267, 269, 270, 409, 291, 375, 321, 405, 314, 17, 84, 181, 91, 146)
    internal val MOUTH = intArrayOf(78, 191, 80, 81, 82, 13, 312, 311, 310, 415, 308, 324, 318, 402, 317, 14, 87, 178, 88, 95)
    /** Chaque œil part du coin externe ; les neuf premiers points suivent la paupière du haut. */
    internal val EYES = arrayOf(
        intArrayOf(33, 246, 161, 160, 159, 158, 157, 173, 133, 155, 154, 153, 145, 144, 163, 7),
        intArrayOf(263, 466, 388, 387, 386, 385, 384, 398, 362, 382, 381, 380, 374, 373, 390, 249),
    )
    internal const val LID = 9
    internal val IRIS = intArrayOf(468, 473)
    internal val CHEEK = arrayOf(intArrayOf(50, 205, 117), intArrayOf(280, 425, 346))
    internal val BAG = intArrayOf(230, 450)
    internal const val NOSE = 4
}

/** Ce que le GPU dessine d'après les points : triangles du masque et repères de la retouche. Tableaux réutilisés d'une image à l'autre. */
class FaceFigure {
    /** (x, y) de 0 à 1, puis lèvres, œil, intérieur de la bouche, trait de paupière. */
    val vertices = FloatArray(FaceMesh.MAX * VERTICES * STRIDE)
    var count = 0; private set
    /** Milieu des yeux, puis axe des yeux divisé par la taille du visage. Unité : hauteur de la scène. */
    val face = FloatArray(FaceMesh.MAX * 4)
    val tone = FloatArray(FaceMesh.MAX * 4)
    /** Pommettes : centre, et visibilité. */
    val cheek = FloatArray(FaceMesh.MAX * 8)
    val bag = FloatArray(FaceMesh.MAX * 8)
    private val xy = FloatArray(FaceMesh.POINTS * 2)

    /**
     * @param matrix scène de cette sortie → texture
     * @param ratio largeur sur hauteur de la scène
     * @return faux s'il n'y a rien à dessiner
     */
    fun update(set: FaceSet, matrix: FloatArray, ratio: Float): Boolean {
        count = 0; face.fill(0f); tone.fill(0f); cheek.fill(0f); bag.fill(0f)
        // texture = S·p ; p' = M⁻¹·texture.
        val s = set.matrix; val det = matrix[0] * matrix[5] - matrix[4] * matrix[1]
        if (det == 0f) return false
        for (f in 0 until set.count) {
            if (set.tone[f * 4 + 3] <= 0f) continue
            for (i in 0 until FaceMesh.POINTS) {
                val x = set.points[(f * FaceMesh.POINTS + i) * 2]; val y = set.points[(f * FaceMesh.POINTS + i) * 2 + 1]
                val u = s[0] * x + s[4] * y + s[12] - matrix[12]; val v = s[1] * x + s[5] * y + s[13] - matrix[13]
                xy[i * 2] = (matrix[5] * u - matrix[4] * v) / det * ratio; xy[i * 2 + 1] = (matrix[0] * v - matrix[1] * u) / det
            }
            for (k in 0..3) tone[f * 4 + k] = set.tone[f * 4 + k]
            marks(f); shapes(ratio)
        }
        return count > 0
    }
    private fun x(i: Int) = xy[i * 2]
    private fun y(i: Int) = xy[i * 2 + 1]
    private fun mid(a: IntArray, axis: Int): Float { var t = 0f; for (i in a.indices) t += xy[a[i] * 2 + axis]; return t / a.size }

    private var size = 0f
    private fun marks(f: Int) {
        val rx = x(FaceMesh.IRIS[0]); val ry = y(FaceMesh.IRIS[0]); val lx = x(FaceMesh.IRIS[1]); val ly = y(FaceMesh.IRIS[1])
        val cx = (rx + lx) / 2; val cy = (ry + ly) / 2; val mx = mid(FaceMesh.MOUTH, 0) - cx; val my = mid(FaceMesh.MOUTH, 1) - cy
        val gap = max(hypot(lx - rx, ly - ry), 1e-4f)
        // De trois quarts, les yeux se rapprochent mais la bouche reste à la même distance.
        size = max(gap, hypot(mx, my) * .88f)
        var ax = (lx - rx) / gap; var ay = (ly - ry) / gap
        // Dans une sortie en miroir, l'axe se retourne pour garder la bouche vers le bas du visage : (ay, -ax).
        if (mx * ay - my * ax < 0) { ax = -ax; ay = -ay }
        face[f * 4] = cx; face[f * 4 + 1] = cy; face[f * 4 + 2] = ax / size; face[f * 4 + 3] = ay / size
        for (k in 0..1) {
            val o = (f * 2 + k) * 4; val px = mid(FaceMesh.CHEEK[k], 0); val py = mid(FaceMesh.CHEEK[k], 1)
            cheek[o] = px; cheek[o + 1] = py
            // Une joue qui se détourne perd son fard avant de sortir du contour.
            cheek[o + 2] = ((hypot(px - x(FaceMesh.NOSE), py - y(FaceMesh.NOSE)) / size - .3f) / .25f).coerceIn(0f, 1f)
            bag[o] = x(FaceMesh.BAG[k]); bag[o + 1] = y(FaceMesh.BAG[k])
        }
    }

    private fun put(x: Float, y: Float, ratio: Float, part: Int, k: Float) {
        val o = count++ * STRIDE; vertices[o] = x / ratio; vertices[o + 1] = y
        for (i in 0..3) vertices[o + 2 + i] = if (i == part) k else 0f
    }
    private fun fan(ring: IntArray, ratio: Float, part: Int) {
        val cx = mid(ring, 0); val cy = mid(ring, 1)
        for (i in ring.indices) { val a = ring[i]; val b = ring[(i + 1) % ring.size]; put(cx, cy, ratio, part, 1f); put(x(a), y(a), ratio, part, 1f); put(x(b), y(b), ratio, part, 1f) }
    }
    private fun shapes(ratio: Float) {
        val n = FaceMesh.LIPS.size
        for (i in 0 until n) {
            val a = FaceMesh.LIPS[i]; val b = FaceMesh.LIPS[(i + 1) % n]; val c = FaceMesh.MOUTH[i]; val d = FaceMesh.MOUTH[(i + 1) % n]
            put(x(a), y(a), ratio, 0, 1f); put(x(b), y(b), ratio, 0, 1f); put(x(c), y(c), ratio, 0, 1f)
            put(x(b), y(b), ratio, 0, 1f); put(x(c), y(c), ratio, 0, 1f); put(x(d), y(d), ratio, 0, 1f)
        }
        fan(FaceMesh.MOUTH, ratio, 2)
        for (eye in FaceMesh.EYES) {
            fan(eye, ratio, 1)
            val cx = mid(eye, 0); val cy = mid(eye, 1)
            // Trait de cils : plus épais et plus long vers la tempe, fondu vers la paupière.
            for (i in 0 until FaceMesh.LID - 1) {
                val a = eye[i]; val b = eye[i + 1]; val ka = thick(i); val kb = thick(i + 1)
                put(x(a), y(a), ratio, 3, 1f); put(x(b), y(b), ratio, 3, 1f); put(out(x(a), cx, ka), out(y(a), cy, ka), ratio, 3, 0f)
                put(x(b), y(b), ratio, 3, 1f); put(out(x(a), cx, ka), out(y(a), cy, ka), ratio, 3, 0f); put(out(x(b), cx, kb), out(y(b), cy, kb), ratio, 3, 0f)
            }
        }
    }
    private fun thick(i: Int) = .5f - .32f * i / (FaceMesh.LID - 1)
    private fun out(p: Float, c: Float, k: Float) = p + (p - c) * k

    companion object {
        const val STRIDE = 6
        /** Lèvres, bouche, puis deux yeux et leurs traits. */
        const val VERTICES = 20 * 6 + 20 * 3 + 2 * (16 * 3 + (FaceMesh.LID - 1) * 6)
    }
}
