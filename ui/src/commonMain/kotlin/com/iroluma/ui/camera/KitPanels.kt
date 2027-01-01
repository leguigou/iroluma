package com.iroluma.ui.camera

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iroluma.core.data.AppSettings
import com.iroluma.core.look.LensLook
import com.iroluma.ui.design.*
import com.iroluma.ui.parts.*
import com.iroluma.ui.res.*
import com.iroluma.ui.state.AppModel
import com.iroluma.ui.state.Screen
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.stringResource

@Composable
fun LensesPanel(model: AppModel, s: AppSettings, tight: Boolean = false) {
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    val lens = model.content.lens(s.lens.id)
    val lang = stringResource(Res.string.lang)
    val neutral = lens.look == LensLook()
    Column(Modifier.padding(top = 12.dp)) {
        LensStrip(model, lens.id, model.films::selectLens, Modifier.weight(1f))
        BasicText(lens.description[lang], Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 7.dp), style = fonts.label.copy(color = skin.textMuted, textAlign = TextAlign.Center), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Box(Modifier.fillMaxWidth().padding(horizontal = 14.dp).height(1.dp).background(skin.cellEdge))
        Row(Modifier.padding(start = 16.dp, end = 6.dp).height(46.dp), verticalAlignment = Alignment.CenterVertically) {
            BasicText(stringResource(Res.string.lens_strength), Modifier.weight(1f), style = fonts.body.copy(color = if (neutral) skin.textMuted else skin.text), maxLines = 1)
            CompareKey(model)
            BasicText(if (neutral) "—" else "${(s.lens.intensity * 100).roundToInt()} %", Modifier.width(58.dp).padding(end = 8.dp), style = fonts.body.copy(color = skin.text, textAlign = TextAlign.End))
        }
        val v = (s.lens.intensity * 20).roundToInt()
        if (!tight || !s.recipeModified) DialRuler(21, v, stringResource(Res.string.lens_strength), "${v * 5} %", { i -> model.tick(); model.edit { it.withLensIntensity(i / 20f) } }, enabled = !neutral)
        Spacer(Modifier.height(4.dp))
        RecipeBar(model, s)
    }
}

@Composable
fun FilmsPanel(model: AppModel, s: AppSettings, tight: Boolean = false) {
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    val profile = model.content.profile(s.profileId)
    val menu by model.menu.collectAsState()
    menu?.let { return FilmOptions(model, s, it) }
    Column(Modifier.padding(top = 8.dp)) {
        FilmStrip(model, s.profileId, s.adjustments, s.recipes, s.favoriteProfiles, model.films::selectFilm, model.recipes::selectRecipe, Modifier.weight(1f), s.lens, s.recipeId, model::showMenu, if (tight) 42.dp else 80.dp)
        Box(Modifier.fillMaxWidth().padding(horizontal = 14.dp).height(1.dp).background(skin.cellEdge))
        Row(Modifier.padding(start = 16.dp, end = 6.dp).height(46.dp), verticalAlignment = Alignment.CenterVertically) {
            BasicText(stringResource(Res.string.q_intensity), Modifier.weight(1f), style = fonts.body.copy(color = skin.text), maxLines = 1)
            CompareKey(model)
            DarkKey(Glyph.GRID, stringResource(Res.string.films_all)) { model.films.openFilms() }
            DarkKey(if (s.profileId in s.favoriteProfiles) Glyph.STAR_ON else Glyph.STAR, stringResource(Res.string.favorite), s.profileId in s.favoriteProfiles) { model.tick(); model.films.toggleFavorite(s.profileId) }
            val scopeNames = rememberRecipeNames()
            DarkKey(Glyph.SAVE, stringResource(Res.string.save_recipe)) { model.click(); model.recipes.saveRecipe(scopeNames) }
            BasicText("${(s.adjustments.intensity * 100).roundToInt()} %", Modifier.width(58.dp).padding(end = 8.dp), style = fonts.body.copy(color = skin.text, textAlign = TextAlign.End))
        }
        val v = (s.adjustments.intensity * 20).roundToInt()
        if (!tight || !s.recipeModified) DialRuler(21, v, stringResource(Res.string.q_intensity), "${v * 5} %", { i -> model.tick(); model.adjust { it.copy(intensity = i / 20f) } }, enabled = profile.id != "original")
        Spacer(Modifier.height(4.dp))
        RecipeBar(model, s)
    }
}

@Composable
fun BodyPanel(model: AppModel, s: AppSettings, skins: Map<String, Skin>) {
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    val premium by model.premium.collectAsState()
    val lang = stringResource(Res.string.lang)
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 11.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        MetalButton(stringResource(Res.string.body_add), Modifier.fillMaxWidth()) { model.click(); model.open(Screen.BodyAdd) }
        s.customBodies.asReversed().forEach { b ->
            val on = b.id == s.themeId
            Row(
                Modifier.fillMaxWidth().height(70.dp).cell(skin).clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null, role = Role.RadioButton) { model.click(); model.edit { it.copy(themeId = b.id) } }
                    .semantics(mergeDescendants = true) { selected = on }.padding(start = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                skins[b.id]?.let { BodySwatch(it) }
                Column(Modifier.weight(1f).padding(start = 16.dp, end = 6.dp)) {
                    BasicText(b.name, style = fonts.title.copy(color = skin.text, fontSize = 20.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    BasicText(stringResource(Res.string.body_custom), style = fonts.label.copy(color = skin.textMuted), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                SelectMark(on)
                val more = stringResource(Res.string.body_more, b.name)
                Box(Modifier.size(48.dp).clickable(role = Role.Button) { model.click(); model.open(Screen.Body(b.id)) }.semantics { contentDescription = more }, Alignment.Center) { GlyphIcon(Glyph.MORE, skin.textMuted, size = 24.dp) }
            }
        }
        model.content.themes.forEach { t ->
            val on = t.id == s.themeId
            val locked = t.premium && !premium.premium
            Row(
                Modifier.fillMaxWidth().height(70.dp).cell(skin).clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null, role = Role.RadioButton) {
                    if (!locked || model.requirePremium()) { model.click(); model.edit { it.copy(themeId = t.id) } }
                }.semantics(mergeDescendants = true) { selected = on }.padding(horizontal = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                skins[t.id]?.let { BodySwatch(it) }
                Column(Modifier.weight(1f).padding(start = 16.dp, end = 6.dp)) {
                    BasicText(t.name, style = fonts.title.copy(color = skin.text, fontSize = 20.sp), maxLines = 1)
                    val materials = t.description[lang]
                    BasicText(t.inspiration[lang], Modifier.semantics { contentDescription = t.inspiration[lang] + ". " + materials }, style = fonts.label.copy(color = skin.textMuted), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (locked) GlyphIcon(Glyph.LOCK, skin.textMuted) else SelectMark(on)
            }
        }
    }
}
