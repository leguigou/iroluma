package com.iroluma.ui.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.iroluma.core.data.*
import com.iroluma.core.look.*
import com.iroluma.core.model.AspectFormat
import com.iroluma.ui.design.*
import com.iroluma.ui.parts.*
import com.iroluma.ui.res.*
import com.iroluma.ui.state.AppModel
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.stringResource

private val developSettings = listOf(
    QuickSetting.INTENSITY, QuickSetting.GRAIN, QuickSetting.IMPERFECTIONS, QuickSetting.VIGNETTE, QuickSetting.HALATION,
    QuickSetting.DIFFUSION, QuickSetting.CONTRAST, QuickSetting.SATURATION, QuickSetting.SHARPNESS, QuickSetting.TEMPERATURE,
)

private enum class Tool { LENS, TRIM_IN, TRIM_OUT, FORMAT }

/** Chambre noire : même moteur de rendu que le viseur, appliqué à une vidéo existante. */
@Composable
fun DevelopScreen(model: AppModel, s: AppSettings, id: String) {
    val library by model.library.collectAsState()
    val m = library.firstOrNull { it.id == id } ?: return
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    val purchases by model.premium.collectAsState()
    val export by model.platform.exporter.state.collectAsState()
    val player = remember(id) { model.platform.player(m.uri, develop = true) }
    DisposableEffect(player) { onDispose { player.release() } }

    // Une vidéo déjà développée repart de l'original : on n'empile pas deux pellicules par surprise.
    var profileId by remember { mutableStateOf(if (m.kind == MediaKind.DEVELOPED) Content.ORIGINAL else (m.profileId ?: s.profileId).takeIf { model.content.profile(it).frame == null } ?: Content.ORIGINAL) }
    var adjustments by remember { mutableStateOf(if (m.kind == MediaKind.ORIGINAL) m.adjustments ?: LookAdjustments() else LookAdjustments()) }
    // Un original garde l'objectif de la prise ; une vidéo déjà développée en a déjà traversé un.
    var lens by remember { mutableStateOf(m.lens?.takeIf { m.kind == MediaKind.ORIGINAL && (purchases.premium || !model.content.lens(it.id).premium) } ?: LensChoice()) }
    // Essais propres à chaque pellicule, à partir de ses réglages de prise de vue.
    val tried = remember { mutableMapOf<String, LookAdjustments>() }
    var format by remember { mutableStateOf<AspectFormat?>(null) }
    var start by remember { mutableStateOf(0L) }
    var end by remember { mutableStateOf(m.durationMs) }
    var selected by remember { mutableStateOf<Any>(QuickSetting.INTENSITY) }
    var compare by remember { mutableStateOf(false) }
    var keep by remember { mutableStateOf(true) }
    val profile = model.content.profile(profileId)
    val look by produceState<ResolvedLook?>(null, profileId, adjustments, lens, s.watermark, s.overlay) { value = model.films.resolve(profileId, adjustments, lens, s.watermark, if (m.photo) s.overlay.still else s.overlay, m.createdAt - m.durationMs) }
    LaunchedEffect(look, compare) { look?.let { player.setLook(if (compare) null else it) } }

    val running = export as? ExportState.Running
    Page(model, stringResource(Res.string.develop_title), trailing = {
        MetalButton(if (running != null) "${(running.progress * 100).roundToInt()} %" else stringResource(Res.string.e_export), enabled = running == null && look != null) {
            model.click(); player.pause()
            model.developments.develop(model.developments.newJob(m, s, profileId, adjustments, lens).copy(format = format, startMs = start, endMs = end.takeIf { e -> e < m.durationMs }, dropOriginal = m.kind == MediaKind.ORIGINAL && !keep))
        }
    }) {
        Box(Modifier.weight(1f).fillMaxWidth().background(Color.Black)) {
            VideoFrame(model, player, m, format?.ratio)
            NoticeBar(model, Modifier.align(Alignment.TopCenter).padding(top = 12.dp))
            if (running != null) MetalButton(stringResource(Res.string.cancel), Modifier.align(Alignment.Center)) { model.click(); model.developments.cancelDevelopment() }
        }
        Column(Modifier.background(skin.panel).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { Transport(model, player, skin.text) }
                CompareKey(model) { compare = it }
            }
            if (selected == Tool.LENS) LensStrip(model, lens.id, { p ->
                if (!p.premium || model.requirePremium()) {
                    model.click()
                    if (format == model.content.lens(lens.id).format) format = null
                    p.format?.let { format = it }
                    lens = LensChoice(p.id, s.lensIntensity[p.id] ?: 1f)
                }
            }, Modifier.height(158.dp).padding(top = 14.dp))
            else FilmStrip(
                // Ce qui entoure une photo n'a pas de sens autour d'une vidéo : ni cadres, ni négatifs.
                model, profileId, adjustments, s.recipes.filter { model.content.profile(it.profileId).frame == null }, s.favoriteProfiles,
                onFilm = { p -> if (!p.premium || model.requirePremium()) { model.click(); if (p.id != profileId) { tried[profileId] = adjustments; profileId = p.id; adjustments = (tried[p.id] ?: s.adjustmentsOf(p.id)).copy(dateStamp = adjustments.dateStamp, lutId = adjustments.lutId) } } },
                onRecipe = { r -> if (!Entitlements.needsPremium(r, model.content) || model.requirePremium()) { model.click(); profileId = r.profileId; adjustments = r.adjustments; r.lens?.let { lens = it; format = model.content.lens(it.id).format ?: format } } }, Modifier.height(158.dp), lens, films = model.content.films.filter { !it.photoOnly },
            )
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp), Arrangement.spacedBy(8.dp)) {
                Tab(stringResource(Res.string.lens_virtual), selected == Tool.LENS) { selected = Tool.LENS }
                Tab(stringResource(Res.string.e_trim_in), selected == Tool.TRIM_IN) { selected = Tool.TRIM_IN }
                Tab(stringResource(Res.string.e_trim_out), selected == Tool.TRIM_OUT) { selected = Tool.TRIM_OUT }
                Tab(stringResource(Res.string.q_format), selected == Tool.FORMAT) { selected = Tool.FORMAT }
                developSettings.forEach { q -> Tab(stringResource(q.title), selected == q, q.premium && !purchases.premium) { selected = q } }
            }
            when (val t = selected) {
                is QuickSetting -> lookControl(t, adjustments, profile) { adjustments = it(adjustments) }?.let { Labeled(it.value) { ControlRuler(model, it, t.premium && !purchases.premium, false) } }
                Tool.LENS -> {
                    val v = (lens.intensity * 20).roundToInt(); val neutral = model.content.lens(lens.id).look == LensLook()
                    Labeled(if (neutral) "—" else "${v * 5} %") { DialRuler(21, v, stringResource(Res.string.lens_strength), "${v * 5} %", { model.tick(); lens = lens.copy(intensity = it / 20f) }, enabled = !neutral) }
                }
                Tool.FORMAT -> {
                    val names = listOf(stringResource(Res.string.e_format_source)) + AspectFormat.entries.map { it.label }
                    val i = format?.let { it.ordinal + 1 } ?: 0
                    Labeled(names[i]) { DialRuler(names.size, i, stringResource(Res.string.q_format), names[i], { model.tick(); format = AspectFormat.entries.getOrNull(it - 1) }) }
                }
                else -> {
                    val n = 101; val inPoint = t == Tool.TRIM_IN; val v = if (inPoint) start else end
                    Labeled(formatDuration(v)) {
                        DialRuler(n, (v * (n - 1) / m.durationMs.coerceAtLeast(1)).toInt().coerceIn(0, n - 1), stringResource(if (inPoint) Res.string.e_trim_in else Res.string.e_trim_out), formatDuration(v), {
                            val p = m.durationMs * it / (n - 1)
                            // Une demi-seconde au minimum entre l'entrée et la sortie.
                            if (inPoint) start = p.coerceAtMost((end - 500).coerceAtLeast(0)) else end = p.coerceAtLeast((start + 500).coerceAtMost(m.durationMs))
                            model.tick(); player.pause(); player.seekTo(if (inPoint) start else end)
                        })
                    }
                }
            }
            // Une prise d'IROLUMA peut céder la place à sa version développée ; un fichier importé n'est jamais touché.
            if (m.kind == MediaKind.ORIGINAL) {
                Switch(model, stringResource(Res.string.keep_original), keep) { keep = it }
                if (!keep) BasicText(stringResource(Res.string.keep_original_off), Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 10.dp), style = fonts.label.copy(color = skin.active))
            } else BasicText(stringResource(Res.string.e_keep_original), Modifier.fillMaxWidth().padding(bottom = 8.dp), style = fonts.label.copy(color = skin.textMuted, textAlign = TextAlign.Center))
        }
    }
}

@Composable
private fun Labeled(value: String, ruler: @Composable () -> Unit) {
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    Row(Modifier.height(62.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { ruler() }
        BasicText(value, Modifier.width(74.dp).padding(end = 12.dp), style = fonts.body.copy(color = skin.text, textAlign = TextAlign.End), maxLines = 1)
    }
}

@Composable
private fun Tab(text: String, active: Boolean, locked: Boolean = false, onClick: () -> Unit) {
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    Row(
        Modifier.height(48.dp).cell(skin, active).clickable(remember { MutableInteractionSource() }, null, role = Role.Tab, onClick = onClick).semantics(mergeDescendants = true) { selected = active }.padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(text, style = fonts.label.copy(color = if (active) skin.active else skin.text))
        if (locked) GlyphIcon(Glyph.LOCK, skin.textMuted, Modifier.padding(start = 4.dp), size = 14.dp)
    }
}
