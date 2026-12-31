package com.iroluma.core.look

import com.iroluma.core.camera.EngineState
import com.iroluma.core.data.Site
import com.iroluma.core.model.ManualControls
import com.iroluma.core.model.WhiteBalance
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Ce qu'une photo développée dit d'elle-même, dans ses informations (EXIF).
 * [text] se lit dans n'importe quel logiciel et finit par le lien de la recette, que l'application sait relire.
 * En anglais et sans accents : le champ EXIF n'accepte que l'ASCII.
 */
data class PhotoNote(val film: String, val lens: String, val text: String) {
    companion object {
        private val LINK = Regex("https://[^ /]+/r/#[!-~]+")

        fun of(recipe: Recipe, film: FilmProfile, lens: LensProfile, lut: String?, date: Boolean, e: EngineState, manual: ManualControls, distance: Distance? = null): PhotoNote {
            val a = recipe.adjustments; val fx = LookResolver.resolve(film, a).effects
            fun pct(v: Float) = "${(v * 100).roundToInt()}%"
            fun signed(v: Float) = (if (v > 0) "+" else "") + pct(v)
            fun ev(v: Float) = (v * 10).roundToInt().let { (if (it > 0) "+" else if (it < 0) "-" else "") + "${abs(it) / 10}.${abs(it) % 10}" }
            val rows = buildList {
                add("Film" to film.name)
                add("Lens" to lens.name + recipe.lens.let { if (it != null && it.intensity < 1f) " " + pct(it.intensity) else "" })
                add("Intensity" to pct(a.intensity)); add("Grain" to pct(fx.grain.amount)); add("Imperfections" to pct(a.imperfections))
                add("Artistic exposure" to signed(a.exposure)); add("Contrast" to signed(a.contrast)); add("Saturation" to signed(a.saturation - 1f))
                add("Sharpness" to signed(a.sharpness)); add("Halation" to pct(fx.halation)); add("Diffusion" to pct(fx.diffusion)); add("Vignette" to pct(fx.vignette))
                a.temperature?.let { add("Print temperature" to "$it K") }
                lut?.let { add("LUT" to it) }
                add("Frame" to e.active.format.label); add("Date on picture" to if (date) "yes" else "no")
                add("Zoom" to "${(e.zoom * 10).roundToInt() / 10f}x"); add("Exposure correction" to ev(e.ev) + " EV")
                distance?.text?.let { add("Focus distance (estimate)" to it) }
                manual.iso?.let { add("Manual ISO" to "$it") }
                manual.shutterNs?.takeIf { it > 0 }?.let { add("Manual shutter" to if (it < 1_000_000_000) "1/${(1e9 / it).roundToInt()} s" else "${(it / 1e8).roundToInt() / 10f} s") }
                manual.kelvin?.let { add("White balance" to "$it K") } ?: manual.whiteBalance.takeIf { it != WhiteBalance.AUTO }?.let { add("White balance" to it.name.lowercase()) }
            }
            val text = "Taken with IROLUMA\n" + rows.joinToString("\n") { "${it.first}: ${ascii(it.second)}" } + "\nRecipe: " + RecipeCode.link(recipe)
            return PhotoNote(ascii(film.name), ascii(lens.name), text)
        }

        /** Lien de la recette dans les informations d'une photo, `null` si elle n'en porte pas. */
        fun link(text: String?): String? = text?.let(LINK::findAll)?.map { it.value }?.firstOrNull { Site.path(it) != null }

        private fun ascii(s: String) = s.map { if (it in ' '..'~') it else '?' }.joinToString("")
    }
}
