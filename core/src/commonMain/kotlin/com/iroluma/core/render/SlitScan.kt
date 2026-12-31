package com.iroluma.core.render

/**
 * Photo à fente : les lignes se figent l'une après l'autre, de haut en bas, pendant que la scène continue de bouger.
 * Le temps est celui des images de la caméra. Aucune allocation par image.
 */
class SlitScan {
    private var last = Long.MIN_VALUE
    private var elapsed = 0L
    /** Lignes que l'image en cours fige : de [from] compris à [to] exclu, comptées depuis le haut. */
    var from = 0; private set
    var to = 0; private set
    var progress = 0f; private set
    /** Le déclencheur, pressé de nouveau, prend d'un coup ce qui reste. */
    @kotlin.concurrent.Volatile var hurry = false
    val done get() = progress >= 1f

    fun step(timeNs: Long, height: Int) {
        // Une caméra qui cale puis reprend : la fente l'attend, au lieu de figer d'un bloc tout ce qui manque.
        if (last != Long.MIN_VALUE && timeNs > last) elapsed += minOf(timeNs - last, LONGEST_NS)
        if (timeNs > last) last = timeNs
        progress = if (hurry) 1f else (elapsed / 1e9f / SECONDS).coerceIn(0f, 1f)
        from = to; to = if (done) height else (progress * height).toInt().coerceIn(from, height)
    }

    companion object {
        const val SECONDS = 5f
        /** Part la plus longue confiée à une seule image de la caméra : un dixième de la photo. */
        private const val LONGEST_NS = 500_000_000L
        /** Entre deux images de la caméra, les lignes passent de l'une à l'autre par paliers : pas de marches d'escalier. */
        const val STEPS = 4
    }
}
