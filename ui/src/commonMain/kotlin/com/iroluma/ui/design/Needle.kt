package com.iroluma.ui.design

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.*
import com.iroluma.ui.res.*
import kotlin.math.abs
import kotlinx.coroutines.flow.first

/**
 * Aiguille de galvanomètre : un ressort et une masse, calculés d'une image à l'autre. Elle garde son élan entre deux mesures
 * (cinq par seconde), dépasse à peine et se pose. Une animation relancée à chaque mesure s'arrêterait le temps d'une image, cinq fois
 * par seconde. C'est un instrument, pas un ornement : elle glisse même quand le téléphone coupe ses animations.
 */
@Composable
fun needle(ev: Float?): State<Float> {
    val at = rememberUpdatedState((ev ?: OFF).coerceIn(-3.2f, 3.2f)); val hand = remember { mutableFloatStateOf(at.value) }
    LaunchedEffect(Unit) {
        while (true) {
            // Posée, elle ne demande plus aucun calcul.
            snapshotFlow { at.value }.first { abs(it - hand.floatValue) > REST }
            var speed = 0f; var last = withFrameNanos { it }
            while (abs(at.value - hand.floatValue) > REST || abs(speed) > REST) withFrameNanos { now ->
                val dt = ((now - last) / 1e9f).coerceIn(0f, .04f); last = now
                speed += (STIFFNESS * (at.value - hand.floatValue) - DAMPING * speed) * dt; hand.floatValue += speed * dt
            }
        }
    }
    return hand
}

/** Aiguille au repos, tout en bas : posemètre éteint. */
private const val OFF = -3f
private const val REST = .002f
private const val STIFFNESS = 26f
/** Huit dixièmes de l'amortissement critique. */
private const val DAMPING = 8.2f
