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
import androidx.compose.ui.platform.LocalDensity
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

/** Largeur du boîtier, téléphone couché. */
private val SIDE = 340.dp

private fun leatherOf(h: Dp) = (h * .215f).coerceIn(150.dp, 200.dp)

@Composable
fun CameraScreen(model: AppModel, s: AppSettings, skins: Map<String, Skin>) {
    val e by model.engine.collectAsState()
    val panel by model.panel.collectAsState()
    val recording = e.recording is RecordingState.Active
    // Pendant la prise, seuls l'essentiel et l'arrêt restent en évidence.
    val quiet = recording && s.minimalWhileRecording

    model.platform.OnBack(panel != Panel.NONE) { model.back() }
    val fresh by model.reveal.fresh.collectAsState(); val open = fresh?.open == true
    val picture = rememberPicture(model, fresh)
    model.platform.OnBack(open) { model.reveal.back() }

    CompositionLocalProvider(LocalTray provides remember { Tray() }) { BoxWithConstraints(Modifier.fillMaxSize().background(Color(0xFF0B0B0C))) {
        val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val w = maxWidth; val h = maxHeight
        // Viseur caché par la photo : le lecteur d'écran ne doit pas s'y perdre.
        val hidden = if (open) Modifier.clearAndSetSemantics { } else Modifier
        // Sans boîtier, la plaque de la photo se pose au-dessus des touches flottantes, ou à leur gauche.
        val lift = bottomInset + if (w <= h) 144.dp else 12.dp; val bar = if (w <= h) PLATE else 96.dp; val right = if (w <= h) 0.dp else 168.dp
        val area = with(LocalDensity.current) {
            val top = WindowInsets.statusBars.getTop(this).toFloat()
            when {
                s.fullscreen -> Rect(0f, top, (w - right).toPx(), (h - lift - bar + 12.dp).toPx())
                w <= h -> Rect(0f, top, w.toPx(), (h - PLATE - leatherOf(h) - bottomInset + 12.dp).toPx())
                else -> Rect(0f, top, (w - SIDE).toPx(), h.toPx())
            }
        }
        val result: @Composable () -> Unit = { ResultView(model, fresh, picture, area, sideways = w > h && !s.fullscreen) }
        if (w <= h) {
            val leather = leatherOf(h) + bottomInset
            val body = PLATE + leather
            Box(Modifier.fillMaxWidth().height(if (s.fullscreen) h else h - body + 12.dp)) { Box(hidden) { ViewfinderArea(model, s, e, quiet, false) }; result() }
            if (s.fullscreen) FloatingControls(model, e, Modifier.align(Alignment.BottomCenter).padding(bottom = bottomInset + 18.dp))
            else BodyColumn(model, s, e, panel, skins, quiet, leather, bottomInset, h - leather - 40.dp, Modifier.align(Alignment.BottomCenter))
        } else {
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxHeight()) { Box(hidden) { ViewfinderArea(model, s, e, quiet, true) }; result() }
                if (!s.fullscreen) Box(Modifier.width(SIDE).fillMaxHeight()) {
                    val leather = if (panel == Panel.NONE) h - PLATE + 10.dp else 140.dp + bottomInset
                    BodyColumn(model, s, e, panel, skins, quiet, leather, bottomInset, h - leather + 10.dp, Modifier.align(Alignment.BottomCenter), endInset = true)
                }
            }
            if (s.fullscreen) FloatingControls(model, e, Modifier.align(Alignment.CenterEnd).padding(end = 24.dp), vertical = true)
        }
        if (s.fullscreen && open) Box(Modifier.align(Alignment.BottomStart).padding(start = 10.dp, end = 10.dp + right, bottom = lift).fillMaxWidth().height(bar)) { ResultPlate(model) }
        // Le boîtier masqué emporte les paramètres avec lui : son retour doit toujours être sous les yeux.
        if (s.fullscreen && !open && !e.recording.isBusy) PhysicalKey(
            { model.click(); model.edit { it.copy(fullscreen = false) } }, stringResource(Res.string.show_body),
            // En paysage, le bord droit appartient au déclencheur et à la molette.
            if (w <= h) Modifier.align(Alignment.TopEnd).safeDrawingPadding().padding(top = 46.dp, end = 16.dp) else Modifier.align(Alignment.BottomStart).safeDrawingPadding().padding(start = 16.dp, bottom = 16.dp),
            size = 46.dp,
        ) { GlyphIcon(Glyph.BODY, LocalSkin.current.buttonInk, size = 27.dp) }
        val scanning by model.codes.scanning.collectAsState()
        if (scanning) ScanView(model)
        // Jamais pendant une prise ni par-dessus un tiroir ouvert.
        val found by model.codes.found.collectAsState()
        FoundCard(model, found?.takeIf { !open && !scanning && !e.recording.isBusy && panel == Panel.NONE }, Modifier.align(if (w <= h) Alignment.TopCenter else Alignment.TopStart).safeDrawingPadding().padding(top = 48.dp, start = 18.dp, end = 18.dp))
        UpdateCard(model, !open && !scanning && found == null && !e.recording.isBusy && panel == Panel.NONE, Modifier.align(if (w <= h) Alignment.TopCenter else Alignment.TopStart).safeDrawingPadding().padding(top = 48.dp, start = 18.dp, end = 18.dp))
        Filing(model, fresh, picture, area)
    } }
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
            val open = model.reveal.fresh.collectAsState().value?.open == true && panel == Panel.NONE
            AnimatedContent(panel.takeUnless { open }, transitionSpec = {
                val d = if (motion) 160 else 0
                fadeIn(tween(d, d / 2)) togetherWith fadeOut(tween(d / 2)) using null
            }, modifier = Modifier.fillMaxSize(), label = "panel") { p ->
                when (p) {
                    null -> ResultPlate(model, end)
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
