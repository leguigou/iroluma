package com.iroluma.core.camera

import kotlin.math.abs
import kotlin.math.log2
import kotlin.math.roundToInt

/** Échelles photographiques normalisées proposées par la réglette du menu Fn. */
object Scales {
    private val ISO = listOf(25, 32, 40, 50, 64, 80, 100, 125, 160, 200, 250, 320, 400, 500, 640, 800, 1000, 1250, 1600, 2000, 2500, 3200, 4000, 5000, 6400)
    private val SHUTTER = listOf(24, 25, 30, 40, 48, 50, 60, 80, 100, 120, 125, 160, 200, 250, 320, 400, 500, 640, 800, 1000, 1250, 1600, 2000, 2500, 3200, 4000, 5000, 6400, 8000)
    val KELVIN = (2500..10000 step 100).toList()

    fun iso(range: IntRange): List<Int> = ISO.filter { it in range }

    /** Vitesses en dénominateur (1/n s). La pose ne peut pas dépasser la durée d'une image. */
    fun shutter(rangeNs: LongRange, fps: Int): List<Int> =
        SHUTTER.filter { it >= fps && (1_000_000_000L / it) in rangeNs }

    fun shutterLabel(ns: Long): String = "1/${(1e9 / ns).roundToInt()}"

    /** Règle des 180° : point de départ naturel en vidéo. */
    fun naturalShutter(options: List<Int>, fps: Int): Int = options.minBy { abs(it - fps * 2) }

    fun <T : Number> nearest(options: List<T>, value: Double): Int =
        options.indices.minByOrNull { abs(log2(options[it].toDouble().coerceAtLeast(1e-6)) - log2(value.coerceAtLeast(1e-6))) } ?: 0
}

fun formatTimecode(ms: Long): String {
    val s = ms / 1000
    fun p(v: Long) = v.toString().padStart(2, '0')
    return "${p(s / 3600)}:${p(s / 60 % 60)}:${p(s % 60)}"
}
