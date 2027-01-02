package com.iroluma.ui.camera

import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import com.iroluma.core.data.UpdateInfo
import com.iroluma.core.data.UpdateState
import com.iroluma.core.look.Cartridge
import com.iroluma.core.look.FilmProfile
import com.iroluma.core.model.LocalizedText
import com.iroluma.ui.design.*
import com.iroluma.ui.parts.Plate
import com.iroluma.ui.parts.formatBytes
import com.iroluma.ui.res.*
import com.iroluma.ui.state.AppModel
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.stringResource

/** Mise à jour annoncée par une petite plaque du boîtier : métal gravé et vissé, alvéole sombre, cartouche numérotée. */
@Composable
fun UpdateCard(model: AppModel, visible: Boolean, modifier: Modifier = Modifier) {
    val state by model.platform.updates.state.collectAsState()
    val info = when (val s = state) {
        is UpdateState.Available -> s.info; is UpdateState.Downloading -> s.info; is UpdateState.Ready -> s.info; is UpdateState.Failed -> s.info
        else -> null
    }
    val motion = LocalMotion.current
    // La dernière carte reste dessinée pendant sa sortie.
    var last by remember { mutableStateOf<Pair<UpdateInfo, UpdateState>?>(null) }
    if (info != null) last = info to state
    AnimatedVisibility(
        visible && info != null, modifier,
        enter = if (motion) slideInVertically { -it } + fadeIn() else EnterTransition.None,
        exit = if (motion) slideOutVertically { -it } + fadeOut() else ExitTransition.None,
    ) { last?.let { (i, s) -> Plate(model, i, s) } }
}

/** Cartouche fictive : le numéro de version tient lieu de sensibilité. */
private fun cartridge(info: UpdateInfo) = FilmProfile(
    id = "update", name = "Iro", speed = "${info.versionCode}", description = LocalizedText(emptyMap()),
    cartridge = Cartridge(base = "#B3150F", ink = "#FFF4E0", stripes = listOf("#F0A81C", "#1C1C1C")),
)

@Composable
private fun Plate(model: AppModel, info: UpdateInfo, state: UpdateState) {
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    val u = model.platform.updates
    Column(
        Modifier.widthIn(max = 372.dp).fillMaxWidth().shadow(16.dp, RoundedCornerShape(14.dp)).metalPlate(skin).padding(horizontal = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Row(Modifier.fillMaxWidth().height(38.dp).padding(horizontal = 11.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Screw(); IrolumaLogo(skin.engraving, width = 96.dp); Screw()
        }
        val inner = RoundedCornerShape(12.dp)
        Column(Modifier.fillMaxWidth().padding(bottom = 4.dp).clip(inner).background(skin.panel).border(1.dp, Color.Black.copy(alpha = .6f), inner).padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CartridgeView(remember(info) { cartridge(info) }, width = 54.dp)
                Column(Modifier.padding(start = 14.dp).weight(1f)) {
                    BasicText(stringResource(Res.string.up_title), Modifier.semantics { heading() }, style = fonts.title.copy(color = skin.text, fontSize = 18.sp, lineHeight = 22.sp))
                    val detail = when (state) {
                        is UpdateState.Downloading -> stringResource(Res.string.up_downloading) + " ${(state.progress * 100).roundToInt()} %"
                        is UpdateState.Ready -> stringResource(Res.string.up_ready)
                        is UpdateState.Failed -> stringResource(Res.string.up_failed)
                        else -> "${info.versionName} (${info.versionCode}) · ${formatBytes(info.size)}"
                    }
                    BasicText(detail, Modifier.padding(top = 4.dp), style = fonts.label.copy(color = if (state is UpdateState.Failed) skin.active else skin.textMuted))
                    if (state is UpdateState.Downloading) FilmProgress(state.progress)
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), Arrangement.spacedBy(10.dp)) {
                PlateKey(stringResource(if (state is UpdateState.Downloading) Res.string.cancel else Res.string.up_later), false, Modifier.weight(1f)) { model.click(); u.later() }
                when (state) {
                    is UpdateState.Available -> PlateKey(stringResource(Res.string.up_download), true, Modifier.weight(1.3f)) { model.click(); u.download() }
                    is UpdateState.Failed -> PlateKey(stringResource(Res.string.retry), true, Modifier.weight(1.3f)) { model.click(); u.download() }
                    is UpdateState.Ready -> PlateKey(stringResource(Res.string.up_install), true, Modifier.weight(1.3f)) { model.click(); u.install() }
                    else -> Unit
                }
            }
        }
    }
}

/** Touche principale en métal, touche secondaire en creux sombre, comme dans les tiroirs. */
@Composable
internal fun PlateKey(text: String, metal: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val skin = LocalSkin.current
    Box(modifier.height(48.dp).then(if (metal) Modifier.metalPlate(skin, 9.dp) else Modifier.cell(skin)).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 8.dp), Alignment.Center) {
        BasicText(text, style = LocalFonts.current.engraved.copy(color = if (metal) skin.engraving else skin.text, fontSize = 15.sp, textAlign = TextAlign.Center), maxLines = 1)
    }
}

/** Avancement : une amorce de film perforée qui se remplit d'ambre. */
@Composable
private fun FilmProgress(progress: Float) {
    val skin = LocalSkin.current
    Box(Modifier.padding(top = 8.dp).fillMaxWidth().height(20.dp).clip(RoundedCornerShape(3.dp)).semantics { progressBarRangeInfo = ProgressBarRangeInfo(progress, 0f..1f) }.drawBehind {
        drawRect(Color(0xFF0B0B0C))
        drawRect(skin.cellEdge, Offset(0f, size.height * .3f), Size(size.width, size.height * .4f), alpha = .6f)
        drawRect(skin.active, Offset(0f, size.height * .3f), Size(size.width * progress, size.height * .4f))
        val step = 9.dp.toPx(); val hole = Size(4.dp.toPx(), size.height * .15f)
        var x = step * .3f
        while (x < size.width - hole.width) { drawRect(skin.textMuted, Offset(x, size.height * .08f), hole); drawRect(skin.textMuted, Offset(x, size.height * .77f), hole); x += step }
    })
}
