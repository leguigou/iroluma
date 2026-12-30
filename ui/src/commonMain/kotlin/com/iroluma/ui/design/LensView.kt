package com.iroluma.ui.design

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.iroluma.core.look.LensProfile

/** Objectif vu de face, dessiné à partir de son profil : bague moletée, filet gravé, verre traité. */
@Composable
fun LensView(lens: LensProfile, modifier: Modifier = Modifier, size: Dp = 86.dp) {
    Canvas(modifier.size(size)) { lens(lens) }
}

/** Dessine l'objectif au centre de la zone courante. */
fun DrawScope.lens(lens: LensProfile) {
    val body = hex(lens.barrel.body); val ring = hex(lens.barrel.ring); val coat = hex(lens.barrel.coating)
    val r = size.minDimension / 2 * .95f; val c = center
    drawCircle(Brush.radialGradient(listOf(Color.Black.copy(alpha = .75f), Color.Transparent), c + Offset(0f, r * .1f), r * 1.08f), r * 1.08f, c + Offset(0f, r * .1f))
    fun metal(base: Color) = Brush.sweepGradient(
        0f to base, .12f to lerp(base, Color.Black, .45f), .25f to base, .38f to lerp(base, Color.White, .45f), .5f to base,
        .62f to lerp(base, Color.Black, .35f), .75f to lerp(base, Color.White, .55f), .88f to lerp(base, Color.White, .15f), 1f to base, center = c,
    )
    drawCircle(metal(body), r, c)
    for (i in 0 until 60) rotate(i * 6f, c) {
        drawLine(Color.Black.copy(alpha = .55f), Offset(c.x, c.y - r), Offset(c.x, c.y - r * .89f), r * .035f)
        drawLine(Color.White.copy(alpha = .22f), Offset(c.x + r * .035f, c.y - r), Offset(c.x + r * .035f, c.y - r * .89f), r * .018f)
    }
    drawCircle(metal(lerp(body, Color.Black, .25f)), r * .87f, c)
    drawCircle(ring, r * .80f, c, style = Stroke(r * .045f))
    // Gravures autour du verre : de simples traits, aucune inscription de marque.
    for (i in 0 until 40) if (i % 10 !in 7..9) rotate(i * 9f, c) {
        drawLine(ring.copy(alpha = .85f), Offset(c.x, c.y - r * .72f), Offset(c.x, c.y - r * if (i % 5 == 0) .63f else .67f), r * .018f)
    }
    drawCircle(Color(0xFF050506), r * .59f, c)
    scale(if (lens.barrel.oval) .62f else 1f, 1f, c) {
        drawCircle(Brush.radialGradient(listOf(Color(0xFF060608), lerp(coat, Color.Black, .72f), lerp(coat, Color.Black, .3f), Color(0xFF08080A)), c, r * .54f), r * .53f, c)
        drawCircle(Brush.radialGradient(listOf(Color(0xFF010101), Color(0xFF0A0A0C)), c, r * .2f), r * .19f, c)
        drawOval(Brush.linearGradient(listOf(Color.White.copy(alpha = .62f), coat.copy(alpha = .05f)), c + Offset(-r * .34f, -r * .42f), c + Offset(r * .1f, 0f)), c + Offset(-r * .36f, -r * .42f), Size(r * .46f, r * .30f))
        drawCircle(lerp(coat, Color.White, .35f).copy(alpha = .55f), r * .07f, c + Offset(r * .2f, r * .22f))
    }
    drawCircle(Color.White.copy(alpha = .25f), r * .59f, c, style = Stroke(r * .015f))
}
