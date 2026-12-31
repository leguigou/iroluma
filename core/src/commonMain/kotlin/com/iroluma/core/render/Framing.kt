package com.iroluma.core.render

import com.iroluma.core.model.AspectFormat
import kotlin.math.roundToInt

data class PixelSize(val width: Int, val height: Int) {
    /** Millions de points, au moins un. */
    val megapixels: Int get() = (width.toLong() * height / 1e6).roundToInt().coerceAtLeast(1)

    val shortSide: Int get() = minOf(width, height)
    override fun toString() = "$width×$height"
}

/** Recadrage normalisé (0..1), origine en haut à gauche. */
data class CropRect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    companion object { val FULL = CropRect(0f, 0f, 1f, 1f) }
}

object Framing {
    /** Plus grand recadrage centré au format voulu. */
    fun crop(sourceWidth: Int, sourceHeight: Int, format: AspectFormat): CropRect {
        val src = sourceWidth.toFloat() / sourceHeight
        val dst = format.ratio
        return if (src > dst) {
            val w = dst / src; CropRect((1 - w) / 2, 0f, (1 + w) / 2, 1f)
        } else {
            val h = src / dst; CropRect(0f, (1 - h) / 2, 1f, (1 + h) / 2)
        }
    }

    /** Dimensions encodables (paires) du recadrage, sans agrandissement. */
    fun outputSize(sourceWidth: Int, sourceHeight: Int, format: AspectFormat, maxShortSide: Int = Int.MAX_VALUE): PixelSize {
        val c = crop(sourceWidth, sourceHeight, format)
        val w = sourceWidth * c.width; val h = sourceHeight * c.height
        val k = minOf(1f, maxShortSide / minOf(w, h))
        return PixelSize(even(w * k), even(h * k))
    }

    /** Taille affichée après prise en compte de la rotation du conteneur. */
    fun rotated(width: Int, height: Int, rotationDegrees: Int): PixelSize =
        if (((rotationDegrees % 180) + 180) % 180 == 90) PixelSize(height, width) else PixelSize(width, height)

    /** Zone d'affichage au bon rapport dans un conteneur : le flux n'est jamais déformé. */
    fun fit(containerWidth: Float, containerHeight: Float, ratio: Float): Pair<Float, Float> =
        if (containerWidth / containerHeight > ratio) containerHeight * ratio to containerHeight
        else containerWidth to containerWidth / ratio

    private fun even(v: Float): Int = ((v / 2f).roundToInt() * 2).coerceAtLeast(2)
}
