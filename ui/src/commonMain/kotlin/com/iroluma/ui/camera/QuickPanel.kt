package com.iroluma.ui.camera

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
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
import com.iroluma.core.camera.EngineState
import com.iroluma.core.data.AppSettings
import com.iroluma.core.data.QuickSetting
import com.iroluma.ui.design.*
import com.iroluma.ui.parts.CompareKey
import com.iroluma.ui.parts.ControlCell
import com.iroluma.ui.parts.ControlRuler
import com.iroluma.ui.parts.quickControl
import com.iroluma.ui.res.*
import com.iroluma.ui.state.AppModel
import com.iroluma.ui.state.Notice
import com.iroluma.ui.state.Panel
import org.jetbrains.compose.resources.stringResource

@Composable
fun QuickPanel(model: AppModel, s: AppSettings, e: EngineState, settings: List<QuickSetting> = s.quickSettings) {
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    val manual by model.shooting.manual.collectAsState()
    val premium by model.premium.collectAsState()
    var selected by rememberSaveableEnum(QuickPanelMemory.last) { QuickPanelMemory.last = it }
    val controls = settings.map { quickControl(it, model, s, e, manual) }
    val current = controls.firstOrNull { it.setting == selected } ?: controls.firstOrNull() ?: return
    Column {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, top = 10.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            controls.chunked(3).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    row.forEach { c ->
                        val locked = c.setting.premium && !premium.premium
                        ControlCell(c, c.setting == current.setting, locked, Modifier.weight(1f)) { model.tick(); selected = c.setting; if (!c.supported) model.say(Notice.UNSUPPORTED) }
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            Spacer(Modifier.height(2.dp))
        }
        Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp).height(1.dp).background(skin.cellEdge))
        ControlRuler(model, current, current.setting.premium && !premium.premium, e.recording.isBusy)
        RecipeBar(model, s)
    }
}

private object QuickPanelMemory { var last = QuickSetting.GRAIN; var look = QuickSetting.VIGNETTE }

/** Valeurs de la pellicule, à portée de pouce : une seule rangée et une réglette, pour garder l'image sous les yeux. Marche aussi pendant une prise. */
@Composable
fun TuneDrawer(model: AppModel, s: AppSettings, e: EngineState, tight: Boolean = false) {
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    val premium by model.premium.collectAsState()
    val film = model.content.profile(s.profileId)
    var selected by rememberSaveableEnum(QuickPanelMemory.look) { QuickPanelMemory.look = it }
    val manual by model.shooting.manual.collectAsState()
    val controls = (lookSettings + QuickSetting.SOUND).map { quickControl(it, model, s, e, manual) }
    val current = controls.firstOrNull { it.setting == selected } ?: controls.first()
    val row = rememberLazyListState((controls.indexOf(current) - 1).coerceAtLeast(0))
    Column(Modifier.metalPlate(skin).padding(horizontal = 4.dp)) {
        Row(Modifier.fillMaxWidth().height(50.dp).padding(start = 6.dp, end = 6.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            GlyphIcon(Glyph.TUNE, skin.icon, Modifier.padding(start = 6.dp), size = 24.dp)
            BasicText(s.recipe?.name ?: film.fullName, Modifier.weight(1f).semantics { heading() }, style = fonts.title.copy(color = skin.engraving, fontSize = 20.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            // Une recette a sa propre barre pour revenir en arrière.
            if (s.recipe == null && controls.any { it.changed && it.setting != QuickSetting.SOUND }) PhysicalKey({ model.click(); model.films.resetFilm(film.id) }, stringResource(Res.string.film_reset), size = 34.dp) { GlyphIcon(Glyph.UNDO, skin.buttonInk, size = 20.dp) }
            CompareKey(model, tint = skin.icon)
            PhysicalKey({ model.toggle(Panel.LOOK) }, stringResource(Res.string.close), size = 34.dp) { GlyphIcon(Glyph.CLOSE, skin.buttonInk, size = 22.dp) }
        }
        Column(Modifier.fillMaxWidth().weight(1f).padding(bottom = 4.dp).clip(RoundedCornerShape(12.dp)).background(skin.panel).border(1.dp, Color.Black.copy(alpha = .6f), RoundedCornerShape(12.dp))) {
            LazyRow(Modifier.fillMaxWidth().weight(1f), row, contentPadding = PaddingValues(horizontal = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                items(controls, key = { it.setting }) { c -> ControlCell(c, c === current, c.setting.premium && !premium.premium, Modifier.width(104.dp), if (tight) 50.dp else 62.dp) { model.tick(); selected = c.setting } }
            }
            Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp).height(1.dp).background(skin.cellEdge))
            ControlRuler(model, current, current.setting.premium && !premium.premium, e.recording.isBusy)
            RecipeBar(model, s)
        }
    }
}

@Composable
private fun <T> rememberSaveableEnum(initial: T, onChange: (T) -> Unit): MutableState<T> {
    val state = remember { mutableStateOf(initial) }
    LaunchedEffect(state.value) { onChange(state.value) }
    return state
}
