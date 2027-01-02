package com.iroluma.ui.camera

import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iroluma.ui.design.*
import com.iroluma.ui.res.*
import com.iroluma.ui.state.AppModel
import com.iroluma.ui.state.Novelty
import com.iroluma.ui.state.Panel
import org.jetbrains.compose.resources.stringResource

/** Ce qui vient d'arriver, posé une fois devant le viseur : toucher une nouveauté ouvre son onglet. */
@Composable
fun NewsCard(model: AppModel, items: List<Novelty>, visible: Boolean, modifier: Modifier = Modifier) {
    val motion = LocalMotion.current
    // La carte reste dessinée pendant sa sortie.
    var last by remember { mutableStateOf(items) }
    if (items.isNotEmpty()) last = items
    AnimatedVisibility(
        visible && items.isNotEmpty(), modifier,
        enter = if (motion) slideInVertically { -it } + fadeIn() else EnterTransition.None,
        exit = if (motion) slideOutVertically { -it } + fadeOut() else ExitTransition.None,
    ) {
        val skin = LocalSkin.current; val fonts = LocalFonts.current; val inner = RoundedCornerShape(11.dp)
        Column(Modifier.widthIn(max = 372.dp).fillMaxWidth().shadow(16.dp, RoundedCornerShape(14.dp)).metalPlate(skin).padding(5.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
            Column(Modifier.fillMaxWidth().clip(inner).background(skin.panel).border(1.dp, Color.Black.copy(alpha = .6f), inner).padding(vertical = 12.dp)) {
                BasicText(stringResource(Res.string.news_title), Modifier.padding(horizontal = 14.dp).semantics { heading() }, style = fonts.title.copy(color = skin.text, fontSize = 18.sp, lineHeight = 22.sp))
                LazyRow(Modifier.fillMaxWidth().padding(vertical = 10.dp), contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(last, key = { it.id }) { n -> Item(n) { model.news.see(n) } }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), Arrangement.spacedBy(10.dp)) {
                    PlateKey(stringResource(Res.string.close), false, Modifier.weight(1f)) { model.news.close() }
                    PlateKey(stringResource(Res.string.news_see), true, Modifier.weight(1.3f)) { items.firstOrNull()?.let(model.news::see) }
                }
            }
        }
    }
}

@Composable
private fun Item(n: Novelty, onClick: () -> Unit) {
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    Column(Modifier.width(90.dp).tap(Role.Button, onClick = onClick).semantics(mergeDescendants = true) { }, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.height(86.dp), Alignment.Center) {
            when (n) { is Novelty.Film -> CartridgeView(n.film, width = 54.dp); is Novelty.Lens -> LensView(n.lens, size = 82.dp) }
        }
        BasicText(n.name, Modifier.padding(top = 5.dp), style = fonts.label.copy(color = skin.text, textAlign = TextAlign.Center), maxLines = 1, overflow = TextOverflow.Ellipsis)
        BasicText(stringResource(when (n.panel) { Panel.FRAMES -> Res.string.frames_title; Panel.LENSES -> Res.string.lenses_title; else -> Res.string.films_title }), style = fonts.label.copy(color = skin.textMuted, fontSize = 12.sp, lineHeight = 14.sp), maxLines = 1)
    }
}
