package com.iroluma.ui.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.iroluma.core.data.AppSettings
import com.iroluma.core.data.Entitlements
import com.iroluma.core.look.FilmProfile
import com.iroluma.ui.design.Glyph
import com.iroluma.ui.design.GlyphIcon
import com.iroluma.ui.design.LocalFonts
import com.iroluma.ui.design.LocalSkin
import com.iroluma.ui.parts.*
import com.iroluma.ui.res.*
import com.iroluma.ui.state.AppModel
import com.iroluma.ui.state.Screen
import org.jetbrains.compose.resources.stringResource

/** Toutes les pellicules d'un coup d'œil : favoris, recettes, puis le reste par famille. Toucher en charge une et rend le viseur. */
@Composable
fun FilmsScreen(model: AppModel, s: AppSettings) {
    val premium by model.premium.collectAsState()
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    val content by model.contents.collectAsState(); val films = content.profiles
    // L'ordre reste celui de l'ouverture : une étoile touchée ne fait pas sauter la pellicule sous le doigt.
    val favorites = remember { films.filter { it.id in s.favoriteProfiles } }
    // Les pellicules du moment restent en tête, même en favori : elles ne seront pas là longtemps.
    val now = content.seasons.map { it.film }; val rest = films - favorites.toSet() - now.toSet()
    val groups = listOf(
        Res.string.films_favorites to favorites - now.toSet(),
        Res.string.films_photo to rest.filter { it.frame != null },
        Res.string.films_film to rest.filter { it.frame == null && it.cartridge.kind != "TAPE" },
        Res.string.films_tape to rest.filter { it.frame == null && it.cartridge.kind == "TAPE" },
    )
    val label = stringResource(Res.string.favorite)
    Box(Modifier.fillMaxSize()) {
        Page(model, stringResource(Res.string.films_title)) {
            LazyVerticalGrid(
                GridCells.Adaptive(98.dp), Modifier.weight(1f).fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
                contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 40.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                fun title(key: String, text: @Composable () -> String) = item(key, { GridItemSpan(maxLineSpan) }) {
                    BasicText(text(), Modifier.padding(top = 12.dp, start = 2.dp).semantics { heading() }, style = fonts.engraved.copy(color = skin.active))
                }
                fun section(res: org.jetbrains.compose.resources.StringResource, list: List<FilmProfile>) {
                    if (list.isEmpty()) return
                    title(res.key) { stringResource(res) }
                    items(list, key = { it.id }) { p ->
                        val fav = p.id in s.favoriteProfiles
                        Box(Modifier.fillMaxWidth(), Alignment.TopCenter) {
                            FilmItem(p, p.fullName, p.id == s.profileId && s.recipe == null, p.premium && !premium.premium, false, null, 80.dp, { if (model.films.selectFilm(p)) model.toCamera() }, content.season(p.id)?.let { seasonNote(model, it) }, content.season(p.id)?.badge == true)
                            Box(Modifier.align(Alignment.TopStart).size(44.dp).offset((-6).dp, (-6).dp).clickable(role = Role.Checkbox) { model.tick(); model.films.toggleFavorite(p.id) }.semantics { contentDescription = label + ", " + p.fullName; selected = fav }, Alignment.Center) {
                                GlyphIcon(if (fav) Glyph.STAR_ON else Glyph.STAR, if (fav) skin.active else skin.textMuted, size = 21.dp)
                            }
                        }
                    }
                }
                section(Res.string.films_seasons, now)
                section(groups[0].first, groups[0].second)
                if (s.recipes.isNotEmpty()) {
                    title("recipes") { stringResource(Res.string.films_recipes) }
                    items(s.recipes, key = { "recipe-" + it.id }) { r ->
                        Box(Modifier.fillMaxWidth(), Alignment.TopCenter) {
                            FilmItem(model.content.profile(r.profileId), r.name, r.id == s.recipeId, !premium.premium && Entitlements.needsPremium(r, model.content), false, null, 80.dp, { if (model.recipes.selectRecipe(r)) model.toCamera() })
                        }
                    }
                }
                groups.drop(1).forEach { (res, list) -> section(res, list) }
                item("import", { GridItemSpan(maxLineSpan) }) { MetalButton(stringResource(Res.string.recipe_import), Modifier.padding(top = 14.dp).fillMaxWidth()) { model.click(); model.open(Screen.RecipeImport) } }
            }
        }
        NoticeBar(model, Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 62.dp))
    }
}
