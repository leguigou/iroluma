package com.iroluma.ui.camera

import com.iroluma.core.data.written
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import com.iroluma.core.camera.*
import com.iroluma.core.data.AppSettings
import com.iroluma.core.look.DisplayStyle
import com.iroluma.core.look.Indicators
import com.iroluma.core.look.Print
import com.iroluma.core.model.CaptureMode
import com.iroluma.core.model.FlashMode
import com.iroluma.ui.design.Glyph
import com.iroluma.ui.design.GlyphIcon
import com.iroluma.ui.design.LocalFonts
import com.iroluma.ui.design.LocalMotion
import com.iroluma.ui.res.*
import com.iroluma.ui.state.AppModel
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.stringResource

/** Informations de prise de vue. Dessinées par l'interface : jamais présentes dans le fichier. */
@Composable
internal fun BoxScope.Hud(model: AppModel, s: AppSettings, e: EngineState, quiet: Boolean, landscape: Boolean, /** Feuille à plusieurs poses, en cours. */ print: Print?) {
    val fonts = LocalFonts.current
    val rec = e.recording as? RecordingState.Active
    val photo = e.active.mode == CaptureMode.PHOTO
    // Un affichage de caméscope montre déjà le compteur et la batterie.
    val replaced = e.status == EngineStatus.RUNNING && s.overlay.indicators != Indicators.OFF && model.content.written(s).style != DisplayStyle.CINE
    Box(
        Modifier.fillMaxWidth().align(Alignment.TopCenter)
            .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = .42f), Color.Transparent)))
            .windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Top + WindowInsetsSides.Start)).padding(horizontal = 22.dp, vertical = 11.dp),
    ) {
        if (!quiet && e.status == EngineStatus.RUNNING) Row(Modifier.align(Alignment.CenterStart), Arrangement.spacedBy(12.dp)) {
            if (photo) e.still?.takeIf { !replaced }?.let { BasicText("${it.megapixels} MP", style = fonts.hud) }
            else if (!replaced) { BasicText(e.active.resolution.label, style = fonts.hud); BasicText("${e.active.fps}p", style = fonts.hud) }
            if (!s.audio && !photo) GlyphIcon(Glyph.MIC_OFF, Color(0xFFF0A81C), size = 19.dp)
        }
        if (!replaced && !photo) Row(Modifier.align(Alignment.Center), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            if (rec?.paused == true) GlyphIcon(Glyph.PAUSE, Color(0xFFF0A81C), size = 17.dp)
            else if (rec != null) {
                val blink = if (LocalMotion.current) { val t = rememberInfiniteTransition(label = "rec"); t.animateFloat(1f, .25f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "rec").value } else 1f
                Box(Modifier.size(11.dp).alpha(blink).background(Color(0xFFE5191C), CircleShape))
            }
            BasicText(formatTimecode(rec?.elapsedMs ?: 0), style = fonts.hud.copy(fontSize = 19.sp))
        }
        // Jamais de batterie ici : le téléphone l'affiche déjà. La touche du flash garde sa place, grisée quand il ne peut pas servir.
        val manual by model.shooting.manual.collectAsState()
        val sheet: @Composable () -> Unit = { if (print != null && photo && e.status == EngineStatus.RUNNING) PoseBadge(model, print, s, e, landscape) }
        if (!replaced) Box(Modifier.align(Alignment.Center)) { sheet() }
        // L'affichage de caméscope occupe les coins : le milieu, lui, est libre.
        Row(Modifier.align(if (replaced) Alignment.Center else Alignment.CenterEnd), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            if (replaced) sheet()
            if (e.status == EngineStatus.RUNNING) LightKey(model, s, photo, e.capabilities.flash && !(photo && manual.manualExposure))
        }
        if (e.focusLocked) BasicText(stringResource(Res.string.ae_af_lock), Modifier.align(Alignment.BottomCenter).offset(y = 24.dp).background(Color(0xFFF0A81C), RoundedCornerShape(3.dp)).clickable { model.camera.clearFocusLock() }.padding(horizontal = 7.dp, vertical = 2.dp),
            style = fonts.label.copy(color = Color.Black, fontSize = 12.sp))
    }
}

/** Éclair barré, éclair et « A », éclair plein. La zone à toucher dépasse le dessin, sans grossir le bandeau. */
@Composable
private fun LightKey(model: AppModel, s: AppSettings, photo: Boolean, usable: Boolean) {
    val lamp by model.shooting.lamp.collectAsState()
    val mode = if (!usable) FlashMode.OFF else if (photo) s.flash else if (lamp) FlashMode.ON else FlashMode.OFF
    val label = stringResource(when (mode) {
        FlashMode.OFF -> if (photo) Res.string.flash_off else Res.string.lamp_off
        FlashMode.AUTO -> Res.string.flash_auto
        FlashMode.ON -> if (photo) Res.string.flash_on else Res.string.lamp_on
    })
    Box(Modifier.size(30.dp, 22.dp), Alignment.Center) {
        Box(Modifier.requiredSize(54.dp, 48.dp).semantics { contentDescription = label; role = Role.Button }.pointerInput(Unit) { detectTapGestures { model.shooting.nextLight() } })
        val color = if (mode == FlashMode.OFF) Color.White else Color(0xFFF0A81C)
        GlyphIcon(when (mode) { FlashMode.OFF -> Glyph.FLASH_OFF; FlashMode.AUTO -> Glyph.FLASH_AUTO; FlashMode.ON -> Glyph.FLASH }, color.copy(alpha = if (usable) 1f else .4f), size = 24.dp)
    }
}

/** Mesures réelles du moteur, disponibles en construction de développement. */
@Composable
internal fun DiagnosticsView(model: AppModel, modifier: Modifier) {
    val d by model.camera.diagnostics.collectAsState()
    fun f(v: Float) = "${(v * 10).roundToInt() / 10f}"
    BasicText(
        "preview ${f(d.previewFps)} fps\ninput ${f(d.inputFps)} fps\nrecord ${f(d.recordFps)} fps\nrender ${f(d.renderMs)} ms\ndropped ${d.droppedFrames}\n${d.resolution}\nthermal ${d.thermal}\nmem ${d.memoryMb} MB",
        modifier.padding(8.dp).background(Color.Black.copy(alpha = .6f)).padding(8.dp), style = LocalFonts.current.label.copy(color = Color(0xFF9FE8A0), fontSize = 12.sp),
    )
}
