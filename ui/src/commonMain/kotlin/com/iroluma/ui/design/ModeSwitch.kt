package com.iroluma.ui.design

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp

/** Curseur à deux crans, film ou photo : un bouton de métal qui coulisse dans une rainure. */
@Composable
fun ModeSwitch(photo: Boolean, label: String, value: String, enabled: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier, /** Photo seulement : la caméra est grisée, et un appui dit pourquoi. */ locked: Boolean = false) {
    val skin = LocalSkin.current
    val slide by animateFloatAsState(if (photo) 1f else 0f, if (LocalMotion.current) spring(dampingRatio = .8f, stiffness = 700f) else snap(), label = "mode")
    Box(
        // La zone à toucher dépasse la rainure.
        modifier.size(72.dp, 44.dp).alpha(if (enabled) 1f else .4f)
            .clickable(remember { MutableInteractionSource() }, null, enabled, role = Role.Switch, onClick = onToggle)
            .semantics(mergeDescendants = true) { contentDescription = label; stateDescription = value; if (locked) disabled() }
            .drawWithCache {
                val px = 1.dp.toPx(); val h = 28.dp.toPx(); val top = (size.height - h) / 2; val r = CornerRadius(h / 2)
                val slot = Brush.verticalGradient(listOf(Color(0xFF080808), Color(0xFF232324)), top, top + h)
                val lip = Brush.verticalGradient(listOf(Color.Black.copy(alpha = .8f), Color.White.copy(alpha = .4f)), top, top + h)
                val w = size.width / 2 - px * 2; val kh = h - px * 4
                val metal = Brush.verticalGradient(listOf(lerp(skin.buttonTop, Color.White, .25f), skin.buttonTop, skin.buttonBottom), top, top + h)
                val rim = Brush.verticalGradient(listOf(lerp(skin.buttonTop, Color.White, .6f), skin.buttonRim), top, top + h)
                onDrawBehind {
                    drawRoundRect(slot, Offset(0f, top), Size(size.width, h), r)
                    drawRoundRect(lip, Offset(px / 2, top + px / 2), Size(size.width - px, h - px), r, style = Stroke(px))
                    val x = px * 2 + slide * (size.width / 2 - px * 2)
                    drawRoundRect(Color.Black.copy(alpha = .5f), Offset(x, top + px * 3.4f), Size(w, kh), CornerRadius(kh / 2))
                    drawRoundRect(metal, Offset(x, top + px * 2), Size(w, kh), CornerRadius(kh / 2))
                    drawRoundRect(rim, Offset(x + px / 2, top + px * 2.5f), Size(w - px, kh - px), CornerRadius(kh / 2), style = Stroke(px))
                }
            },
        Alignment.Center,
    ) {
        val off = Color(0xFFF1EFEA).copy(alpha = .62f)
        // Mêmes 2 dp de marge que le curseur : chaque symbole est au centre exact de sa position.
        Row(Modifier.fillMaxSize().padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f), Alignment.Center) { GlyphIcon(Glyph.FILM_CAMERA, lerp(skin.buttonInk, off, slide).let { if (locked) it.copy(alpha = .2f) else it }, size = 19.dp) }
            Box(Modifier.weight(1f), Alignment.Center) { GlyphIcon(Glyph.BODY, lerp(off, skin.buttonInk, slide), size = 19.dp) }
        }
    }
}
