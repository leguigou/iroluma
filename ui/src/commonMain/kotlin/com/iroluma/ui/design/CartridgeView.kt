package com.iroluma.ui.design

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.iroluma.core.look.FilmProfile

private val steel = listOf(0f to Color(0xFF4C4B4A), .10f to Color(0xFFB9B8B6), .26f to Color(0xFFF7F6F4), .42f to Color(0xFFA6A5A3), .62f to Color(0xFF6B6A69), .80f to Color(0xFFD5D4D2), .93f to Color(0xFF7E7D7C), 1f to Color(0xFF353433)).toTypedArray()

/** Cartouche dessinée à partir du profil JSON : 35 mm, chargeur ciné ou cassette. Aucune marque existante. */
@Composable
fun CartridgeView(profile: FilmProfile, modifier: Modifier = Modifier, title: String = profile.name, width: Dp = 92.dp) {
    val fonts = LocalFonts.current
    val measurer = rememberTextMeasurer(); val load = LocalSeasonArt.current; val name = profile.cartridge.art?.get("")
    val art by produceState<ImageBitmap?>(null, name) { value = name?.let { load(it, 512) } }
    Canvas(modifier.size(width, width * 1.52f)) { cartridge(profile, title, fonts, measurer, art) }
}

/** Dessine la cartouche dans toute la zone courante (rapport 1 : 1,52). */
fun DrawScope.cartridge(profile: FilmProfile, title: String, fonts: Fonts, measurer: TextMeasurer, art: ImageBitmap? = null) {
    val c = profile.cartridge
    if (art != null && !c.label) return whole(art)
    val base = hex(c.base); val ink = hex(c.ink); val stripes = c.stripes.map(::hex)
    when (c.kind) {
        "TAPE" -> tape(base, ink, stripes, profile, title, fonts, measurer)
        "CINE" -> cine(base, ink, stripes, profile, title, fonts, measurer)
        else -> can(base, ink, stripes, profile, title, fonts, measurer, art)
    }
}

/** Cartouche peinte d'avance : entière, posée sur la même ligne que les autres. */
private fun DrawScope.whole(art: ImageBitmap) {
    val k = minOf(size.width / art.width, size.height * .985f / art.height); val w = art.width * k; val h = art.height * k
    drawImage(art, dstOffset = IntOffset(((size.width - w) / 2).toInt(), (size.height * .985f - h).toInt()), dstSize = IntSize(w.toInt(), h.toInt()), filterQuality = FilterQuality.Medium)
}

/** Impression de l'étiquette d'une cartouche 35 mm. */
private fun DrawScope.print(ink: Color, stripes: List<Color>, p: FilmProfile, title: String, f: Fonts, m: TextMeasurer, lx: Float, ly: Float, lw: Float, lh: Float) {
    val w = size.width; val h = size.height
    drawRect(ink.copy(alpha = .9f), Offset(lx, ly + lh * .045f), Size(lw, h * .008f))
    stripes.forEachIndexed { i, s -> drawRect(s, Offset(lx, ly + lh * (.80f + i * .075f)), Size(lw, lh * .042f)) }
    drawRect(ink.copy(alpha = .9f), Offset(lx, ly + lh * .765f), Size(lw, h * .008f))
    val brand = fitted(m, "IROLUMA", f.engraved.copy(color = ink, fontWeight = FontWeight.SemiBold), lw * .62f, h * .075f)
    centred(brand, w / 2, ly + lh * .085f)
    val script = fitted(m, title, TextStyle(fontFamily = f.script, color = ink), lw * .86f, h * .235f)
    rotate(-7f, Offset(w / 2, ly + lh * .42f)) { centred(script, w / 2, ly + lh * .43f - script.size.height / 2f) }
    if (p.speed.isNotEmpty()) centred(fitted(m, p.speed, f.value.copy(color = ink), lw * .6f, h * .125f), w / 2, ly + lh * .555f)
}

private fun DrawScope.fitted(m: TextMeasurer, text: String, style: TextStyle, target: Float, maxPx: Float): TextLayoutResult {
    val probe = m.measure(text, style.copy(fontSize = maxPx.toSp()), overflow = TextOverflow.Visible, softWrap = false, maxLines = 1)
    val k = minOf(1f, target / probe.size.width)
    return if (k >= 1f) probe else m.measure(text, style.copy(fontSize = (maxPx * k).toSp()), overflow = TextOverflow.Visible, softWrap = false, maxLines = 1)
}

private fun DrawScope.centred(t: TextLayoutResult, cx: Float, y: Float) = drawText(t, topLeft = Offset(cx - t.size.width / 2f, y))

private fun DrawScope.contact(y: Float) = drawOval(
    Brush.radialGradient(listOf(Color.Black.copy(alpha = .7f), Color.Transparent), Offset(size.width / 2, y), size.width * .55f),
    Offset(-size.width * .05f, y - size.height * .035f), Size(size.width * 1.1f, size.height * .07f),
)

/** Ombre et lumière d'un cylindre posées sur l'étiquette. */
private fun cylinder(w: Float) = Brush.horizontalGradient(
    0f to Color.Black.copy(alpha = .55f), .12f to Color.Black.copy(alpha = .08f), .27f to Color.White.copy(alpha = .30f), .40f to Color.Transparent,
    .72f to Color.Black.copy(alpha = .14f), 1f to Color.Black.copy(alpha = .62f), endX = w,
)

private fun DrawScope.can(base: Color, ink: Color, stripes: List<Color>, p: FilmProfile, title: String, f: Fonts, m: TextMeasurer, art: ImageBitmap?) {
    val w = size.width; val h = size.height
    contact(h * .985f)
    val metal = Brush.horizontalGradient(*steel, endX = w)
    // Axe
    val knobW = w * .34f; val kx = (w - knobW) / 2
    drawRoundRect(Brush.horizontalGradient(listOf(Color(0xFF0C0C0C), Color(0xFF4A4A4A), Color(0xFF101010)), kx, kx + knobW), Offset(kx, 0f), Size(knobW, h * .14f), CornerRadius(w * .03f))
    drawLine(Color.White.copy(alpha = .3f), Offset(kx + w * .03f, h * .012f), Offset(kx + knobW - w * .03f, h * .012f), h * .006f)
    // Flasque supérieure, sertie
    drawRoundRect(metal, Offset(0f, h * .088f), Size(w, h * .075f), CornerRadius(w * .035f))
    for (i in 1 until 46) { val x = w * i / 46; drawLine(Color.Black.copy(alpha = .22f), Offset(x, h * .108f), Offset(x, h * .155f), w * .006f) }
    drawLine(Color.White.copy(alpha = .65f), Offset(w * .03f, h * .095f), Offset(w * .97f, h * .095f), h * .007f)
    // Étiquette
    val lx = w * .035f; val lw = w * .93f; val ly = h * .16f; val lh = h * .74f
    drawRect(base, Offset(lx, ly), Size(lw, lh))
    if (art != null) drawImage(art, dstOffset = IntOffset(lx.toInt(), ly.toInt()), dstSize = IntSize(lw.toInt() + 1, lh.toInt() + 1), filterQuality = FilterQuality.Medium)
    else print(ink, stripes, p, title, f, m, lx, ly, lw, lh)
    drawRect(cylinder(w), Offset(lx, ly), Size(lw, lh))
    drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = .5f), Color.Transparent), ly, ly + lh * .05f), Offset(lx, ly), Size(lw, lh * .05f))
    // Flasque inférieure
    drawRoundRect(metal, Offset(0f, h * .895f), Size(w, h * .085f), CornerRadius(w * .035f))
    drawLine(Color.White.copy(alpha = .6f), Offset(w * .03f, h * .904f), Offset(w * .97f, h * .904f), h * .007f)
    drawLine(Color.Black.copy(alpha = .6f), Offset(w * .03f, h * .976f), Offset(w * .97f, h * .976f), h * .008f)
}

private fun DrawScope.cine(base: Color, ink: Color, stripes: List<Color>, p: FilmProfile, title: String, f: Fonts, m: TextMeasurer) {
    val w = size.width; val h = size.height
    contact(h * .985f)
    val top = h * .10f; val bh = h * .87f
    val plastic = Brush.linearGradient(listOf(Color(0xFF4B4B4C), Color(0xFF1B1B1C), Color(0xFF0D0D0E)), Offset(0f, top), Offset(w, h))
    drawRoundRect(plastic, Offset(0f, top), Size(w, bh), CornerRadius(w * .13f))
    drawRoundRect(Color.White.copy(alpha = .28f), Offset(w * .008f, top + w * .008f), Size(w * .984f, bh - w * .016f), CornerRadius(w * .125f), style = Stroke(w * .012f))
    // Fenêtre et film visibles sur la tranche
    drawRect(Color(0xFF2A1A12), Offset(w * .78f, top - h * .045f), Size(w * .13f, h * .055f)); drawRect(Color.White.copy(alpha = .2f), Offset(w * .80f, top - h * .045f), Size(w * .02f, h * .05f))
    val lx = w * .075f; val lw = w * .85f; val ly = top + bh * .07f; val lh = bh * .86f
    drawRoundRect(base, Offset(lx, ly), Size(lw, lh), CornerRadius(w * .07f))
    stripes.forEachIndexed { i, s -> drawRect(s, Offset(lx, ly + lh * (.70f + i * .085f)), Size(lw, lh * .06f)) }
    centred(fitted(m, "IROLUMA", f.engraved.copy(color = ink), lw * .6f, h * .07f), w / 2, ly + lh * .07f)
    val script = fitted(m, title, TextStyle(fontFamily = f.script, color = ink), lw * .84f, h * .23f)
    rotate(-7f, Offset(w / 2, ly + lh * .36f)) { centred(script, w / 2, ly + lh * .36f - script.size.height / 2f) }
    if (p.speed.isNotEmpty()) centred(fitted(m, p.speed, f.value.copy(color = ink), lw * .5f, h * .13f), w / 2, ly + lh * .48f)
    drawRoundRect(Brush.linearGradient(listOf(Color.White.copy(alpha = .24f), Color.Transparent, Color.Black.copy(alpha = .28f)), Offset(lx, ly), Offset(lx + lw, ly + lh)), Offset(lx, ly), Size(lw, lh), CornerRadius(w * .07f))
}

private fun DrawScope.tape(base: Color, ink: Color, stripes: List<Color>, p: FilmProfile, title: String, f: Fonts, m: TextMeasurer) {
    val w = size.width; val h = size.height
    contact(h * .985f)
    val top = h * .10f; val bh = h * .87f
    drawRoundRect(Brush.linearGradient(listOf(lerp(base, Color.White, .28f), base, lerp(base, Color.Black, .55f)), Offset(0f, top), Offset(w, h)), Offset(0f, top), Size(w, bh), CornerRadius(w * .06f))
    drawRoundRect(Color.White.copy(alpha = .3f), Offset(w * .008f, top + w * .008f), Size(w * .984f, bh - w * .016f), CornerRadius(w * .055f), style = Stroke(w * .012f))
    for (i in 0..5) drawLine(Color.Black.copy(alpha = .4f), Offset(w * .1f, top + bh * (.035f + i * .014f)), Offset(w * .9f, top + bh * (.035f + i * .014f)), h * .004f)
    // Fenêtre et bobines
    val wy = top + bh * .60f; val wh = bh * .30f
    drawRoundRect(Color(0xFF0A0A0B), Offset(w * .09f, wy), Size(w * .82f, wh), CornerRadius(w * .04f))
    clipRect(w * .09f, wy, w * .91f, wy + wh) {
        for ((cx, r) in listOf(w * .30f to w * .23f, w * .71f to w * .15f)) {
            val cc = Offset(cx, wy + wh / 2)
            drawCircle(Color(0xFF33241B), r, cc); drawCircle(Color(0xFF5B4434), r, cc, style = Stroke(w * .006f))
            drawCircle(Color(0xFFE9E7E2), w * .085f, cc); drawCircle(Color(0xFF0A0A0B), w * .05f, cc)
            for (k in 0..5) rotate(k * 60f, cc) { drawRect(Color(0xFFE9E7E2), Offset(cc.x - w * .008f, cc.y - w * .055f), Size(w * .016f, w * .022f)) }
        }
        drawRect(Brush.linearGradient(listOf(Color.White.copy(alpha = .22f), Color.Transparent), Offset(w * .09f, wy), Offset(w * .6f, wy + wh)), Offset(w * .09f, wy), Size(w * .82f, wh))
    }
    // Étiquette papier
    val ly = top + bh * .15f; val lh = bh * .40f
    drawRoundRect(Color(0xFFF1EDE3), Offset(w * .07f, ly), Size(w * .86f, lh), CornerRadius(w * .025f))
    stripes.forEachIndexed { i, s -> drawRect(s, Offset(w * .07f, ly + lh * (.80f + i * .09f)), Size(w * .86f, lh * .06f)) }
    val paper = Color(0xFF17191C)
    centred(fitted(m, title, TextStyle(fontFamily = f.script, color = paper), w * .72f, h * .17f), w / 2, ly + lh * .02f)
    if (p.speed.isNotEmpty()) centred(fitted(m, p.speed, f.value.copy(color = paper), w * .5f, h * .095f), w / 2, ly + lh * .47f)
}

/** Lit le dessin d'une pellicule du moment ; rien tant que la plateforme n'en a pas. */
val LocalSeasonArt = staticCompositionLocalOf<suspend (String, Int) -> ImageBitmap?> { { _, _ -> null } }
