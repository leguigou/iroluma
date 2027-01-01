package com.iroluma.ui.screens

import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iroluma.core.data.GUEST_TAKES
import com.iroluma.core.camera.WideLens
import com.iroluma.core.look.Finder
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
    val developer by model.developer.collectAsState()
    val owned by model.platform.purchases.state.collectAsState()
    val referral by model.platform.referral.state.collectAsState()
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
                        if (referral.canJoin || referral.guest) Link(stringResource(Res.string.rf_mine), if (referral.guest) "${referral.takes} / $GUEST_TAKES" else "", keywords = listOf("QR Code")) { model.openGuest() }
                        Link(stringResource(Res.string.rf_title), referral.sponsor?.let { "${it.guests}" } ?: "") { model.openReferral() }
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
                    val shapes = model.shapes(s)
                    Choice(model, stringResource(Res.string.s_format), model.shapeLabels(s), model.shapeIndex(s)) { i -> model.capture { it.copy(format = shapes[i]) } }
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
                    Switch(model, stringResource(Res.string.s_fullscreen), s.fullscreen) { v -> model.edit { it.copy(fullscreen = v) } }
                    Switch(model, stringResource(Res.string.s_minimal), s.minimalWhileRecording) { v -> model.edit { it.copy(minimalWhileRecording = v) } }
                    Choice(model, stringResource(Res.string.s_quality), listOf(stringResource(Res.string.quality_eco), stringResource(Res.string.quality_balanced), stringResource(Res.string.quality_high)), s.quality.ordinal) { i -> model.edit { it.copy(quality = QualityTier.entries[i]) } }
                }

                Group(stringResource(Res.string.d_title)) {
                    Link(stringResource(Res.string.d_open), stringResource(s.overlay.style.title), keywords = displayKeywords()) { model.click(); model.open(Screen.Display) }
                }

                Group(stringResource(Res.string.s_film)) {
                    val films = model.content.profiles.filter { !it.premium || purchases.premium }
                    Choice(model, stringResource(Res.string.s_default_film), listOf(stringResource(Res.string.s_last_film)) + films.map { it.fullName }, films.indexOfFirst { it.id == s.defaultProfileId } + 1) { i -> model.edit { it.copy(defaultProfileId = films.getOrNull(i - 1)?.id) } }
                    // Toujours visible : sans Premium, il reste activé et grisé, et le toucher mène à Premium.
                    Switch(model, stringResource(Res.string.s_watermark), s.watermark || !purchases.premium, locked = !purchases.premium, keywords = listOf(stringResource(Res.string.s_watermark_off), "watermark"), onChange = model::toggleWatermark)
                    Link(stringResource(Res.string.scan_title), "", keywords = listOf(stringResource(Res.string.p_title), stringResource(Res.string.s_watermark_off), stringResource(Res.string.recipe_import))) { model.click(); model.scan(true) }
                    if (s.luts.isNotEmpty() && purchases.premium) Choice(model, stringResource(Res.string.s_lut), listOf(stringResource(Res.string.s_none)) + s.luts.map { it.name }, s.luts.indexOfFirst { it.id == s.adjustments.lutId } + 1) { i -> model.adjust { it.copy(lutId = s.luts.getOrNull(i - 1)?.id) } }
                    Link(stringResource(Res.string.lens_virtual), model.content.lens(s.lens.id).name) { model.click(); model.toCamera(Panel.LENSES) }
                    Link(stringResource(Res.string.recipe_import), "") { model.click(); model.open(Screen.RecipeImport) }
                    Link(stringResource(Res.string.s_import_lut), "", locked = !purchases.premium) { model.importLut() }
                    Link(stringResource(Res.string.s_reset_film), "") { model.click(); model.adjust { LookAdjustments(dateStamp = it.dateStamp, lutId = it.lutId) } }
                }

                Group(stringResource(Res.string.s_body)) {
                    // Le choix se fait sur le boîtier lui-même, pour juger la matière en situation.
                    Link(stringResource(Res.string.s_theme), model.bodyName(s)) { model.click(); model.toCamera(Panel.BODY) }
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
                    if (model.platform.seasons.supported) Switch(model, stringResource(Res.string.s_seasons), s.seasonFilms) { v -> model.showSeasons(v) }
                    // Seulement sur un téléphone qui a filmé le QR Code de l'administration.
                    val trial by model.trial.collectAsState()
                    if (trial) Switch(model, stringResource(Res.string.s_trial), true) { model.leaveTrial() }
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
        if (confirmReset) Confirm(stringResource(Res.string.s_reset_confirm), stringResource(Res.string.s_reset), { confirmReset = false }) { model.resetAll() }
    }
}

/** Texte cherché dans les paramètres ; vide : tout est affiché. */
private val LocalQuery = compositionLocalOf { "" }

@Composable
private fun found(vararg texts: String, more: List<String> = emptyList()): Boolean {
    val q = LocalQuery.current
    return q.isEmpty() || Search.matches(q, texts.asList() + more)
}

@Composable
private fun ColumnScope.SearchField(model: AppModel, query: String, onChange: (String) -> Unit) {
    val skin = LocalSkin.current; val fonts = LocalFonts.current; val focus = LocalFocusManager.current
    val label = stringResource(Res.string.s_search)
    Row(
        Modifier.align(Alignment.CenterHorizontally).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)).padding(start = 14.dp, end = 14.dp, top = 12.dp)
            .widthIn(max = 620.dp).fillMaxWidth().height(50.dp).cell(skin, radius = 12.dp).padding(start = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GlyphIcon(Glyph.SEARCH, skin.textMuted, size = 21.dp)
        BasicTextField(
            query, { onChange(it.take(60)) }, Modifier.weight(1f).padding(horizontal = 12.dp).semantics { contentDescription = label },
            textStyle = fonts.body.copy(color = skin.text), singleLine = true, cursorBrush = SolidColor(skin.active),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
            decorationBox = { field ->
                Box(Modifier.fillMaxHeight(), Alignment.CenterStart) {
                    if (query.isEmpty()) BasicText(label, Modifier.clearAndSetSemantics {}, style = fonts.body.copy(color = skin.textMuted), maxLines = 1)
                    field()
                }
            },
        )
        val clear = stringResource(Res.string.s_search_clear)
        if (query.isNotEmpty()) Box(Modifier.size(48.dp).clickable(role = Role.Button) { model.tick(); onChange("") }.semantics { contentDescription = clear }, Alignment.Center) { GlyphIcon(Glyph.CLOSE, skin.text, size = 19.dp) }
    }
}

/** Empile les groupes en ignorant ceux que la recherche a vidés ; [empty] s'affiche s'il ne reste rien. */
@Composable
private fun SettingsList(modifier: Modifier, empty: @Composable () -> Unit, content: @Composable () -> Unit) = Layout(listOf(content, empty), modifier) { (groups, none), k ->
    val c = k.copy(minWidth = 0, minHeight = 0)
    val shown = groups.map { it.measure(c) }.filter { it.height > 0 }.ifEmpty { none.map { it.measure(c) } }
    val gap = 18.dp.roundToPx()
    layout(k.maxWidth, (shown.sumOf { it.height } + gap * (shown.size - 1)).coerceAtLeast(k.minHeight)) {
        var y = 0
        for (p in shown) { p.place((k.maxWidth - p.width) / 2, y); y += p.height + gap }
    }
}

/** Un titre qui correspond à la recherche garde tout son groupe ; un groupe sans ligne disparaît. */
@Composable
internal fun Group(title: String?, content: @Composable ColumnScope.() -> Unit) {
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    val whole = title != null && found(title)
    Layout({
        CompositionLocalProvider(LocalQuery provides if (whole) "" else LocalQuery.current) { Column(Modifier.fillMaxWidth().cell(skin, radius = 12.dp).padding(vertical = 4.dp), content = content) }
        title?.let { BasicText(it, Modifier.padding(start = 6.dp, bottom = 8.dp).semantics { heading() }, style = fonts.engraved.copy(color = skin.active)) }
    }, Modifier.widthIn(max = 620.dp).fillMaxWidth()) { m, k ->
        val c = k.copy(minHeight = 0)
        val card = m[0].measure(c)
        val head = m.getOrNull(1)?.measure(c.copy(minWidth = 0))
        if (card.height <= 9.dp.roundToPx()) layout(0, 0) {}
        else layout(card.width, card.height + (head?.height ?: 0)) { head?.place(0, 0); card.place(0, head?.height ?: 0) }
    }
}

@Composable
internal fun Label(text: String, modifier: Modifier = Modifier, color: Color = LocalSkin.current.text) = BasicText(text, modifier, style = LocalFonts.current.body.copy(color = color))

@Composable
internal fun Note(text: String) { if (found(text)) BasicText(text, Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = LocalFonts.current.label.copy(color = LocalSkin.current.textMuted)) }

/** « Actif · Annuel », ou « Non actif ». */
@Composable
private fun planName(p: PurchaseState): String {
    val plan = p.plan?.let { stringResource(it.title) }
    return if (!p.premium) stringResource(Res.string.p_off) else listOfNotNull(stringResource(Res.string.p_on), plan).joinToString(" · ")
}

@Composable
private fun Value(label: String, value: String, modifier: Modifier = Modifier) { if (found(label)) Row(modifier.fillMaxWidth().heightIn(min = 50.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
    Label(label, Modifier.weight(1f)); Label(value, color = LocalSkin.current.textMuted)
} }

@Composable
internal fun Link(label: String, value: String, accent: Boolean = false, locked: Boolean = false, keywords: List<String> = emptyList(), onClick: () -> Unit) {
    if (!found(label, value, more = keywords)) return
    val skin = LocalSkin.current
    Row(Modifier.fillMaxWidth().heightIn(min = 50.dp).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Label(label, Modifier.weight(1f), if (accent) skin.active else skin.text)
        Label(value, color = skin.textMuted)
        GlyphIcon(if (locked) Glyph.LOCK else Glyph.CHEVRON, skin.textMuted, Modifier.padding(start = 6.dp), size = 19.dp)
    }
}

/** Interrupteur à glissière mécanique. */
@Composable
internal fun Switch(model: AppModel, label: String, value: Boolean, locked: Boolean = false, keywords: List<String> = emptyList(), onChange: (Boolean) -> Unit) {
    if (!found(label, more = keywords)) return
    val skin = LocalSkin.current
    val f by animateFloatAsState(if (value) 1f else 0f, label = "switch")
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).toggleable(value, role = Role.Switch) { model.click(); onChange(it) }.padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Label(label, Modifier.weight(1f).padding(end = 12.dp), if (locked) skin.textMuted else skin.text)
        if (locked) GlyphIcon(Glyph.LOCK, skin.textMuted, Modifier.padding(end = 8.dp), size = 19.dp)
        Box(Modifier.size(50.dp, 26.dp).alpha(if (locked) .4f else 1f).drawBehind {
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
    if (!found(label, more = options)) return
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
