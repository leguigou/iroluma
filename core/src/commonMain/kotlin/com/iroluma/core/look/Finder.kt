package com.iroluma.core.look

import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Viseur optique dessiné par-dessus l'image, choisi à part de la pellicule, de l'objectif et du boîtier.
 * Il n'existe que dans l'interface : aucune photo ni vidéo ne le contient. Le nombre est l'année qu'il évoque.
 */
@Serializable
enum class Finder { NONE, REFLEX_82, RANGEFINDER_84, REFLEX_76, AUTOFOCUS_94, MEDIUM_57, INSTANT_77 }

/** Diodes d'un posemètre à trois points. */
data class MeterLights(val over: Boolean, val even: Boolean, val under: Boolean)

/** Ce qu'un viseur affiche, calculé depuis les seules mesures de la caméra. */
object FinderScale {
    /** Vitesses gravées sur un barillet mécanique. */
    private val DIAL = listOf(1, 2, 4, 8, 15, 30, 60, 125, 250, 500, 1000, 2000, 4000)
    /** Tiers de valeur d'un affichage numérique. */
    private val THIRDS = listOf(4, 5, 6, 8, 10, 13, 15, 20, 25, 30, 40, 50, 60, 80, 100, 125, 160, 200, 250, 320, 400, 500, 640, 800, 1000, 1250, 1600, 2000, 2500, 3200, 4000, 5000, 6400, 8000)

    private fun nearest(list: List<Int>, ns: Long): Int { val v = log2(1e9 / ns.coerceAtLeast(1)); return list.minBy { abs(log2(it.toDouble()) - v) } }
    fun dialSpeed(ns: Long) = "${nearest(DIAL, ns)}"
    fun digitalSpeed(ns: Long): String {
        if (ns < 290_000_000L) return "${nearest(THIRDS, ns)}"
        // Au-delà d'un quart de seconde, un affichage numérique passe aux secondes : 0"5, 1"3.
        val t = (ns / 1e8).roundToInt(); return "${t / 10}\"" + if (t % 10 == 0) "" else "${t % 10}"
    }
    fun aperture(f: Float): String { val t = (f * 10).roundToInt(); return if (f >= 10 || t % 10 == 0) "${f.roundToInt()}" else "${t / 10}.${t % 10}" }

    /** Cinq états avec trois diodes : deux voisines allumées disent « presque ». */
    fun lights(ev: Float) = MeterLights(ev > NEAR, abs(ev) < 1f, ev < -NEAR)
    private const val NEAR = .3f

    /** Poids de chaque point : le centre compte pour l'essentiel, comme dans un posemètre à prépondérance centrale. */
    private fun weight(d2: Float) = .02f + exp(-d2 * 40f)

    /**
     * Lumière de la scène, en valeurs au-dessus ou au-dessous d'un gris moyen, telle que le téléphone l'expose en ce moment.
     * Une fenêtre au centre la fait monter, un coin sombre la fait descendre ; une correction ou une pose manuelle s'y lisent aussi.
     * @param rgba image carrée de [side] points de côté, sans pellicule
     */
    fun meter(rgba: ByteArray, side: Int): Float {
        var sum = 0f; var total = 0f
        for (y in 0 until side) for (x in 0 until side) {
            val i = (y * side + x) * 4; fun c(k: Int) = (rgba[i + k].toInt() and 255) / 255f
            val dx = (x + .5f) / side - .5f; val dy = (y + .5f) / side - .5f; val w = weight(dx * dx + dy * dy)
            sum += w * (.2126f * c(0).pow(2.2f) + .7152f * c(1).pow(2.2f) + .0722f * c(2).pow(2.2f)); total += w
        }
        return log2((sum / total).coerceAtLeast(.004f) / MIDDLE)
    }
    /**
     * Clarté du bord droit de l'image, de 0 à 1, telle que l'œil la voit : le fond sur lequel se lisent une aiguille ou une échelle.
     * @param rgba image carrée, droite, sans pellicule
     */
    fun edge(rgba: ByteArray, side: Int): Float {
        var sum = 0f; var n = 0
        for (y in side / 4 until side * 3 / 4) for (x in side * 7 / 8 until side) {
            val i = (y * side + x) * 4; fun c(k: Int) = (rgba[i + k].toInt() and 255) / 255f
            sum += .2126f * c(0) + .7152f * c(1) + .0722f * c(2); n++
        }
        return sum / n
    }
    /** Faut-il écrire en noir sur un fond de clarté [back] ? Entre les deux seuils, la couleur déjà choisie [was] reste : elle ne clignote pas. */
    fun inked(back: Float?, was: Boolean): Boolean = when { back == null -> was; back > .56f -> true; back < .42f -> false; else -> was }

    /** Trop peu de lumière pour une image nette à main levée : pose d'un vingt-cinquième ou plus longue, ou scène restée sombre. */
    fun dim(shutterNs: Long?, ev: Float?): Boolean = (shutterNs ?: 0) >= 38_000_000L || (ev ?: 0f) < -1f

    /** Gris moyen, en lumière linéaire. */
    private const val MIDDLE = .18f

    /** À partir de cette focale, un cadre lumineux est petit et fermé en bas par un seul trait. */
    const val TELE = 75
    private val PAIRS = listOf(28 to 90, 35 to 135, 50 to 75)
    /**
     * Cadres lumineux pour une focale équivalente [focal] : la paire de la prochaine focale classique, chacune avec sa taille
     * par rapport à l'image. Un cadre plus large que l'image ne se montre pas.
     */
    fun frames(focal: Float): List<Pair<Int, Float>> {
        val next = PAIRS.flatMap { it.toList() }.sorted().firstOrNull { it > focal * 1.02f } ?: return emptyList()
        return PAIRS.first { next == it.first || next == it.second }.toList().filter { it > focal * 1.02f }.map { it to focal / it }
    }

    /** Les cinq collimateurs, en fraction du petit côté depuis le centre. */
    val POINTS = listOf(-.34f, -.17f, 0f, .17f, .34f)
    /** Collimateur touché, ou `null` si la mise au point se fait ailleurs. [dx] et [dy] : écart au centre, en fraction du petit côté. */
    fun point(dx: Float, dy: Float): Int? = POINTS.indexOfFirst { abs(it - dx) < .085f && abs(dy) < .085f }.takeIf { it >= 0 }
}
