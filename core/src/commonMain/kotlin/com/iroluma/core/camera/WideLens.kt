package com.iroluma.core.camera

/**
 * Ultra grand-angle présenté par le téléphone comme une caméra à part : il prolonge le zoom sous 1×.
 * @param factor grossissement par rapport à l'objectif principal, .5 environ
 */
data class WideLens(val id: String, val factor: Float) {
    companion object {
        /** `null` si [main] dézoome déjà seul, si ce n'est pas l'objectif principal, ou si les focales ne sont pas connues. */
        fun of(lenses: List<LensOption>, main: LensOption, zoomMin: Float): WideLens? {
            if (zoomMin < .95f || lenses.firstOrNull { it.facing == main.facing } != main) return null
            val f = main.focalEquivalent?.takeIf { it > 0 } ?: return null
            return lenses.filter { it.facing == main.facing && it != main }
                .mapNotNull { l -> l.focalEquivalent?.let { WideLens(l.id, it.toFloat() / f) } }
                .filter { it.factor in .3f..(.85f) }.minByOrNull { it.factor }
        }

        /** Passer sous 1× prend l'ultra grand-angle, revenir à 1× le quitte ; l'écart évite les allers-retours. */
        fun wanted(zoom: Float, using: Boolean): Boolean = zoom < if (using) 1f else .97f
    }
}
