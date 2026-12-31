package com.iroluma.ui.camera

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iroluma.core.camera.FocusState
import com.iroluma.core.data.AppSettings
import com.iroluma.core.look.Finder
import com.iroluma.core.look.FinderScale
import com.iroluma.ui.AppModel
import com.iroluma.ui.design.*
import com.iroluma.ui.res.*
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.math.min
import kotlin.math.roundToInt

val Finder.title: StringResource
    get() = when (this) {
        Finder.NONE -> Res.string.finder_none
        Finder.REFLEX_82 -> Res.string.finder_reflex_82
        Finder.RANGEFINDER_84 -> Res.string.finder_rangefinder_84
        Finder.REFLEX_76 -> Res.string.finder_reflex_76
        Finder.AUTOFOCUS_94 -> Res.string.finder_autofocus_94
    }

private val Finder.help: StringResource
    get() = when (this) {
        Finder.NONE -> Res.string.finder_none_help
        Finder.REFLEX_82 -> Res.string.finder_reflex_82_help
        Finder.RANGEFINDER_84 -> Res.string.finder_rangefinder_84_help
        Finder.REFLEX_76 -> Res.string.finder_reflex_76_help
        Finder.AUTOFOCUS_94 -> Res.string.finder_autofocus_94_help
    }

/**
 * @param ev lumière au centre de l'image, en valeurs autour d'un gris moyen, ou `null` tant qu'elle n'est pas mesurée
 * @param focal focale équivalente en cours, zoom compris
 * @param focus endroit de la mise au point, en fraction de l'image
 */
data class FinderState(val shutterNs: Long?, val aperture: Float?, val sharp: FocusState, val ev: Float?, val focal: Float?,
    val focus: Offset = Offset(.5f, .5f), /** Le bord gauche porte déjà la réserve de film. */ val gauge: Boolean = false)

/** Collimateur sous le doigt, ou `null`. */
fun pointAt(focus: Offset, size: Size): Int? = size.minDimension.let { m -> FinderScale.point((focus.x - .5f) * size.width / m, (focus.y - .5f) * size.height / m) }

private val INK = Color(0xFF14130F)
private val LIGHT = Color(0xFFF7F4EA)
private val LED = Color(0xFFFF3B22)
private val DIGIT = Color(0xFFB6E36A)

/** Viseur optique dessiné sur l'image. [top] et [bottom] : place déjà prise par les témoins et par la bague de zoom. */
@Composable
fun FinderView(finder: Finder, s: FinderState, modifier: Modifier = Modifier, top: Dp = 0.dp, bottom: Dp = 0.dp, small: Boolean = false) {
    val measurer = rememberTextMeasurer(); val hud = LocalFonts.current.hud; val motion = LocalMotion.current
    val blurred = s.sharp == FocusState.SEARCHING || s.sharp == FocusState.MISSED
    val blur by animateFloatAsState(if (blurred) 1f else 0f, if (motion) tween(220) else snap(), label = "net")
    val needle by animateFloatAsState(s.ev ?: OFF, if (motion) tween(260) else snap(), label = "aiguille")
    val label = listOfNotNull(s.shutterNs?.let { FinderScale.digitalSpeed(it).let { v -> if ('"' in v) v else "1/$v" } }, s.aperture?.let { "f/" + FinderScale.aperture(it) }).joinToString(", ")
    Canvas(modifier.then(if (small) Modifier else Modifier.semantics { contentDescription = label })) {
        val pen = FinderPen(this, measurer, hud, small, top.toPx(), bottom.toPx())
        when (finder) {
            Finder.NONE -> Unit
            Finder.REFLEX_82 -> pen.reflex82(s, blur)
            Finder.RANGEFINDER_84 -> pen.rangefinder(s, blur)
            Finder.REFLEX_76 -> pen.reflex76(blur, needle)
            Finder.AUTOFOCUS_94 -> pen.autofocus(s)
        }
    }
}

/** Aiguille au repos, tout en bas : posemètre éteint. */
private const val OFF = -3f

/** Mesures d'un dépoli de 24 × 36 : le petit côté de l'image vaut 24 mm. */
private class FinderPen(val d: DrawScope, val text: TextMeasurer, val style: TextStyle, val small: Boolean, val top: Float, val bottom: Float) {
    val w = d.size.width; val h = d.size.height; val c = Offset(w / 2, h / 2)
    fun mm(v: Float) = v * min(w, h) / 24f
    fun dp(v: Float) = with(d) { v.dp.toPx() }
    val thin = dp(if (small) .8f else 1.3f)

    /** Trait gravé, lisible sur fond clair comme sur fond sombre. */
    fun line(a: Offset, b: Offset, width: Float = thin, color: Color = INK, halo: Color = LIGHT.copy(alpha = .55f)) { d.drawLine(halo, a, b, width + dp(1.4f)); d.drawLine(color, a, b, width) }
    fun circle(r: Float) { d.drawCircle(LIGHT.copy(alpha = .5f), r, c, style = Stroke(thin + dp(1.3f))); d.drawCircle(INK.copy(alpha = .85f), r, c, style = Stroke(thin)) }

    /** Microprismes : ils scintillent tant que l'image est floue, puis s'effacent. */
    fun prisms(outer: Float, inner: Float, blur: Float) {
        val ring = Path().apply { fillType = PathFillType.EvenOdd; addOval(Rect(c, outer)); if (inner > 0) addOval(Rect(c, inner)) }
        val step = mm(if (small) .75f else .42f); val n = (outer / step).toInt() + 1; val a = .16f + .42f * blur
        d.clipPath(ring) {
            for (i in -n * 2..n * 2) {
                val o = i * step
                drawLine(INK.copy(alpha = a), Offset(c.x + o - outer, c.y - outer), Offset(c.x + o + outer, c.y + outer), thin * .7f)
                drawLine(LIGHT.copy(alpha = a), Offset(c.x + o + outer, c.y - outer), Offset(c.x + o - outer, c.y + outer), thin * .7f)
            }
        }
    }

    /** Chiffres dans une petite fenêtre sombre, comme vus à travers un prisme. */
    fun window(t: String, center: Offset, color: Color = LIGHT, size: Float = 15f) {
        if (small) return
        val m = text.measure(t, style.copy(color = color, fontSize = size.sp, shadow = null)); val bw = m.size.width + dp(12f); val bh = m.size.height + dp(3f)
        val p = Offset(center.x.coerceIn(bw / 2 + dp(6f), w - bw / 2 - dp(6f)), center.y)
        d.drawRoundRect(Color.Black.copy(alpha = .62f), p - Offset(bw / 2, bh / 2), Size(bw, bh), CornerRadius(dp(3f)))
        d.drawText(m, topLeft = p - Offset(m.size.width / 2f, m.size.height / 2f))
    }

    fun led(on: Boolean, color: Color = LED) = if (on) color else color.copy(alpha = .2f)

    fun reflex82(s: FinderState, blur: Float) {
        circle(mm(6f)); prisms(mm(2.5f), mm(1.5f), blur); circle(mm(2.5f)); circle(mm(1.5f))
        // Les deux moitiés du stigmomètre se rejoignent quand la mise au point est faite.
        val r = mm(1.5f); val gap = mm(.55f) * blur
        line(c - Offset(r, 0f), c + Offset(r, 0f))
        if (blur > .02f) { line(c + Offset(-gap, -r * .75f), c + Offset(-gap, 0f)); line(c + Offset(gap, 0f), c + Offset(gap, r * .75f)) }
        s.shutterNs?.let { window(FinderScale.dialSpeed(it), Offset(0f, if (s.gauge) h * .78f else c.y)) }
        s.aperture?.let { window(FinderScale.aperture(it), Offset(c.x, min(top + dp(12f), c.y - mm(6f) - dp(16f)))) }
        val l = s.ev?.let(FinderScale::lights); val x = w - dp(if (small) 7f else 20f); val gy = dp(if (small) 9f else 24f); val k = dp(if (small) 2f else 5f); val sw = dp(if (small) 1.2f else 2.4f)
        if (!small) d.drawRoundRect(Color.Black.copy(alpha = .5f), Offset(x - dp(12f), c.y - gy - dp(14f)), Size(dp(24f), gy * 2 + dp(28f)), CornerRadius(dp(4f)))
        led(l?.over == true).let { col -> d.drawLine(col, Offset(x - k, c.y - gy), Offset(x + k, c.y - gy), sw); d.drawLine(col, Offset(x, c.y - gy - k), Offset(x, c.y - gy + k), sw) }
        d.drawCircle(led(l?.even == true), k, Offset(x, c.y), style = Stroke(sw))
        d.drawLine(led(l?.under == true), Offset(x - k, c.y + gy), Offset(x + k, c.y + gy), sw)
    }

    fun rangefinder(s: FinderState, blur: Float) {
        for ((mm, k) in s.focal?.let(FinderScale::frames).orEmpty()) {
            val fw = w * k; val fh = h * k; val l = min(fw, fh) * .26f; val sw = dp(if (small) 1.2f else 2.2f)
            for (sx in listOf(-1f, 1f)) for (sy in listOf(-1f, 1f)) {
                val p = c + Offset(sx * fw / 2, sy * fh / 2)
                for ((col, ww) in listOf(Color.Black.copy(alpha = .28f) to sw + dp(1.6f), LIGHT.copy(alpha = .92f) to sw)) { d.drawLine(col, p, p - Offset(sx * l, 0f), ww); d.drawLine(col, p, p - Offset(0f, sy * l), ww) }
            }
            if (!small) { val m = text.measure("$mm", style.copy(color = LIGHT, fontSize = 12.sp)); d.drawText(m, topLeft = c + Offset(-fw / 2 + dp(6f), fh / 2 - m.size.height - dp(4f))) }
        }
        // Plage claire du télémètre : deux images qui se superposent une fois la mise au point faite.
        val pw = mm(3.4f); val ph = mm(2.3f); val gap = mm(.7f) * blur
        for (o in if (blur > .02f) listOf(-gap, gap) else listOf(0f)) {
            val p = c + Offset(o - pw / 2, -ph / 2); val a = if (blur > .02f) .15f else .24f
            d.drawRoundRect(Color(0xFFFFF0C4).copy(alpha = a), p, Size(pw, ph), CornerRadius(mm(.25f))); d.drawRoundRect(LIGHT.copy(alpha = .62f), p, Size(pw, ph), CornerRadius(mm(.25f)), style = Stroke(thin))
        }
        val y = h - bottom - dp(if (small) 8f else 10f); val k = dp(if (small) 3.4f else 7f); val gx = dp(if (small) 5f else 12f); val l = s.ev?.let(FinderScale::lights)
        // Une seule flèche : l'exposition s'écarte ; les deux ensemble : elle est juste.
        fun arrow(x: Float, dir: Float, on: Boolean) { val p = Path().apply { moveTo(x - dir * k, y - k); lineTo(x + dir * k, y); lineTo(x - dir * k, y + k); close() }; if (!small) d.drawPath(p, Color.Black.copy(alpha = .4f), style = Stroke(dp(2f))); d.drawPath(p, led(on)) }
        arrow(c.x - gx, 1f, l != null && !l.over); arrow(c.x + gx, -1f, l != null && !l.under)
    }

    fun reflex76(blur: Float, ev: Float) {
        prisms(mm(2.5f), 0f, blur); circle(mm(2.5f))
        // Bande noire coupée au milieu : l'aiguille doit tomber dans la coupure.
        val x = w - dp(if (small) 7f else 17f); val half = min(h * .24f, mm(6.5f)); val notch = mm(.95f); val bw = dp(if (small) 3f else 6f)
        d.drawRoundRect(LIGHT.copy(alpha = .38f), Offset(x - bw / 2 - dp(1f), c.y - half - dp(1f)), Size(bw + dp(2f), half * 2 + dp(2f)), CornerRadius(dp(2f)))
        d.drawRect(INK, Offset(x - bw / 2, c.y - half), Size(bw, half - notch)); d.drawRect(INK, Offset(x - bw / 2, c.y + notch), Size(bw, half - notch))
        if (!small) for ((t, y) in listOf("+" to c.y - half - dp(12f), "−" to c.y + half + dp(12f))) { val m = text.measure(t, style); d.drawText(m, topLeft = Offset(x - m.size.width / 2f, y - m.size.height / 2f)) }
        // Le pivot est hors de l'image, à droite : la pointe décrit un arc.
        val y = c.y - (ev / 3f).coerceIn(-1f, 1f) * half * .94f; val tip = Offset(x - dp(if (small) 11f else 30f), y)
        line(tip, Offset(w, c.y + (y - c.y) * .72f), dp(if (small) 1.2f else 2f))
    }

    fun autofocus(s: FinderState) {
        circle(mm(2.5f))
        val active = pointAt(s.focus, d.size); val b = mm(.62f)
        FinderScale.POINTS.forEachIndexed { i, dx ->
            val p = c + Offset(dx * min(w, h), 0f); val lit = i == active && s.sharp == FocusState.SHARP
            d.drawRect(LIGHT.copy(alpha = .5f), p - Offset(b, b), Size(b * 2, b * 2), style = Stroke(thin + dp(1.3f)))
            d.drawRect(if (lit) LED else INK.copy(alpha = .85f), p - Offset(b, b), Size(b * 2, b * 2), style = Stroke(if (lit) thin * 1.8f else thin))
        }
        // Échelle à droite, un point par tiers de valeur, de −3 à +3.
        val x = w - dp(if (small) 7f else 18f); val step = min(dp(9f), h * .5f / 18f); val r = dp(if (small) .7f else 1.3f)
        d.drawRoundRect(Color.Black.copy(alpha = .62f), Offset(x - dp(if (small) 4f else 12f), c.y - step * 9 - dp(if (small) 3f else 10f)), Size(dp(if (small) 9f else 24f), step * 18 + dp(if (small) 6f else 20f)), CornerRadius(dp(if (small) 2f else 4f)))
        for (i in -9..9) if (i % 3 == 0) d.drawLine(DIGIT, Offset(x + r * (if (i == 0) -1f else 1f), c.y + i * step), Offset(x + r * 5, c.y + i * step), r * 1.5f) else if (!small) d.drawCircle(DIGIT.copy(alpha = .75f), r * .8f, Offset(x + r * 3.6f, c.y + i * step))
        s.ev?.let { val y = c.y - (it * 3).roundToInt().coerceIn(-9, 9) * step; val k = dp(if (small) 2f else 4.5f); d.drawPath(Path().apply { moveTo(x, y); lineTo(x - k * 1.5f, y - k); lineTo(x - k * 1.5f, y + k); close() }, DIGIT) }
        // Bandeau du bas : vitesse, ouverture, puis le témoin rond de mise au point.
        val y = h - bottom - dp(if (small) 7f else 13f); val bw = if (small) w * .56f else dp(156f); val bh = dp(if (small) 7f else 25f)
        d.drawRoundRect(Color.Black.copy(alpha = .68f), Offset(c.x - bw / 2, y - bh / 2), Size(bw, bh), CornerRadius(dp(3f)))
        if (!small) for ((t, at) in listOf(s.shutterNs?.let(FinderScale::digitalSpeed) to .22f, s.aperture?.let(FinderScale::aperture) to .56f)) if (t != null) {
            val m = text.measure(t, style.copy(color = DIGIT, fontSize = 17.sp, shadow = null)); d.drawText(m, topLeft = Offset(c.x - bw / 2 + bw * at - m.size.width / 2f, y - m.size.height / 2f))
        } else for (at in listOf(.2f, .45f)) d.drawLine(DIGIT, Offset(c.x - bw / 2 + bw * at, y), Offset(c.x - bw / 2 + bw * (at + .16f), y), dp(1.6f))
        d.drawCircle(led(s.sharp == FocusState.SHARP, DIGIT), dp(if (small) 1.4f else 4f), Offset(c.x + bw * .36f, y))
    }
}

/** Vitrine des viseurs : chaque carte montre le vrai dessin, le choix se juge sur l'image au-dessus. */
@Composable
fun FindersPanel(model: AppModel, s: AppSettings, tight: Boolean) {
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    val state = rememberLazyListState((s.finder.ordinal - 1).coerceAtLeast(0))
    val sample = remember { FinderState(8_000_000, 1.8f, FocusState.SHARP, 0f, 26f) }
    Column(Modifier.padding(top = 12.dp)) {
        LazyRow(Modifier.weight(1f), state, contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(Finder.entries, key = { it }) { f ->
                val on = f == s.finder; val shape = RoundedCornerShape(7.dp)
                Column(
                    Modifier.width(124.dp).clickable(remember { MutableInteractionSource() }, null, role = Role.RadioButton) { model.click(); model.edit { it.copy(finder = f) } }.semantics(mergeDescendants = true) { selected = on },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.fillMaxWidth().aspectRatio(4f / 3).clip(shape).background(Brush.verticalGradient(listOf(Color(0xFF9DB4BD), Color(0xFFD8CDB2), Color(0xFF7E8468)))).border(1.5.dp, if (on) skin.active else Color.Black.copy(alpha = .6f), shape)) {
                        if (f != Finder.NONE) FinderView(f, sample, Modifier.fillMaxSize(), small = true)
                    }
                    BasicText(stringResource(f.title), Modifier.padding(top = 6.dp), style = fonts.label.copy(color = skin.text), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Box(Modifier.padding(top = 3.dp).fillMaxWidth().height(2.5.dp).background(if (on) skin.active else Color.Transparent))
                }
            }
        }
        // En paysage, le tiroir n'a que la hauteur des cartes.
        if (tight) return@Column
        BasicText(stringResource(s.finder.help), Modifier.fillMaxWidth().padding(horizontal = 16.dp), style = fonts.label.copy(color = skin.text, textAlign = TextAlign.Center), maxLines = 4, overflow = TextOverflow.Ellipsis)
        BasicText(stringResource(Res.string.finder_note), Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 6.dp, bottom = 11.dp), style = fonts.label.copy(color = skin.textMuted, textAlign = TextAlign.Center), maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
