package com.iroluma.ui.design

import androidx.compose.animation.core.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iroluma.core.camera.ZoomScale
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.exp
import kotlin.math.roundToInt

/**
 * Bague de zoom : l'échelle blanche gravée sur le fût noir d'un objectif, et un curseur dans le métal du boîtier.
 * Toucher un repère y amène en douceur ; glisser règle entre deux repères, avec un cran léger à chacun.
 */
@Composable
fun ZoomRing(zoom: Float, min: Float, max: Float, label: String, onZoom: (Float) -> Unit, onTick: () -> Unit, modifier: Modifier = Modifier) {
    val scale = remember(min, max) { ZoomScale(min, max) }
    val stops = scale.stops
    // Caméra sans zoom : rien à proposer.
    if (stops.size < 2) return
    val skin = LocalSkin.current; val fonts = LocalFonts.current; val motion = LocalMotion.current
    val now by rememberUpdatedState(zoom); val set by rememberUpdatedState(onZoom); val tick by rememberUpdatedState(onTick)
    val scope = rememberCoroutineScope()
    val glide = remember { object { var job: Job? = null } }
    fun go(target: Float) {
        glide.job?.cancel(); tick()
        if (!motion) return set(target)
        // La progression suit le logarithme : elle paraît régulière à l'œil.
        glide.job = scope.launch { animate(ln(now), ln(target), animationSpec = tween(280, easing = FastOutSlowInEasing)) { v, _ -> set(exp(v)) }; set(target) }
    }
    val measurer = rememberTextMeasurer()
    val engraved = fonts.engraved.copy(fontSize = 15.sp, letterSpacing = 0.sp)
    Box(
        modifier.size(zoomRingWidth(min, max), 48.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = label; stateDescription = "${ZoomScale.text(zoom)}×"
                progressBarRangeInfo = ProgressBarRangeInfo(scale.position(zoom), 0f..stops.lastIndex.toFloat())
                setProgress { set(scale.zoom(it)); true }
            }
            .pointerInput(scale, motion) {
                awaitEachGesture {
                    val down = awaitFirstDown(); down.consume()
                    fun at(x: Float) = (x - 4.dp.toPx()) / CELL.toPx() - .5f
                    // Le curseur suit le doigt depuis sa place : il ne saute pas dessous.
                    var moved = false; val from = scale.position(now); var last = from.roundToInt()
                    val ended = horizontalDrag(down.id) {
                        val d = at(it.position.x) - at(down.position.x)
                        if (!moved && abs(it.position.x - down.position.x) > viewConfiguration.touchSlop) { moved = true; glide.job?.cancel() }
                        if (moved) {
                            it.consume(); val z = scale.zoom(from + d); val i = stops.indexOf(z)
                            if (i >= 0 && i != last) { last = i; tick() } else if (i < 0) last = -1
                            set(z)
                        }
                    }
                    if (ended && !moved) go(stops[at(down.position.x).roundToInt().coerceIn(0, stops.lastIndex)])
                }
            }
            .drawWithCache {
                val px = 1.dp.toPx(); val cell = CELL.toPx(); val h = 38.dp.toPx(); val top = (size.height - h) / 2; val r = CornerRadius(h / 2)
                val barrel = Brush.verticalGradient(listOf(Color(0xFF0C0C0D), Color(0xFF2B2B2D), Color(0xFF1B1B1C), Color(0xFF0E0E0F)), top, top + h)
                val lip = Brush.verticalGradient(listOf(Color.Black.copy(alpha = .7f), Color.White.copy(alpha = .34f)), top, top + h)
                val numbers = stops.map { measurer.measure(ZoomScale.text(it), engraved) }
                val value = measurer.measure("${ZoomScale.text(zoom)}×", engraved)
                val knob = 17.dp.toPx(); val cy = size.height / 2
                val metal = Brush.linearGradient(listOf(lerp(skin.buttonTop, Color.White, .25f), skin.buttonTop, skin.buttonBottom), Offset(0f, cy - knob), Offset(0f, cy + knob))
                val rim = Brush.verticalGradient(listOf(lerp(skin.buttonTop, Color.White, .6f), skin.buttonRim), cy - knob, cy + knob)
                fun x(p: Float) = 4.dp.toPx() + cell * (p + .5f)
                val here = x(scale.position(zoom))
                onDrawBehind {
                    drawRoundRect(Color.Black.copy(alpha = .28f), Offset(0f, top + px * 1.5f), Size(size.width, h), r)
                    drawRoundRect(barrel, Offset(0f, top), Size(size.width, h), r)
                    drawRoundRect(lip, Offset(px / 2, top + px / 2), Size(size.width - px, h - px), r, style = Stroke(px))
                    // Graduations entre les repères, en bas du fût.
                    for (i in 0 until stops.lastIndex) for (k in 1..4) {
                        val gx = x(i + .5f + (k - 2.5f) * .13f); val away = abs(gx - here)
                        if (away > knob + px * 2) drawLine(Color.White.copy(alpha = .42f), Offset(gx, cy - px * 3), Offset(gx, cy + px * 3), px * .9f)
                    }
                    numbers.forEachIndexed { i, t ->
                        val a = ((abs(x(i.toFloat()) - here) - knob * .9f) / (cell * .3f)).coerceIn(0f, 1f)
                        if (a > 0f) drawText(t, Color(0xFFF1EFEA), Offset(x(i.toFloat()) - t.size.width / 2f, cy - t.size.height / 2f), alpha = a * .92f)
                    }
                    drawCircle(Color.Black.copy(alpha = .45f), knob + px, Offset(here, cy + px * 1.4f))
                    drawCircle(metal, knob, Offset(here, cy)); drawCircle(rim, knob - px * .5f, Offset(here, cy), style = Stroke(px))
                    drawText(value, skin.buttonInk, Offset(here - value.size.width / 2f, cy - value.size.height / 2f))
                }
            },
    )
}

private val CELL = 50.dp

fun zoomRingWidth(min: Float, max: Float) = ZoomScale(min, max).stops.size.let { if (it < 2) 0.dp else CELL * it + 8.dp }
