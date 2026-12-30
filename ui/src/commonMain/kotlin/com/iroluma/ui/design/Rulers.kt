package com.iroluma.ui.design

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.roundToInt

/** Glissement cranté : renvoie l'index du cran sous le doigt. Double appui = remise à zéro. */
@Composable
private fun Modifier.detents(count: Int, inset: Dp, index: Int, enabled: Boolean, onReset: (() -> Unit)?, onIndex: (Int) -> Unit): Modifier {
    val current by rememberUpdatedState(index)
    val change by rememberUpdatedState(onIndex)
    val reset by rememberUpdatedState(onReset)
    return pointerInput(count, enabled) {
        if (!enabled || count < 2) return@pointerInput
        var lastTap = 0L
        awaitEachGesture {
            val down = awaitFirstDown()
            val pad = inset.toPx()
            val span = size.width - 2 * pad
            var last = current
            fun move(x: Float) {
                val i = (((x - pad) / span) * (count - 1)).roundToInt().coerceIn(0, count - 1)
                if (i != last) { last = i; change(i) }
            }
            val r = reset
            if (r != null && down.uptimeMillis - lastTap < 300) { lastTap = 0; r(); return@awaitEachGesture }
            var moved = false
            val completed = horizontalDrag(down.id) {
                moved = moved || abs(it.position.x - down.position.x) > viewConfiguration.touchSlop
                if (moved) { it.consume(); move(it.position.x) }
            }
            if (completed && !moved) {
                lastTap = down.uptimeMillis
                if (r == null) move(down.position.x)
            }
        }
    }
}

/** Réglette d'exposition gravée, de [min] à [max] EV, avec repère triangulaire. */
@Composable
fun ExposureRuler(ev: Float, min: Float, max: Float, step: Float, label: String, onChange: (Float) -> Unit, onTick: () -> Unit, modifier: Modifier = Modifier) {
    val skin = LocalSkin.current
    val fonts = LocalFonts.current
    val supported = step > 0f && max > min
    // L'échelle montre au plus ±2 EV, et moins si le matériel ne va pas jusque-là.
    val lo = if (supported) maxOf(-2f, min) else -2f
    val hi = if (supported) minOf(2f, max) else 2f
    val s = if (supported) step else 1f / 6
    val count = ((hi - lo) / s).roundToInt() + 1
    val index = ((ev - lo) / s).roundToInt().coerceIn(0, count - 1)
    val pos by animateFloatAsState(index / (count - 1f), spring(stiffness = 1400f), label = "ev")
    val measurer = rememberTextMeasurer()
    val style = fonts.engraved.copy(color = skin.engraving, fontSize = 15.sp, letterSpacing = 0.sp)
    fun set(i: Int) { onTick(); onChange(lo + i * s) }
    Box(
        modifier.fillMaxWidth().height(56.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = label
                stateDescription = formatEv(ev)
                progressBarRangeInfo = ProgressBarRangeInfo(ev, lo..hi, count - 2)
                if (supported) setProgress { v -> set(((v - lo) / s).roundToInt().coerceIn(0, count - 1)); true } else disabled()
            }
            .detents(count, 60.dp, index, supported, onReset = { onTick(); onChange(0f) }) { set(it) }
            .drawWithCache {
                val pad = 60.dp.toPx(); val span = size.width - 2 * pad; val px = 1.dp.toPx()
                val base = 45.dp.toPx()
                val texts = (-2..2).filter { it >= lo - .01f && it <= hi + .01f }.map { it to measurer.measure(if (it > 0) "+$it" else if (it < 0) "−${-it}" else "0", style) }
                val ink = if (supported) skin.engraving else skin.engraving.copy(alpha = .35f)
                onDrawBehind {
                    val minor = ((hi - lo) * 10).roundToInt()
                    for (i in 0..minor) {
                        val x = pad + span * i / minor
                        val v = lo + i / 10f
                        val whole = abs(v - v.roundToInt()) < .02f
                        val h = (if (whole) 20.dp else if (i % 5 == 0) 11.dp else 7.dp).toPx()
                        // Gravure : trait sombre doublé d'un liseré clair.
                        drawLine(skin.edgeLight.copy(alpha = .35f), Offset(x + px * .8f, base - h), Offset(x + px * .8f, base), px * .8f)
                        drawLine(ink, Offset(x, base - h), Offset(x, base), if (whole) px * 1.3f else px * .9f)
                    }
                    texts.forEach { (v, t) -> drawText(t, ink, Offset(pad + span * (v - lo) / (hi - lo) - t.size.width / 2f, 4.dp.toPx())) }
                    if (supported) {
                        val x = pad + span * pos; val y = base - 3.dp.toPx(); val w = 5.5.dp.toPx()
                        val tri = Path().apply { moveTo(x, y); lineTo(x + w, y + w * 2.1f); lineTo(x - w, y + w * 2.1f); close() }
                        drawPath(tri, Color.Black.copy(alpha = .3f), style = androidx.compose.ui.graphics.drawscope.Stroke(px * 1.4f))
                        drawPath(tri, skin.accent)
                    }
                }
            },
    )
}

fun formatEv(ev: Float): String {
    val t = (ev * 10).roundToInt()
    if (t == 0) return "0"
    return (if (t > 0) "+" else "−") + "${abs(t) / 10}" + (if (abs(t) % 10 != 0) ".${abs(t) % 10}" else "")
}

/** Réglette des tiroirs : partie active ambrée et bouton métallique. Chaque cran déclenche un tic. */
@Composable
fun DialRuler(count: Int, index: Int, label: String, value: String, onIndex: (Int) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, /** Cran marqué d'un repère : la valeur d'origine. */ origin: Int? = null) {
    val skin = LocalSkin.current
    val motion = LocalMotion.current
    val f by animateFloatAsState(if (count < 2) 0f else index / (count - 1f), if (motion) spring(stiffness = 1800f) else snap(), label = "dial")
    Box(
        modifier.fillMaxWidth().height(48.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = label; stateDescription = value
                if (count > 1) {
                    progressBarRangeInfo = ProgressBarRangeInfo(index.toFloat(), 0f..(count - 1f), (count - 2).coerceAtLeast(0))
                    if (enabled) setProgress { onIndex(it.roundToInt().coerceIn(0, count - 1)); true }
                }
                if (!enabled) disabled()
            }
            .detents(count, 24.dp, index, enabled, null, onIndex)
            .drawWithCache {
                val pad = 24.dp.toPx(); val span = size.width - 2 * pad; val px = 1.dp.toPx(); val cy = size.height / 2
                val major = if (count in 2..12) count - 1 else 7
                val sub = if (major > 0) maxOf(1, 42 / major) else 1
                val r = 14.dp.toPx()
                onDrawBehind {
                    val total = major * sub
                    for (i in 0..total) {
                        val x = pad + span * i / total
                        val on = i / total.toFloat() <= f + .001f
                        val h = (if (i % sub == 0) 10.dp else 5.dp).toPx()
                        drawLine((if (on) skin.active else skin.textMuted).copy(alpha = if (enabled) 1f else .35f), Offset(x, cy - h), Offset(x, cy + h), if (i % sub == 0) px * 1.7f else px * 1.1f)
                    }
                    if (origin != null && count > 1 && enabled) {
                        val x = pad + span * origin / (count - 1); val y = cy + 14.dp.toPx(); val w = 4.dp.toPx()
                        drawPath(Path().apply { moveTo(x, y); lineTo(x + w, y + w * 1.5f); lineTo(x - w, y + w * 1.5f); close() }, skin.text)
                    }
                    if (count > 1 && enabled) {
                        val c = Offset(pad + span * f, cy)
                        drawCircle(Brush.radialGradient(listOf(Color.Black.copy(alpha = .75f), Color.Transparent), c + Offset(0f, r * .25f), r * 1.4f), r * 1.4f, c + Offset(0f, r * .25f))
                        drawCircle(Brush.verticalGradient(listOf(Color(0xFFF6F5F3), Color(0xFF6C6B6A)), c.y - r, c.y + r), r, c)
                        drawCircle(Brush.sweepGradient(listOf(Color(0xFFDAD9D7), Color(0xFF9B9A99), Color(0xFFF1F0EE), Color(0xFF8F8E8D), Color(0xFFDAD9D7)), c), r * .84f, c)
                        drawCircle(Color.Black.copy(alpha = .35f), r, c, style = androidx.compose.ui.graphics.drawscope.Stroke(px * .8f))
                    }
                }
            },
    )
}
