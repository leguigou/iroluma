package com.iroluma.ui.design

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin

/**
 * Molette : une pièce de métal épaisse, posée sur le cuir et vue légèrement de face. Les crans, fins et espacés, sont taillés
 * dans la tranche, perpendiculaires à la face ; ils entament à peine le contour. Sous le doigt, elle s'enfonce et tourne d'un cran.
 */
@Composable
fun DialKey(onClick: () -> Unit, label: String, modifier: Modifier = Modifier, size: Dp = 74.dp, enabled: Boolean = true, content: @Composable BoxScope.() -> Unit) {
    val skin = LocalSkin.current
    val source = remember { MutableInteractionSource() }
    val depth by pressDepth(source)
    Box(
        modifier.size(size).clickable(source, null, enabled, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = label }
            .graphicsLayer { alpha = if (enabled) 1f else .4f }
            .drawWithCache {
                val px = 1.dp.toPx(); val rad = this.size.width / 2 * .93f; val tall = rad * DIAL_HEIGHT
                val c = Offset(this.size.width / 2, this.size.height / 2 - tall / 2)
                val n = 24; val notch = 2 * PI / n
                // Contour presque rond : un creux étroit et peu profond à chaque cran.
                val outline = Path()
                for (k in 0 until n * 12) {
                    val a = notch * k / 12; val dip = max(0.0, cos(a * n)).pow(7) * .017
                    val x = c.x + (rad * (1 - dip) * cos(a)).toFloat(); val y = c.y + (rad * (1 - dip) * sin(a)).toFloat()
                    if (k == 0) outline.moveTo(x, y) else outline.lineTo(x, y)
                }
                outline.close()
                val t = skin.buttonTop; val u = lerp(skin.buttonTop, skin.buttonBottom, .5f); val v = lerp(skin.buttonBottom, Color.Black, .08f)
                val low = lerp(skin.buttonBottom, Color.Black, .5f); val high = lerp(skin.buttonBottom, Color.Black, .18f)
                val side = Brush.horizontalGradient(0f to low, .3f to high, .46f to lerp(high, Color.White, .22f), .66f to high, 1f to low, startX = c.x - rad, endX = c.x + rad)
                val glint = .06f + .18f * t.luminance()
                val shadow = Brush.radialGradient(.74f to Color.Black.copy(alpha = .75f), 1f to Color.Transparent, center = c + Offset(0f, tall * 1.5f), radius = rad * 1.14f)
                val face = Brush.sweepGradient(listOf(u, v, u, t, u, v, u, t, u), c)
                val rim = Brush.verticalGradient(listOf(lerp(t, Color.White, .4f), skin.buttonRim), c.y - rad, c.y + rad)
                onDrawBehind {
                    val h = tall * (1f - .45f * depth); val sunk = tall - h; val turn = depth * 360f / n
                    drawCircle(shadow, rad * 1.14f, c + Offset(0f, tall * 1.5f))
                    // La tranche, puis ses crans verticaux.
                    drawCircle(side, rad * .992f, c + Offset(0f, tall))
                    drawRect(side, Offset(c.x - rad * .992f, c.y + sunk), Size(rad * 1.984f, h))
                    for (k in 0..n) {
                        val a = notch * k + depth * notch; val s = sin(a).toFloat()
                        if (s <= .06f) continue
                        val x = c.x + rad * .985f * cos(a).toFloat(); val y = c.y + rad * .985f * s
                        drawLine(Color.Black.copy(alpha = .38f), Offset(x, y + sunk), Offset(x, y + tall), px * (.4f + .5f * s))
                        drawLine(Color.White.copy(alpha = glint * s), Offset(x + px * .9f, y + sunk), Offset(x + px * .9f, y + tall), px * .5f)
                    }
                    translate(0f, sunk) {
                        rotate(turn, c) { drawPath(outline, face); drawPath(outline, rim, style = Stroke(px * .8f)) }
                        // Chanfrein, puis fins sillons du métal tourné.
                        drawCircle(Color.Black.copy(alpha = .16f), rad * .9f, c, style = Stroke(px * .9f))
                        drawCircle(Color.White.copy(alpha = .35f), rad * .9f - px, c, style = Stroke(px * .7f))
                        for (k in 1..6) drawCircle(Color.Black.copy(alpha = .045f), rad * .86f * k / 7f, c, style = Stroke(px * .7f))
                        if (depth > 0f) drawCircle(Color.Black.copy(alpha = .12f * depth), rad * .96f, c)
                    }
                }
            },
    ) {
        // Le symbole est gravé sur la face : il suit sa hauteur.
        Box(Modifier.matchParentSize().graphicsLayer { val tall = this.size.width / 2 * .93f * DIAL_HEIGHT; translationY = tall * (.45f * depth - .5f) }, Alignment.Center, content = content)
    }
}

/**
 * Molette Fn des réglages rapides : couronne crantée, face tournée, rainure orange. Elle tourne de cinq crans à l'ouverture et revient
 * à la fermeture ([rememberFnTurn], gardé par l'appelant car le tiroir la recouvre entre-temps). La lumière vient toujours du haut : ombres et arêtes restent en place quand la molette tourne.
 */
@Composable
fun FnDial(turned: State<Float>?, onClick: () -> Unit, label: String, modifier: Modifier = Modifier, size: Dp = 50.dp) {
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    val source = remember { MutableInteractionSource() }
    val depth by pressDepth(source)
    val bright = skin.buttonTop.luminance() > .3f
    Box(
        modifier.size(size).clickable(source, null, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = label }
            .drawWithCache {
                val px = 1.dp.toPx(); val rad = this.size.width / 2 * .95f; val tall = rad * FN_HEIGHT
                val c = Offset(this.size.width / 2, this.size.height / 2 - tall / 2); val n = FN_TEETH; val tooth = 2 * PI / n; val face = rad * .8f
                val t = skin.buttonTop; val v = lerp(skin.buttonBottom, Color.Black, .08f); val u = lerp(t, skin.buttonBottom, .5f)
                val low = lerp(skin.buttonBottom, Color.Black, .55f); val high = lerp(skin.buttonBottom, Color.Black, .15f)
                val glint = if (bright) .5f else .22f
                // Contour denté, et la même couronne vue en creux.
                val crown = Path(); val cuts = Path(); val lit = Path()
                for (k in 0 until n * 10) {
                    val a = tooth * k / 10; val r = rad * (1 - max(0.0, cos(a * n) - .25) * .06)
                    val x = c.x + (r * cos(a)).toFloat(); val y = c.y + (r * sin(a)).toFloat(); if (k == 0) crown.moveTo(x, y) else crown.lineTo(x, y)
                }
                crown.close()
                fun ray(p: Path, a: Double, from: Float, to: Float) { p.moveTo(c.x + rad * from * cos(a).toFloat(), c.y + rad * from * sin(a).toFloat()); p.lineTo(c.x + rad * to * cos(a).toFloat(), c.y + rad * to * sin(a).toFloat()) }
                for (k in 0 until n) { ray(cuts, tooth * k, .86f, .955f); ray(lit, tooth * k + .045, .86f, .97f) }
                val shadow = Brush.radialGradient(.72f to Color.Black.copy(alpha = .6f), 1f to Color.Transparent, center = c + Offset(0f, tall * 1.5f), radius = rad * 1.16f)
                val side = Brush.horizontalGradient(0f to low, .28f to high, .45f to lerp(high, Color.White, .28f), .66f to high, 1f to low, startX = c.x - rad, endX = c.x + rad)
                val ring = Brush.sweepGradient(listOf(u, v, u, t, u, v, u, t, u), c)
                val disc = Brush.sweepGradient(listOf(u, t, u, v, u, t, u, v, u), c)
                val lip = Brush.verticalGradient(listOf(lerp(skin.buttonBottom, Color.Black, .4f), lerp(t, Color.White, .3f)), c.y - face, c.y + face)
                // La rainure : largeur, longueur et place sur un rayon de la face.
                val gw = rad * .135f; val gl = rad * .36f; val at = Offset(c.x - gw / 2, c.y - face * .9f); val round = CornerRadius(gw / 2)
                val fond = Path().apply { addRoundRect(RoundRect(Rect(at, Size(gw, gl)), round)) }
                onDrawBehind {
                    val turn = turned?.value ?: 0f
                    val sunk = tall * .45f * depth; val h = tall - sunk
                    drawCircle(shadow, rad * 1.16f, c + Offset(0f, tall * 1.5f))
                    drawCircle(side, rad * .99f, c + Offset(0f, tall)); drawRect(side, Offset(c.x - rad * .99f, c.y + sunk), Size(rad * 1.98f, h))
                    val rest = turn % (360f / n); val slip = rest * PI / 180
                    for (k in 0..n / 2) {
                        val a = tooth * k + slip; val s = sin(a).toFloat(); if (s <= .05f) continue
                        val x = c.x + rad * .985f * cos(a).toFloat(); val y = c.y + rad * .985f * s
                        drawLine(Color.Black.copy(alpha = .5f), Offset(x, y + sunk), Offset(x, y + tall), px * (.35f + .6f * s))
                    }
                    translate(0f, sunk) {
                        // Un cran vaut l'autre : il suffit de tourner du reste, et les reflets ne bougent pas.
                        rotate(rest, c) {
                            drawPath(crown, ring); drawPath(crown, skin.buttonRim, alpha = .8f, style = Stroke(px * .5f))
                            drawPath(cuts, Color.Black.copy(alpha = .5f), style = Stroke(rad * .062f, cap = StrokeCap.Round)); drawPath(lit, Color.White.copy(alpha = glint), style = Stroke(px * .45f))
                        }
                        drawCircle(lip, face * 1.04f, c); drawCircle(disc, face, c)
                        for (k in 1..7) drawCircle(Color.Black.copy(alpha = .05f), face * k / 8f, c, style = Stroke(px * .4f))
                        // Gravure : arête basse éclairée, paroi dans l'ombre, puis l'émail au fond, plus bas que la face.
                        translate(px * .2f, px * .75f) { rotate(turn, c) { drawPath(fond, Color.White.copy(alpha = if (bright) .95f else .34f), style = Stroke(px * .7f)) } }
                        rotate(turn, c) { drawPath(fond, Color(0xFF2A1206)); drawPath(fond, Color.Black.copy(alpha = if (bright) .55f else .8f), style = Stroke(px * .55f)) }
                        // Le fond ne dépasse jamais de la rainure ; l'ombre de la paroi haute le couvre en partie.
                        rotate(turn, c) {
                            clipPath(fond) {
                                rotate(-turn, c) {
                                    translate(px * .15f, px * .75f) { rotate(turn, c) { drawPath(fond, Color(0xFFB04A06)) } }
                                    translate(px * .3f, px * 1.35f) { rotate(turn, c) { drawPath(fond, FN_ORANGE) } }
                                }
                            }
                        }
                        if (depth > 0f) drawCircle(Color.Black.copy(alpha = .12f * depth), rad * .96f, c)
                    }
                }
            },
    ) {
        // Les lettres restent droites, gravées elles aussi : l'arête du bas prend la lumière.
        val cut = with(LocalDensity.current) { Shadow(if (bright) Color.White.copy(alpha = .85f) else Color.Black.copy(alpha = .9f), Offset(0f, (if (bright) .8.dp else (-.8).dp).toPx()), 0f) }
        BasicText(
            "Fn", Modifier.align(Alignment.Center).graphicsLayer { val tall = this.size.height * .1f; translationY = (size / 2).toPx() * (.15f - FN_HEIGHT / 2) + tall * .4f * depth },
            style = fonts.value.copy(color = skin.buttonInk, fontSize = with(LocalDensity.current) { (size * .31f).toSp() }, shadow = cut), maxLines = 1, softWrap = false,
        )
    }
}

@Composable
fun rememberFnTurn(on: Boolean): State<Float> = animateFloatAsState(if (on) FN_TURN else 0f, if (LocalMotion.current) spring(dampingRatio = .5f, stiffness = 260f) else snap(), label = "fn")

private const val FN_TEETH = 40

/** Cinq crans : la couronne retombe exactement sur elle-même. */
private const val FN_TURN = 45f

private const val FN_HEIGHT = .15f

private val FN_ORANGE = Color(0xFFF27A12)

/** Épaisseur de la molette, en part de son rayon. */
private const val DIAL_HEIGHT = .17f
