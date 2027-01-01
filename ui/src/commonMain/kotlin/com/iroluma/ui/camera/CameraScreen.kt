package com.iroluma.ui.camera

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import com.iroluma.core.camera.*
import com.iroluma.core.data.AppSettings
import com.iroluma.ui.design.*
import com.iroluma.ui.parts.TUNE
import com.iroluma.ui.res.*
import com.iroluma.ui.state.AppModel
import com.iroluma.ui.state.Panel
import org.jetbrains.compose.resources.stringResource

private val PLATE = 122.dp

private val DRAWER = 322.dp

@Composable
fun CameraScreen(model: AppModel, s: AppSettings, skins: Map<String, Skin>) {
    val e by model.engine.collectAsState()
    val panel by model.panel.collectAsState()
    val recording = e.recording is RecordingState.Active
    // Pendant la prise, seuls l'essentiel et l'arrêt restent en évidence.
    val quiet = recording && s.minimalWhileRecording

    model.platform.OnBack(panel != Panel.NONE) { model.back() }

    BoxWithConstraints(Modifier.fillMaxSize().background(Color(0xFF0B0B0C))) {
        val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val w = maxWidth; val h = maxHeight
        if (w <= h) {
            val leather = (h * .215f).coerceIn(150.dp, 200.dp) + bottomInset
            val body = PLATE + leather
            Box(Modifier.fillMaxWidth().height(if (s.fullscreen) h else h - body + 12.dp)) { ViewfinderArea(model, s, e, quiet, false) }
            if (s.fullscreen) FloatingControls(model, e, Modifier.align(Alignment.BottomCenter).padding(bottom = bottomInset + 18.dp))
            else BodyColumn(model, s, e, panel, skins, quiet, leather, bottomInset, h - leather - 40.dp, Modifier.align(Alignment.BottomCenter))
        } else {
            val side = 340.dp
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxHeight()) { ViewfinderArea(model, s, e, quiet, true) }
                if (!s.fullscreen) Box(Modifier.width(side).fillMaxHeight()) {
                    val leather = if (panel == Panel.NONE) h - PLATE + 10.dp else 140.dp + bottomInset
                    BodyColumn(model, s, e, panel, skins, quiet, leather, bottomInset, h - leather + 10.dp, Modifier.align(Alignment.BottomCenter), endInset = true)
                }
            }
            if (s.fullscreen) FloatingControls(model, e, Modifier.align(Alignment.CenterEnd).padding(end = 24.dp), vertical = true)
        }
        // Le boîtier masqué emporte les paramètres avec lui : son retour doit toujours être sous les yeux.
        if (s.fullscreen && !e.recording.isBusy) PhysicalKey(
            { model.click(); model.edit { it.copy(fullscreen = false) } }, stringResource(Res.string.show_body),
            // En paysage, le bord droit appartient au déclencheur et à la molette.
            if (w <= h) Modifier.align(Alignment.TopEnd).safeDrawingPadding().padding(top = 46.dp, end = 16.dp) else Modifier.align(Alignment.BottomStart).safeDrawingPadding().padding(start = 16.dp, bottom = 16.dp),
            size = 46.dp,
        ) { GlyphIcon(Glyph.BODY, LocalSkin.current.buttonInk, size = 27.dp) }
        val scanning by model.codes.scanning.collectAsState()
        if (scanning) ScanView(model)
        // Jamais pendant une prise ni par-dessus un tiroir ouvert.
        val found by model.codes.found.collectAsState()
        FoundCard(model, found?.takeIf { !scanning && !e.recording.isBusy && panel == Panel.NONE }, Modifier.align(if (w <= h) Alignment.TopCenter else Alignment.TopStart).safeDrawingPadding().padding(top = 48.dp, start = 18.dp, end = 18.dp))
        UpdateCard(model, !scanning && found == null && !e.recording.isBusy && panel == Panel.NONE, Modifier.align(if (w <= h) Alignment.TopCenter else Alignment.TopStart).safeDrawingPadding().padding(top = 48.dp, start = 18.dp, end = 18.dp))
    }
}

/** Le boîtier : plaque de commandes (qui s'ouvre en tiroir) au-dessus du cuir. */
@Composable
private fun BodyColumn(
    model: AppModel, s: AppSettings, e: EngineState, panel: Panel, skins: Map<String, Skin>, quiet: Boolean,
    leatherHeight: Dp, bottomInset: Dp, maxDrawer: Dp, modifier: Modifier, endInset: Boolean = false,
) {
    val skin = LocalSkin.current; val motion = LocalMotion.current
    val height by animateDpAsState(
        if (panel == Panel.NONE) PLATE else minOf((if (panel == Panel.LOOK) TUNE else DRAWER) + if (s.recipeModified && panel != Panel.BODY && panel != Panel.FINDER) RECIPE_BAR else 0.dp, maxDrawer),
        if (motion) spring(dampingRatio = .86f, stiffness = 420f) else snap(), label = "drawer",
    )
    // En paysage, le tiroir ne peut pas grandir : la barre de recette prend alors la place de la réglette.
    val tight = maxDrawer < DRAWER
    val fn = rememberFnTurn(panel == Panel.QUICK)
    val end = if (endInset) WindowInsets.displayCutout.union(WindowInsets.navigationBars).asPaddingValues().calculateEndPadding(LayoutDirection.Ltr) else 0.dp
    Box(modifier.fillMaxWidth()) {
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(leatherHeight).leather(skin, 21.dp).padding(end = end)) {
            LeatherRow(model, e, Modifier.fillMaxWidth().padding(bottom = bottomInset, top = 12.dp).align(Alignment.Center))
        }
        Box(Modifier.padding(bottom = leatherHeight - 12.dp).fillMaxWidth().height(height).shadow(10.dp, RoundedCornerShape(14.dp), clip = false)) {
            AnimatedContent(panel, transitionSpec = {
                val d = if (motion) 160 else 0
                fadeIn(tween(d, d / 2)) togetherWith fadeOut(tween(d / 2)) using null
            }, modifier = Modifier.fillMaxSize(), label = "panel") { p ->
                when (p) {
                    Panel.NONE -> ControlPlate(model, s, e, quiet, end, fn)
                    Panel.QUICK -> Drawer(stringResource(Res.string.q_title), { model.toggle(Panel.QUICK) }) { QuickPanel(model, s, e) }
                    Panel.LOOK -> TuneDrawer(model, s, e, maxDrawer < TUNE + if (s.recipeModified) RECIPE_BAR else 0.dp)
                    Panel.FILMS -> KitDrawer(model, Panel.FILMS) { FilmsPanel(model, s, tight) }
                    Panel.FRAMES -> KitDrawer(model, Panel.FRAMES) { FramesPanel(model, s, tight) }
                    Panel.LENSES -> KitDrawer(model, Panel.LENSES) { LensesPanel(model, s, tight) }
                    Panel.BODY -> KitDrawer(model, Panel.BODY) { BodyPanel(model, s, skins) }
                    Panel.FINDER -> KitDrawer(model, Panel.FINDER) { FindersPanel(model, s, tight) }
                }
            }
        }
    }
}
