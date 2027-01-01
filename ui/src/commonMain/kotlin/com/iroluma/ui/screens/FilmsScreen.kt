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
import com.iroluma.core.data.special
import com.iroluma.core.look.FilmProfile
import com.iroluma.ui.design.Glyph
import com.iroluma.ui.design.GlyphIcon
import com.iroluma.ui.design.LocalFonts
import com.iroluma.ui.design.LocalSkin
import com.iroluma.ui.parts.*
import com.iroluma.ui.res.*
import com.iroluma.ui.state.AppModel
import com.iroluma.ui.state.Screen
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** Toutes les pellicules d'un coup d'œil : favoris, recettes, puis le reste par famille. Toucher en charge une et rend le viseur. */
@Composable
fun FilmsScreen(model: AppModel, s: AppSettings) {
    val premium by model.premium.collectAsState(); val content by model.contents.collectAsState()
    Shelf(
        model, s, stringResource(Res.string.films_title), content.films, { it.id == s.profileId && s.recipe == null }, model.films::selectFilm,
        listOf(
            Res.string.films_photo to { it.photoOnly },
            Res.string.films_film to { !it.photoOnly && it.cartridge.kind != "TAPE" },
            Res.string.films_tape to { !it.photoOnly && it.cartridge.kind == "TAPE" },
        ),
        recipes = {
            if (s.recipes.isNotEmpty()) {
                title("recipes") { stringResource(Res.string.films_recipes) }
                items(s.recipes, key = { "recipe-" + it.id }) { r ->
                    Box(Modifier.fillMaxWidth(), Alignment.TopCenter) {
                        FilmItem(model.content.profile(r.profileId), r.name, r.id == s.recipeId, !premium.premium && Entitlements.needsPremium(r, model.content), false, null, 80.dp, { if (model.recipes.selectRecipe(r)) model.toCamera() })
                    }
                }
            }
        },
    ) {
        item("import", { GridItemSpan(maxLineSpan) }) { MetalButton(stringResource(Res.string.recipe_import), Modifier.padding(top = 14.dp).fillMaxWidth()) { model.click(); model.open(Screen.RecipeImport) } }
    }
}

/** Tous les cadres : ceux du moment, les favoris, les tirages et les prises spéciales. */
@Composable
fun FramesScreen(model: AppModel, s: AppSettings) {
    val content by model.contents.collectAsState()
    Shelf(
        model, s, stringResource(Res.string.frames_title), content.frames, { it.id == s.frameId }, { model.films.selectFrame(it) },
        listOf(Res.string.frames_paper to { !it.special }, Res.string.frames_special to { it.special }),
        first = { item("none") { Box(Modifier.fillMaxWidth(), Alignment.TopCenter) { NoFrame(s.frameId == null, 80.dp) { if (model.films.selectFrame(null)) model.toCamera() } } } },
    )
}

private fun LazyGridScope.title(key: String, text: @Composable () -> String) = item(key, { GridItemSpan(maxLineSpan) }) {
    BasicText(text(), Modifier.padding(top = 12.dp, start = 2.dp).semantics { heading() }, style = LocalFonts.current.engraved.copy(color = LocalSkin.current.active))
}

/** Une vitrine entière : [first], ceux du moment, les favoris, [recipes], chaque famille de [groups], puis [last]. */
@Composable
private fun Shelf(
    model: AppModel, s: AppSettings, title: String, all: List<FilmProfile>, loaded: (FilmProfile) -> Boolean, onSelect: (FilmProfile) -> Boolean, groups: List<Pair<StringResource, (FilmProfile) -> Boolean>>,
    first: LazyGridScope.() -> Unit = {}, recipes: LazyGridScope.() -> Unit = {}, last: LazyGridScope.() -> Unit = {},
) {
    val premium by model.premium.collectAsState(); val content by model.contents.collectAsState(); val skin = LocalSkin.current
    // L'ordre reste celui de l'ouverture : une étoile touchée ne fait pas sauter la cartouche sous le doigt.
    val favorites = remember { all.filter { it.id in s.favoriteProfiles } }
    // Ceux du moment restent en tête, même en favori : ils ne seront pas là longtemps.
    val now = all.filter { content.season(it.id) != null }; val rest = all - favorites.toSet() - now.toSet()
    val label = stringResource(Res.string.favorite)
    Box(Modifier.fillMaxSize()) {
        Page(model, title) {
            LazyVerticalGrid(
                GridCells.Adaptive(98.dp), Modifier.weight(1f).fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
                contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 40.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                fun section(res: StringResource, list: List<FilmProfile>) {
                    if (list.isEmpty()) return
                    title(res.key) { stringResource(res) }
                    items(list, key = { it.id }) { p ->
                        val fav = p.id in s.favoriteProfiles; val season = content.season(p.id)
                        Box(Modifier.fillMaxWidth(), Alignment.TopCenter) {
                            FilmItem(p, p.fullName, loaded(p), p.premium && !premium.premium, false, null, 80.dp, { if (onSelect(p)) model.toCamera() }, season?.let { seasonNote(model, it) }, season?.badge == true)
                            Box(Modifier.align(Alignment.TopStart).size(44.dp).offset((-6).dp, (-6).dp).clickable(role = Role.Checkbox) { model.tick(); model.films.toggleFavorite(p.id) }.semantics { contentDescription = label + ", " + p.fullName; selected = fav }, Alignment.Center) {
                                GlyphIcon(if (fav) Glyph.STAR_ON else Glyph.STAR, if (fav) skin.active else skin.textMuted, size = 21.dp)
                            }
                        }
                    }
                }
                first()
                section(Res.string.films_seasons, now)
                section(Res.string.films_favorites, favorites - now.toSet())
                recipes()
                groups.forEach { (res, keep) -> section(res, rest.filter(keep)) }
                last()
            }
        }
        NoticeBar(model, Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 62.dp))
    }
}
