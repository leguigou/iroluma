package com.iroluma.ui.camera

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iroluma.ui.design.*
import com.iroluma.ui.res.*
import com.iroluma.ui.state.AppModel
import com.iroluma.ui.state.Panel
import org.jetbrains.compose.resources.stringResource

/** Tiroir du boîtier : bandeau métallique vissé et intérieur sombre. */
@Composable
fun Drawer(title: String, onClose: () -> Unit, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    Column(modifier.metalPlate(skin).padding(horizontal = 4.dp)) {
        Box(Modifier.fillMaxWidth().height(50.dp)) {
            Screw(Modifier.align(Alignment.CenterStart).padding(start = 0.dp).offset(x = 12.dp))
            BasicText(title, Modifier.align(Alignment.Center).padding(horizontal = 54.dp).semantics { heading() }, style = fonts.title.copy(color = skin.engraving, fontSize = 21.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            PhysicalKey(onClose, stringResource(Res.string.close), Modifier.align(Alignment.CenterEnd).padding(end = 6.dp), size = 34.dp) { GlyphIcon(Glyph.CLOSE, skin.buttonInk, size = 22.dp) }
        }
        Column(
            Modifier.fillMaxWidth().weight(1f).padding(bottom = 4.dp).clip(RoundedCornerShape(12.dp)).background(skin.panel).border(1.dp, Color.Black.copy(alpha = .6f), RoundedCornerShape(12.dp)),
            content = content,
        )
    }
}

/** Tiroir du matériel : pellicule, cadre, objectif, boîtier et viseur se choisissent séparément, par onglets gravés. */
@Composable
fun KitDrawer(model: AppModel, panel: Panel, content: @Composable ColumnScope.() -> Unit) {
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    Column(Modifier.metalPlate(skin).padding(horizontal = 4.dp)) {
        Row(Modifier.fillMaxWidth().height(50.dp).padding(start = 6.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            BoxWithConstraints(Modifier.weight(1f).fillMaxHeight()) {
                // Cinq onglets tiennent toujours en entier : l'écriture se resserre sur un tiroir étroit.
                val narrow = maxWidth < 320.dp
                Row(Modifier.fillMaxSize(), Arrangement.SpaceEvenly) { for ((p, title) in listOf(Panel.FILMS to Res.string.films_title, Panel.FRAMES to Res.string.frames_title, Panel.LENSES to Res.string.lenses_title, Panel.BODY to Res.string.body_title, Panel.FINDER to Res.string.finder_title)) {
                    val on = p == panel
                    Column(
                        Modifier.fillMaxHeight().width(IntrinsicSize.Max).clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null, role = Role.Tab) { if (!on) model.toggle(p) }
                            .semantics(mergeDescendants = true) { selected = on }.padding(horizontal = if (narrow) 2.dp else 4.dp),
                        Arrangement.Center, Alignment.CenterHorizontally,
                    ) {
                        BasicText(stringResource(title), style = fonts.engraved.copy(color = skin.engraving.copy(alpha = if (on) 1f else .72f), fontSize = if (narrow) 14.sp else 16.sp, letterSpacing = 0.sp), maxLines = 1)
                        Box(Modifier.padding(top = 3.dp).fillMaxWidth().height(2.5.dp).background(if (on) Vermilion else Color.Transparent))
                    }
                } }
            }
            PhysicalKey({ model.toggle(panel) }, stringResource(Res.string.close), size = 34.dp) { GlyphIcon(Glyph.CLOSE, skin.buttonInk, size = 22.dp) }
        }
        Column(
            Modifier.fillMaxWidth().weight(1f).padding(bottom = 4.dp).clip(RoundedCornerShape(12.dp)).background(skin.panel).border(1.dp, Color.Black.copy(alpha = .6f), RoundedCornerShape(12.dp)),
            content = content,
        )
    }
}
