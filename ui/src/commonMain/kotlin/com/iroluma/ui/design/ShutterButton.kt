package com.iroluma.ui.design

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Déclencheur : couronne moletée, gorge, bouton laqué. Le carré blanc n'apparaît que pendant l'enregistrement. */
@Composable
fun ShutterButton(recording: Boolean, paused: Boolean, busy: Boolean, label: String, onClick: () -> Unit, onPress: () -> Unit, onRelease: (Long) -> Unit, modifier: Modifier = Modifier, size: Dp = 122.dp, photo: Boolean = false) {
    val skin = LocalSkin.current
    val sh = skin.theme.shutter
    val source = remember { MutableInteractionSource() }
    val depth by pressDepth(source)
    val dot by animateFloatAsState(if (recording && !paused) 1f else 0f, spring(stiffness = 500f), label = "dot")
    val bars by animateFloatAsState(if (paused) 1f else 0f, spring(stiffness = 500f), label = "bars")
    val press by rememberUpdatedState(onPress); val release by rememberUpdatedState(onRelease); val locked by rememberUpdatedState(busy)
    // Rouge pour filmer ; en photo, la touche est en acier poli, comme sur un boîtier.
    val steel by animateFloatAsState(if (photo) 1f else 0f, tween(180), label = "steel")
    Box(
        modifier.size(size)
            // Le geste distingue l'appui long ; les lecteurs d'écran passent par une action simple.
            .semantics { contentDescription = label; role = Role.Button; if (busy) disabled(); onClick { if (!busy) onClick(); !busy } }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(); down.consume()
                    if (locked) return@awaitEachGesture
                    val at = PressInteraction.Press(down.position); source.tryEmit(at)
                    var end = down.uptimeMillis
                    press()
                    // Un doigt qui glisse hors de la touche filme encore : seul son lever compte.
                    try { do { val e = awaitPointerEvent(); e.changes.forEach { it.consume() }; end = e.changes.first().uptimeMillis } while (e.changes.any { it.pressed }) }
                    finally { source.tryEmit(PressInteraction.Release(at)); release(end - down.uptimeMillis) }
                }
            }
            .drawWithCache {
                val c = Offset(this.size.width / 2, this.size.height / 2)
                val rad = this.size.width / 2 * .955f
                val light = hex(sh.crownLight); val dark = hex(sh.crownDark); val mid = lerp(light, dark, .5f)
                val red = lerp(hex(sh.lacquer), Color(0xFFC9C7C2), steel); val deep = lerp(hex(sh.lacquerDark), Color(0xFF55534F), steel); val hi = lerp(hex(sh.highlight), Color.White, steel)
                val px = 1.dp.toPx()
                val conic = Brush.sweepGradient(0f to mid, .10f to dark, .25f to mid, .36f to light, .5f to mid, .62f to light, .75f to light, .84f to mid, .92f to light, 1f to mid, center = c)
                val shadow = Brush.radialGradient(.74f to Color.Black.copy(alpha = .85f), 1f to Color.Transparent, center = c + Offset(0f, rad * .07f), radius = rad * 1.13f)
                // Crans périphériques : une arête claire, un creux sombre, éclairés par le haut.
                val lit = Path(); val cut = Path()
                val n = sh.knurls
                for (i in 0 until n) {
                    val a = 2 * PI * i / n; val b = a + PI / n * .9
                    cut.moveTo(c.x + (rad * .885f) * cos(a).toFloat(), c.y + (rad * .885f) * sin(a).toFloat()); cut.lineTo(c.x + rad * cos(a).toFloat(), c.y + rad * sin(a).toFloat())
                    lit.moveTo(c.x + (rad * .89f) * cos(b).toFloat(), c.y + (rad * .89f) * sin(b).toFloat()); lit.lineTo(c.x + (rad * .985f) * cos(b).toFloat(), c.y + (rad * .985f) * sin(b).toFloat())
                }
                val step = (2 * PI * rad / n).toFloat()
                val bevel = Brush.verticalGradient(listOf(dark, mid, light), c.y - rad * .88f, c.y + rad * .88f)
                val bevelIn = Brush.verticalGradient(listOf(light, mid, dark), c.y - rad * .84f, c.y + rad * .84f)
                val well = Brush.verticalGradient(listOf(Color.Black, Color(0xFF2A0304)), c.y - rad * .8f, c.y + rad * .8f)
                onDrawBehind {
                    drawCircle(shadow, rad * 1.13f, c + Offset(0f, rad * .07f))
                    drawCircle(conic, rad, c)
                    drawPath(cut, Color.Black.copy(alpha = .62f), style = Stroke(step * .42f))
                    drawPath(lit, Color.White.copy(alpha = .38f), style = Stroke(step * .26f))
                    drawCircle(dark.copy(alpha = .8f), rad, c, style = Stroke(px * .8f))
                    drawCircle(bevel, rad * .885f, c); drawCircle(bevelIn, rad * .855f, c)
                    drawCircle(well, rad * .81f, c)
                    val b = rad * (.775f - .02f * depth); val k = depth
                    val bc = c + Offset(0f, k * px * 1.5f)
                    drawCircle(Brush.radialGradient(0f to lerp(red, hi, .16f), .5f to red, .86f to lerp(red, deep, .55f), 1f to deep, center = bc + Offset(-b * .12f, -b * .22f), radius = b * 1.24f), b, bc)
                    // Reflet de softbox : ménisque supérieur, puis fine lumière rasante en bas.
                    val disc = Path().apply { addOval(Rect(bc, b * .94f)) }
                    val cutout = Path().apply { addOval(Rect(bc + Offset(0f, b * .42f), b * 1.16f)) }
                    val crescent = Path().apply { op(disc, cutout, PathOperation.Difference) }
                    drawPath(crescent, Brush.verticalGradient(listOf(Color.White.copy(alpha = .50f * (1 - .4f * k)), Color.White.copy(alpha = .03f)), bc.y - b * .94f, bc.y - b * .5f))
                    drawArc(Brush.horizontalGradient(listOf(Color.Transparent, hi.copy(alpha = .55f), Color.Transparent), bc.x - b * .7f, bc.x + b * .7f), 35f, 110f, false,
                        bc - Offset(b * .93f, b * .93f), Size(b * 1.86f, b * 1.86f), style = Stroke(px * 1.4f, cap = StrokeCap.Round))
                    drawCircle(Color.Black.copy(alpha = .5f), b, bc, style = Stroke(px))
                    // Voyant allumé pendant la prise, deux barres quand elle est suspendue.
                    if (dot > 0f) {
                        val s = rad * .17f * (.6f + .4f * dot)
                        drawCircle(Brush.radialGradient(listOf(Color(0xFFFF5A3C).copy(alpha = .75f * dot), Color.Transparent), bc, s * 3.2f), s * 3.2f, bc)
                        drawCircle(Color(0xFFFFF6EC).copy(alpha = dot), s * 1.45f, bc); drawCircle(Color(0xFFFF2A1C).copy(alpha = dot), s * 1.12f, bc)
                    }
                    if (bars > 0f) for (side in listOf(-1f, 1f)) {
                        val h = rad * .5f * (.6f + .4f * bars); val w = h * .3f; val o = bc + Offset(side * h * .3f - w / 2, -h / 2)
                        drawRoundRect(Color.Black.copy(alpha = .35f * bars), o + Offset(0f, px * 1.5f), Size(w, h), CornerRadius(w * .22f))
                        drawRoundRect(Color(0xFFFFF6EC).copy(alpha = bars), o, Size(w, h), CornerRadius(w * .22f))
                    }
                }
            },
    )
}

/** Déclencheur en réduction, pour les échantillons : mêmes couleurs, sans les crans, invisibles à cette taille. */
@Composable
fun ShutterCrown(modifier: Modifier = Modifier) {
    val sh = LocalSkin.current.theme.shutter
    Box(modifier.drawWithCache {
        val r = size.minDimension / 2; val light = hex(sh.crownLight); val dark = hex(sh.crownDark); val mid = lerp(light, dark, .5f)
        val crown = Brush.sweepGradient(listOf(mid, dark, mid, light, mid, light, mid))
        val red = Brush.verticalGradient(listOf(lerp(hex(sh.lacquer), hex(sh.highlight), .3f), hex(sh.lacquer), hex(sh.lacquerDark)), size.height / 2 - r * .72f, size.height / 2 + r * .72f)
        onDrawBehind {
            drawCircle(Brush.radialGradient(.8f to Color.Black.copy(alpha = .6f), 1f to Color.Transparent, center = center + Offset(0f, r * .08f), radius = r), r, center + Offset(0f, r * .08f))
            drawCircle(crown, r * .92f); drawCircle(Color.Black, r * .75f); drawCircle(red, r * .7f)
        }
    })
}
