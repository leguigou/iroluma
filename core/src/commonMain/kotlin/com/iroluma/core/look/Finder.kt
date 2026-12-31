package com.iroluma.core.look

import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.log2
import kotlin.math.roundToInt

/**
 * Viseur optique dessiné par-dessus l'image, choisi à part de la pellicule, de l'objectif et du boîtier.
 * Il n'existe que dans l'interface : aucune photo ni vidéo ne le contient. Le nombre est l'année qu'il évoque.
 */
@Serializable
enum class Finder { NONE, REFLEX_82, RANGEFINDER_84, REFLEX_76, AUTOFOCUS_94 }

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
    private const val NEAR = .2f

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
