package com.iroluma.core.look

import com.iroluma.core.model.AspectFormat
import com.iroluma.core.model.LocalizedText
import kotlinx.serialization.Serializable

/** Profil de pellicule versionné (voir FILM_PROFILES.md). */
@Serializable
data class FilmProfile(
    val schema: Int = 1,
    val id: String,
    val name: String,
    /** Nom traduit ; absent, [name] vaut partout. */
    val names: LocalizedText? = null,
    /** Sensibilité affichée sur la cartouche, purement esthétique. */
    val speed: String = "",
    val description: LocalizedText,
    val premium: Boolean = false,
    val cartridge: Cartridge,
    val suggestedFormat: AspectFormat? = null,
    val look: FilmLook = FilmLook(),
    /** Affichage de l'appareil qui allait avec cette image. */
    val display: DisplayStyle = DisplayStyle.CINE,
    /** L'appareil écrivait toujours la date sur l'image. */
    val dated: Boolean = false,
    /** Tirage de ce profil : il se choisit alors comme cadre, et [look] n'est que son style suggéré. Un négatif reste une pellicule. */
    val frame: PrintFrame? = null,
    /** Cartes illustrées, au plus une par format. Présentes, elles remplacent [frame]. */
    val cards: List<FilmCard> = emptyList(),
    /** Bruit de l'appareil qui allait avec cette image. */
    val sound: ShutterSound = ShutterSound.REFLEX,
) {
    val fullName: String get() = if (speed.isEmpty()) name else "$name $speed"

    /** Pellicule qui n'existe qu'en photo : un négatif entre ses perforations. */
    val photoOnly: Boolean get() = frame == PrintFrame.NEGATIVE
    /** Se choisit dans l'onglet Cadre, avec n'importe quelle pellicule. */
    val isFrame: Boolean get() = frame != null && !photoOnly
    /** Image de caméscope ou de surveillance : bande, compteur, REC. */
    val camcorder: Boolean get() = !isFrame && (display == DisplayStyle.CAMCORDER || display == DisplayStyle.MINIDV || display == DisplayStyle.SURVEILLANCE)

    /** Le tirage pour le format voulu, ou le premier que la pellicule propose. */
    fun print(wanted: AspectFormat): Print? = when {
        cards.isNotEmpty() -> (cards.firstOrNull { it.shape == wanted } ?: cards.firstOrNull { it.shape.oriented(false) == wanted.oriented(false) } ?: cards.first()).let { Print(PrintFrame.CARD, it, "$id-${it.shape.name.lowercase()}") }
        else -> frame?.let { Print(it, mirrors = look.mirrors) }
    }
    /** Le tirage pris par défaut. */
    val print: Print? get() = print(AspectFormat.R3_4)
    /** Formats de prise de vue, ou `null` si la pellicule n'en impose aucun. */
    val shapes: List<AspectFormat>? get() = if (cards.isNotEmpty()) cards.map { it.shape } else frame?.shapes

    /** Nom et dessins dans une seule langue. */
    fun localized(language: String) = copy(
        name = names?.get(language) ?: name, cartridge = cartridge.copy(art = cartridge.art?.only(language)), cards = cards.map { it.copy(art = it.art?.only(language)) },
    )
    /** La pellicule réduite aux dessins présents, ou `null` s'il en manque un dans toutes les langues. */
    fun having(files: Set<String>): FilmProfile? {
        fun LocalizedText.kept() = LocalizedText(values.filterValues { it in files }).takeIf { it.values.isNotEmpty() }
        return copy(
            cartridge = cartridge.copy(art = cartridge.art?.let { it.kept() ?: return null }),
            cards = cards.map { c -> c.copy(art = c.art?.let { it.kept() ?: return null }) },
        )
    }
    /** Tous les dessins de cette pellicule, déjà ramenée à une langue. */
    val art: List<String> get() = listOfNotNull(cartridge.art?.get("")) + cards.mapNotNull { it.art?.get("") }
}

@Serializable
data class Cartridge(
    val base: String,
    val ink: String,
    val stripes: List<String> = emptyList(),
    val kind: String = "FILM",
    /** Cartouche dessinée d'avance, une image par langue : elle remplace celle que l'application dessine. */
    val art: LocalizedText? = null,
    /** L'image n'est que l'étiquette, collée sur la cartouche dessinée par l'application. */
    val label: Boolean = false,
)

@Serializable
data class FilmLook(
    val color: ColorLook = ColorLook(),
    val grain: Grain = Grain(),
    val halation: Float = 0f,
    val bloom: Float = 0f,
    val diffusion: Float = 0f,
    val vignette: Float = 0f,
    val aberration: Float = 0f,
    /** -1 (optique très douce) … +1 (accentuation numérique). */
    val sharpness: Float = 0f,
    val dust: Float = 0f,
    /** Éclats d'argent : points brillants qui s'allument au hasard d'une image à l'autre. */
    val sparkle: Float = 0f,
    val scratches: Float = 0f,
    val lightLeaks: Float = 0f,
    val weave: Float = 0f,
    val flicker: Float = 0f,
    /** Cadence visuelle simulée, 0 = cadence de capture. Le fichier garde sa cadence réelle. */
    val visualFps: Int = 0,
    val analog: AnalogVideo = AnalogVideo(),
    /** Objectif fish-eye : image ronde et bombée, noir autour. 0 = absent. */
    val fisheye: Float = 0f,
    /** Kaléidoscope : côté de ses miroirs, en part du petit côté de l'image. 0 = absent. */
    val mirrors: Float = 0f,
)

/** Transformation colorimétrique, cuite dans une LUT 3D par [LutBaker]. */
@Serializable
data class ColorLook(
    val exposure: Float = 0f,
    val temperature: Float = 0f,
    val tint: Float = 0f,
    val contrast: Float = 0f,
    val blackLift: Float = 0f,
    val whitePoint: Float = 1f,
    val shoulder: Float = 0f,
    val saturation: Float = 1f,
    /** Saturation retirée dans les ombres / hautes lumières. */
    val shadowDesat: Float = 0f,
    val highlightDesat: Float = 0f,
    val shadowTint: List<Float> = listOf(0f, 0f, 0f),
    val highlightTint: List<Float> = listOf(0f, 0f, 0f),
    /** Réglages sélectifs sur 6 teintes : rouge, jaune, vert, cyan, bleu, magenta. */
    val hueShift: List<Float> = listOf(0f, 0f, 0f, 0f, 0f, 0f),
    val hueSat: List<Float> = listOf(1f, 1f, 1f, 1f, 1f, 1f),
    val hueLum: List<Float> = listOf(0f, 0f, 0f, 0f, 0f, 0f),
    /** Noir et blanc : poids RVB du mélangeur. `null` = couleur. */
    val monoMix: List<Float>? = null,
    /** Image négative : couleur du support là où la scène est noire. `null` = positive. */
    val negative: List<Float>? = null,
)

@Serializable
data class Grain(
    val amount: Float = 0f,
    val size: Float = 1f,
    /** 0 = monochrome, 1 = entièrement coloré. */
    val color: Float = 0f,
)

/** Défauts propres aux caméscopes (VHS, MiniDV). */
@Serializable
data class AnalogVideo(
    val amount: Float = 0f,
    /** Lignes utiles simulées, 0 = pas de réduction. */
    val lines: Int = 0,
    val chromaBleed: Float = 0f,
    val chromaShift: Float = 0f,
    val lineJitter: Float = 0f,
    val noise: Float = 0f,
    val headSwitch: Float = 0f,
    val scanlines: Float = 0f,
    /** Décrochages de piste : l'image se tord en zigzag et perd ses couleurs, par moments. */
    val tracking: Float = 0f,
    /** Traits blancs laissés par l'usure de la bande. */
    val dropouts: Float = 0f,
    /** Bords noirs irréguliers de l'image de bande. */
    val border: Float = 0f,
)

/** Réglages de l'utilisateur appliqués par-dessus un profil. Neutres par défaut. */
@Serializable
data class LookAdjustments(
    val intensity: Float = 1f,
    /** `null` = valeur de la pellicule. */
    val grain: Float? = null,
    val halation: Float? = null,
    val diffusion: Float? = null,
    val vignette: Float? = null,
    /** Multiplicateur des poussières, rayures, fuites, instabilité et scintillement. */
    val imperfections: Float = 1f,
    val exposure: Float = 0f,
    val contrast: Float = 0f,
    val saturation: Float = 1f,
    val sharpness: Float = 0f,
    /** Teinte du tirage en kelvins : bas = froid, haut = chaud, comme sur un boîtier. `null` = celle de la pellicule. */
    val temperature: Int? = null,
    val lutId: String? = null,
    /** Ancien réglage, remplacé par [Overlay] ; relu une fois par la migration. */
    val dateStamp: Boolean = false,
) {
    /** Modifie les couleurs, même sans pellicule. */
    val altersColour get() = exposure != 0f || contrast != 0f || saturation != 1f || temperature != null

    companion object {
        val KELVIN = 2500..10000
        /** Température qui ne change rien. */
        const val NEUTRAL_KELVIN = 5500
    }
}

@Serializable
data class Recipe(
    val id: String,
    val name: String,
    val profileId: String,
    val adjustments: LookAdjustments = LookAdjustments(),
    /** `null` : recette antérieure aux objectifs, qui laisse l'objectif en place. */
    val lens: LensChoice? = null,
    val createdAt: Long = 0,
    /** Cadre qui va avec. `null` : aucun, ou recette d'avant les cadres (voir `frameOf`). */
    val frameId: String? = null,
)

/** Rendu final : profil + réglages, prêt pour le moteur GPU. */
data class ResolvedLook(
    val profile: FilmProfile,
    val adjustments: LookAdjustments,
    val color: ColorLook,
    val lutIntensity: Float,
    val effects: FilmLook,
    val userLut: CubeLut?,
    /** Part de l'objectif propre à la géométrie ; le reste est déjà ajouté à [effects]. */
    val optics: LensLook = LensLook(),
    /** Signature IROLUMA, dans le coin [markAt]. */
    val watermark: Boolean = false,
    /** Date et témoins, style déjà choisi. */
    val overlay: Overlay = Overlay(),
    /** Début de la prise pour une vidéo existante ; `null` = en direct. */
    val shotAt: Long? = null,
    /** Tirage en place, `null` sans cadre. */
    val print: Print? = profile.print,
    /** En bas à droite, sauf sur une copie à publier ([Signature.room]). */
    val markAt: Corner = Corner.BOTTOM_RIGHT,
) {
    val isNeutral: Boolean
        get() = userLut == null && color == ColorLook() && effects.copy(color = ColorLook()) == FilmLook() && optics == LensLook() && !overlay.baked && !adjustments.altersColour && !watermark
}

object LookResolver {
    fun resolve(profile: FilmProfile, a: LookAdjustments, userLut: CubeLut? = null, lens: LensLook = LensLook(), watermark: Boolean = false, overlay: Overlay = Overlay(), shotAt: Long? = null, print: Print? = profile.print): ResolvedLook {
        // Deux voiles se cumulent sans jamais dépasser 1.
        fun Float.plus01(b: Float) = if (b == 0f) this else 1f - (1f - coerceIn(0f, 1f)) * (1f - b.coerceIn(0f, 1f))
        val k = a.intensity.coerceIn(0f, 1f)
        val imp = a.imperfections.coerceIn(0f, 2f) * k
        val l = profile.look
        return ResolvedLook(
            profile = profile,
            adjustments = a,
            // Les réglages utilisateur s'ajoutent après l'intensité : voir LutBaker.
            color = l.color,
            lutIntensity = k,
            effects = l.copy(
                grain = l.grain.copy(amount = (a.grain ?: (l.grain.amount * k)).coerceIn(0f, 1f)),
                halation = (a.halation ?: (l.halation * k)).plus01(lens.halation),
                bloom = (l.bloom * k).plus01(lens.bloom),
                diffusion = (a.diffusion ?: (l.diffusion * k)).plus01(lens.diffusion),
                vignette = (a.vignette ?: (l.vignette * k)).plus01(lens.vignette),
                aberration = (l.aberration * k).plus01(lens.fringe),
                sharpness = (l.sharpness * k + a.sharpness - lens.softness).coerceIn(-1f, 1f),
                dust = l.dust * imp,
                sparkle = l.sparkle * imp,
                scratches = l.scratches * imp,
                lightLeaks = l.lightLeaks * imp,
                weave = l.weave * imp,
                flicker = l.flicker * imp,
                analog = l.analog.copy(amount = (l.analog.amount * k).coerceIn(0f, 1f), tracking = (l.analog.tracking * imp).coerceIn(0f, 1f), dropouts = (l.analog.dropouts * imp).coerceIn(0f, 1f)),
                // Les miroirs appartiennent au cadre, pas au style qu'il suggère.
                mirrors = maxOf(print?.mirrors ?: 0f, if (profile.isFrame) 0f else l.mirrors),
            ),
            userLut = userLut,
            optics = lens,
            watermark = watermark,
            overlay = overlay.on(profile, print?.frame),
            shotAt = shotAt,
            print = print,
        )
    }
}
