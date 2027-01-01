package com.iroluma.ui.camera

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import com.iroluma.core.render.Framing
import com.iroluma.ui.design.*
import com.iroluma.ui.parts.*
import com.iroluma.ui.res.*
import com.iroluma.ui.state.AppModel
import com.iroluma.ui.state.Reveal
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.stringResource

/** Où se range une prise : la miniature du boîtier dit elle-même sa place à l'écran. */
internal class Tray { var bounds by mutableStateOf(Rect.Zero) }
internal val LocalTray = staticCompositionLocalOf { Tray() }

/** Image d'une prise, une fois lue. [image] vide : le fichier n'a pas pu l'être. */
internal class Picture(val uri: String, val image: ImageBitmap?)

@Composable
internal fun rememberPicture(model: AppModel, fresh: Reveal.Fresh?): Picture? {
    val m = fresh?.entry
    val picture by produceState<Picture?>(null, m?.uri) { value = null; value = m?.let { Picture(it.uri, if (it.photo) model.platform.photo(it.uri) else model.platform.thumbnail(it.uri)) } }
    return picture?.takeIf { it.uri == m?.uri }
}

/** Place de l'image en grand dans [area], dont le bas passe sous la plaque. */
private fun Density.placeIn(area: Rect, image: ImageBitmap): Rect {
    val side = 10.dp.toPx(); val foot = 24.dp.toPx()
    val (w, h) = Framing.fit(area.width - side * 2, area.height - side - foot, image.width.toFloat() / image.height)
    return Rect(Offset(area.center.x - w / 2, area.top + side + (area.height - side - foot - h) / 2), Size(w, h))
}

/** La photo finie, en grand devant le viseur. Elle sort de derrière le boîtier : par le bas, ou par le côté ([sideways]) téléphone couché. */
@Composable
internal fun ResultView(model: AppModel, fresh: Reveal.Fresh?, picture: Picture?, area: Rect, sideways: Boolean) {
    val open = fresh?.open == true; val motion = LocalMotion.current; val density = LocalDensity.current
    val veil by animateFloatAsState(if (open) 1f else 0f, if (motion) tween(260) else snap(), label = "voile")
    if (veil > 0f) Box(Modifier.fillMaxSize().drawBehind { drawRect(Color(0xFF0B0B0C), alpha = .94f * veil) })
    if (fresh == null || !open) return
    val slide = remember(fresh.entry.id) { Animatable(if (fresh.out || !motion) 0f else 1f) }
    LaunchedEffect(picture) { if (picture != null && !fresh.out) { if (motion) slide.animateTo(0f, tween(620, easing = CubicBezierEasing(.25f, .6f, .3f, 1f))); model.reveal.arrived() } }
    val targets by model.sharing.targets.collectAsState()
    // Rien de ce qui est dessous ne reçoit le doigt.
    Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { } }) {
        picture?.image?.let { image ->
            val place = with(density) { placeIn(area, image) }
            val label = stringResource(Res.string.a11y_result)
            Image(image, label, with(density) {
                Modifier.offset { IntOffset((place.left - area.left).roundToInt(), (place.top - area.top).roundToInt()) }.size(place.width.toDp(), place.height.toDp())
            }.graphicsLayer { if (sideways) translationX = slide.value * area.width else translationY = slide.value * area.height }
                .shadow(14.dp).clickable(role = Role.Button, onClick = model.reveal::look), contentScale = ContentScale.FillBounds)
        }
        if (targets.isNotEmpty()) PublishCard(model, fresh.entry, targets, Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp))
        NoticeBar(model, Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 14.dp), progress = false)
    }
}

/** L'image rétrécit et glisse dans la miniature. Dessinée par-dessus tout, sans rien bloquer. */
@Composable
internal fun Filing(model: AppModel, fresh: Reveal.Fresh?, picture: Picture?, area: Rect) {
    if (fresh == null || fresh.open || picture == null) return
    val tray = LocalTray.current.bounds; val motion = LocalMotion.current
    val t = remember(fresh.entry.id) { Animatable(0f) }; val round = remember { Path() }
    LaunchedEffect(fresh.entry.id) {
        if (motion && picture.image != null && !tray.isEmpty) { t.animateTo(1f, tween(480, easing = CubicBezierEasing(.45f, 0f, .35f, 1f))); model.tick() }
        model.reveal.stored()
    }
    val image = picture.image ?: return
    if (motion && !tray.isEmpty) Canvas(Modifier.fillMaxSize()) {
        val at = androidx.compose.ui.geometry.lerp(placeIn(area, image), tray, t.value)
        // Le tirage devient carré comme la miniature : on rogne, on ne déforme pas.
        val (w, h) = Framing.fit(image.width.toFloat(), image.height.toFloat(), at.width / at.height)
        round.rewind(); round.addRoundRect(RoundRect(at, CornerRadius(8.dp.toPx() * t.value)))
        clipPath(round) {
            drawImage(image, IntOffset(((image.width - w) / 2).roundToInt(), ((image.height - h) / 2).roundToInt()), IntSize(w.roundToInt().coerceAtLeast(1), h.roundToInt().coerceAtLeast(1)),
                IntOffset(at.left.roundToInt(), at.top.roundToInt()), IntSize(at.width.roundToInt(), at.height.roundToInt()), filterQuality = FilterQuality.Medium)
        }
    }
}

/** À la place des commandes, tant que la photo est montrée : la ranger, ou la partager. Le déclencheur, dessous, reste libre. */
@Composable
internal fun ResultPlate(model: AppModel, end: Dp = 0.dp) {
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    Column(Modifier.fillMaxSize().metalPlate(skin).padding(start = 14.dp, end = 14.dp + end), Arrangement.spacedBy(10.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        BasicText(stringResource(Res.string.saved).uppercase(), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = fonts.label.copy(color = skin.engraving.copy(alpha = .8f), letterSpacing = 1.sp, textAlign = TextAlign.Center), maxLines = 1)
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
            ActionKey(Glyph.CLOSE, stringResource(Res.string.close), false, Modifier.weight(1f), onClick = model.reveal::close)
            ActionKey(Glyph.SHARE, stringResource(Res.string.g_share), true, Modifier.weight(1.35f), onClick = model.reveal::share)
        }
    }
}
