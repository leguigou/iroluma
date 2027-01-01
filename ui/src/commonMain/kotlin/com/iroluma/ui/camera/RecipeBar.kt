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
import com.iroluma.core.data.QuickSetting
import com.iroluma.ui.design.*
import com.iroluma.ui.parts.DarkKey
import com.iroluma.ui.parts.rememberRecipeNames
import com.iroluma.ui.parts.seasonNote
import com.iroluma.ui.res.*
import com.iroluma.ui.state.AppModel
import com.iroluma.ui.state.FilmMenu
import com.iroluma.ui.state.Screen
import org.jetbrains.compose.resources.stringResource

val RECIPE_BAR = 50.dp

/** Réglages de rendu seuls : ce qu'une recette contient. */
val lookSettings = listOf(
    QuickSetting.INTENSITY, QuickSetting.VIGNETTE, QuickSetting.GRAIN, QuickSetting.CONTRAST, QuickSetting.SATURATION, QuickSetting.TEMPERATURE,
    QuickSetting.HALATION, QuickSetting.DIFFUSION, QuickSetting.SHARPNESS, QuickSetting.IMPERFECTIONS,
)

/** Apparaît dès que le rendu s'écarte de la recette chargée. */
@Composable
fun RecipeBar(model: AppModel, s: AppSettings) {
    val r = s.recipe ?: return
    if (!s.recipeModified) return
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    Box(Modifier.fillMaxWidth().height(1.dp).background(skin.cellEdge))
    Row(Modifier.fillMaxWidth().height(RECIPE_BAR - 1.dp).padding(start = 16.dp, end = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        BasicText(stringResource(Res.string.recipe_changed, r.name), Modifier.weight(1f), style = fonts.label.copy(color = skin.text), maxLines = 2, overflow = TextOverflow.Ellipsis)
        BarKey(stringResource(Res.string.recipe_revert), false) { model.recipes.revertRecipe() }
        BarKey(stringResource(Res.string.share_save), true) { model.recipes.updateRecipe() }
    }
}

@Composable
private fun BarKey(text: String, strong: Boolean, onClick: () -> Unit) {
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    Box(Modifier.height(48.dp).clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null, role = Role.Button, onClick = onClick), Alignment.Center) {
        Box(Modifier.height(36.dp).cell(skin, strong).padding(horizontal = 13.dp), Alignment.Center) {
            BasicText(text, style = fonts.label.copy(color = if (strong) skin.active else skin.text), maxLines = 1)
        }
    }
}

/** Options ouvertes par un appui long sur une cartouche. */
@Composable
internal fun FilmOptions(model: AppModel, s: AppSettings, m: FilmMenu) {
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    val recipe = s.recipes.firstOrNull { it.id == m.recipeId }
    // Recette supprimée entre-temps : rien à proposer.
    if (m.recipeId != null && recipe == null) { LaunchedEffect(m) { model.back() }; return }
    val film = model.content.profile(m.filmId)
    var sure by remember(m) { mutableStateOf(false) }
    val names = rememberRecipeNames()
    Row(Modifier.fillMaxSize().padding(start = 14.dp, end = 12.dp, top = 10.dp, bottom = 10.dp), Arrangement.spacedBy(14.dp)) {
        Column(Modifier.width(92.dp).fillMaxHeight(), Arrangement.Center, Alignment.CenterHorizontally) {
            CartridgeView(film, width = 72.dp)
            BasicText(recipe?.name ?: film.fullName, Modifier.padding(top = 5.dp), style = fonts.label.copy(color = skin.text, textAlign = TextAlign.Center), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (recipe == null) model.content.season(film.id)?.let { seasonNote(model, it) }?.let { BasicText(it, style = fonts.label.copy(color = skin.active, fontSize = 12.sp, textAlign = TextAlign.Center)) }
            DarkKey(Glyph.BACK, stringResource(Res.string.back)) { model.showMenu(null) }
        }
        Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()), Arrangement.spacedBy(7.dp, Alignment.CenterVertically)) {
            if (film.id != "original" || recipe != null) OptionRow(Glyph.TUNE, stringResource(Res.string.look_edit)) { model.click(); model.films.editLook(m) }
            if (recipe != null) {
                OptionRow(Glyph.SHARE, stringResource(Res.string.recipe_rename_share)) { model.click(); model.open(Screen.RecipeCard(recipe.id)) }
                OptionRow(Glyph.TRASH, stringResource(if (sure) Res.string.recipe_delete_sure else Res.string.recipe_delete), sure) {
                    if (sure) { model.showMenu(null); model.recipes.deleteRecipe(recipe.id) } else { model.click(); sure = true }
                }
            } else {
                val fav = film.id in s.favoriteProfiles
                OptionRow(if (fav) Glyph.STAR_ON else Glyph.STAR, stringResource(Res.string.favorite), fav) { model.tick(); model.films.toggleFavorite(film.id) }
                if (s.recipe == null && s.profileId == film.id) OptionRow(Glyph.SAVE, stringResource(Res.string.save_recipe)) { model.showMenu(null); model.recipes.saveRecipe(names) }
                OptionRow(Glyph.SWITCH, stringResource(Res.string.film_reset)) { model.films.resetFilm(film.id); model.showMenu(null) }
            }
        }
    }
}

@Composable
private fun OptionRow(glyph: Glyph, text: String, active: Boolean = false, onClick: () -> Unit) {
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    Row(
        Modifier.fillMaxWidth().height(48.dp).cell(skin, active).clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null, role = Role.Button, onClick = onClick).padding(horizontal = 12.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        GlyphIcon(glyph, if (active) skin.active else skin.textMuted, size = 21.dp)
        BasicText(text, style = fonts.body.copy(color = if (active) skin.active else skin.text, fontSize = 15.sp, lineHeight = 17.sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
