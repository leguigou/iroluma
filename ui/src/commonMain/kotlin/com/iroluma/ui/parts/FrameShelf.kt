package com.iroluma.ui.parts

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.iroluma.core.data.AppSettings
import com.iroluma.core.data.special
import com.iroluma.ui.design.*
import com.iroluma.ui.res.*
import com.iroluma.ui.state.AppModel
import org.jetbrains.compose.resources.stringResource

/** Vitrine des cadres : aucun, ceux du moment, les favoris, les tirages, puis les prises spéciales. */
@Composable
fun FrameStrip(model: AppModel, s: AppSettings, modifier: Modifier = Modifier, cartridge: Dp = 80.dp) {
    val premium by model.premium.collectAsState(); val content by model.contents.collectAsState()
    val frames = remember(content, s.favoriteProfiles) { content.frames.sortedBy { f -> when { content.season(f.id) != null -> 0; f.id in s.favoriteProfiles -> 1; f.special -> 3; else -> 2 } } }
    val state = rememberLazyListState(frames.indexOfFirst { it.id == s.frameId }.coerceAtLeast(0))
    LazyRow(modifier, state, contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        item("none") { NoFrame(s.frameId == null, cartridge) { model.films.selectFrame(null) } }
        items(frames, key = { it.id }) { f ->
            val season = content.season(f.id)
            FilmItem(f, f.fullName, f.id == s.frameId, f.premium && !premium.premium, f.id in s.favoriteProfiles, null, cartridge, { model.films.selectFrame(f) }, season?.let { seasonNote(model, it) }, season?.badge == true)
        }
    }
}

/** Logement vide : la photo seule, sans rien autour. */
@Composable
internal fun NoFrame(selected: Boolean, cartridge: Dp, onClick: () -> Unit) {
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    val name = stringResource(Res.string.frames_none); val a11y = stringResource(Res.string.a11y_frame, name)
    Column(
        Modifier.width(98.dp).clickable(remember { MutableInteractionSource() }, null, role = Role.RadioButton, onClick = onClick).semantics(mergeDescendants = true) { contentDescription = a11y; this.selected = selected },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val line = skin.textMuted
        Box(Modifier.size(cartridge, cartridge * 1.52f), Alignment.Center) {
            Box(Modifier.fillMaxSize(.78f).drawBehind {
                drawRoundRect(line.copy(alpha = .7f), cornerRadius = CornerRadius(7.dp.toPx()), style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))))
            })
        }
        BasicText(name, Modifier.padding(top = 3.dp), style = fonts.label.copy(color = skin.text), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Box(Modifier.padding(top = 3.dp).fillMaxWidth().height(2.5.dp).background(if (selected) skin.active else Color.Transparent))
    }
}
