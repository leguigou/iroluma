package com.iroluma.ui.parts

import com.iroluma.core.data.gear
import com.iroluma.core.data.written
import androidx.compose.runtime.Composable
import com.iroluma.core.camera.*
import com.iroluma.core.data.AppSettings
import com.iroluma.core.data.QuickSetting
import com.iroluma.core.look.FilmProfile
import com.iroluma.core.look.Indicators
import com.iroluma.core.look.LookAdjustments
import com.iroluma.core.look.Overlay
import com.iroluma.core.look.ShutterSound
import com.iroluma.core.model.*
import com.iroluma.ui.design.formatEv
import com.iroluma.ui.res.*
import com.iroluma.ui.state.AppModel
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/**
 * Un réglage du menu Fn sous forme de crans. Tous partagent la même réglette ;
 * [supported] reflète le matériel, jamais une simulation.
 */
class QuickControl(
    val setting: QuickSetting,
    val label: String,
    val options: List<String>,
    val index: Int,
    val supported: Boolean = true,
    /** Change la session caméra : indisponible pendant l'enregistrement. */
    val structural: Boolean = false,
    val automatic: Boolean = false,
    /** Cran d'origine de la pellicule, repéré sur la réglette. */
    val origin: Int? = null,
    val select: (Int) -> Unit,
) {
    val value: String get() = options.getOrNull(index) ?: "—"
    val changed get() = origin != null && index != origin
}

private fun percentSteps() = (0..100).map { "$it %" }
/** De −100 à +100 % par pas de 2 : assez fin pour « +8 % », encore maniable au doigt. */
private fun signedSteps() = (-50..50).map { signedPercent(it * 2) }
fun signedPercent(v: Int) = if (v > 0) "+$v %" else if (v < 0) "−${-v} %" else "0"
private val kelvins = (2500..6500 step 100) + (7000..10000 step 500)

val QuickSetting.title: StringResource
    get() = when (this) {
        QuickSetting.ISO -> Res.string.q_iso
        QuickSetting.SHUTTER -> Res.string.q_shutter
        QuickSetting.WHITE_BALANCE -> Res.string.q_white_balance
        QuickSetting.FPS -> Res.string.q_fps
        QuickSetting.GRAIN -> Res.string.q_grain
        QuickSetting.FORMAT -> Res.string.q_format
        QuickSetting.KELVIN -> Res.string.q_kelvin
        QuickSetting.FOCUS -> Res.string.q_focus
        QuickSetting.RESOLUTION -> Res.string.q_resolution
        QuickSetting.INTENSITY -> Res.string.q_intensity
        QuickSetting.STABILIZATION -> Res.string.q_stabilization
        QuickSetting.EXPOSURE -> Res.string.q_exposure
        QuickSetting.CONTRAST -> Res.string.q_contrast
        QuickSetting.SATURATION -> Res.string.q_saturation
        QuickSetting.SHARPNESS -> Res.string.q_sharpness
        QuickSetting.VIGNETTE -> Res.string.q_vignette
        QuickSetting.HALATION -> Res.string.q_halation
        QuickSetting.DIFFUSION -> Res.string.q_diffusion
        QuickSetting.IMPERFECTIONS -> Res.string.q_imperfections
        QuickSetting.TEMPERATURE -> Res.string.q_temperature
        QuickSetting.DATE -> Res.string.d_date
        QuickSetting.INDICATORS -> Res.string.d_indicators
        QuickSetting.SOUND -> Res.string.q_sound
    }

val WhiteBalance.title: StringResource
    get() = when (this) {
        WhiteBalance.AUTO -> Res.string.v_auto
        WhiteBalance.TUNGSTEN -> Res.string.wb_tungsten
        WhiteBalance.FLUORESCENT -> Res.string.wb_fluorescent
        WhiteBalance.DAYLIGHT -> Res.string.wb_daylight
        WhiteBalance.CLOUDY -> Res.string.wb_cloudy
        WhiteBalance.SHADE -> Res.string.wb_shade
    }

/** Comme sur un dos dateur : rien, la date, la date et l'heure, l'heure seule. */
@Composable
fun dateModes() = listOf(stringResource(Res.string.d_none), stringResource(Res.string.d_day), stringResource(Res.string.d_day_time), stringResource(Res.string.d_time))
fun dateMode(o: Overlay) = when { o.date && o.time -> 2; o.date -> 1; o.time -> 3; else -> 0 }
/** Un choix fait à la main l'emporte sur la date d'office des pellicules VHS. */
fun Overlay.withDateMode(i: Int) = copy(date = i == 1 || i == 2, time = i >= 2, tape = false)

/** Réglages de rendu : communs au viseur et au développement d'une vidéo existante. */
@Composable
fun lookControl(q: QuickSetting, a: LookAdjustments, profile: FilmProfile, change: ((LookAdjustments) -> LookAdjustments) -> Unit): QuickControl? {
    val film = stringResource(Res.string.v_film)
    val label = stringResource(q.title)
    val look = profile.look

    // Valeur affichée : celle réellement appliquée, comme sur une bague graduée. Revenir au repère rend la main à la pellicule.
    fun overridable(value: Float?, own: Float, set: (LookAdjustments, Float?) -> LookAdjustments): QuickControl {
        val origin = (own * a.intensity * 100).roundToInt().coerceIn(0, 100)
        return QuickControl(q, label, percentSteps(), value?.let { (it * 100).roundToInt().coerceIn(0, 100) } ?: origin, automatic = value == null, origin = origin) { i ->
            change { set(it, if (i == origin) null else i / 100f) }
        }
    }

    fun signed(value: Float, set: (LookAdjustments, Float) -> LookAdjustments) =
        QuickControl(q, label, signedSteps(), (value * 50).roundToInt().coerceIn(-50, 50) + 50, origin = 50) { i -> change { set(it, (i - 50) / 50f) } }

    return when (q) {
        QuickSetting.GRAIN -> overridable(a.grain, look.grain.amount) { s, v -> s.copy(grain = v) }
        QuickSetting.INTENSITY -> QuickControl(q, label, percentSteps(), (a.intensity * 100).roundToInt(), origin = 100) { i -> change { it.copy(intensity = i / 100f) } }
        QuickSetting.CONTRAST -> signed(a.contrast) { s, v -> s.copy(contrast = v) }
        QuickSetting.SATURATION -> signed(a.saturation - 1f) { s, v -> s.copy(saturation = 1f + v) }
        QuickSetting.SHARPNESS -> signed(a.sharpness) { s, v -> s.copy(sharpness = v) }
        QuickSetting.VIGNETTE -> overridable(a.vignette, look.vignette) { s, v -> s.copy(vignette = v) }
        QuickSetting.HALATION -> overridable(a.halation, look.halation) { s, v -> s.copy(halation = v) }
        QuickSetting.DIFFUSION -> overridable(a.diffusion, look.diffusion) { s, v -> s.copy(diffusion = v) }
        QuickSetting.TEMPERATURE -> QuickControl(q, label, listOf(film) + kelvins.map { "$it K" }, a.temperature?.let { t -> 1 + kelvins.indices.minBy { kotlin.math.abs(kelvins[it] - t) } } ?: 0, automatic = a.temperature == null, origin = 0) { i ->
            change { it.copy(temperature = if (i == 0) null else kelvins[i - 1]) }
        }
        QuickSetting.IMPERFECTIONS -> QuickControl(q, label, (0..20).map { "${it * 10} %" }, (a.imperfections * 10).roundToInt().coerceIn(0, 20), origin = 10) { i -> change { it.copy(imperfections = i / 10f) } }
        else -> null
    }
}

@Composable
fun quickControl(q: QuickSetting, model: AppModel, s: AppSettings, e: EngineState, m: ManualControls): QuickControl {
    lookControl(q, s.adjustments, model.content.profile(s.profileId)) { model.adjust(it) }?.let { return it }
    val label = stringResource(q.title)
    val auto = stringResource(Res.string.v_auto)
    val caps = e.capabilities
    fun off() = QuickControl(q, label, listOf("—"), 0, supported = false) {}

    return when (q) {
        QuickSetting.ISO -> {
            val isos = caps.isoRange?.let(Scales::iso).orEmpty()
            if (isos.isEmpty()) off()
            else QuickControl(q, label, listOf(auto) + isos.map { "$it" }, m.iso?.let { 1 + Scales.nearest(isos, it.toDouble()) } ?: 0, automatic = m.iso == null) { i ->
                model.shooting.setManual { it.copy(iso = if (i == 0) null else isos[i - 1]) }
            }
        }
        QuickSetting.SHUTTER -> {
            val speeds = caps.shutterRangeNs?.let { Scales.shutter(it, e.active.fps) }.orEmpty()
            if (speeds.isEmpty()) off()
            else QuickControl(q, label, listOf(auto) + speeds.map { "1/$it" }, m.shutterNs?.let { 1 + Scales.nearest(speeds, 1e9 / it) } ?: 0, automatic = m.shutterNs == null) { i ->
                model.shooting.setManual { it.copy(shutterNs = if (i == 0) null else 1_000_000_000L / speeds[i - 1]) }
            }
        }
        QuickSetting.WHITE_BALANCE -> {
            val modes = caps.whiteBalances
            if (modes.size < 2) off()
            else QuickControl(q, label, modes.map { stringResource(it.title) }, if (m.kelvin != null) -1 else modes.indexOf(m.whiteBalance), automatic = m.whiteBalance == WhiteBalance.AUTO && m.kelvin == null) { i ->
                model.shooting.setManual { it.copy(whiteBalance = modes[i], kelvin = null) }
            }
        }
        QuickSetting.KELVIN ->
            if (!caps.kelvin) off()
            else QuickControl(q, label, listOf(auto) + Scales.KELVIN.map { "$it K" }, m.kelvin?.let { 1 + Scales.nearest(Scales.KELVIN, it.toDouble()) } ?: 0, automatic = m.kelvin == null) { i ->
                model.shooting.setManual { it.copy(kelvin = if (i == 0) null else Scales.KELVIN[i - 1], whiteBalance = WhiteBalance.AUTO) }
            }
        QuickSetting.FOCUS ->
            if (!caps.manualFocus) off()
            else QuickControl(q, label, listOf(auto, stringResource(Res.string.v_infinity)) + (1..20).map { "${it * 5}" }, m.focus?.let { 1 + (it * 20).roundToInt() } ?: 0, automatic = m.focus == null) { i ->
                model.shooting.setManual { it.copy(focus = if (i == 0) null else (i - 1) / 20f) }
            }
        QuickSetting.FPS -> {
            val rates = caps.frameRates[e.active.resolution].orEmpty()
            if (rates.isEmpty()) off()
            else QuickControl(q, label, rates.map { "${it}p" }, rates.indexOf(e.active.fps), structural = true) { i -> model.capture { it.copy(fps = rates[i]) } }
        }
        QuickSetting.RESOLUTION -> {
            val res = caps.resolutions
            if (res.isEmpty()) off()
            else QuickControl(q, label, res.map { it.label }, res.indexOf(e.active.resolution), structural = true) { i ->
                if (res[i] != VideoResolution.UHD4K || model.requirePremium()) model.capture { it.copy(resolution = res[i]) }
            }
        }
        QuickSetting.FORMAT ->
            model.shooting.shapes(s).let { l -> QuickControl(q, label, model.shooting.shapeLabels(s), model.shooting.shapeIndex(s), structural = true) { i -> model.capture { it.copy(format = l[i]) } } }
        QuickSetting.STABILIZATION ->
            if (!caps.stabilization) off()
            else QuickControl(q, label, listOf(stringResource(Res.string.v_off), stringResource(Res.string.v_on)), if (e.active.stabilization) 1 else 0, structural = true) { i -> model.capture { it.copy(stabilization = i == 1) } }
        QuickSetting.EXPOSURE -> {
            if (caps.evStep <= 0f || m.manualExposure) off()
            else {
                val n = ((caps.evMax - caps.evMin) / caps.evStep).roundToInt()
                QuickControl(q, label, (0..n).map { formatEv(caps.evMin + it * caps.evStep) }, ((e.ev - caps.evMin) / caps.evStep).roundToInt()) { i -> model.camera.setExposure(caps.evMin + i * caps.evStep) }
            }
        }
        QuickSetting.DATE -> QuickControl(q, label, dateModes(), dateMode(model.content.written(s))) { i -> model.edit { it.copy(overlay = it.overlay.withDateMode(i)) } }
        QuickSetting.INDICATORS -> QuickControl(q, label, listOf(stringResource(Res.string.d_none), stringResource(Res.string.d_viewfinder), stringResource(Res.string.d_video)), s.overlay.indicators.ordinal) { i ->
            model.edit { it.copy(overlay = it.overlay.copy(indicators = Indicators.entries[i])) }
        }
        QuickSetting.SOUND -> model.content.gear(model.shooting.framed(s)).let { film ->
            QuickControl(q, label, ShutterSound.entries.map { stringResource(it.title) }, (if (s.shutterSound) s.soundOf(film) else ShutterSound.NONE).ordinal, origin = film.sound.ordinal) { i -> model.films.setSound(film, ShutterSound.entries[i]) }
        }
        else -> off()
    }
}

val ShutterSound.title: StringResource
    get() = when (this) {
        ShutterSound.REFLEX -> Res.string.snd_reflex
        ShutterSound.RANGEFINDER -> Res.string.snd_rangefinder
        ShutterSound.MEDIUM -> Res.string.snd_medium
        ShutterSound.INSTANT -> Res.string.snd_instant
        ShutterSound.BOOTH -> Res.string.snd_booth
        ShutterSound.CINE -> Res.string.snd_cine
        ShutterSound.CAMCORDER -> Res.string.snd_camcorder
        ShutterSound.DIGITAL -> Res.string.snd_digital
        ShutterSound.NONE -> Res.string.snd_none
    }
