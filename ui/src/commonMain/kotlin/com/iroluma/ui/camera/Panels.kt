package com.iroluma.ui.camera

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iroluma.core.camera.EngineState
import com.iroluma.core.data.AppSettings
import com.iroluma.core.data.Entitlements
import com.iroluma.core.data.QuickSetting
import com.iroluma.core.look.FilmProfile
import com.iroluma.core.look.LensChoice
import com.iroluma.core.look.LensLook
import com.iroluma.core.look.LensProfile
import com.iroluma.core.look.LookAdjustments
import com.iroluma.core.look.Recipe
import com.iroluma.ui.*
import com.iroluma.ui.design.*
import com.iroluma.ui.screens.MetalButton
import com.iroluma.ui.res.*
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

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

/** Tiroir du matériel : pellicule, objectif et boîtier se choisissent séparément, par onglets gravés. */
@Composable
fun KitDrawer(model: AppModel, panel: Panel, content: @Composable ColumnScope.() -> Unit) {
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    Column(Modifier.metalPlate(skin).padding(horizontal = 4.dp)) {
        Row(Modifier.fillMaxWidth().height(50.dp).padding(start = 6.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).fillMaxHeight(), Arrangement.SpaceEvenly) {
                for ((p, title) in listOf(Panel.FILMS to Res.string.films_title, Panel.LENSES to Res.string.lenses_title, Panel.BODY to Res.string.body_title, Panel.FINDER to Res.string.finder_title)) {
                    val on = p == panel
                    Column(
                        Modifier.fillMaxHeight().width(IntrinsicSize.Max).clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null, role = Role.Tab) { if (!on) model.toggle(p) }
                            .semantics(mergeDescendants = true) { selected = on }.padding(horizontal = 4.dp),
                        Arrangement.Center, Alignment.CenterHorizontally,
                    ) {
                        BasicText(stringResource(title), style = fonts.engraved.copy(color = skin.engraving.copy(alpha = if (on) 1f else .72f), fontSize = 16.sp, letterSpacing = 0.sp), maxLines = 1)
                        Box(Modifier.padding(top = 3.dp).fillMaxWidth().height(2.5.dp).background(if (on) Vermilion else Color.Transparent))
                    }
                }
            }
            PhysicalKey({ model.toggle(panel) }, stringResource(Res.string.close), size = 34.dp) { GlyphIcon(Glyph.CLOSE, skin.buttonInk, size = 22.dp) }
        }
        Column(
            Modifier.fillMaxWidth().weight(1f).padding(bottom = 4.dp).clip(RoundedCornerShape(12.dp)).background(skin.panel).border(1.dp, Color.Black.copy(alpha = .6f), RoundedCornerShape(12.dp)),
            content = content,
        )
    }
}

@Composable
fun LensesPanel(model: AppModel, s: AppSettings, tight: Boolean = false) {
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    val lens = model.content.lens(s.lens.id)
    val lang = stringResource(Res.string.lang)
    val neutral = lens.look == LensLook()
    Column(Modifier.padding(top = 12.dp)) {
        LensStrip(model, lens.id, model::selectLens, Modifier.weight(1f))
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

@Composable
fun QuickPanel(model: AppModel, s: AppSettings, e: EngineState, settings: List<QuickSetting> = s.quickSettings) {
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    val manual by model.manual.collectAsState()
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

val TUNE = 200.dp

/** Valeurs de la pellicule, à portée de pouce : une seule rangée et une réglette, pour garder l'image sous les yeux. Marche aussi pendant une prise. */
@Composable
fun TuneDrawer(model: AppModel, s: AppSettings, e: EngineState, tight: Boolean = false) {
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    val premium by model.premium.collectAsState()
    val film = model.content.profile(s.profileId)
    var selected by rememberSaveableEnum(QuickPanelMemory.look) { QuickPanelMemory.look = it }
    val manual by model.manual.collectAsState()
    val controls = (lookSettings + QuickSetting.SOUND).map { quickControl(it, model, s, e, manual) }
    val current = controls.firstOrNull { it.setting == selected } ?: controls.first()
    val row = rememberLazyListState((controls.indexOf(current) - 1).coerceAtLeast(0))
    Column(Modifier.metalPlate(skin).padding(horizontal = 4.dp)) {
        Row(Modifier.fillMaxWidth().height(50.dp).padding(start = 6.dp, end = 6.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            GlyphIcon(Glyph.TUNE, skin.icon, Modifier.padding(start = 6.dp), size = 24.dp)
            BasicText(s.recipe?.name ?: film.fullName, Modifier.weight(1f).semantics { heading() }, style = fonts.title.copy(color = skin.engraving, fontSize = 20.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            // Une recette a sa propre barre pour revenir en arrière.
            if (s.recipe == null && controls.any { it.changed && it.setting != QuickSetting.SOUND }) PhysicalKey({ model.click(); model.resetFilm(film.id) }, stringResource(Res.string.film_reset), size = 34.dp) { GlyphIcon(Glyph.UNDO, skin.buttonInk, size = 20.dp) }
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

@Composable
fun ControlCell(c: QuickControl, active: Boolean, locked: Boolean, modifier: Modifier, height: Dp = 72.dp, onClick: () -> Unit) {
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    val tint = if (active) skin.active else skin.textMuted
    Column(
        modifier.height(height).cell(skin, active).clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { selected = active; if (!c.supported) disabled() }.alpha(if (c.supported) 1f else .42f).padding(horizontal = 4.dp),
        Arrangement.Center, Alignment.CenterHorizontally,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText(c.label, style = fonts.label.copy(color = tint), maxLines = 1, overflow = TextOverflow.Ellipsis)
            // Cadenas : réservé à Premium, ou fermé par l'objectif. Toucher la case dit lequel.
            if (locked || !c.supported) GlyphIcon(Glyph.LOCK, skin.textMuted, Modifier.padding(start = 3.dp), size = 13.dp)
            // Point : la valeur n'est plus celle de la pellicule.
            if (c.changed) Box(Modifier.padding(start = 5.dp).size(5.dp).background(skin.active, androidx.compose.foundation.shape.CircleShape))
        }
        Spacer(Modifier.height(3.dp))
        BasicText(c.value, style = fonts.value.copy(color = skin.text, fontSize = if (c.value.length > 9) 15.sp else 20.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun ControlRuler(model: AppModel, c: QuickControl, locked: Boolean, recording: Boolean) {
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    val message = when {
        !c.supported -> stringResource(Res.string.unsupported)
        locked -> stringResource(Res.string.premium_only)
        c.structural && recording -> stringResource(Res.string.locked_recording)
        else -> null
    }
    Box(Modifier.fillMaxWidth().height(62.dp), Alignment.Center) {
        if (message != null) {
            BasicText(message, Modifier.then(if (locked && c.supported) Modifier.clickable { model.open(Screen.Premium) } else Modifier).padding(12.dp), style = fonts.label.copy(color = if (!c.supported) skin.text else if (locked) skin.active else skin.textMuted, textAlign = TextAlign.Center))
        } else DialRuler(c.options.size, c.index.coerceAtLeast(0), c.label, c.value, { model.tick(); c.select(it) }, Modifier.padding(horizontal = 4.dp), origin = c.origin)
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
fun FilmsPanel(model: AppModel, s: AppSettings, tight: Boolean = false) {
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    val profile = model.content.profile(s.profileId)
    val menu by model.menu.collectAsState()
    menu?.let { return FilmOptions(model, s, it) }
    Column(Modifier.padding(top = 8.dp)) {
        FilmStrip(model, s.profileId, s.adjustments, s.recipes, s.favoriteProfiles, model::selectFilm, model::selectRecipe, Modifier.weight(1f), s.lens, s.recipeId, model::showMenu, if (tight) 42.dp else 80.dp)
        Box(Modifier.fillMaxWidth().padding(horizontal = 14.dp).height(1.dp).background(skin.cellEdge))
        Row(Modifier.padding(start = 16.dp, end = 6.dp).height(46.dp), verticalAlignment = Alignment.CenterVertically) {
            BasicText(stringResource(Res.string.q_intensity), Modifier.weight(1f), style = fonts.body.copy(color = skin.text), maxLines = 1)
            CompareKey(model)
            DarkKey(Glyph.GRID, stringResource(Res.string.films_all)) { model.openFilms() }
            DarkKey(if (s.profileId in s.favoriteProfiles) Glyph.STAR_ON else Glyph.STAR, stringResource(Res.string.favorite), s.profileId in s.favoriteProfiles) { model.tick(); model.toggleFavorite(s.profileId) }
            val scopeNames = rememberRecipeNames()
            DarkKey(Glyph.SAVE, stringResource(Res.string.save_recipe)) { model.click(); model.saveRecipe(scopeNames) }
            BasicText("${(s.adjustments.intensity * 100).roundToInt()} %", Modifier.width(58.dp).padding(end = 8.dp), style = fonts.body.copy(color = skin.text, textAlign = TextAlign.End))
        }
        val v = (s.adjustments.intensity * 20).roundToInt()
        if (!tight || !s.recipeModified) DialRuler(21, v, stringResource(Res.string.q_intensity), "${v * 5} %", { i -> model.tick(); model.adjust { it.copy(intensity = i / 20f) } }, enabled = profile.id != "original")
        Spacer(Modifier.height(4.dp))
        RecipeBar(model, s)
    }
}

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
        BarKey(stringResource(Res.string.recipe_revert), false) { model.revertRecipe() }
        BarKey(stringResource(Res.string.share_save), true) { model.updateRecipe() }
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
private fun FilmOptions(model: AppModel, s: AppSettings, m: FilmMenu) {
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
            if (film.id != "original" || recipe != null) OptionRow(Glyph.TUNE, stringResource(Res.string.look_edit)) { model.click(); model.editLook(m) }
            if (recipe != null) {
                OptionRow(Glyph.SHARE, stringResource(Res.string.recipe_rename_share)) { model.click(); model.open(Screen.RecipeCard(recipe.id)) }
                OptionRow(Glyph.TRASH, stringResource(if (sure) Res.string.recipe_delete_sure else Res.string.recipe_delete), sure) {
                    if (sure) { model.showMenu(null); model.deleteRecipe(recipe.id) } else { model.click(); sure = true }
                }
            } else {
                val fav = film.id in s.favoriteProfiles
                OptionRow(if (fav) Glyph.STAR_ON else Glyph.STAR, stringResource(Res.string.favorite), fav) { model.tick(); model.toggleFavorite(film.id) }
                if (s.recipe == null && s.profileId == film.id) OptionRow(Glyph.SAVE, stringResource(Res.string.save_recipe)) { model.showMenu(null); model.saveRecipe(names) }
                OptionRow(Glyph.SWITCH, stringResource(Res.string.film_reset)) { model.resetFilm(film.id); model.showMenu(null) }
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

@Composable
fun rememberRecipeNames(): (Int) -> String {
    // Le modèle « Recette 1 » est résolu dans la langue courante, puis numéroté.
    val template = stringResource(Res.string.recipe_name, 1)
    return remember(template) { { n -> template.replace("1", "$n") } }
}

@Composable
fun DarkKey(glyph: Glyph, label: String, active: Boolean = false, onClick: () -> Unit) {
    val skin = LocalSkin.current
    Box(Modifier.size(44.dp).clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null, role = Role.Button, onClick = onClick).semantics { contentDescription = label }, Alignment.Center) {
        GlyphIcon(glyph, if (active) skin.active else skin.textMuted, size = 22.dp)
    }
}

/** Comparaison avant/après : l'image brute s'affiche tant que la touche est maintenue. */
@Composable
fun CompareKey(model: AppModel, tint: Color? = null, onHold: (Boolean) -> Unit = model.camera::setBypassPreview) {
    val skin = LocalSkin.current
    val label = stringResource(Res.string.compare)
    var held by remember { mutableStateOf(false) }
    val hold by rememberUpdatedState(onHold)
    DisposableEffect(Unit) { onDispose { if (held) hold(false) } }
    Box(
        Modifier.size(44.dp).semantics { contentDescription = label; role = Role.Button; onClick { held = !held; hold(held); true } }
            .pointerInput(Unit) { detectTapGestures(onPress = { held = true; hold(true); tryAwaitRelease(); held = false; hold(false) }) },
        Alignment.Center,
    ) { GlyphIcon(Glyph.COMPARE, if (held) skin.active else tint ?: skin.textMuted, size = 22.dp) }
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
