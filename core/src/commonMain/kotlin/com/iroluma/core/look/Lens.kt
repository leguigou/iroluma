package com.iroluma.core.look

import com.iroluma.core.model.AspectFormat
import com.iroluma.core.model.LocalizedText
import kotlinx.serialization.Serializable

/**
 * Objectif virtuel, choisi indépendamment de la pellicule. Le nom évoque un caractère : la focale réelle
 * reste celle du téléphone, et la profondeur de champ n'est pas simulée.
 */
@Serializable
data class LensProfile(
    val schema: Int = 1,
    val id: String,
    val name: String,
    val description: LocalizedText,
    val premium: Boolean = false,
    val barrel: Barrel,
    /** Format proposé avec l'objectif, rendu quand on le retire. */
    val format: AspectFormat? = null,
    val look: LensLook = LensLook(),
) {
    /** Dessin de l'objectif vu de face. */
    @Serializable
    data class Barrel(val body: String, val ring: String, val coating: String, val oval: Boolean = false)
}

@Serializable
data class LensLook(
    /** Recadrage : 1 = champ complet. */
    val crop: Float = 1f,
    /** Courbure en barillet. */
    val distortion: Float = 0f,
    /** Perte de netteté vers les bords. */
    val edgeBlur: Float = 0f,
    /** Flou qui tourne autour du centre. */
    val swirl: Float = 0f,
    /** Traînées horizontales des sources vives. */
    val streak: Float = 0f,
    /** Auréole autour des sources vives, même petites. */
    val mist: Float = 0f,
    val fringe: Float = 0f,
    val vignette: Float = 0f,
    val softness: Float = 0f,
    val bloom: Float = 0f,
    val diffusion: Float = 0f,
    val halation: Float = 0f,
    val contrast: Float = 0f,
    /** Grain de peau lissé, contours gardés. Reconnaît une couleur, jamais un visage. */
    val skin: Float = 0f,
) {
    fun scaled(k: Float) = LensLook(
        1f + (crop - 1f) * k, distortion * k, edgeBlur * k, swirl * k, streak * k, mist * k, fringe * k,
        vignette * k, softness * k, bloom * k, diffusion * k, halation * k, contrast * k, skin * k,
    )
}

/** Objectif monté et sa force, de 0 à 1. */
@Serializable
data class LensChoice(val id: String = DEFAULT, val intensity: Float = 1f) {
    companion object { const val DEFAULT = "classic-35" }
}
