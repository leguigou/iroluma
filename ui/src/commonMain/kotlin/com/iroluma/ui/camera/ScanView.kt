package com.iroluma.ui.camera

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.iroluma.core.camera.ScanPath
import com.iroluma.ui.design.LocalFonts
import com.iroluma.ui.design.LocalSkin
import com.iroluma.ui.parts.MetalButton
import com.iroluma.ui.parts.NoticeBar
import com.iroluma.ui.res.*
import com.iroluma.ui.state.AppModel
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource

private const val LATE_MS = 5_000L
private const val MANY = 20
private fun ScanPath.line() = "$images · $width×$height · $dark–$light · $ms ms"

/** Recherche d'un QR Code : un cache d'appareil, sa fenêtre et une touche pour sortir. Le reste du boîtier est inactif. */
@Composable
fun ScanView(model: AppModel) {
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    model.platform.OnBack(true) { model.codes.scan(false) }
    // Quitter l'écran arrête la lecture.
    DisposableEffect(Unit) { onDispose { if (model.codes.scanning.value) model.codes.scan(false) } }
    BoxWithConstraints(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { } }) {
        val wide = maxWidth > maxHeight
        val side = minOf(maxWidth * .72f, maxHeight * (if (wide) .74f else .42f), 340.dp)
        val x = if (wide) maxWidth * .3f else maxWidth / 2; val y = if (wide) maxHeight / 2 else maxHeight * .34f
        Canvas(Modifier.fillMaxSize()) {
            val s = side.toPx(); val r = Rect(Offset(x.toPx() - s / 2, y.toPx() - s / 2), Size(s, s)); val c = CornerRadius(18.dp.toPx())
            drawPath(Path().apply { fillType = PathFillType.EvenOdd; addRect(size.toRect()); addRoundRect(RoundRect(r, c)) }, Color.Black.copy(alpha = .82f))
            drawRoundRect(skin.active, r.topLeft, r.size, c, Stroke(2.5.dp.toPx()))
        }
        // Au-dessus du voile : l'avis du viseur, lui, est derrière.
        NoticeBar(model, Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 46.dp))
        val block = if (wide) Modifier.align(Alignment.CenterEnd).width(maxWidth * .38f) else Modifier.align(Alignment.TopCenter).padding(top = y + side / 2)
        Column(block.safeDrawingPadding().padding(24.dp).widthIn(max = 420.dp), Arrangement.spacedBy(20.dp), Alignment.CenterHorizontally) {
            // Sans résultat, dire quoi faire, et montrer ce que le lecteur a reçu : une capture d'écran suffit alors à trouver la panne.
            val d by model.camera.diagnostics.collectAsState(); val r = d.scan
            var waited by remember { mutableStateOf(false) }; LaunchedEffect(Unit) { delay(LATE_MS); waited = true }
            val late = waited || r.images >= MANY
            BasicText(
                stringResource(if (late) Res.string.scan_none else if (model.platform.unlock.supported) Res.string.scan_help else Res.string.scan_help_recipe),
                Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = fonts.body.copy(color = if (late) skin.active else Color.White, textAlign = TextAlign.Center),
            )
            if (late) BasicText("${model.platform.version}\nA ${r.camera.line()}\nB ${r.screen.line()}", style = fonts.label.copy(color = Color.White.copy(alpha = .6f), textAlign = TextAlign.Center))
            MetalButton(stringResource(Res.string.scan_cancel)) { model.click(); model.codes.scan(false) }
        }
    }
}
