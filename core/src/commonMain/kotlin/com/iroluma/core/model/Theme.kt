package com.iroluma.core.model

import kotlinx.serialization.Serializable

/** Texte localisé embarqué dans les fichiers de contenu (profils, thèmes). */
@Serializable
data class LocalizedText(val values: Map<String, String>) {
    operator fun get(language: String): String =
        values[language.take(2).lowercase()] ?: values["en"] ?: values.values.firstOrNull().orEmpty()
}

/** Boîtier. Entièrement décrit en JSON : ajouter un thème ne touche ni la caméra ni la logique. */
@Serializable
data class BodyTheme(
    val schema: Int = 1,
    val id: String,
    val name: String,
    val description: LocalizedText,
    val premium: Boolean = false,
    val metal: Metal,
    val leather: Leather,
    val engraving: String,
    val engravingMuted: String,
    val icon: String,
    val filmIcon: String,
    val accent: String,
    val button: ButtonMaterial,
    val shutter: Shutter,
    val panel: Panel,
    val shadowStrength: Float = 0.5f,
    val logo: LogoVariant = LogoVariant.DARK_ON_LIGHT,
    val sound: String = "default",
) {
    @Serializable
    data class Metal(val texture: String, val base: String, val edgeLight: String, val edgeDark: String, val sheen: Float)

    @Serializable
    data class Leather(val texture: String, val base: String)

    @Serializable
    data class ButtonMaterial(val top: String, val bottom: String, val rim: String, val brushed: Boolean, val ink: String)

    @Serializable
    data class Shutter(
        val lacquer: String, val lacquerDark: String, val highlight: String,
        val crownLight: String, val crownDark: String, val knurls: Int = 96,
    )

    /** Intérieur sombre des tiroirs (menu Q, pellicules, boîtier). */
    @Serializable
    data class Panel(val background: String, val cell: String, val cellEdge: String, val text: String, val textMuted: String, val active: String)
}

@Serializable
enum class LogoVariant { DARK_ON_LIGHT, LIGHT_ON_DARK, MONOCHROME }
