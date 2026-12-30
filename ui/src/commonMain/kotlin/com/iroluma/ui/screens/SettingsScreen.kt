package com.iroluma.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iroluma.core.data.*
import com.iroluma.core.look.LookAdjustments
import com.iroluma.core.model.*
import com.iroluma.ui.*
import com.iroluma.ui.camera.title
import com.iroluma.ui.design.*
import com.iroluma.ui.res.*
import org.jetbrains.compose.resources.stringResource

/** Langues proposées, écrites dans leur propre langue : elles restent lisibles après une erreur de choix. */
private val languages = listOf("fr" to "Français", "en" to "English", "es" to "Español", "it" to "Italiano", "de" to "Deutsch", "ja" to "日本語")

@Composable
fun SettingsScreen(model: AppModel, s: AppSettings) {
    val e by model.engine.collectAsState()
    val purchases by model.premium.collectAsState()
    val caps = e.capabilities
    val c = s.capture
    var confirmReset by remember { mutableStateOf(false) }
    Box {
        Page(model, stringResource(Res.string.settings_title)) {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp), horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (!purchases.premium) Group(null) { Link(stringResource(Res.string.p_title), "", accent = true) { model.open(Screen.Premium) } }

                Group(stringResource(Res.string.s_camera)) {
                    if (caps.resolutions.isNotEmpty()) {
                        Choice(model, stringResource(Res.string.s_resolution), caps.resolutions.map { it.label }, caps.resolutions.indexOf(e.active.resolution)) { i ->
                            val r = caps.resolutions[i]; if (r != VideoResolution.UHD4K || model.requirePremium()) model.capture { it.copy(resolution = r) }
                        }
                        val rates = caps.frameRates[e.active.resolution].orEmpty()
                        Choice(model, stringResource(Res.string.s_fps), rates.map { "$it" }, rates.indexOf(e.active.fps)) { i -> model.capture { it.copy(fps = rates[i]) } }
                    }
                    Choice(model, stringResource(Res.string.s_format), AspectFormat.entries.map { it.label }, c.format.ordinal) { i -> model.capture { it.copy(format = AspectFormat.entries[i]) } }
                    val lenses = caps.lenses.filter { it.facing == c.facing }
                    if (lenses.size > 1) Choice(model, stringResource(Res.string.s_lens), lenses.map { it.focalEquivalent?.let { f -> "$f mm" } ?: it.id }, lenses.indexOfFirst { it.id == c.lensId }.coerceAtLeast(0)) { i -> model.capture { it.copy(lensId = lenses[i].id) } }
                    if (caps.stabilization) Switch(model, stringResource(Res.string.s_stabilization), c.stabilization) { v -> model.capture { it.copy(stabilization = v) } }
                    Switch(model, stringResource(Res.string.s_audio), s.audio) { v -> model.edit { it.copy(audio = v) }; if (v && model.platform.permissions.value.microphone != Permission.GRANTED) model.platform.requestMicrophone() }
                    Switch(model, stringResource(Res.string.s_grid), s.grid) { v -> model.edit { it.copy(grid = v) } }
                    Switch(model, stringResource(Res.string.s_level), s.level) { v -> model.edit { it.copy(level = v) } }
                    Switch(model, stringResource(Res.string.s_mirror), c.mirrorSelfie) { v -> model.capture { it.copy(mirrorSelfie = v) } }
                    Switch(model, stringResource(Res.string.s_fullscreen), s.fullscreen) { v -> model.edit { it.copy(fullscreen = v) } }
                    Switch(model, stringResource(Res.string.s_minimal), s.minimalWhileRecording) { v -> model.edit { it.copy(minimalWhileRecording = v) } }
                    Choice(model, stringResource(Res.string.s_quality), listOf(stringResource(Res.string.quality_eco), stringResource(Res.string.quality_balanced), stringResource(Res.string.quality_high)), s.quality.ordinal) { i -> model.edit { it.copy(quality = QualityTier.entries[i]) } }
                }

                Group(stringResource(Res.string.d_title)) {
                    Link(stringResource(Res.string.d_open), stringResource(s.overlay.style.title)) { model.click(); model.open(Screen.Display) }
                }

                Group(stringResource(Res.string.s_film)) {
                    val films = model.content.profiles.filter { !it.premium || purchases.premium }
                    Choice(model, stringResource(Res.string.s_default_film), listOf(stringResource(Res.string.s_last_film)) + films.map { it.fullName }, films.indexOfFirst { it.id == s.defaultProfileId } + 1) { i -> model.edit { it.copy(defaultProfileId = films.getOrNull(i - 1)?.id) } }
                    if (purchases.premium) Switch(model, stringResource(Res.string.s_watermark), s.watermark, model::toggleWatermark)
                    else Link(stringResource(Res.string.s_watermark_off), "", locked = true) { model.open(Screen.Premium) }
                    if (s.luts.isNotEmpty() && purchases.premium) Choice(model, stringResource(Res.string.s_lut), listOf(stringResource(Res.string.s_none)) + s.luts.map { it.name }, s.luts.indexOfFirst { it.id == s.adjustments.lutId } + 1) { i -> model.adjust { it.copy(lutId = s.luts.getOrNull(i - 1)?.id) } }
                    Link(stringResource(Res.string.lens_virtual), model.content.lens(s.lens.id).name) { model.click(); model.toCamera(Panel.LENSES) }
                    Link(stringResource(Res.string.recipe_import), "") { model.click(); model.open(Screen.RecipeImport) }
                    Link(stringResource(Res.string.s_import_lut), "", locked = !purchases.premium) { model.importLut() }
                    Link(stringResource(Res.string.s_reset_film), "") { model.click(); model.adjust { LookAdjustments(dateStamp = it.dateStamp, lutId = it.lutId) } }
                }

                Group(stringResource(Res.string.s_body)) {
                    // Le choix se fait sur le boîtier lui-même, pour juger la matière en situation.
                    Link(stringResource(Res.string.s_theme), model.content.theme(s.themeId).name) { model.click(); model.toCamera(Panel.BODY) }
                    Switch(model, stringResource(Res.string.s_haptics), s.haptics) { v -> model.edit { it.copy(haptics = v) } }
                    Switch(model, stringResource(Res.string.s_sounds), s.sounds) { v -> model.edit { it.copy(sounds = v) } }
                    Switch(model, stringResource(Res.string.s_animations), s.animations) { v -> model.edit { it.copy(animations = v) } }
                    QuickOrder(model, s)
                }

                Group(stringResource(Res.string.s_storage)) {
                    Choice(model, stringResource(Res.string.s_save_mode), listOf(stringResource(Res.string.save_effects), stringResource(Res.string.save_original), stringResource(Res.string.save_both)), s.saveMode.ordinal) { i -> model.edit { it.copy(saveMode = SaveMode.entries[i]) } }
                    if (s.saveMode == SaveMode.BOTH) Note(stringResource(Res.string.save_both_help))
                    Choice(model, stringResource(Res.string.s_codec), listOf("H.264", "H.265"), s.exportCodec.ordinal) { i -> model.edit { it.copy(exportCodec = ExportCodec.entries[i]) } }
                    Choice(model, stringResource(Res.string.s_export_quality), listOf(stringResource(Res.string.exp_compact), stringResource(Res.string.exp_standard), stringResource(Res.string.exp_master)), s.exportQuality.ordinal) { i -> model.edit { it.copy(exportQuality = ExportQuality.entries[i]) } }
                    Value(stringResource(Res.string.s_free_space), formatBytes(remember { model.platform.freeSpaceBytes() }))
                    Link(stringResource(Res.string.s_clear_cache), "") { model.click(); model.platform.clearCache() }
                    Note(stringResource(Res.string.s_folder))
                }

                Group(stringResource(Res.string.s_app)) {
                    Choice(model, stringResource(Res.string.s_language), listOf(stringResource(Res.string.s_system)) + languages.map { it.second }, languages.indexOfFirst { it.first == s.language } + 1) { i -> model.edit { it.copy(language = languages.getOrNull(i - 1)?.first) } }
                    Link(stringResource(Res.string.perm_settings), "") { model.platform.openSystemSettings() }
                    Link(stringResource(Res.string.s_privacy), "") { model.open(Screen.Privacy) }
                    Link(stringResource(Res.string.s_licenses), "") { model.open(Screen.Licenses) }
                    Link(stringResource(Res.string.p_restore), "") { model.click(); model.platform.purchases.restore() }
                    Link(stringResource(Res.string.s_reset_all), "") { confirmReset = true }
                    Value(stringResource(Res.string.s_version), model.platform.version)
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
                    if (model.platform.purchases.canToggle) Switch(model, stringResource(Res.string.s_dev_premium), purchases.premium) { model.platform.purchases.toggleForDevelopment() }
                    if (model.platform.isDebug) { val d by model.diagnostics.collectAsState(); Switch(model, stringResource(Res.string.s_dev_diag), d) { model.diagnostics.value = it } }
                }
                IrolumaLogo(Color.White.copy(alpha = .55f), Modifier.padding(vertical = 18.dp), width = 150.dp)
            }
        }
        if (confirmReset) Confirm(stringResource(Res.string.s_reset_confirm), stringResource(Res.string.s_reset), { confirmReset = false }) { model.resetAll() }
    }
}

@Composable
internal fun Group(title: String?, content: @Composable ColumnScope.() -> Unit) {
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    Column(Modifier.widthIn(max = 620.dp).fillMaxWidth()) {
        title?.let { BasicText(it, Modifier.padding(start = 6.dp, bottom = 8.dp).semantics { heading() }, style = fonts.engraved.copy(color = skin.active)) }
        Column(Modifier.fillMaxWidth().cell(skin, radius = 12.dp).padding(vertical = 4.dp), content = content)
    }
}

@Composable
private fun Label(text: String, modifier: Modifier = Modifier, color: Color = LocalSkin.current.text) = BasicText(text, modifier, style = LocalFonts.current.body.copy(color = color))

@Composable
internal fun Note(text: String) = BasicText(text, Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = LocalFonts.current.label.copy(color = LocalSkin.current.textMuted))

@Composable
private fun Value(label: String, value: String) = Row(Modifier.fillMaxWidth().heightIn(min = 50.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
    Label(label, Modifier.weight(1f)); Label(value, color = LocalSkin.current.textMuted)
}

@Composable
internal fun Link(label: String, value: String, accent: Boolean = false, locked: Boolean = false, onClick: () -> Unit) {
    val skin = LocalSkin.current
    Row(Modifier.fillMaxWidth().heightIn(min = 50.dp).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Label(label, Modifier.weight(1f), if (accent) skin.active else skin.text)
        Label(value, color = skin.textMuted)
        GlyphIcon(if (locked) Glyph.LOCK else Glyph.CHEVRON, skin.textMuted, Modifier.padding(start = 6.dp), size = 19.dp)
    }
}

/** Interrupteur à glissière mécanique. */
@Composable
internal fun Switch(model: AppModel, label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    val skin = LocalSkin.current
    val f by animateFloatAsState(if (value) 1f else 0f, label = "switch")
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).toggleable(value, role = Role.Switch) { model.click(); onChange(it) }.padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Label(label, Modifier.weight(1f).padding(end = 12.dp))
        Box(Modifier.size(50.dp, 26.dp).drawBehind {
            val r = CornerRadius(size.height / 2)
            drawRoundRect(Color(0xFF0B0B0C), cornerRadius = r); drawRoundRect(skin.active.copy(alpha = .85f * f), cornerRadius = r)
            drawRoundRect(Color.Black.copy(alpha = .6f), cornerRadius = r, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
            val k = size.height * .42f; val cx = size.height / 2 + (size.width - size.height) * f
            drawCircle(Color.Black.copy(alpha = .4f), k * 1.1f, Offset(cx, size.height / 2 + 1.dp.toPx()))
            drawCircle(Brush.verticalGradient(listOf(Color(0xFFF7F6F4), Color(0xFF9A9998))), k, Offset(cx, size.height / 2))
            for (i in -1..1) drawLine(Color(0xFF77767A), Offset(cx + i * k * .32f, size.height * .36f), Offset(cx + i * k * .32f, size.height * .64f), 1.dp.toPx())
        })
    }
}

/** Liste de choix qui se déplie sur place. */
@Composable
internal fun Choice(model: AppModel, label: String, options: List<String>, index: Int, onSelect: (Int) -> Unit) {
    val skin = LocalSkin.current
    var open by remember { mutableStateOf(false) }
    Column(if (LocalMotion.current) Modifier.animateContentSize() else Modifier) {
        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(role = Role.DropdownList) { model.tick(); open = !open }.padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Label(label, Modifier.weight(1f).padding(end = 12.dp)); Label(options.getOrElse(index) { "—" }, color = skin.active)
        }
        if (open) Column(Modifier.fillMaxWidth().background(Color.Black.copy(alpha = .25f))) {
            options.forEachIndexed { i, o ->
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(i == index, role = Role.RadioButton) { model.click(); onSelect(i); open = false }.padding(start = 28.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Label(o, Modifier.weight(1f)); SelectMark(i == index)
                }
            }
        }
    }
}

/** Composition du menu Q : les réglages activés gardent leur ordre d'activation. */
@Composable
private fun QuickOrder(model: AppModel, s: AppSettings) {
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    var open by remember { mutableStateOf(false) }
    Link(stringResource(Res.string.s_quick_order), "${s.quickSettings.size}") { model.tick(); open = !open }
    if (open) Column(Modifier.background(Color.Black.copy(alpha = .25f))) {
        Note(stringResource(Res.string.s_quick_help))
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
