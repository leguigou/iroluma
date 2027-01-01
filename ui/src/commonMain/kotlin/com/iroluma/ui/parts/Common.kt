package com.iroluma.ui.parts

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.iroluma.ui.design.*
import com.iroluma.ui.res.*
import com.iroluma.ui.state.AppModel
import org.jetbrains.compose.resources.stringResource

/** Page secondaire : capot métallique, corps gainé de cuir. */
@Composable
fun Page(model: AppModel, title: String, trailing: @Composable RowScope.() -> Unit = {}, content: @Composable ColumnScope.() -> Unit) {
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    model.platform.OnBack(true) { model.back() }
    // Cuir clair ou vif : assombri, pour que les textes posés dessus restent lisibles.
    Column(Modifier.fillMaxSize().leather(skin).background(skin.pageVeil)) {
        Row(
            Modifier.fillMaxWidth().metalPlate(skin, 0.dp).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)).height(62.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PhysicalKey({ model.click(); model.back() }, stringResource(Res.string.back), size = 40.dp) { GlyphIcon(Glyph.BACK, skin.buttonInk, size = 24.dp) }
            BasicText(title, Modifier.weight(1f).padding(horizontal = 14.dp).semantics { heading() }, style = fonts.title.copy(color = skin.engraving), maxLines = 1, overflow = TextOverflow.Ellipsis)
            trailing()
        }
        content()
    }
}

@Composable
fun MetalButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    Box(
        modifier.heightIn(min = 50.dp).metalPlate(skin, 9.dp).clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(horizontal = 20.dp, vertical = 13.dp), Alignment.Center,
    ) { BasicText(text, style = fonts.engraved.copy(color = skin.engraving.copy(alpha = if (enabled) 1f else .4f), textAlign = TextAlign.Center)) }
}

/** Confirmation posée sur l'écran, avec action destructive clairement nommée. */
@Composable
fun Confirm(text: String, action: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .66f)).clickable(remember { MutableInteractionSource() }, null, onClick = onDismiss), Alignment.Center) {
        Column(
            Modifier.padding(28.dp).widthIn(max = 420.dp).background(skin.panel, RoundedCornerShape(14.dp)).border(1.dp, skin.cellEdge, RoundedCornerShape(14.dp))
                .clickable(remember { MutableInteractionSource() }, null) {}.padding(22.dp),
        ) {
            BasicText(text, style = fonts.body.copy(color = skin.text))
            Row(Modifier.padding(top = 22.dp).fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
                MetalButton(stringResource(Res.string.cancel), Modifier.weight(1f), onClick = onDismiss)
                Box(Modifier.weight(1f).heightIn(min = 50.dp).background(Vermilion, RoundedCornerShape(9.dp)).clickable(role = Role.Button) { onDismiss(); onConfirm() }.padding(13.dp), Alignment.Center) {
                    BasicText(action, style = fonts.engraved.copy(color = Color.White, textAlign = TextAlign.Center))
                }
            }
        }
    }
}

/** Ce qui défile s'efface en passant sous un élément fixe, au lieu d'être coupé net. */
fun Modifier.fadeTop(scroll: ScrollState, height: Dp = 30.dp): Modifier = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
    drawContent()
    val h = height.toPx(); val f = (scroll.value / h).coerceIn(0f, 1f)
    if (f > 0f) drawRect(Brush.verticalGradient(0f to Color.Black.copy(alpha = 1 - f), .25f to Color.Black.copy(alpha = 1 - f), 1f to Color.Black, startY = 0f, endY = h), size = Size(size.width, h), blendMode = BlendMode.DstIn)
}

/** « 1:12:30 » au-delà d'une heure. */
fun formatLongDuration(ms: Long): String { val s = (ms + 500) / 1000; return if (s < 3600) formatDuration(ms) else "${s / 3600}:${(s / 60 % 60).toString().padStart(2, '0')}:${(s % 60).toString().padStart(2, '0')}" }

/** Unités et virgule dans la langue de l'application : « 103,4 Mo ». */
@Composable
fun formatBytes(b: Long): String {
    val mb = b / 1_000_000.0; val big = mb >= 1000
    val t = ((if (big) mb / 1000 else mb) * 10).toLong()
    return stringResource(if (big) Res.string.size_gb else Res.string.size_mb, "${t / 10}", "${t % 10}")
}

fun formatDuration(ms: Long): String { val s = (ms + 500) / 1000; return "${s / 60}:${(s % 60).toString().padStart(2, '0')}" }
