package com.iroluma.ui.camera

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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import com.iroluma.core.camera.*
import com.iroluma.core.data.AppSettings
import com.iroluma.core.look.Print
import com.iroluma.core.look.PrintFrame
import com.iroluma.core.look.PrintLayout
import com.iroluma.ui.design.Glyph
import com.iroluma.ui.design.GlyphIcon
import com.iroluma.ui.design.LocalFonts
import com.iroluma.ui.parts.seasonArt
import com.iroluma.ui.res.*
import com.iroluma.ui.state.AppModel
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.stringResource

/** La première pose, en transparence sur l'image en direct : même calcul que la photo finie. */
@Composable
internal fun Ghost(model: AppModel, frame: PrintFrame, uri: String) {
    val first by produceState<ImageBitmap?>(null, uri) { value = model.platform.photo(uri, 1280) }
    val image = first ?: return
    val filter = remember(frame) {
        val k = PrintFrame.DOUBLE_LIGHT
        ColorFilter.colorMatrix(if (frame == PrintFrame.DOUBLE) ColorMatrix().apply { setToScale(k, k, k, 1f) }
        else ColorMatrix(floatArrayOf(.299f, .587f, .114f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)))
    }
    Spacer(Modifier.fillMaxSize().drawBehind {
        // Une pose prise dans l'autre sens est recadrée au centre, comme au tirage.
        val k = minOf(image.width / size.width, image.height / size.height); val w = size.width * k; val h = size.height * k
        if (frame == PrintFrame.DOUBLE) drawRect(Color.Black, alpha = 1f - PrintFrame.DOUBLE_LIGHT) else drawRect(Color.Cyan, blendMode = BlendMode.Multiply)
        drawImage(image, IntOffset(((image.width - w) / 2).roundToInt(), ((image.height - h) / 2).roundToInt()), IntSize(w.roundToInt(), h.roundToInt()),
            IntOffset.Zero, IntSize(size.width.roundToInt(), size.height.roundToInt()), colorFilter = filter, blendMode = if (frame == PrintFrame.DOUBLE) BlendMode.Screen else BlendMode.Plus)
    })
}

/** La fente d'une photo qui se construit : au-dessus l'image est figée, au-dessous elle est encore en direct. */
@Composable
internal fun SlitLine(model: AppModel) {
    val at by model.camera.slit.collectAsState()
    Spacer(Modifier.fillMaxSize().drawBehind {
        val y = (at ?: return@drawBehind) * size.height
        drawLine(Color.Black.copy(alpha = .35f), Offset(0f, y), Offset(size.width, y), 4.dp.toPx())
        drawLine(Color(0xFFF0A81C), Offset(0f, y), Offset(size.width, y), 1.5.dp.toPx())
    })
}

/** Dessin d'une carte, sur toute la place. Il laisse passer les gestes. */
@Composable
internal fun CardArt(art: ImageBitmap?) {
    art ?: return
    Spacer(Modifier.fillMaxSize().drawBehind { drawImage(art, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()), filterQuality = FilterQuality.Medium) })
}

/** Les poses déjà prises, sur la feuille qui les attend. */
@Composable
internal fun PoseSheet(model: AppModel, print: Print, s: AppSettings, e: EngineState, landscape: Boolean, modifier: Modifier) {
    val fonts = LocalFonts.current
    val frame = print.frame; val shots = print.shots; val n = e.poses.size.coerceAtMost(shots)
    val ratio = s.capture.shape(landscape).ratio; val side = if (frame == PrintFrame.MEMORY) 32f else 40f
    val w = if (ratio > 1f) side * ratio else side; val h = if (ratio > 1f) side else side / ratio
    // Deux poses fondues en une seule image n'ont pas de feuille : elles se comptent côte à côte.
    val l = if (frame.ghost) PrintLayout.of(PrintFrame.HALF, w, h) else print.layout(w, h)
    // Une carte garde ses mesures : on la réduit à la place d'une petite feuille.
    val k = if (print.card == null) 1f else minOf(128f / l.height, 104f / l.width)
    val art = seasonArt(model, print.card?.art?.get(""), 512); val above = print.card?.above != false
    val label = stringResource(Res.string.booth_progress, n, shots)
    Column(modifier) {
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
            Box(Modifier.size((l.width * k).dp, (l.height * k).dp).shadow(6.dp, RoundedCornerShape(2.dp)).background(Color(l.paper)).semantics { contentDescription = label }) {
                if (!above) CardArt(art)
                l.cells.forEachIndexed { at, c ->
                    // Un emplacement de plus que de poses reprend les premières.
                    val i = at % shots; val uri = e.poses.getOrNull(i)
                    val image by produceState<ImageBitmap?>(null, uri) { value = uri?.let { model.platform.thumbnail(it) } }
                    Box(Modifier.offset((c.x * k).dp, (c.y * k).dp).size((c.w * k).dp, (c.h * k).dp).clip(RoundedCornerShape((c.r * k).dp)).background(Color(0xFF26231F)).then(if (i == n) Modifier.border(2.dp, Color(0xFFF0A81C), RoundedCornerShape((c.r * k).dp)) else Modifier), Alignment.Center) {
                        image?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                            ?: BasicText("${i + 1}", style = fonts.value.copy(color = if (i == n) Color(0xFFF0A81C) else Color(0xFF8A857C), fontSize = if (side < 40f || k < 1f) 14.sp else 17.sp))
                    }
                }
                if (above) CardArt(art)
            }
            // Une pose ratée se refait sans recommencer les autres.
            if (n > 0) {
                val undo = stringResource(Res.string.booth_undo)
                Box(Modifier.size(48.dp).clickable(enabled = !e.recording.isBusy, role = Role.Button) { model.click(); model.camera.dropPose() }.semantics { contentDescription = undo }, Alignment.Center) {
                    Box(Modifier.size(34.dp).background(Color.Black.copy(alpha = .55f), CircleShape), Alignment.Center) { GlyphIcon(Glyph.TRASH, Color.White, size = 19.dp) }
                }
            }
        }
        // Sans ce pas de côté, il n'y aurait aucun relief.
        if (frame == PrintFrame.STEREO && n == 1) BasicText(
            stringResource(Res.string.stereo_step), Modifier.padding(top = 8.dp).widthIn(max = 210.dp).background(Color.Black.copy(alpha = .6f), RoundedCornerShape(5.dp)).padding(horizontal = 9.dp, vertical = 6.dp),
            style = fonts.body.copy(color = Color.White, fontSize = 14.sp),
        )
    }
}
