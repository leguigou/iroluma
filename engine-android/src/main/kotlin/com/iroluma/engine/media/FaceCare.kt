package com.iroluma.engine.media

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.Rect
import android.graphics.RectF
import android.media.FaceDetector
import android.util.Log
import com.iroluma.core.render.Portrait
import kotlin.math.max
import kotlin.math.min

/**
 * Visages embellis sur une photo prise ou développée avec un objectif beauté. Ils sont repérés par Android, sur le téléphone et sans
 * réseau ; leur place ne sert qu'à cette photo et n'est écrite nulle part. Pas de visage trouvé : la photo se développe comme avant.
 */
object FaceCare {
    /** Milieu des yeux et écart entre eux, en pixels de la photo. */
    class Face(val x: Float, val y: Float, val gap: Float)
    /** Morceau corrigé, à poser en ([x], [y]). L'image d'origine n'est jamais modifiée. */
    class Patch(val x: Int, val y: Int, val image: Bitmap)

    private const val SIDE = 960
    private const val FACES = 6
    private const val ROWS = 64

    fun faces(source: Bitmap): List<Face> = try {
        val k = min(1f, SIDE / max(source.width, source.height).toFloat())
        // Le repérage d'Android demande du 565 et une largeur paire.
        val w = (source.width * k).toInt() and 1.inv(); val h = (source.height * k).toInt()
        if (w < 2 || h < 2) emptyList() else {
            val small = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565)
            Canvas(small).drawBitmap(source, null, RectF(0f, 0f, w.toFloat(), h.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG))
            val found = arrayOfNulls<FaceDetector.Face>(FACES); FaceDetector(w, h, FACES).findFaces(small, found); small.recycle()
            val sx = source.width / w.toFloat(); val sy = source.height / h.toFloat()
            found.filterNotNull().filter { it.confidence() >= FaceDetector.Face.CONFIDENCE_THRESHOLD }.map { f -> val p = PointF().also(f::getMidPoint); Face(p.x * sx, p.y * sy, f.eyesDistance() * sx) }
        }
    } catch (e: Exception) { Log.w("IrolumaPhoto", "Repérage des visages", e); emptyList() }

    /** @param care teint, cernes, regard et dents ; @param makeup lèvres, joues et lumière. De 0 à 1. */
    fun patches(source: Bitmap, care: Float, makeup: Float, faces: List<Face> = faces(source)): List<Patch> {
        val done = ArrayList<Patch>()
        for (f in faces) {
            val x = max(0, (f.x - f.gap * Portrait.SIDE).toInt()); val y = max(0, (f.y - f.gap * Portrait.ABOVE).toInt())
            val w = min(source.width, (f.x + f.gap * Portrait.SIDE).toInt()) - x; val h = min(source.height, (f.y + f.gap * Portrait.BELOW).toInt()) - y
            if (w < 2 || h < 2) continue
            val before = done.toList()
            fun read(at: Int, rows: Int, into: IntArray) {
                source.getPixels(into, 0, w, x, y + at, w, rows)
                // Deux visages joue contre joue : le second part du premier déjà corrigé.
                for (p in before) { val r = Rect(x, y + at, x + w, y + at + rows); if (r.intersect(p.x, p.y, p.x + p.image.width, p.y + p.image.height)) p.image.getPixels(into, (r.top - y - at) * w + r.left - x, w, r.left - p.x, r.top - p.y, r.width(), r.height()) }
            }
            val portrait = Portrait.plan(w, h, f.x - x, f.y - y, f.gap, care, makeup, ::read) ?: continue
            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val px = IntArray(w * ROWS)
            for (at in 0 until h step ROWS) { val rows = min(ROWS, h - at); read(at, rows, px); portrait.apply(px, w, at, rows); out.setPixels(px, 0, w, 0, at, w, rows) }
            done += Patch(x, y, out)
        }
        return done
    }
}
