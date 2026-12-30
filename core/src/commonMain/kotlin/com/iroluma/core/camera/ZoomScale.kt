package com.iroluma.core.camera

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

/** Échelle gravée du zoom : les focales utiles que la caméra sait réellement faire, à intervalles égaux. Entre deux, la progression est géométrique. */
class ZoomScale(val min: Float, val max: Float) {
    val stops: List<Float> = (listOf(min).filter { it < .95f } + listOf(1f, 2f, 3f).filter { it in min - .01f..max + .01f })

    /** Position du curseur, de 0 au dernier repère. Au-delà (pincement), il reste en bout d'échelle. */
    fun position(zoom: Float): Float {
        if (stops.size < 2 || zoom <= stops.first()) return 0f
        val i = stops.indexOfLast { it <= zoom }
        return if (i == stops.lastIndex) i.toFloat() else i + ln(zoom / stops[i]) / ln(stops[i + 1] / stops[i])
    }

    /** Zoom à une position, aimanté par les repères proches. */
    fun zoom(position: Float): Float {
        val p = position.coerceIn(0f, stops.lastIndex.toFloat()); val near = p.roundToInt()
        if (abs(p - near) < MAGNET) return stops[near]
        val i = p.toInt()
        return stops[i] * (stops[i + 1] / stops[i]).pow(p - i)
    }

    companion object {
        private const val MAGNET = .09f

        /** « .5 », « 1 », « 1.4 » : au dixième, sans zéro inutile. */
        fun text(z: Float): String { val t = (z * 10).roundToInt(); return (if (t < 10) "" else "${t / 10}") + if (t % 10 == 0) "" else ".${t % 10}" }
    }
}
