package com.iroluma.ui.design

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin

/** Plaque métallique : texture, reflet oblique, arête claire en haut et sombre en bas. */
fun Modifier.metalPlate(skin: Skin, radius: Dp = 14.dp): Modifier = drawWithCache {
    val r = CornerRadius(radius.toPx())
    val sheen = skin.theme.metal.sheen
    val glow = Brush.linearGradient(
        0f to Color.White.copy(alpha = 0.10f * sheen), 0.45f to Color.Transparent,
        0.74f to Color.White.copy(alpha = 0.42f * sheen), 1f to Color.Black.copy(alpha = 0.10f * sheen),
        start = Offset.Zero, end = Offset(size.width, size.height * 0.35f),
    )
    val fall = Brush.verticalGradient(0f to Color.White.copy(alpha = 0.14f * sheen), 0.3f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.14f))
    // Chrome : ciel clair, horizon sombre, sol qui remonte. Assez discret pour que les gravures restent lisibles.
    val mirror = if (skin.theme.metal.polished) Brush.verticalGradient(
        0f to Color.White.copy(alpha = .55f), .22f to Color.White.copy(alpha = .12f), .455f to Color.Black.copy(alpha = .13f), .47f to Color.Black.copy(alpha = .24f),
        .50f to Color.White.copy(alpha = .42f), .72f to Color.White.copy(alpha = .06f), 1f to Color.Black.copy(alpha = .16f),
    ) else null
    val px = 1.dp.toPx()
    val edge = Brush.verticalGradient(0f to skin.edgeLight, 0.12f to skin.edgeLight.copy(alpha = 0.25f), 0.85f to skin.edgeDark.copy(alpha = 0.4f), 1f to skin.edgeDark)
    onDrawBehind {
        drawRoundRect(skin.metal, cornerRadius = r)
        mirror?.let { drawRoundRect(it, cornerRadius = r) }
        drawRoundRect(glow, cornerRadius = r)
        drawRoundRect(fall, cornerRadius = r)
        drawRoundRect(edge, Offset(px / 2, px / 2), Size(size.width - px, size.height - px), r, style = Stroke(px))
    }
}

/** Cuir : texture et ombre portée par la plaque métallique qui le surplombe. [stitchAt] : hauteur de la couture, si le boîtier en a une. */
fun Modifier.leather(skin: Skin, stitchAt: Dp? = null): Modifier = drawWithCache {
    val shade = Brush.verticalGradient(
        0f to Color.Black.copy(alpha = skin.shadow), 0.07f to Color.Black.copy(alpha = 0.12f), 0.3f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.28f),
    )
    val thread = skin.stitch?.takeIf { stitchAt != null }
    val y = stitchAt?.toPx() ?: 0f; val w = 1.7.dp.toPx(); val on = 6.5.dp.toPx(); val gap = 3.5.dp.toPx()
    onDrawBehind {
        drawRect(skin.leather); drawRect(shade)
        if (thread != null) {
            // Le fil tire le cuir : sillon sombre, points bombés, lumière sur leur arête haute.
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .38f), Color.Transparent), y - w * 2.4f, y + w * 2.4f), Offset(0f, y - w * 2.4f), Size(size.width, w * 4.8f))
            var x = -on / 2
            while (x < size.width) {
                drawLine(Color.Black.copy(alpha = .5f), Offset(x, y + w * .75f), Offset(x + on, y + w * .75f), w, StrokeCap.Round)
                drawLine(thread, Offset(x, y), Offset(x + on, y), w, StrokeCap.Round)
                drawLine(Color.White.copy(alpha = .35f), Offset(x + w * .4f, y - w * .28f), Offset(x + on - w * .4f, y - w * .28f), w * .32f, StrokeCap.Round)
                x += on + gap + w
            }
        }
    }
}

/** Gorge gravée séparant deux rangées ou deux commandes. */
fun Modifier.groove(skin: Skin, vertical: Boolean): Modifier = drawWithCache {
    val w = 1.dp.toPx()
    onDrawBehind {
        val dark = skin.edgeDark.copy(alpha = 0.75f); val light = skin.edgeLight.copy(alpha = 0.55f)
        if (vertical) {
            drawLine(dark, Offset(size.width / 2, 0f), Offset(size.width / 2, size.height), w)
            drawLine(light, Offset(size.width / 2 + w, 0f), Offset(size.width / 2 + w, size.height), w)
        } else {
            drawLine(dark, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), w)
            drawLine(light, Offset(0f, size.height / 2 + w), Offset(size.width, size.height / 2 + w), w)
        }
    }
}

/** Alvéole sombre d'un tiroir. */
fun Modifier.cell(skin: Skin, active: Boolean = false, radius: Dp = 9.dp): Modifier = drawWithCache {
    val r = CornerRadius(radius.toPx()); val px = 1.dp.toPx()
    val fill = Brush.verticalGradient(listOf(lerp(skin.cell, Color.White, 0.05f), skin.cell, lerp(skin.cell, Color.Black, 0.22f)))
    val rim = Brush.verticalGradient(listOf(lerp(skin.cellEdge, Color.White, 0.22f), skin.cellEdge, lerp(skin.cellEdge, Color.Black, 0.5f)))
    val warm = Brush.radialGradient(listOf(skin.active.copy(alpha = 0.05f), skin.active.copy(alpha = 0.26f)), Offset(size.width / 2, size.height / 2), size.maxDimension * 0.62f)
    onDrawBehind {
        drawRoundRect(Color.Black.copy(alpha = 0.5f), Offset(0f, px * 1.5f), size, r)
        drawRoundRect(fill, cornerRadius = r)
        if (active) {
            drawRoundRect(warm, cornerRadius = r)
            drawRoundRect(skin.active, Offset(px * .75f, px * .75f), Size(size.width - px * 1.5f, size.height - px * 1.5f), r, style = Stroke(px * 1.5f))
        } else drawRoundRect(rim, Offset(px / 2, px / 2), Size(size.width - px, size.height - px), r, style = Stroke(px))
    }
}

@Composable
fun pressDepth(source: MutableInteractionSource): State<Float> {
    val pressed by source.collectIsPressedAsState()
    // Enfoncement immédiat, retour amorti par le ressort.
    return animateFloatAsState(if (pressed) 1f else 0f, if (pressed) snap() else spring(dampingRatio = 0.55f, stiffness = 700f), label = "press")
}

/** Touche physique du boîtier (Q, fermeture). Zone tactile d'au moins 48 dp. */
@Composable
fun PhysicalKey(
    onClick: () -> Unit, label: String, modifier: Modifier = Modifier,
    size: Dp = 46.dp, enabled: Boolean = true, content: @Composable BoxScope.() -> Unit,
) {
    val skin = LocalSkin.current
    val source = remember { MutableInteractionSource() }
    val depth by pressDepth(source)
    val shape = RoundedCornerShape(size * skin.theme.button.corner)
    Box(
        modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .clickable(source, null, enabled, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(size).drawWithCache {
                val px = 1.dp.toPx()
                val outline = shape.createOutline(this.size, layoutDirection, this)
                val plain = Brush.verticalGradient(listOf(skin.buttonTop, skin.buttonBottom))
                val rim = Brush.verticalGradient(listOf(lerp(skin.buttonTop, Color.White, .6f), skin.buttonRim))
                val drop = Brush.radialGradient(listOf(Color.Black.copy(alpha = skin.shadow * .95f), Color.Transparent), Offset(this.size.width / 2, this.size.height * .58f), this.size.width * .66f)
                onDrawBehind {
                    val d = depth
                    drawRect(drop, Offset(-this.size.width * .2f, -this.size.height * .1f), Size(this.size.width * 1.4f, this.size.height * 1.45f), alpha = 1f - d * .6f)
                    drawOutline(outline, skin.buttonRim)
                    val inset = px * (1.2f + d * .8f)
                    drawContext.transform.inset(inset, inset, inset, inset)
                    val inner = shape.createOutline(this.size, layoutDirection, this)
                    drawOutline(inner, plain)
                    if (skin.theme.button.brushed) drawOutline(inner, skin.metal, alpha = .35f)
                    drawOutline(inner, rim, style = Stroke(px * 1.2f))
                    if (d > 0f) drawOutline(inner, Color.Black.copy(alpha = .16f * d))
                    drawContext.transform.inset(-inset, -inset, -inset, -inset)
                }
            }.graphicsLayer { val s = 1f - depth * .04f; scaleX = s; scaleY = s; alpha = if (enabled) 1f else .4f },
            contentAlignment = Alignment.Center, content = content,
        )
    }
}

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

/** Vis de façade. */
@Composable
fun Screw(modifier: Modifier = Modifier) {
    val skin = LocalSkin.current
    Box(modifier.size(13.dp).drawWithCache {
        val r = size.width / 2
        onDrawBehind {
            drawCircle(Color.Black.copy(alpha = .45f), r, center + Offset(0f, r * .1f))
            drawCircle(Brush.linearGradient(listOf(skin.edgeDark, skin.edgeLight)), r * .92f)
            drawCircle(Brush.linearGradient(listOf(skin.buttonTop, skin.buttonBottom)), r * .74f)
            rotate(28f) {
                drawLine(Color.Black.copy(alpha = .75f), center - Offset(r * .55f, 0f), center + Offset(r * .55f, 0f), r * .24f)
                drawLine(Color.Black.copy(alpha = .75f), center - Offset(0f, r * .55f), center + Offset(0f, r * .55f), r * .24f)
            }
        }
    })
}

/** Voyant de sélection des listes : anneau vide ou coché. */
@Composable
fun SelectMark(selected: Boolean, modifier: Modifier = Modifier) {
    val skin = LocalSkin.current
    Box(modifier.size(28.dp).drawWithCache {
        val w = 2.2.dp.toPx()
        onDrawBehind { drawCircle(if (selected) skin.active else skin.textMuted, size.width / 2 - w, style = Stroke(if (selected) w * 1.3f else w * .8f)) }
    }, contentAlignment = Alignment.Center) { if (selected) GlyphIcon(Glyph.CHECK, skin.active, size = 18.dp) }
}
