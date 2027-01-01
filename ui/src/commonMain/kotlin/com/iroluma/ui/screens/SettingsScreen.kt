package com.iroluma.ui.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iroluma.core.camera.WideLens
import com.iroluma.core.data.*
import com.iroluma.core.look.Finder
import com.iroluma.core.look.LookAdjustments
import com.iroluma.core.model.*
import com.iroluma.ui.design.*
import com.iroluma.ui.parts.Confirm
import com.iroluma.ui.parts.NoticeBar
import com.iroluma.ui.parts.Page
import com.iroluma.ui.parts.fadeTop
import com.iroluma.ui.parts.formatBytes
import com.iroluma.ui.parts.title
import com.iroluma.ui.res.*
import com.iroluma.ui.state.AppModel
import com.iroluma.ui.state.Panel
import com.iroluma.ui.state.Permission
import com.iroluma.ui.state.Screen
import org.jetbrains.compose.resources.stringResource

/** Langues proposées, écrites dans leur propre langue : elles restent lisibles après une erreur de choix. */
private val languages = listOf("fr" to "Français", "en" to "English", "es" to "Español", "it" to "Italiano", "de" to "Deutsch", "ja" to "日本語")

@Composable
fun SettingsScreen(model: AppModel, s: AppSettings) {
    val e by model.engine.collectAsState()
    val purchases by model.premium.collectAsState()
    val developer by model.developer.collectAsState()
    val owned by model.platform.purchases.state.collectAsState()
    val referral by model.platform.referral.state.collectAsState()
    val beta by model.platform.beta.pass.collectAsState()
    val caps = e.capabilities
    // La caméra est à l'arrêt derrière cet écran : ce qui s'affiche est le choix, ramené à ce que le téléphone sait faire.
    val c = caps.clamp(s.capture)
    var confirmReset by remember { mutableStateOf(false) }
    Box {
        Page(model, stringResource(Res.string.settings_title)) {
            var query by remember { mutableStateOf(model.settingsQuery) }
            SearchField(model, query) { query = it; model.settingsQuery = it }
            val scroll = rememberScrollState(model.settingsScroll)
            DisposableEffect(Unit) { onDispose { model.settingsScroll = scroll.value } }
            CompositionLocalProvider(LocalQuery provides query.trim()) { SettingsList(
                Modifier.weight(1f).fillMaxWidth().fadeTop(scroll).verticalScroll(scroll).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)).padding(14.dp),
                empty = { BasicText(stringResource(Res.string.s_search_none), Modifier.padding(24.dp).semantics { liveRegion = LiveRegionMode.Polite }, style = LocalFonts.current.body.copy(color = LocalSkin.current.text)) },
            ) {
                Group(null) {
                    Link(stringResource(Res.string.p_title), planName(purchases), accent = true) { model.open(Screen.Premium) }
                    purchases.until?.let { Value(stringResource(if (it >= FOREVER) Res.string.p_title else Res.string.p_until), if (it >= FOREVER) stringResource(Res.string.p_forever) else model.platform.formatDate(it)) }
                    if (model.platform.referral.supported) {
                        if (referral.canJoin || referral.guest) Link(stringResource(Res.string.rf_mine), if (referral.guest) "${referral.takes} / $GUEST_TAKES" else "", keywords = listOf("QR Code")) { model.referrals.openGuest() }
                        Link(stringResource(Res.string.rf_title), referral.sponsor?.let { "${it.guests}" } ?: "") { model.referrals.openReferral() }
                    }
                }

                // Seulement sur le téléphone d'un bêta-testeur, le temps de la période.
                beta?.let { pass ->
                    Group(stringResource(Res.string.beta_title)) {
                        Link(stringResource(Res.string.report_title), "", accent = true, keywords = ReportKind.entries.map { stringResource(it.title) }) { model.betaTests.write() }
                        Link(stringResource(Res.string.beta_mine), stringResource(Res.string.season_until, model.platform.formatDate(pass.until - 1))) { model.click(); model.open(Screen.Beta) }
                    }
                }

                Group(stringResource(Res.string.s_camera)) {
                    if (caps.resolutions.isNotEmpty()) {
                        Choice(model, stringResource(Res.string.s_resolution), caps.resolutions.map { it.label }, caps.resolutions.indexOf(c.resolution)) { i ->
                            val r = caps.resolutions[i]; if (r != VideoResolution.UHD4K || model.requirePremium()) model.capture { it.copy(resolution = r) }
                        }
                        val rates = caps.frameRates[c.resolution].orEmpty()
                        Choice(model, stringResource(Res.string.s_fps), rates.map { "$it" }, rates.indexOf(c.fps)) { i -> model.capture { it.copy(fps = rates[i]) } }
                    }
                    if (caps.photoSizes.size > 1) {
                        Choice(model, stringResource(Res.string.s_photo_size), caps.photoSizes.map { "${it.megapixels} MP" }, caps.photoSizes.indexOf(caps.photoSize(c.photoMegapixels))) { i -> model.capture { it.copy(photoMegapixels = caps.photoSizes[i].megapixels) } }
                        Note(stringResource(Res.string.s_photo_size_help))
                    }
                    val shapes = model.shooting.shapes(s)
                    Choice(model, stringResource(Res.string.s_format), model.shooting.shapeLabels(s), model.shooting.shapeIndex(s)) { i -> model.capture { it.copy(format = shapes[i]) } }
                    Note(stringResource(Res.string.s_format_help))
                    // L'ultra grand-angle que la bague de zoom atteint n'est pas un choix à part.
                    val lenses = caps.lenses.filter { it.facing == c.facing }.let { l -> l.filter { it.id != l.firstOrNull()?.let { main -> WideLens.of(l, main, 1f)?.id } } }
                    if (lenses.size > 1) Choice(model, stringResource(Res.string.s_lens), lenses.map { it.focalEquivalent?.let { f -> "$f mm" } ?: it.id }, lenses.indexOfFirst { it.id == c.lensId }.coerceAtLeast(0)) { i -> model.capture { it.copy(lensId = lenses[i].id) } }
                    if (caps.stabilization) Switch(model, stringResource(Res.string.s_stabilization), c.stabilization) { v -> model.capture { it.copy(stabilization = v) } }
                    Switch(model, stringResource(Res.string.s_audio), s.audio) { v -> model.edit { it.copy(audio = v) }; if (v && model.platform.permissions.value.microphone != Permission.GRANTED) model.platform.requestMicrophone() }
                    Link(stringResource(Res.string.finder_title), stringResource(s.finder.title), keywords = Finder.entries.map { stringResource(it.title) }) { model.click(); model.toCamera(Panel.FINDER) }
                    Switch(model, stringResource(Res.string.s_grid), s.grid) { v -> model.edit { it.copy(grid = v) } }
                    Switch(model, stringResource(Res.string.s_level), s.level) { v -> model.edit { it.copy(level = v) } }
                    Switch(model, stringResource(Res.string.s_mirror), c.mirrorSelfie) { v -> model.capture { it.copy(mirrorSelfie = v) } }
                    Switch(model, stringResource(Res.string.s_review), s.reviewPhoto) { v -> model.edit { it.copy(reviewPhoto = v) } }
                    Switch(model, stringResource(Res.string.s_fullscreen), s.fullscreen) { v -> model.edit { it.copy(fullscreen = v) } }
                    Switch(model, stringResource(Res.string.s_minimal), s.minimalWhileRecording) { v -> model.edit { it.copy(minimalWhileRecording = v) } }
                    Choice(model, stringResource(Res.string.s_quality), listOf(stringResource(Res.string.quality_eco), stringResource(Res.string.quality_balanced), stringResource(Res.string.quality_high)), s.quality.ordinal) { i -> model.edit { it.copy(quality = QualityTier.entries[i]) } }
                }

                Group(stringResource(Res.string.d_title)) {
                    Link(stringResource(Res.string.d_open), stringResource(s.overlay.style.title), keywords = displayKeywords()) { model.click(); model.open(Screen.Display) }
                }

                Group(stringResource(Res.string.s_film)) {
                    val films = model.content.films.filter { !it.premium || purchases.premium }
                    Choice(model, stringResource(Res.string.s_default_film), listOf(stringResource(Res.string.s_last_film)) + films.map { it.fullName }, films.indexOfFirst { it.id == s.defaultProfileId } + 1) { i -> model.edit { it.copy(defaultProfileId = films.getOrNull(i - 1)?.id) } }
                    // Toujours visible : sans Premium, il reste activé et grisé, et le toucher mène à Premium.
                    Switch(model, stringResource(Res.string.s_watermark), s.watermark || !purchases.premium, locked = !purchases.premium, keywords = listOf(stringResource(Res.string.s_watermark_off), "watermark"), onChange = model::toggleWatermark)
                    Link(stringResource(Res.string.scan_title), "", keywords = listOf(stringResource(Res.string.p_title), stringResource(Res.string.s_watermark_off), stringResource(Res.string.recipe_import))) { model.click(); model.codes.scan(true) }
                    if (s.luts.isNotEmpty() && purchases.premium) Choice(model, stringResource(Res.string.s_lut), listOf(stringResource(Res.string.s_none)) + s.luts.map { it.name }, s.luts.indexOfFirst { it.id == s.adjustments.lutId } + 1) { i -> model.adjust { it.copy(lutId = s.luts.getOrNull(i - 1)?.id) } }
                    Link(stringResource(Res.string.lens_virtual), model.content.lens(s.lens.id).name) { model.click(); model.toCamera(Panel.LENSES) }
                    Link(stringResource(Res.string.recipe_import), "") { model.click(); model.open(Screen.RecipeImport) }
                    Link(stringResource(Res.string.s_import_lut), "", locked = !purchases.premium) { model.films.importLut() }
                    Link(stringResource(Res.string.s_reset_film), "") { model.click(); model.adjust { LookAdjustments(dateStamp = it.dateStamp, lutId = it.lutId) } }
                }

                Group(stringResource(Res.string.s_body)) {
                    // Le choix se fait sur le boîtier lui-même, pour juger la matière en situation.
                    Link(stringResource(Res.string.s_theme), model.workshop.bodyName(s)) { model.click(); model.toCamera(Panel.BODY) }
                    Switch(model, stringResource(Res.string.s_haptics), s.haptics) { v -> model.edit { it.copy(haptics = v) } }
                    Switch(model, stringResource(Res.string.s_shutter_sound), s.shutterSound) { v -> model.edit { it.copy(shutterSound = v) } }
                    Switch(model, stringResource(Res.string.s_sounds), s.sounds) { v -> model.edit { it.copy(sounds = v) } }
                    Switch(model, stringResource(Res.string.s_animations), s.animations) { v -> model.edit { it.copy(animations = v) } }
                    QuickOrder(model, s)
                }

                Group(stringResource(Res.string.s_storage)) {
                    Switch(model, stringResource(Res.string.s_save_photo), s.photoSaveMode != SaveMode.EFFECTS, keywords = listOf(stringResource(Res.string.kind_original))) { v -> model.edit { it.copy(photoSaveMode = if (v) SaveMode.BOTH else SaveMode.EFFECTS) } }
                    Note(stringResource(if (s.photoSaveMode != SaveMode.EFFECTS) Res.string.save_photo_on else Res.string.save_photo_off))
                    Choice(model, stringResource(Res.string.s_save_mode), listOf(stringResource(Res.string.save_effects), stringResource(Res.string.save_original), stringResource(Res.string.save_both)), s.saveMode.ordinal) { i -> model.edit { it.copy(saveMode = SaveMode.entries[i]) } }
                    if (s.saveMode == SaveMode.BOTH) Note(stringResource(Res.string.save_both_help))
                    if (s.saveMode == SaveMode.EFFECTS) Note(stringResource(Res.string.save_effects_help))
                    Choice(model, stringResource(Res.string.s_codec), listOf("H.264", "H.265"), s.exportCodec.ordinal) { i -> model.edit { it.copy(exportCodec = ExportCodec.entries[i]) } }
                    Choice(model, stringResource(Res.string.s_export_quality), listOf(stringResource(Res.string.exp_compact), stringResource(Res.string.exp_standard), stringResource(Res.string.exp_master)), s.exportQuality.ordinal) { i -> model.edit { it.copy(exportQuality = ExportQuality.entries[i]) } }
                    val free = stringResource(Res.string.s_free_space)
                    Link(stringResource(Res.string.cache_title), formatBytes(remember { model.platform.freeSpaceBytes() }), keywords = listOf(free, stringResource(Res.string.s_clear_cache))) { model.click(); model.open(Screen.Cache) }
                    Link(stringResource(Res.string.bk_title), "", keywords = listOf(stringResource(Res.string.bk_restore), stringResource(Res.string.bk_send), stringResource(Res.string.bk_save))) { model.click(); model.open(Screen.Backup) }
                    Note(stringResource(Res.string.s_folder))
                }

                Group(stringResource(Res.string.s_app)) {
                    Choice(model, stringResource(Res.string.s_language), listOf(stringResource(Res.string.s_system)) + languages.map { it.second }, languages.indexOfFirst { it.first == s.language } + 1) { i -> model.edit { it.copy(language = languages.getOrNull(i - 1)?.first) } }
                    Link(stringResource(Res.string.perm_settings), "") { model.platform.openSystemSettings() }
                    Link(stringResource(Res.string.s_privacy), "") { model.open(Screen.Privacy) }
                    Link(stringResource(Res.string.s_licenses), "") { model.open(Screen.Licenses) }
                    if (model.platform.purchases.store) Link(stringResource(Res.string.p_restore), "") { model.click(); model.platform.purchases.restore() }
                    Link(stringResource(Res.string.s_reset_all), "") { confirmReset = true }
                    Value(stringResource(Res.string.s_version), model.platform.version, Modifier.pointerInput(Unit) { detectTapGestures { model.tapVersion() } })
                    if (model.platform.seasons.supported) Switch(model, stringResource(Res.string.s_seasons), s.seasonFilms) { v -> model.seasons.showSeasons(v) }
                    // Seulement sur un téléphone qui a filmé le QR Code de l'administration.
                    val trial by model.seasons.trial.collectAsState()
                    if (trial) Switch(model, stringResource(Res.string.s_trial), true) { model.seasons.leaveTrial() }
                    if (model.platform.updates.supported) {
                        val up by model.platform.updates.state.collectAsState()
                        Switch(model, stringResource(Res.string.s_check_updates), s.checkUpdates) { v -> model.edit { it.copy(checkUpdates = v) } }
                        Link(stringResource(Res.string.s_check_now), when (up) {
                            UpdateState.Checking -> "…"
                            UpdateState.UpToDate -> stringResource(Res.string.up_none)
                            UpdateState.Unreachable -> stringResource(Res.string.up_offline)
                            is UpdateState.Available, is UpdateState.Ready, is UpdateState.Failed, is UpdateState.Downloading -> stringResource(Res.string.up_see)
                            UpdateState.None -> ""
                        }) {
                            model.click()
                            // Une version déjà trouvée s'ouvre dans le viseur, sur sa carte.
                            if (up is UpdateState.Available || up is UpdateState.Ready || up is UpdateState.Failed || up is UpdateState.Downloading) model.toCamera() else model.platform.updates.check()
                        }
                    }
                    if (model.platform.purchases.canToggle && (owned.premium || developer)) Switch(model, stringResource(Res.string.s_dev_premium), owned.premium) { model.platform.purchases.toggleForDevelopment() }
                    if (model.platform.isDebug) { val d by model.diagnostics.collectAsState(); Switch(model, stringResource(Res.string.s_dev_diag), d) { model.diagnostics.value = it } }
                }
                if (query.isBlank()) Column(Modifier.padding(vertical = 18.dp).pointerInput(Unit) { detectTapGestures { model.tapVersion() } }, Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
                    IrolumaLogo(Color.White.copy(alpha = .55f), width = 150.dp)
                    BasicText("${stringResource(Res.string.s_version)} ${model.platform.version}", style = LocalFonts.current.label.copy(color = Color.White.copy(alpha = .55f)))
                }
            } }
        }
        NoticeBar(model, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 24.dp), progress = false)
        if (confirmReset) Confirm(stringResource(Res.string.s_reset_confirm), stringResource(Res.string.s_reset), { confirmReset = false }) { model.resetAll() }
    }
}

/** « Actif · Annuel », ou « Non actif ». */
@Composable
private fun planName(p: PurchaseState): String {
    val plan = p.plan?.let { stringResource(it.title) }
    return if (!p.premium) stringResource(Res.string.p_off) else listOfNotNull(stringResource(Res.string.p_on), plan).joinToString(" · ")
}

/** Composition du menu Fn : les réglages activés gardent leur ordre d'activation. */
@Composable
private fun QuickOrder(model: AppModel, s: AppSettings) {
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    var open by remember { mutableStateOf(false) }
    val help = stringResource(Res.string.s_quick_help); val names = QuickSetting.entries.map { stringResource(it.title) }
    if (!found(stringResource(Res.string.s_quick_order), help, more = names)) return
    Link(stringResource(Res.string.s_quick_order), "${s.quickSettings.size}", keywords = names + help) { model.tick(); open = !open }
    if (open) Column(Modifier.background(Color.Black.copy(alpha = .25f))) {
        Note(help)
        (s.quickSettings + QuickSetting.entries.filter { it !in s.quickSettings }).forEach { q ->
            val rank = s.quickSettings.indexOf(q)
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(rank >= 0, role = Role.Checkbox) { add ->
                model.tick()
                model.edit { it.copy(quickSettings = if (add) it.quickSettings + q else (it.quickSettings - q).ifEmpty { listOf(q) }) }
            }.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                BasicText(if (rank >= 0) "${rank + 1}" else "", Modifier.width(30.dp), style = fonts.label.copy(color = skin.active, fontSize = 15.sp))
                Label(stringResource(q.title), Modifier.weight(1f), if (rank >= 0) skin.text else skin.textMuted); SelectMark(rank >= 0)
            }
        }
    }
}
