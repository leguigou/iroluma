package com.iroluma.ui.parts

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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iroluma.core.data.Entitlements
import com.iroluma.core.look.FilmProfile
import com.iroluma.core.look.LensChoice
import com.iroluma.core.look.LensProfile
import com.iroluma.core.look.LookAdjustments
import com.iroluma.core.look.Recipe
import com.iroluma.ui.design.*
import com.iroluma.ui.res.*
import com.iroluma.ui.state.AppModel
import com.iroluma.ui.state.FilmMenu
import org.jetbrains.compose.resources.stringResource

/** Vitrine d'objectifs, partagée par le viseur et le développement. */
@Composable
fun LensStrip(model: AppModel, lensId: String, onLens: (LensProfile) -> Unit, modifier: Modifier = Modifier) {
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    val premium by model.premium.collectAsState()
    val lenses = model.content.lenses
    val state = rememberLazyListState(lenses.indexOfFirst { it.id == lensId }.coerceAtLeast(1) - 1)
    LazyRow(modifier, state, contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        items(lenses, key = { it.id }) { p ->
            val on = p.id == lensId; val locked = p.premium && !premium.premium
            val a11y = stringResource(Res.string.a11y_lens, p.name)
            Column(
                Modifier.width(98.dp).clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null, role = Role.RadioButton) { onLens(p) }
                    .semantics(mergeDescendants = true) { contentDescription = a11y; selected = on },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box {
                    LensView(p, Modifier.alpha(if (locked) .62f else 1f), size = 86.dp)
                    if (locked) Box(Modifier.align(Alignment.TopEnd).clip(RoundedCornerShape(6.dp)).background(Color.Black.copy(alpha = .75f)).padding(3.dp)) { GlyphIcon(Glyph.LOCK, skin.text, size = 15.dp) }
                }
                BasicText(p.name, Modifier.padding(top = 5.dp), style = fonts.label.copy(color = skin.text), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Box(Modifier.padding(top = 3.dp).fillMaxWidth().height(2.5.dp).background(if (on) skin.active else Color.Transparent))
            }
        }
    }
}

/** Bibliothèque de cartouches, partagée par le viseur et le développement. */
@Composable
fun FilmStrip(
    model: AppModel, profileId: String, adjustments: LookAdjustments, recipes: List<Recipe>, favorites: Set<String>,
    onFilm: (FilmProfile) -> Unit, onRecipe: (Recipe) -> Unit, modifier: Modifier = Modifier, lens: LensChoice? = null,
    recipeId: String? = null, onOptions: ((FilmMenu) -> Unit)? = null, cartridge: Dp = 80.dp,
    /** Faux au développement d'une vidéo : les pellicules photo n'y ont pas de sens. */ photo: Boolean = true,
) {
    @Suppress("NAME_SHADOWING") val recipes = if (photo) recipes else recipes.filter { model.content.profile(it.profileId).frame == null }
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    val premium by model.premium.collectAsState()
    val content by model.contents.collectAsState()
    val films = remember(favorites, content) { content.profiles.filter { photo || it.frame == null }.sortedByDescending { it.id in favorites } }
    // Dans le viseur, la recette chargée le reste pendant qu'on la modifie.
    val activeRecipe = if (onOptions != null) recipes.firstOrNull { it.id == recipeId } else recipes.firstOrNull { it.profileId == profileId && it.adjustments == adjustments && (it.lens == null || it.lens == lens) }
    val state = rememberLazyListState((recipes.indexOf(activeRecipe).takeIf { it >= 0 } ?: (recipes.size + films.indexOfFirst { it.id == profileId })).coerceAtLeast(1) - 1)
    LazyRow(modifier, state, contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        items(recipes, key = { "recipe-" + it.id }) { r ->
            FilmItem(model.content.profile(r.profileId), r.name, activeRecipe?.id == r.id, !premium.premium && Entitlements.needsPremium(r, model.content), false, onOptions?.let { o -> { o(FilmMenu(r.profileId, r.id)) } }, cartridge, { onRecipe(r) })
        }
        items(films, key = { it.id }) { p ->
            FilmItem(p, p.fullName, p.id == profileId && activeRecipe == null, p.premium && !premium.premium, p.id in favorites, onOptions?.let { o -> { o(FilmMenu(p.id)) } }, cartridge, { onFilm(p) }, content.season(p.id)?.let { seasonNote(model, it) }, content.season(p.id)?.badge == true)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun FilmItem(p: FilmProfile, name: String, selected: Boolean, locked: Boolean, favorite: Boolean, onOptions: (() -> Unit)?, cartridge: Dp, onClick: () -> Unit, note: String? = null, badge: Boolean = false) {
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    val a11y = stringResource(Res.string.a11y_film, name); val options = stringResource(Res.string.options)
    Column(
        Modifier.width(98.dp).combinedClickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null, role = Role.RadioButton, onLongClickLabel = options, onLongClick = onOptions, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = a11y; this.selected = selected },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box {
            CartridgeView(p, Modifier.alpha(if (locked) .62f else 1f), width = cartridge)
            if (badge && !locked && !(selected && onOptions != null)) NewSeal(Modifier.align(Alignment.TopEnd).offset(x = cartridge * .12f, y = cartridge * .1f), cartridge * .42f)
            if (locked) Box(Modifier.align(Alignment.TopEnd).clip(RoundedCornerShape(6.dp)).background(Color.Black.copy(alpha = .75f)).padding(3.dp)) { GlyphIcon(Glyph.LOCK, skin.text, size = 15.dp) }
            if (favorite) GlyphIcon(Glyph.STAR_ON, skin.active, Modifier.align(Alignment.TopStart), size = 17.dp)
            // L'appui long marche partout ; la touche visible le fait découvrir.
            if (onOptions != null && selected) {
                Box(Modifier.align(Alignment.TopEnd).offset(x = 10.dp).size(44.dp).clickable(onClick = onOptions).semantics { contentDescription = options }, Alignment.Center) {
                    Box(Modifier.size(28.dp).background(Color.Black.copy(alpha = .78f), RoundedCornerShape(7.dp)), Alignment.Center) { GlyphIcon(Glyph.MORE, skin.text, size = 18.dp) }
                }
            }
        }
        BasicText(name, Modifier.padding(top = 3.dp), style = fonts.label.copy(color = skin.text), maxLines = 1, overflow = TextOverflow.Ellipsis)
        note?.let { BasicText(it, style = fonts.label.copy(color = skin.active, fontSize = 12.sp, lineHeight = 14.sp, textAlign = TextAlign.Center), maxLines = 1, overflow = TextOverflow.Ellipsis) }
        Box(Modifier.padding(top = 3.dp).fillMaxWidth().height(2.5.dp).background(if (selected) skin.active else Color.Transparent))
    }
}

@Composable
fun rememberRecipeNames(): (Int) -> String {
    // Le modèle « Recette 1 » est résolu dans la langue courante, puis numéroté.
    val template = stringResource(Res.string.recipe_name, 1)
    return remember(template) { { n -> template.replace("1", "$n") } }
}

/** Échantillon de matière : métal au-dessus, cuir en dessous, couronne du déclencheur. */
@Composable
fun BodySwatch(s: Skin, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(7.dp)
    Box(modifier.size(112.dp, 52.dp).clip(shape).border(1.dp, Color.White.copy(alpha = .28f), shape)) {
        Column {
            Box(Modifier.fillMaxWidth().height(21.dp).metalPlate(s, 0.dp))
            Box(Modifier.fillMaxWidth().weight(1f).leather(s, 6.dp).drawBehind { drawLine(Color.Black, Offset.Zero, Offset(size.width, 0f), 2f) })
        }
        CompositionLocalProvider(LocalSkin provides s) { ShutterCrown(Modifier.align(Alignment.Center).padding(top = 6.dp).size(36.dp)) }
    }
}
