package com.iroluma.core.data

import com.iroluma.core.look.FilmProfile
import com.iroluma.core.look.Overlay
import com.iroluma.core.look.Print
import com.iroluma.core.look.PrintFrame
import com.iroluma.core.look.Recipe
import com.iroluma.core.look.LensProfile
import com.iroluma.core.model.CaptureMode

/*
 * Pellicule et cadre, choisis séparément.
 * La pellicule ([AppSettings.profileId]) donne les couleurs et le grain, en photo comme en vidéo.
 * Le cadre ([AppSettings.frameId]) donne le papier, les poses ou la composition, en photo seulement : en vidéo il est mis de côté, et revient.
 * Un cadre est décrit par un [FilmProfile] dont on prend le tirage ; son rendu n'est qu'un style suggéré, jamais imposé.
 */

/** Le cadre choisi, qu'il serve maintenant ou attende le retour en photo. */
fun Content.frame(s: AppSettings): FilmProfile? = s.frameId?.let(::profile)

/** Ce qui impose la photo et sa forme : le cadre en photo, ou une pellicule négative, qui montre toujours ses perforations. */
fun Content.mount(s: AppSettings): FilmProfile? =
    frame(s)?.takeIf { s.capture.mode == CaptureMode.PHOTO } ?: profile(s.profileId).takeIf { it.photoOnly }

/** Le tirage en vigueur, `null` pour une image sans rien autour. */
fun Content.print(s: AppSettings): Print? = mount(s)?.print(s.capture.format)

/** Date, témoins et bordure tels que la pellicule et le cadre les laissent. */
fun Content.written(s: AppSettings): Overlay = s.overlay.on(profile(s.profileId), print(s)?.frame)

/** L'appareil qu'on entend : celui du cadre, sinon celui de la pellicule. */
fun Content.gear(s: AppSettings): FilmProfile = mount(s) ?: profile(s.profileId)

/** Le cadre d'une recette. Avant que les deux se séparent, une pellicule à tirage portait le sien. */
fun Content.frameOf(r: Recipe): FilmProfile? = (r.frameId ?: r.profileId.takeIf { profile(it).isFrame })?.let(::profile)

/** Réglages écrits quand une pellicule à tirage imposait tout : elle devient un cadre et son style, sans que l'image change. */
fun Content.settled(s: AppSettings): AppSettings =
    if (s.frameId != null || !profile(s.profileId).isFrame) s
    else s.copy(frameId = s.profileId, capture = s.capture.copy(mode = CaptureMode.PHOTO))

/** Retire ce qui ne se propose plus : un cadre ou une pellicule dont la date est passée. */
fun Content.current(s: AppSettings): AppSettings {
    val t = if (s.frameId == null || available(s.frameId)) s else withFrame(s, null)
    return if (available(t.profileId)) t else backToEveryday(t)
}

/** Charge une pellicule ; le cadre reste. Celle de tous les jours est retenue, pour revenir après un style suggéré ou un caméscope. */
fun Content.withFilm(s: AppSettings, id: String): AppSettings = remembered(s).withFilm(id).copy(camcorder = null)

private fun Content.remembered(s: AppSettings) = if (everyday(s.profileId)) s.copy(everyday = s.loaded) else s
private fun Content.everyday(id: String) = profile(id).let { !it.isFrame && !it.camcorder }
private fun Content.backToEveryday(s: AppSettings) = s.everyday?.takeIf { available(it.profileId) && everyday(it.profileId) }?.let(s::with) ?: s.withFilm(fallback.id)

/** Pose un cadre, ou le retire ([id] nul). Le style suggéré du cadre précédent s'en va avec lui. */
fun Content.withFrame(s: AppSettings, id: String?): AppSettings {
    val base = if (s.frameId != null && id != s.frameId && s.profileId == s.frameId) backToEveryday(s) else s
    return base.copy(frameId = id).let { if (id == null) it else withMode(it, CaptureMode.PHOTO) }
}

/** Prend le style suggéré par le cadre en place, ou revient à la pellicule d'avant. */
fun Content.withStyle(s: AppSettings, on: Boolean): AppSettings = when {
    !on -> if (s.profileId == s.frameId) backToEveryday(s) else s
    s.frameId == null || s.frameId == s.profileId -> s
    else -> withFilm(s, s.frameId)
}

/** Photo ou vidéo. Un style de caméscope n'a pas de sens sur une photo : il attend le retour en vidéo. */
fun Content.withMode(s: AppSettings, mode: CaptureMode): AppSettings {
    val t = s.copy(capture = s.capture.copy(mode = mode)); val aside = s.camcorder
    return when {
        mode == s.capture.mode -> t
        mode == CaptureMode.PHOTO && profile(s.profileId).camcorder -> backToEveryday(t).copy(camcorder = s.loaded)
        mode == CaptureMode.VIDEO && aside != null -> (if (available(aside.profileId)) remembered(t).with(aside) else t).copy(camcorder = null)
        else -> t
    }
}

/** Charge une recette : sa pellicule, ses réglages, son objectif et son cadre, ou son absence de cadre. */
fun Content.withRecipe(s: AppSettings, r: Recipe, lens: LensProfile?): AppSettings {
    val f = frameOf(r)
    return remembered(s).withRecipe(r, lens).copy(camcorder = null, frameId = f?.id).let { if (f == null) it else it.copy(capture = it.capture.copy(mode = CaptureMode.PHOTO)) }
}

/** Pellicules à proposer : en photo sans les caméscopes, en vidéo sans les négatifs. Celle en place y figure toujours. */
fun Content.films(s: AppSettings): List<FilmProfile> {
    val photo = s.capture.mode == CaptureMode.PHOTO
    val l = films.filter { it.id == s.profileId || if (photo) !it.camcorder else !it.photoOnly }
    return if (l.any { it.id == s.profileId }) l else listOf(profile(s.profileId)) + l
}

/** Trucages et compositions, qui changent l'image elle-même et pas seulement ce qui l'entoure. */
val FilmProfile.special: Boolean get() = frame == PrintFrame.STEREO || frame == PrintFrame.KALEIDO || frame == PrintFrame.SLIT || frame == PrintFrame.DOUBLE
