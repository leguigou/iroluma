package com.iroluma.ui.design

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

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

/** Appui sans effet d'encre : l'appareil répond par le son, la vibration ou l'enfoncement. */
@Composable
fun Modifier.tap(role: Role? = null, enabled: Boolean = true, onClick: () -> Unit) = clickable(remember { MutableInteractionSource() }, null, enabled, role = role, onClick = onClick)
