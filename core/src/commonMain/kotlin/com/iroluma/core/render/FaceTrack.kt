package com.iroluma.core.render

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Carré de la scène donné à lire au modèle. Unité : hauteur de la scène, origine en haut à gauche. [angle] en radians. */
class FaceCrop {
    var x = 0f; var y = 0f; var size = 1f; var angle = 0f
    /** Visage à suivre, ou -1 : chercher dans toute l'image. */
    var face = -1
    var timeNs = 0L
    fun set(x: Float, y: Float, size: Float, angle: Float) { this.x = x; this.y = y; this.size = size; this.angle = angle }

    /** Matrice de texture qui remplit une image carrée avec ce carré, première ligne en haut. Même convention qu'[Orientation]. */
    fun matrix(ratio: Float, out: FloatArray) {
        val c = cos(angle) * size; val s = sin(angle) * size
        out.fill(0f); out[10] = 1f; out[15] = 1f
        out[0] = c / ratio; out[4] = -s / ratio; out[12] = (x - (c - s) / 2) / ratio
        out[1] = -s; out[5] = -c; out[13] = 1 - y + (s + c) / 2
    }
}

/**
 * Suit jusqu'à [FaceMesh.MAX] visages : où regarder, ce que le modèle a répondu, et où ils sont à l'instant d'une image.
 * Les points tremblent peu et ne traînent pas : leur bruit est lissé, leur mouvement est prolongé jusqu'à l'image montrée.
 * Ne dépend que de l'horodatage des images. Un seul fil à la fois : au moteur de le garantir.
 */
class FaceTrack {
    private class Face {
        var live = false; var placed = false; var presence = 0f
        val p = FloatArray(FaceMesh.POINTS * 2); val fresh = FloatArray(FaceMesh.POINTS * 2); val tone = FloatArray(3)
        var vx = 0f; var vy = 0f; var at = 0L; var size = 0f
        val crop = FaceCrop()
    }
    private val faces = Array(FaceMesh.MAX) { Face() }
    private var searched = Long.MIN_VALUE; private var turn = 0; private var shown = Long.MIN_VALUE
    private val patch = FloatArray(4)

    /** Prochain carré à lire. Faux : rien pour l'instant. */
    fun next(timeNs: Long, ratio: Float, out: FaceCrop): Boolean {
        val live = faces.count { it.live }
        if (searched > timeNs) searched = Long.MIN_VALUE
        out.timeNs = timeNs
        if (live < FaceMesh.MAX && (searched == Long.MIN_VALUE || timeNs - searched >= if (live == 0) SEARCH_NS else OTHERS_NS)) {
            searched = timeNs; out.face = -1; out.set(ratio / 2, .5f, max(ratio, 1f), 0f); return true
        }
        for (k in 1..faces.size) {
            val i = (turn + k) % faces.size; val f = faces[i]; if (!f.live) continue
            turn = i; val lead = if (f.placed) lead(f, timeNs) else 0f
            out.face = i; out.set(f.crop.x + f.vx * lead, f.crop.y + f.vy * lead, f.crop.size, f.crop.angle); return true
        }
        return false
    }

    /** Réponse du repérage : 896 cases, 16 valeurs et un score chacune. */
    fun detected(c: FaceCrop, boxes: FloatArray, scores: FloatArray) {
        for (round in faces.indices) {
            val slot = faces.firstOrNull { !it.live && it.presence <= 0f } ?: faces.firstOrNull { !it.live } ?: return
            var best = -1
            for (i in scores.indices) if (scores[i] > 0f && (best < 0 || scores[i] > scores[best]) && !known(c, boxes, i)) best = i
            if (best < 0) return
            val o = best * 16; val ax = anchorX(best); val ay = anchorY(best)
            slot.crop.set(c.x + (boxes[o] / SIDE + ax - .5f) * c.size, c.y + (boxes[o + 1] / SIDE + ay - .5f) * c.size, max(boxes[o + 2], boxes[o + 3]) / SIDE * c.size * MARGIN,
                atan2(boxes[o + 7] - boxes[o + 5], boxes[o + 6] - boxes[o + 4]))
            slot.live = true; slot.placed = false; slot.vx = 0f; slot.vy = 0f; slot.at = c.timeNs
        }
    }
    private fun known(c: FaceCrop, boxes: FloatArray, i: Int): Boolean {
        val x = c.x + (boxes[i * 16] / SIDE + anchorX(i) - .5f) * c.size; val y = c.y + (boxes[i * 16 + 1] / SIDE + anchorY(i) - .5f) * c.size
        return faces.any { it.live && hypot(it.crop.x - x, it.crop.y - y) < it.crop.size * .4f }
    }

    /**
     * Réponse du modèle : [FaceMesh.POINTS] triplets dans le carré lu, et sa certitude.
     * @param rgba l'image lue, [side] × [side], première ligne en haut
     */
    fun meshed(c: FaceCrop, raw: FloatArray, score: Float, rgba: ByteArray, side: Int) {
        val f = faces[c.face]; if (!f.live) return
        if (score <= 0f) { f.live = false; return }
        val cs = cos(c.angle); val sn = sin(c.angle); var mx = 0f; var my = 0f; var ox = 0f; var oy = 0f
        for (i in 0 until FaceMesh.POINTS) {
            val s = (raw[i * 3] / side - .5f) * c.size; val t = (raw[i * 3 + 1] / side - .5f) * c.size
            val x = c.x + cs * s - sn * t; val y = c.y + sn * s + cs * t
            f.fresh[i * 2] = x; f.fresh[i * 2 + 1] = y; mx += x; my += y; ox += f.p[i * 2]; oy += f.p[i * 2 + 1]
        }
        mx /= FaceMesh.POINTS; my /= FaceMesh.POINTS; val dx = mx - ox / FaceMesh.POINTS; val dy = my - oy / FaceMesh.POINTS
        if (faces.any { it !== f && it.live && it.placed && hypot(it.crop.x - mx, it.crop.y - my) < it.crop.size * .2f }) { f.live = false; return }
        val dt = (c.timeNs - f.at) / 1e9f
        if (!f.placed || dt <= 0f || dt > .5f || hypot(dx, dy) > c.size * .4f) { f.fresh.copyInto(f.p); f.vx = 0f; f.vy = 0f }
        else {
            f.vx += (dx / dt - f.vx) * .5f; f.vy += (dy / dt - f.vy) * .5f
            // Le visage entier a bougé de (dx, dy) ; ce qui reste est une mimique, ou du bruit s'il est minuscule.
            for (i in 0 until FaceMesh.POINTS * 2) { val from = f.p[i] + if (i % 2 == 0) dx else dy; val d = f.fresh[i] - from; f.p[i] = from + d * min(1f, .4f + 40 * abs(d) / c.size) }
        }
        val first = !f.placed; f.placed = true; f.at = c.timeNs
        var left = Float.MAX_VALUE; var right = -left; var top = left; var bottom = -left
        for (i in 0 until FaceMesh.POINTS) { left = min(left, f.p[i * 2]); right = max(right, f.p[i * 2]); top = min(top, f.p[i * 2 + 1]); bottom = max(bottom, f.p[i * 2 + 1]) }
        val a = FaceMesh.EYES[0][0]; val b = FaceMesh.EYES[1][0]
        f.crop.set((left + right) / 2, (top + bottom) / 2, max(right - left, bottom - top) * MARGIN, atan2(f.p[b * 2 + 1] - f.p[a * 2 + 1], f.p[b * 2] - f.p[a * 2]))
        skin(f, raw, rgba, side, if (first) 1f else .15f)
    }

    /** Couleur de la peau : six endroits des joues, sans le plus sombre ni le plus clair. */
    private fun skin(f: Face, raw: FloatArray, rgba: ByteArray, side: Int, k: Float) {
        var r = 0f; var g = 0f; var b = 0f; var low = Float.MAX_VALUE; var high = -1f; var lr = 0f; var lg = 0f; var lb = 0f; var hr = 0f; var hg = 0f; var hb = 0f
        for (i in SKIN) {
            patch.fill(0f); val x = raw[i * 3].toInt(); val y = raw[i * 3 + 1].toInt()
            for (q in y - 2..y + 2) for (p in x - 2..x + 2) { val o = (q.coerceIn(0, side - 1) * side + p.coerceIn(0, side - 1)) * 4; for (n in 0..2) patch[n] += (rgba[o + n].toInt() and 255) / (25 * 255f) }
            val l = patch[0] + patch[1] + patch[2]; r += patch[0]; g += patch[1]; b += patch[2]
            if (l < low) { low = l; lr = patch[0]; lg = patch[1]; lb = patch[2] }
            if (l > high) { high = l; hr = patch[0]; hg = patch[1]; hb = patch[2] }
        }
        val n = SKIN.size - 2
        f.tone[0] += ((r - lr - hr) / n - f.tone[0]) * k; f.tone[1] += ((g - lg - hg) / n - f.tone[1]) * k; f.tone[2] += ((b - lb - hb) / n - f.tone[2]) * k
    }

    private fun lead(f: Face, timeNs: Long) = ((timeNs - f.at) / 1e9f).coerceIn(0f, .12f) * .85f

    /**
     * Les visages à l'instant d'une image.
     * @param file image d'un fichier : le fondu d'apparition ne joue qu'entre deux images qui se suivent, jamais sur une photo, une pause ou un saut
     */
    fun read(timeNs: Long, ratio: Float, out: FaceSet, file: Boolean = false) {
        val alone = file && (shown == Long.MIN_VALUE || timeNs - shown !in 1..100_000_000L)
        val dt = if (shown == Long.MIN_VALUE) 0f else ((timeNs - shown) / 1e9f).coerceIn(0f, .1f); shown = timeNs
        out.count = 0
        for (f in faces) {
            if (!f.placed) continue
            // Sans nouvelles depuis trop longtemps, un visage s'efface.
            val on = f.live && timeNs - f.at < LOST_NS
            f.presence = if (alone) (if (on) 1f else 0f) else (f.presence + if (on) dt / .18f else -dt / .22f).coerceIn(0f, 1f)
            if (f.presence <= 0f) { if (!f.live) f.placed = false; continue }
            val n = out.count++; val k = lead(f, timeNs); val o = n * FaceMesh.POINTS * 2
            for (i in 0 until FaceMesh.POINTS) { out.points[o + i * 2] = (f.p[i * 2] + f.vx * k) / ratio; out.points[o + i * 2 + 1] = 1 - f.p[i * 2 + 1] - f.vy * k }
            f.tone.copyInto(out.tone, n * 4); out.tone[n * 4 + 3] = f.presence
        }
    }

    companion object {
        /** Côté des images lues par le modèle, et de celles du repérage. */
        const val MESH_SIDE = 256
        const val SIDE = 128
        const val BOXES = 896
        private const val MARGIN = 1.5f
        private const val SEARCH_NS = 100_000_000L
        private const val OTHERS_NS = 800_000_000L
        private const val LOST_NS = 400_000_000L
        private val SKIN = intArrayOf(50, 280, 101, 330, 205, 425)
        // Deux grilles : 16 × 16 cases de deux, puis 8 × 8 cases de six.
        internal fun anchorX(i: Int) = if (i < 512) ((i / 2) % 16 + .5f) / 16 else (((i - 512) / 6) % 8 + .5f) / 8
        internal fun anchorY(i: Int) = if (i < 512) ((i / 2) / 16 + .5f) / 16 else (((i - 512) / 6) / 8 + .5f) / 8
    }
}
