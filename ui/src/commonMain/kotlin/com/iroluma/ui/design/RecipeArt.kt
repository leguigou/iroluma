package com.iroluma.ui.design

import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.text.*
import androidx.compose.ui.unit.*
import com.iroluma.core.data.QrMatrix
import com.iroluma.core.look.*
import com.iroluma.core.model.Logo

/** Contenu d'une fiche, déjà traduit. */
class RecipeSheet(
    val name: String, val film: FilmProfile, val lens: LensProfile, val lensLabel: String,
    val rows: List<Pair<String, String>>, val qr: QrMatrix, val title: String, val scan: String, val site: String,
)

/**
 * Images à partager, dessinées en 1080 × 1350 (4:5, plein format sur Instagram, accepté par Pinterest).
 * Les tailles de texte sont en pixels de l'image : le rendu ne dépend ni de l'écran ni du réglage de police.
 */
class RecipeArt(resolver: androidx.compose.ui.text.font.FontFamily.Resolver, private val fonts: Fonts, private val skin: Skin) {
    private val m = TextMeasurer(resolver, Density(1f), LayoutDirection.Ltr, 0)

    private fun render(h: Int, block: DrawScope.() -> Unit): ImageBitmap = ImageBitmap(W, h).also {
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(it), Size(W.toFloat(), h.toFloat()), block)
    }

    /** Une ligne, réduite si besoin pour tenir dans [max]. */
    private fun line(text: String, style: TextStyle, px: Float, max: Float): TextLayoutResult {
        fun at(s: Float) = m.measure(text, style.copy(fontSize = s.sp, lineHeight = TextUnit.Unspecified), softWrap = false, maxLines = 1)
        val t = at(px); return if (t.size.width <= max) t else at(px * max / t.size.width)
    }
    private fun DrawScope.put(t: TextLayoutResult, x: Float, y: Float, color: Color, align: Float = 0f) = drawText(t, color, Offset(x - t.size.width * align, y))

    private fun DrawScope.logo(x: Float, y: Float, width: Float, ink: Color) = translate(x, y) {
        scale(width / Logo.WIDTH, Offset.Zero) { drawPath(LogoPaths.letters, ink); drawPath(LogoPaths.sun, Vermilion) }
    }

    /** Modules pleins sur papier clair, avec la marge de quatre modules exigée par la norme. */
    private fun DrawScope.qr(q: QrMatrix, x: Float, y: Float, side: Float) {
        drawRoundRect(Color(0xFFFFFCF5), Offset(x, y), Size(side, side), CornerRadius(side * .03f))
        val cell = side / (q.size + 8)
        for (j in 0 until q.size) {
            var i = 0
            while (i < q.size) {
                if (!q[i, j]) { i++; continue }
                val from = i; while (i < q.size && q[i, j]) i++
                drawRect(QR_INK, Offset(x + (from + 4) * cell, y + (j + 4) * cell), Size((i - from) * cell + .4f, cell + .4f))
            }
        }
    }

    private fun DrawScope.leatherAndPaper() {
        drawRect(skin.leather)
        drawRect(Brush.radialGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .5f)), center, size.maxDimension * .72f))
        val p = Offset(48f, 48f); val s = Size(size.width - 96f, size.height - 96f); val r = CornerRadius(30f)
        for (i in 5 downTo 1) drawRoundRect(Color.Black.copy(alpha = .09f), p + Offset(-i * 2f, i * 4f), Size(s.width + i * 4f, s.height), r)
        drawRoundRect(Brush.verticalGradient(listOf(Color(0xFFF7EEDC), PAPER, Color(0xFFE9DBC0))), p, s, r)
        drawRoundRect(INK.copy(alpha = .55f), p + Offset(16f, 16f), Size(s.width - 32f, s.height - 32f), CornerRadius(18f), style = Stroke(2.5f))
    }

    /** Fiche technique complète, comme la notice glissée dans une boîte de film. */
    fun card(c: RecipeSheet): ImageBitmap = render(H) {
        leatherAndPaper()
        val l = 104f; val r = W - 104f
        logo(l, 112f, 300f, INK)
        put(line(c.title.uppercase(), fonts.engraved.copy(letterSpacing = 5.sp), 28f, 420f), r, 114f, INK.copy(alpha = .75f), 1f)
        stripes(c.film, l, 178f, r - l)
        val name = line(c.name, fonts.title.copy(fontFamily = fonts.script), 132f, r - l)
        put(name, W / 2f, 286f - name.size.height / 2f, Vermilion, .5f)
        // Pellicule et objectif, côte à côte.
        val top = 392f
        inset(l + 78f, top, W - (l + 78f + 190f), H - (top + 289f)) { cartridge(c.film, c.film.name, fonts, m) }
        inset(r - 78f - 240f, top + 22f, W - (r - 78f), H - (top + 262f)) { lens(c.lens) }
        put(line(c.film.fullName, fonts.title, 38f, 400f), l + 173f, top + 300f, INK, .5f)
        put(line(c.lensLabel, fonts.title, 38f, 400f), r - 198f, top + 300f, INK, .5f)
        // Valeurs, avec points de conduite.
        val gap = 56f; val half = (r - l - gap) / 2; val rows = (c.rows.size + 1) / 2
        val step = if (rows <= 4) 50f else 200f / rows
        c.rows.forEachIndexed { i, (k, v) ->
            val x = l + (i % 2) * (half + gap); val y = 768f + (i / 2) * step
            val vt = line(v, fonts.value, minOf(34f, step * .72f), half * .5f); val kt = line(k, fonts.body, minOf(31f, step * .66f), half - vt.size.width - 24f)
            put(kt, x, y, INK.copy(alpha = .82f)); put(vt, x + half, y - 2f, INK, 1f)
            var d = x + kt.size.width + 12f; val base = y + kt.size.height * .74f
            while (d < x + half - vt.size.width - 10f) { drawCircle(INK.copy(alpha = .4f), 1.7f, Offset(d, base)); d += 10f }
        }
        drawLine(INK.copy(alpha = .4f), Offset(l, 984f), Offset(r, 984f), 2f)
        val q = 252f
        qr(c.qr, r - q, 1004f, q)
        val t = m.measure(c.scan, fonts.body.copy(fontSize = 33.sp, lineHeight = 43.sp), constraints = Constraints(maxWidth = (r - l - q - 44f).toInt()), maxLines = 4)
        put(t, l, 1024f, INK)
        put(line(c.site, fonts.engraved, 30f, r - l - q - 44f), l, 1212f, Vermilion)
    }

    private fun DrawScope.stripes(film: FilmProfile, x: Float, y: Float, w: Float) {
        val cs = film.cartridge.stripes.map(::hex).ifEmpty { listOf(Vermilion) }
        cs.forEachIndexed { i, c -> drawRect(c, Offset(x, y + i * 9f), Size(w, 7f)) }
    }

    /** Photo développée avec la recette, et de quoi la reprendre. */
    fun poster(c: RecipeSheet, photo: ImageBitmap): ImageBitmap = render(H) {
        drawImage(photo, dstSize = IntSize(W, H), filterQuality = FilterQuality.High)
        drawRect(Brush.verticalGradient(0f to Color.Black.copy(alpha = .38f), .16f to Color.Transparent, .66f to Color.Transparent, 1f to Color.Black.copy(alpha = .72f)))
        logo(64f, 64f, 270f, Color(0xFFFBF8F1))
        val q = 236f; val x = W - 60f - q; val y = H - 60f - q
        qr(c.qr, x, y, q)
        val name = line(c.name, fonts.title.copy(fontFamily = fonts.script), 124f, x - 64f - 36f)
        put(line(c.film.fullName + "  ·  " + c.lensLabel, fonts.title, 38f, x - 64f - 36f), 64f, H - 112f, Color.White)
        put(name, 64f, H - 134f - name.size.height, Color(0xFFFBF8F1))
    }

    /** Le QR Code seul, en grand, pour l'imprimer ou l'afficher. */
    fun code(c: RecipeSheet): ImageBitmap = render(H) {
        leatherAndPaper()
        val name = line(c.name, fonts.title.copy(fontFamily = fonts.script), 118f, W - 220f)
        put(name, W / 2f, 190f - name.size.height / 2f, Vermilion, .5f)
        qr(c.qr, 170f, 284f, 740f)
        put(line(c.film.fullName + "  ·  " + c.lensLabel, fonts.title, 40f, W - 220f), W / 2f, 1064f, INK, .5f)
        logo(W / 2f - 170f, 1176f, 340f, INK)
    }

    companion object {
        const val W = 1080; const val H = 1350
        private val INK = Color(0xFF2B1A10); private val PAPER = Color(0xFFF2E7D1); private val QR_INK = Color(0xFF17100B)
    }
}
