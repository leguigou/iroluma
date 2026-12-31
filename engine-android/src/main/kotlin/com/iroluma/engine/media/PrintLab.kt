package com.iroluma.engine.media

import android.content.Context
import android.graphics.*
import com.iroluma.core.look.DateOrder
import com.iroluma.core.look.FilmCard
import com.iroluma.core.look.Print
import com.iroluma.core.look.PrintFrame
import com.iroluma.core.look.PrintLayout
import com.iroluma.core.render.GrayImage
import com.iroluma.core.render.StereoMatch
import com.iroluma.engine.gl.FilmRenderer
import com.iroluma.engine.gl.OsdPainter
import java.io.File
import java.io.IOException
import kotlin.math.roundToInt

/** Réunit les photos développées : sur leur papier, ou l'une dans l'autre. Appels bloquants, hors du fil principal. */
object PrintLab {
    /** Petit côté d'une photo selon le tirage : plusieurs poses en pleine définition ne tiendraient pas en mémoire. */
    fun side(print: Print) = print.card?.side ?: when (print.frame) {
        PrintFrame.BOOTH -> 1200; PrintFrame.MEMORY -> 1100; PrintFrame.PASSPORT -> 1000; PrintFrame.HALF -> 1600; PrintFrame.STEREO, PrintFrame.DOUBLE -> 2000; else -> 2400
    }

    fun reduce(b: Bitmap, side: Int): Bitmap {
        val k = side.toFloat() / minOf(b.width, b.height)
        return if (k >= 1f) b else Bitmap.createScaledBitmap(b, (b.width * k).roundToInt(), (b.height * k).roundToInt(), true)
    }

    private fun smooth() = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

    /** Partie centrale de [b] aux proportions demandées : une pose prise dans l'autre sens est recadrée, jamais étirée. */
    private fun middle(b: Bitmap, w: Float, h: Float): Rect {
        val k = minOf(b.width / w, b.height / h); val cw = w * k; val ch = h * k
        return Rect(((b.width - cw) / 2).roundToInt(), ((b.height - ch) / 2).roundToInt(), ((b.width + cw) / 2).roundToInt(), ((b.height + ch) / 2).roundToInt())
    }

    /**
     * @param taken heure de chaque pose, pour les feuilles qui la portent
     * @param image rend la photo de chaque emplacement ; elle est libérée aussitôt posée.
     */
    fun compose(frame: PrintFrame, width: Int, height: Int, taken: List<Long> = emptyList(), order: DateOrder = DateOrder.YMD, image: (Int) -> Bitmap): Bitmap {
        require(frame != PrintFrame.CARD) { "une carte se tire avec card()" }
        if (frame == PrintFrame.STEREO) return anaglyph(image(0), image(1))
        if (frame == PrintFrame.DOUBLE) return melt(image(0), image(1))
        val l = PrintLayout.of(frame, width.toFloat(), height.toFloat())
        val sheet = Bitmap.createBitmap(l.width.roundToInt(), l.height.roundToInt(), Bitmap.Config.ARGB_8888)
        val c = Canvas(sheet).apply { drawColor(l.paper.toInt()) }
        val smooth = smooth()
        val hollow = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = 0x38000000; strokeWidth = minOf(width, height) * .0035f }
        l.cells.forEachIndexed { i, p ->
            // Une seule pose peut remplir toute la planche.
            val b = image(i % frame.shots); val to = RectF(p.x, p.y, p.x + p.w, p.y + p.h)
            c.drawBitmap(b, middle(b, p.w, p.h), to, smooth)
            if (frame.gathered || i == l.cells.lastIndex) b.recycle()
            if (l.light) c.drawRect(to, hollow)
        }
        val u = minOf(width, height) / 1000f; c.scale(u, u)
        OsdPainter().draw(c, l.marks + if (frame == PrintFrame.MEMORY) l.dates(taken.map(FilmRenderer::clock), order) else emptyList())
        return sheet
    }

    /**
     * Carte illustrée. Les photos remplissent leurs emplacements, puis le dessin se pose dessus ou dessous.
     * @param art dessin de la carte ; absent ou illisible, la prise échoue plutôt que de rendre une carte nue
     */
    fun card(card: FilmCard, art: Bitmap?, image: (Int) -> Bitmap): Bitmap {
        val k = card.scale; val l = PrintLayout.of(card)
        val sheet = Bitmap.createBitmap((l.width * k).roundToInt(), (l.height * k).roundToInt(), Bitmap.Config.ARGB_8888)
        val whole = Rect(0, 0, sheet.width, sheet.height); val smooth = smooth()
        val c = Canvas(sheet).apply { drawColor(l.paper.toInt()) }
        if (!card.above && art != null) c.drawBitmap(art, null, whole, smooth)
        for (n in 0 until card.shots) {
            val b = image(n)
            l.cells.forEachIndexed { i, p ->
                if (i % card.shots != n) return@forEachIndexed
                val to = RectF(p.x * k, p.y * k, (p.x + p.w) * k, (p.y + p.h) * k)
                // Un arrondi se peint avec la photo comme encre : découper le tirage laisserait des bords en escalier.
                val from = middle(b, p.w, p.h)
                if (p.r <= 0f) c.drawBitmap(b, from, to, smooth) else {
                    val ink = smooth().apply { shader = BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(Matrix().apply { setRectToRect(RectF(from), to, Matrix.ScaleToFit.FILL) }) } }
                    c.drawRoundRect(to, p.r * k, p.r * k, ink)
                }
            }
            b.recycle()
        }
        if (card.above && art != null) c.drawBitmap(art, null, whole, smooth)
        return sheet
    }

    /** Dessin d'une pellicule du moment, gardé sur le téléphone. */
    fun art(context: Context, name: String): Bitmap = BitmapFactory.decodeFile(File(artFolder(context), name).path) ?: throw IOException("dessin absent : $name")
    /** Dossier des dessins et de la liste reçus du site. */
    fun artFolder(context: Context) = File(context.filesDir, "seasons")

    /** Le tirage demandé, quel qu'il soit. */
    fun print(context: Context, print: Print, width: Int, height: Int, taken: List<Long> = emptyList(), order: DateOrder = DateOrder.YMD, image: (Int) -> Bitmap): Bitmap {
        val card = print.card ?: return compose(print.frame, width, height, taken, order, image)
        val art = card.art?.get("")?.let { art(context, it) }
        return try { card(card, art, image) } finally { art?.recycle() }
    }

    /** Deux poses sur la même vue : la lumière s'ajoute, les ombres de l'une laissent voir l'autre. Même calcul que le viseur. */
    private fun melt(a: Bitmap, b: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(b.width, b.height, Bitmap.Config.ARGB_8888); val to = Rect(0, 0, b.width, b.height)
        val k = PrintFrame.DOUBLE_LIGHT; val paint = smooth().apply { colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setScale(k, k, k, 1f) }) }
        Canvas(out).apply {
            drawBitmap(b, null, to, paint)
            paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN); drawBitmap(a, middle(a, b.width.toFloat(), b.height.toFloat()), to, paint)
        }
        a.recycle(); b.recycle()
        return out
    }

    /** Vue de l'œil gauche en rouge, vue de l'œil droit en cyan, une fois calées l'une sur l'autre. */
    private fun anaglyph(left: Bitmap, right: Bitmap): Bitmap {
        val w = right.width; val h = right.height; val sw = StereoMatch.SIDE; val sh = (sw * h / w / 4) * 4
        val base = middle(left, w.toFloat(), h.toFloat())
        val match = StereoMatch.crop(gray(left, base, sw, sh), gray(right, Rect(0, 0, w, h), sw, sh))
        fun window(r: Rect, x: Float, y: Float) = Rect((r.left + x * r.width()).roundToInt(), (r.top + y * r.height()).roundToInt(), (r.left + (x + match.w) * r.width()).roundToInt(), (r.top + (y + match.h) * r.height()).roundToInt())
        val out = Bitmap.createBitmap((w * match.w).roundToInt(), (h * match.h).roundToInt(), Bitmap.Config.ARGB_8888); val to = Rect(0, 0, out.width, out.height)
        // Le rouge vient de la luminosité, pas du rouge de la scène : un objet rouge ne clignote pas d'un œil à l'autre.
        val red = ColorMatrix(floatArrayOf(.299f, .587f, .114f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 1f, 0f))
        val cyan = ColorMatrix().apply { setScale(0f, 1f, 1f, 1f) }
        val paint = smooth()
        Canvas(out).apply {
            paint.colorFilter = ColorMatrixColorFilter(cyan); drawBitmap(right, window(Rect(0, 0, w, h), match.rightX, match.rightY), to, paint)
            paint.colorFilter = ColorMatrixColorFilter(red); paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD); drawBitmap(left, window(base, match.leftX, match.leftY), to, paint)
        }
        left.recycle(); right.recycle()
        return out
    }

    private fun gray(b: Bitmap, from: Rect, w: Int, h: Int): GrayImage {
        // Réduite par moitiés : d'un seul coup, la plupart des points seraient ignorés et le calage hésiterait.
        var small = Bitmap.createBitmap(b, from.left, from.top, from.width(), from.height())
        while (small.width >= w * 2) small = Bitmap.createScaledBitmap(small, maxOf(w, small.width / 2), maxOf(h, small.height / 2), true)
        small = Bitmap.createScaledBitmap(small, w, h, true)
        val px = IntArray(w * h); small.getPixels(px, 0, w, 0, 0, w, h)
        return GrayImage(w, h, FloatArray(px.size) { (.299f * Color.red(px[it]) + .587f * Color.green(px[it]) + .114f * Color.blue(px[it])) / 255f })
    }
}

/** Poses d'une pellicule en attente des suivantes. Gardées sur le téléphone : fermer l'application ne les perd pas. */
class PoseRoll(private val context: Context, private val print: Print) {
    constructor(context: Context, frame: PrintFrame) : this(context, Print(frame))
    // La cabine photo garde le dossier qu'elle avait quand elle était seule.
    private val dir = if (print.frame == PrintFrame.BOOTH) File(context.filesDir, "photobooth") else File(File(context.filesDir, "poses"), print.id)
    fun list(): List<File> = dir.listFiles { f -> f.name.endsWith(".jpg") }.orEmpty().sortedBy { it.name }
    val full get() = list().size >= print.shots

    fun add(b: Bitmap, takenAt: Long) {
        dir.mkdirs()
        // Écrite à part puis renommée : une pose coupée en plein milieu ne compte pas.
        val part = File(dir, "$takenAt.part")
        if (!part.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 97, it) } || !part.renameTo(File(dir, "$takenAt.jpg"))) { part.delete(); throw IOException("pose non enregistrée") }
    }
    fun removeLast() { list().lastOrNull()?.delete() }
    fun clear() { dir.listFiles()?.forEach { it.delete() } }

    fun sheet(order: DateOrder): Bitmap {
        val files = list().take(print.shots)
        fun read(f: File) = BitmapFactory.decodeFile(f.path) ?: throw IOException("pose illisible")
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { BitmapFactory.decodeFile(files.first().path, it) }
        return PrintLab.print(context, print, size.outWidth, size.outHeight, files.map { it.nameWithoutExtension.toLongOrNull() ?: it.lastModified() }, order) { read(files[it]) }
    }
}
