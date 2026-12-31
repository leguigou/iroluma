package com.iroluma.core.look

import kotlin.math.roundToInt

/**
 * Distance du plan net, telle que l'objectif la rapporte. C'est une estimation : très lisible de près, muette au loin.
 * @param at place sur l'échelle, de 0 (tout près) à 1 (à l'infini)
 * @param metres `null` si l'objectif n'est pas étalonné : il dit plus près ou plus loin, pas de combien
 */
data class Distance(val at: Float, val metres: Float?) {
    /** Pour les informations de la photo, sans plus de précision que l'objectif n'en a. */
    val text: String? get() = when {
        metres == null -> null
        metres > 5f -> "more than 5 m"
        metres < 1f -> "about ${(metres * 20).roundToInt() * 5} cm"
        else -> "about ${(metres * 2).roundToInt() / 2f} m"
    }

    companion object {
        /** Repères gravés. Dans cette échelle, 0,2 - 0,5 - 1 - 2 - 5 m et l'infini tombent à intervalles égaux. */
        val MARKS = listOf(.2f, .5f, 1f, 2f, 5f, Float.POSITIVE_INFINITY)
        private const val NEAR = 1f / 6

        fun at(metres: Float): Float = ((if (metres.isInfinite()) 1f else metres / (1f + metres)) - NEAR).coerceAtLeast(0f) / (1f - NEAR)

        /**
         * @param power réglage de l'objectif : l'inverse de la distance en mètres s'il est étalonné, 0 à l'infini
         * @param nearest réglage le plus proche possible ; `null` ou 0, la mise au point est fixe et ne dit rien
         */
        fun of(power: Float?, nearest: Float?, calibrated: Boolean): Distance? {
            if (power == null || power < 0f || nearest == null || nearest <= 0f) return null
            if (!calibrated) return Distance(1f - (power / nearest).coerceAtMost(1f), null)
            val m = if (power > 0f) 1f / power else Float.POSITIVE_INFINITY
            return Distance(at(m), m)
        }
    }
}
