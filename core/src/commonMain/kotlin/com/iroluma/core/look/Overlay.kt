package com.iroluma.core.look

import kotlinx.serialization.Serializable

/** Affichage d'appareil. AUTO suit l'époque de la pellicule chargée. */
@Serializable enum class DisplayStyle { AUTO, CINE, CAMCORDER, MINIDV, DIGITAL, SURVEILLANCE }
@Serializable enum class DateOrder { YMD, DMY, MDY }
@Serializable enum class Corner { AUTO, BOTTOM_RIGHT, BOTTOM_LEFT, TOP_RIGHT, TOP_LEFT }
@Serializable enum class Direction { AUTO, HORIZONTAL, VERTICAL }
@Serializable enum class DisplayColor(val argb: Long) { AUTO(0), ORANGE(0xFFFF9A3C), WHITE(0xFFF6F4EE), YELLOW(0xFFFFC838), GREEN(0xFF7DF59A), RED(0xFFFF4A3A), CUSTOM(0) }
/** Écriture de la date, indépendante de l'appareil. AUTO suit l'appareil. */
@Serializable enum class StampFont { AUTO, VHS, DIGITAL, FILM }
/** Centre de la date, en part de l'image : 0 à gauche ou en haut, 1 à droite ou en bas. */
@Serializable data class Spot(val x: Float, val y: Float)
/** Texte libre, écrit comme un titre de caméscope. [size] va de 0 à 1 ; un texte trop long se resserre pour rester entier. */
@Serializable data class Caption(val text: String, val spot: Spot = Spot(.5f, .5f), val size: Float = .4f)
/** Témoins de l'appareil (REC, compteur, batterie, cadre) : absents, dans le viseur seul, ou aussi dans la vidéo. */
@Serializable enum class Indicators { OFF, VIEWFINDER, VIDEO }

/** Date et témoins posés sur l'image. La date est toujours enregistrée, comme avec un dos dateur. */
@Serializable
data class Overlay(
    val style: DisplayStyle = DisplayStyle.AUTO,
    val date: Boolean = false,
    val time: Boolean = false,
    val order: DateOrder = DateOrder.YMD,
    val corner: Corner = Corner.AUTO,
    val direction: Direction = Direction.AUTO,
    val color: DisplayColor = DisplayColor.AUTO,
    val indicators: Indicators = Indicators.OFF,
    /** Année affichée à la place de la vraie. `null` = la vraie. */
    val year: Int? = null,
    /** Date choisie : mois et jour, avec [year]. */
    val month: Int? = null,
    val day: Int? = null,
    val font: StampFont = StampFont.AUTO,
    /** Place choisie au doigt ; [corner] ne compte plus. */
    val spot: Spot? = null,
    /** Teinte (0-359) et force (0-100) de [DisplayColor.CUSTOM]. */
    val hue: Int = 200,
    val vivid: Int = 70,
    /** Des écritures, pas de la bordure. */
    val opacity: Float = 1f,
    /** Compteur de bande écrit avec la date. Les témoins de l'appareil ne le répètent alors pas. */
    val counter: Boolean = false,
    val border: FilmBorder = FilmBorder(),
    /** Les pellicules qui portaient toujours la date ([FilmProfile.dated]) l'écrivent sans qu'on la demande. */
    val tape: Boolean = true,
    /** Textes libres, [Osd.MAX_CAPTIONS] au plus. */
    val captions: List<Caption> = emptyList(),
) {
    val stamped get() = date || time || counter
    /** Appareil dont la date prend l'écriture. */
    val lettering get() = when (font) { StampFont.AUTO -> style; StampFont.VHS -> DisplayStyle.CAMCORDER; StampFont.DIGITAL -> DisplayStyle.DIGITAL; StampFont.FILM -> DisplayStyle.CINE }
    /** Le moteur a quelque chose à écrire dans l'image. */
    val baked get() = stamped || indicators == Indicators.VIDEO || border.visible || captions.any { it.text.isNotBlank() }
    /** « Vidéo aussi » ne concerne que les vidéos : REC et compteur n'ont pas de sens sur une photo. La date et la bordure, elles, restent. */
    val still get() = copy(indicators = if (indicators == Indicators.VIDEO) Indicators.OFF else indicators, counter = false)
    /** @param frame tirage en place, celui de la pellicule si rien d'autre n'est précisé */
    fun on(film: FilmProfile, frame: PrintFrame? = film.frame): Overlay {
        var o = if (style != DisplayStyle.AUTO) this else copy(style = film.display.takeIf { it != DisplayStyle.AUTO } ?: DisplayStyle.CINE)
        // Un négatif montre toujours ses perforations ; un tirage a déjà son bord de papier.
        if (frame == PrintFrame.NEGATIVE) o = o.copy(border = FilmBorder.negative(film.look.color.monoMix == null))
        else if (frame != null && border.visible) o = o.copy(border = FilmBorder())
        return if (film.dated && tape && !date && !time) o.copy(date = true, time = true) else o
    }
}
