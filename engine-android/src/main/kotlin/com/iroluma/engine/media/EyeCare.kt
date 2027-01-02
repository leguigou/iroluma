package com.iroluma.engine.media

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.RectF
import android.media.FaceDetector
import android.util.Log
import com.iroluma.core.render.UnderEyes
import kotlin.math.max
import kotlin.math.min

/**
 * Cernes adoucis sur une photo prise ou développée avec un objectif beauté. Les visages sont repérés par Android, sur le téléphone et sans
 * réseau ; leur place ne sert qu'à cette photo et n'est écrite nulle part. Pas de visage trouvé : la photo se développe comme avant.
 */
object EyeCare {
    /** Milieu des yeux et écart entre eux, en pixels de la photo. */
    class Face(val x: Float, val y: Float, val gap: Float)
    /** Morceau corrigé, à poser en ([x], [y]). L'image d'origine n'est jamais modifiée. */
    class Patch(val x: Int, val y: Int, val image: Bitmap)

    private const val SIDE = 960
    private const val FACES = 6
    /** Part du lissage de l'objectif : une correction entière ferait un masque. */
    private const val SHARE = .75f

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

    /** @param skin lissage de peau de l'objectif, de 0 à 1 */
    fun patches(source: Bitmap, skin: Float, faces: List<Face> = faces(source)): List<Patch> = faces.mapNotNull { f ->
        val x = max(0, (f.x - f.gap * UnderEyes.SIDE).toInt()); val y = max(0, (f.y - f.gap * UnderEyes.ABOVE).toInt())
        val w = min(source.width, (f.x + f.gap * UnderEyes.SIDE).toInt()) - x; val h = min(source.height, (f.y + f.gap * UnderEyes.BELOW).toInt()) - y
        if (w < 2 || h < 2) return@mapNotNull null
        val px = IntArray(w * h); source.getPixels(px, 0, w, x, y, w, h)
        if (UnderEyes.soften(px, w, h, f.x - x, f.y - y, f.gap, skin * SHARE)) Patch(x, y, Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)) else null
    }
}
