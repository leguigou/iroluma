package com.iroluma.engine.media

import android.content.Context
import android.graphics.*
import com.iroluma.core.look.PrintFrame
import com.iroluma.core.look.PrintLayout
import java.io.File
import java.io.IOException
import kotlin.math.roundToInt

/** Pose les photos développées sur leur papier. Appels bloquants, hors du fil principal. */
object PrintLab {
    /** Petit côté d'une photo selon le tirage : quatre poses en pleine définition ne tiendraient pas en mémoire. */
    fun side(frame: PrintFrame) = if (frame == PrintFrame.BOOTH) 1200 else 2400

    fun reduce(b: Bitmap, side: Int): Bitmap {
        val k = side.toFloat() / minOf(b.width, b.height)
        return if (k >= 1f) b else Bitmap.createScaledBitmap(b, (b.width * k).roundToInt(), (b.height * k).roundToInt(), true)
    }

    /** @param image rend la photo de chaque emplacement ; elle est libérée aussitôt posée. */
    fun compose(frame: PrintFrame, width: Int, height: Int, image: (Int) -> Bitmap): Bitmap {
        val l = PrintLayout.of(frame, width.toFloat(), height.toFloat())
        val sheet = Bitmap.createBitmap(l.width.roundToInt(), l.height.roundToInt(), Bitmap.Config.ARGB_8888)
        val c = Canvas(sheet).apply { drawColor(PrintLayout.PAPER.toInt()) }
        val smooth = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        val hollow = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = 0x38000000; strokeWidth = minOf(width, height) * .0035f }
        l.cells.forEachIndexed { i, p ->
            val b = image(i); val to = RectF(p.x, p.y, p.x + p.w, p.y + p.h)
            // Une pose prise dans l'autre sens est recadrée au centre, jamais étirée.
            val k = minOf(b.width / p.w, b.height / p.h); val w = p.w * k; val h = p.h * k
            val from = Rect(((b.width - w) / 2).roundToInt(), ((b.height - h) / 2).roundToInt(), ((b.width + w) / 2).roundToInt(), ((b.height + h) / 2).roundToInt())
            c.drawBitmap(b, from, to, smooth); b.recycle()
            c.drawRect(to, hollow)
        }
        return sheet
    }
}

/** Poses de la cabine en attente des suivantes. Gardées sur le téléphone : fermer l'application ne les perd pas. */
class BoothRoll(context: Context) {
    private val dir = File(context.filesDir, "photobooth")
    fun list(): List<File> = dir.listFiles { f -> f.name.endsWith(".jpg") }.orEmpty().sortedBy { it.name }

    fun add(b: Bitmap, takenAt: Long) {
        dir.mkdirs()
        // Écrite à part puis renommée : une pose coupée en plein milieu ne compte pas.
        val part = File(dir, "$takenAt.part")
        if (!part.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 97, it) } || !part.renameTo(File(dir, "$takenAt.jpg"))) { part.delete(); throw IOException("pose non enregistrée") }
    }
    fun removeLast() { list().lastOrNull()?.delete() }
    fun clear() { dir.listFiles()?.forEach { it.delete() } }

    fun sheet(): Bitmap {
        val files = list().take(PrintFrame.BOOTH.shots)
        fun read(f: File) = BitmapFactory.decodeFile(f.path) ?: throw IOException("pose illisible")
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { BitmapFactory.decodeFile(files.first().path, it) }
        return PrintLab.compose(PrintFrame.BOOTH, size.outWidth, size.outHeight) { read(files[it]) }
    }
}
