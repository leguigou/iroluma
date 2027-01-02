package com.iroluma.core.data

import com.iroluma.core.look.FilmCard
import com.iroluma.core.look.FilmProfile
import com.iroluma.core.look.LensChoice
import com.iroluma.core.look.LensLook
import com.iroluma.core.look.LensProfile
import com.iroluma.core.look.PrintFrame
import com.iroluma.core.look.Recipe
import com.iroluma.core.model.BodyTheme
import kotlinx.serialization.Serializable

/** Index des contenus embarqués : ajouter un fichier et son nom ici suffit à publier un profil ou un thème. */
@Serializable
data class ContentIndex(val schema: Int = 1, val profiles: List<String>, val themes: List<String>, val lenses: List<String>)

class ContentException(message: String, cause: Throwable? = null) : IllegalArgumentException(message, cause)

/**
 * @param shipped pellicules livrées avec l'application
 * @param seasons pellicules du moment, aujourd'hui dans leurs dates
 * @param hidden pellicules livrées, retirées du choix à distance
 * @param past pellicules hors dates : hors du choix, mais les images et recettes qui les emploient les retrouvent
 */
class Content(val shipped: List<FilmProfile>, val themes: List<BodyTheme>, private val optics: List<LensProfile>, val seasons: List<Season> = emptyList(), hidden: Set<String> = emptySet(), past: List<FilmProfile> = emptyList()) {
    /** Ce qui se choisit aujourd'hui, les pellicules du moment d'abord. */
    val profiles: List<FilmProfile> = seasons.map { it.film } + shipped.filter { it.id == ORIGINAL || it.id !in hidden }
    /** Ce qui se choisit dans l'onglet Pellicule, puis dans l'onglet Cadre. */
    val films: List<FilmProfile> = profiles.filter { !it.isFrame }
    val frames: List<FilmProfile> = profiles.filter { it.isFrame }
    val lenses: List<LensProfile> = optics.filter { !it.trial }
    /** Objectifs à l'essai, à proposer seulement sur un téléphone en mode essai. */
    val trials: List<LensProfile> = optics.filter { it.trial }
    private val byId = (past + shipped + seasons.map { it.film }).associateBy { it.id }
    private val choice = profiles.mapTo(HashSet()) { it.id }
    val original: FilmProfile = byId.getValue(ORIGINAL)
    /** Pellicule de repli, toujours gratuite et livrée avec l'application. */
    val fallback: FilmProfile = shipped.filter { !it.premium && it.id in choice }.let { l -> l.firstOrNull { it.id == AppSettings().profileId } ?: l.firstOrNull { it.id != ORIGINAL && !it.isFrame } ?: original }

    fun profile(id: String?): FilmProfile = byId[id] ?: original
    fun available(id: String) = id in choice
    /** Déjà vue, même si elle ne se choisit plus. */
    fun knows(id: String) = id in byId
    fun season(id: String): Season? = seasons.firstOrNull { it.film.id == id }
    fun with(seasons: List<Season>, hidden: Set<String>, past: List<FilmProfile>) = Content(shipped, themes, optics, seasons, hidden, past)
    fun theme(id: String?): BodyTheme = themes.firstOrNull { it.id == id } ?: themes.first()

    fun lens(id: String?): LensProfile = optics.firstOrNull { it.id == id } ?: lenses.first()
    fun optics(c: LensChoice): LensLook = lens(c.id).look.scaled(c.intensity.coerceIn(0f, 1f))

    companion object {
        const val ORIGINAL = "original"
        const val SCHEMA = 1

        suspend fun load(read: suspend (String) -> String): Content {
            val index = IrolumaJson.decodeFromString<ContentIndex>(read("index.json"))
            return Content(
                index.profiles.map { parseProfile(read("profiles/$it.json"), it) },
                index.themes.map { parseTheme(read("themes/$it.json"), it) },
                index.lenses.map { parseLens(read("lenses/$it.json"), it) },
            )
        }

        fun parseProfile(json: String, expectedId: String? = null): FilmProfile {
            val p = try {
                IrolumaJson.decodeFromString<FilmProfile>(json)
            } catch (e: Exception) {
                throw ContentException("Profil illisible (${expectedId ?: "?"})", e)
            }
            fun check(ok: Boolean, what: String) { if (!ok) throw ContentException("Profil ${p.id} : $what") }
            check(p.schema in 1..SCHEMA, "schéma ${p.schema} non pris en charge")
            check(expectedId == null || p.id == expectedId, "identifiant différent du fichier $expectedId")
            val l = p.look
            val unit = mapOf(
                "halation" to l.halation, "bloom" to l.bloom, "diffusion" to l.diffusion, "vignette" to l.vignette,
                "aberration" to l.aberration, "dust" to l.dust, "sparkle" to l.sparkle, "scratches" to l.scratches, "lightLeaks" to l.lightLeaks,
                "weave" to l.weave, "flicker" to l.flicker, "grain.amount" to l.grain.amount, "grain.color" to l.grain.color,
                "analog.amount" to l.analog.amount, "analog.tracking" to l.analog.tracking, "analog.dropouts" to l.analog.dropouts, "analog.border" to l.analog.border, "fisheye" to l.fisheye, "mirrors" to l.mirrors,
            )
            unit.forEach { (k, v) -> check(v in 0f..1f, "$k hors de [0,1]") }
            check(l.grain.size in 0.4f..4f, "grain.size hors de [0.4,4]")
            check(l.visualFps in 0..60, "visualFps invalide")
            val c = l.color
            check(c.shadowTint.size == 3 && c.highlightTint.size == 3, "virage incomplet")
            check(listOf(c.hueShift, c.hueSat, c.hueLum).all { it.size == 6 }, "6 teintes attendues")
            check(c.monoMix == null || c.monoMix.size == 3 && c.monoMix.sum() > 0f, "monoMix invalide")
            check(c.negative == null || c.negative.size == 3 && c.negative.all { it in .2f..1f }, "support de négatif invalide")
            check(c.contrast in -1f..1f, "contraste hors de [-1,1]")
            check(c.blackLift in 0f..0.4f && c.whitePoint in 0.6f..1f, "noirs ou blancs hors limites")
            (listOf(p.cartridge.base, p.cartridge.ink) + p.cartridge.stripes).forEach { check(isColor(it), "couleur $it invalide") }
            check(p.frame != PrintFrame.CARD || p.cards.isNotEmpty(), "carte absente")
            check(p.cards.distinctBy { it.shape }.size == p.cards.size, "deux cartes pour un même format")
            p.cards.forEach { k ->
                check(k.width in 64..FilmCard.MAX_SIDE && k.height in 64..FilmCard.MAX_SIDE && isColor(k.paper), "carte hors limites")
                check(k.cells.size in 1..FilmCard.MAX_CELLS && k.shots in 1..k.cells.size, "${k.cells.size} emplacements pour ${k.shots} photos")
                check(k.cells.all { it.w >= 32 && it.h >= 32 && it.x >= 0 && it.y >= 0 && it.x + it.w <= k.width + 1 && it.y + it.h <= k.height + 1 && it.r in 0f..minOf(it.w, it.h) / 2 }, "emplacement hors de la carte")
            }
            return if (p.cards.isEmpty()) p else p.copy(frame = PrintFrame.CARD)
        }

        fun parseTheme(json: String, expectedId: String? = null): BodyTheme {
            val t = try {
                IrolumaJson.decodeFromString<BodyTheme>(json)
            } catch (e: Exception) {
                throw ContentException("Thème illisible (${expectedId ?: "?"})", e)
            }
            if (t.schema !in 1..SCHEMA) throw ContentException("Thème ${t.id} : schéma non pris en charge")
            if (expectedId != null && t.id != expectedId) throw ContentException("Thème ${t.id} : identifiant différent du fichier")
            listOf(
                t.metal.base, t.metal.edgeLight, t.metal.edgeDark, t.leather.base, t.engraving, t.engravingMuted, t.icon, t.filmIcon,
                t.accent, t.button.top, t.button.bottom, t.button.rim, t.button.ink, t.shutter.lacquer, t.shutter.lacquerDark,
                t.shutter.highlight, t.shutter.crownLight, t.shutter.crownDark, t.panel.background, t.panel.cell, t.panel.cellEdge,
                t.panel.text, t.panel.textMuted, t.panel.active,
                *listOfNotNull(t.leather.stitch).toTypedArray(),
            ).forEach { if (!isColor(it)) throw ContentException("Thème ${t.id} : couleur $it invalide") }
            if (t.shutter.knurls !in 24..180 || t.button.corner !in 0.05f..0.5f || t.metal.sheen !in 0f..1f) throw ContentException("Thème ${t.id} : forme hors limites")
            return t
        }

        fun parseLens(json: String, expectedId: String? = null): LensProfile {
            val p = try {
                IrolumaJson.decodeFromString<LensProfile>(json)
            } catch (e: Exception) {
                throw ContentException("Objectif illisible (${expectedId ?: "?"})", e)
            }
            fun check(ok: Boolean, what: String) { if (!ok) throw ContentException("Objectif ${p.id} : $what") }
            check(p.schema in 1..SCHEMA, "schéma non pris en charge")
            check(expectedId == null || p.id == expectedId, "identifiant différent du fichier")
            val l = p.look
            check(l.crop in 1f..2f && l.distortion in 0f..2f, "géométrie hors limites")
            check(listOf(l.edgeBlur, l.swirl, l.streak, l.mist, l.fringe, l.vignette, l.softness, l.bloom, l.diffusion, l.halation, l.contrast, l.skin, l.star, l.bokeh, l.miniature, l.prism, l.night, l.makeup, l.face).all { it in 0f..1f }, "valeur hors de [0,1]")
            check(l.points in setOf(4, 6, 8), "nombre de branches")
            check(listOf(p.barrel.body, p.barrel.ring, p.barrel.coating).all(::isColor), "couleur invalide")
            return p
        }

        private val COLOR = Regex("#[0-9A-Fa-f]{6}([0-9A-Fa-f]{2})?")
        fun isColor(s: String) = COLOR.matches(s)
    }
}

/** Règles de la version gratuite, centralisées pour être testées. */
object Entitlements {
    const val FREE_THEME = "heritage"

    /** Une recette faite uniquement d'éléments gratuits s'ouvre à tous, d'où qu'elle vienne. */
    fun needsPremium(r: Recipe, content: Content): Boolean {
        val a = r.adjustments
        return content.profile(r.profileId).premium || content.frameOf(r)?.premium == true || r.lens?.let { content.lens(it.id).premium } == true || a.lutId != null || a.halation != null ||
            a.diffusion != null || a.contrast != 0f || a.saturation != 1f || a.sharpness != 0f || a.temperature != null
    }

    /** Ramène les réglages à ce que permet la version gratuite, sans effacer les préférences enregistrées. */
    fun enforce(chosen: AppSettings, content: Content, premium: Boolean): AppSettings {
        // Une pellicule ou un cadre du moment dont la date est passée rend la place à ceux de tous les jours.
        val s = content.current(content.settled(chosen))
        if (premium) return s
        val d = com.iroluma.core.look.LookAdjustments()
        return s.copy(
            frameId = s.frameId?.takeIf { !content.profile(it).premium },
            profileId = if (content.profile(s.profileId).premium) content.fallback.id else s.profileId,
            watermark = true,
            lens = if (content.lens(s.lens.id).premium) LensChoice() else s.lens,
            themeId = if (content.theme(s.themeId).premium) FREE_THEME else s.themeId,
            capture = if (s.capture.resolution == com.iroluma.core.model.VideoResolution.UHD4K)
                s.capture.copy(resolution = com.iroluma.core.model.VideoResolution.FHD1080) else s.capture,
            adjustments = s.adjustments.copy(
                lutId = null, halation = d.halation, diffusion = d.diffusion,
                contrast = d.contrast, saturation = d.saturation, sharpness = d.sharpness, temperature = d.temperature,
            ),
        )
    }
}
