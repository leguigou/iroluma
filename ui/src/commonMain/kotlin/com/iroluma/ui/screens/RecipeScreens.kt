package com.iroluma.ui.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.iroluma.core.data.*
import com.iroluma.core.look.*
import com.iroluma.ui.design.*
import com.iroluma.ui.parts.*
import com.iroluma.ui.res.*
import com.iroluma.ui.state.AppModel
import com.iroluma.ui.state.Notice
import com.iroluma.ui.state.Screen
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

private enum class Format { CARD, PHOTO, CODE, FILE }

/** Valeurs de la recette telles qu'elles s'appliquent, celles de la pellicule comprises. */
@Composable
private fun recipeRows(model: AppModel, r: Recipe): List<Pair<String, String>> {
    val film = model.content.profile(r.profileId); val a = r.adjustments
    // L'objectif a sa propre ligne : ici, seulement la pellicule et les réglages.
    val e = LookResolver.resolve(film, a).effects
    fun p(v: Float) = "${(v * 100).roundToInt()} %"
    fun s(v: Float) = signedPercent((v * 100).roundToInt())
    return buildList {
        model.content.frameOf(r)?.let { add(stringResource(Res.string.frames_title) to it.fullName) }
        add(stringResource(Res.string.q_grain) to p(e.grain.amount)); add(stringResource(Res.string.q_halation) to p(e.halation))
        add(stringResource(Res.string.q_vignette) to p(e.vignette)); add(stringResource(Res.string.q_contrast) to s(a.contrast))
        add(stringResource(Res.string.q_saturation) to s(a.saturation - 1f))
        a.temperature?.let { add(stringResource(Res.string.q_temperature) to "$it K") }
        if (a.intensity != 1f) add(stringResource(Res.string.q_intensity) to p(a.intensity))
        if (e.diffusion > 0f) add(stringResource(Res.string.q_diffusion) to p(e.diffusion))
        if (a.sharpness != 0f) add(stringResource(Res.string.q_sharpness) to s(a.sharpness))
        if (a.imperfections != 1f) add(stringResource(Res.string.q_imperfections) to p(a.imperfections))
    }
}

@Composable
private fun recipeSheet(model: AppModel, r: Recipe): RecipeSheet {
    val lens = model.content.lens(r.lens?.id); val k = r.lens?.intensity ?: 1f
    val qr = remember(r) { model.platform.qr(RecipeCode.link(r)) }
    return RecipeSheet(
        r.name, model.content.profile(r.profileId), lens, if (k < 1f && lens.look != LensLook()) "${lens.name} ${(k * 100).roundToInt()} %" else lens.name,
        recipeRows(model, r), qr, stringResource(Res.string.recipe_word), stringResource(Res.string.recipe_scan), com.iroluma.core.data.Site.HOST,
    )
}

/** La fiche porte toujours l'habillage Heritage, identité de la marque, quel que soit le boîtier en place. */
@Composable
private fun rememberArt(skins: Map<String, Skin>): RecipeArt {
    val resolver = LocalFontFamilyResolver.current; val fonts = LocalFonts.current; val skin = skins[Entitlements.FREE_THEME] ?: LocalSkin.current
    return remember(resolver, fonts, skin) { RecipeArt(resolver, fonts, skin) }
}

/** Une recette à soi : la nommer, l'imprimer, la partager. */
@Composable
fun RecipeScreen(model: AppModel, s: AppSettings, skins: Map<String, Skin>, id: String) {
    val r = s.recipes.firstOrNull { it.id == id } ?: return
    val skin = LocalSkin.current; val fonts = LocalFonts.current; val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    var format by remember { mutableStateOf(Format.CARD) }
    var photo by remember { mutableStateOf<ImageBitmap?>(null) }
    var loading by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    var name by remember(id) { mutableStateOf(r.name) }
    val sheet = recipeSheet(model, r); val art = rememberArt(skins)
    val image = remember(r, format, photo, art) {
        when (format) { Format.CARD -> art.card(sheet); Format.CODE -> art.code(sheet); Format.PHOTO -> photo?.let { art.poster(sheet, it) }; Format.FILE -> null }
    }
    val file = RecipeCode.cleanName(r.name).map { if (it.isLetterOrDigit()) it else '-' }.joinToString("").trim('-').ifEmpty { "recette" }
    fun choose() {
        model.click(); loading = true
        scope.launch {
            // Sans signature en surimpression : l'affiche porte déjà le logo.
            model.platform.developPhoto(model.films.resolve(r.profileId, r.adjustments, r.lens ?: LensChoice(), false), RecipeArt.W, RecipeArt.H)?.let { photo = it }
            loading = false
        }
    }
    Box {
        Page(model, stringResource(Res.string.recipe_word), trailing = {
            PhysicalKey({ model.click(); confirm = true }, stringResource(Res.string.recipe_delete), size = 40.dp) { GlyphIcon(Glyph.TRASH, skin.buttonInk, size = 22.dp) }
        }) {
            Column(Modifier.weight(1f).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)).padding(horizontal = 14.dp, vertical = 12.dp), Arrangement.spacedBy(12.dp)) {
                val label = stringResource(Res.string.recipe_name_label)
                Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).cell(skin).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    BasicText(label, Modifier.padding(end = 14.dp).clearAndSetSemantics {}, style = fonts.label.copy(color = skin.textMuted))
                    BasicTextField(
                        name, { v -> name = v.replace("\n", "").take(RecipeCode.NAME_MAX); RecipeCode.cleanName(name).takeIf { it.isNotEmpty() }?.let { model.recipes.renameRecipe(id, it) } },
                        Modifier.weight(1f).semantics { contentDescription = label }, textStyle = fonts.title.copy(color = skin.text), singleLine = true, cursorBrush = SolidColor(skin.active),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                    )
                }
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                    for ((f, t) in listOf(Format.CARD to Res.string.share_card, Format.PHOTO to Res.string.share_photo, Format.CODE to Res.string.share_code, Format.FILE to Res.string.share_file)) {
                        val on = f == format
                        Box(Modifier.weight(1f).height(48.dp).cell(skin, on).clickable(role = Role.Tab) { model.tick(); focus.clearFocus(); format = f }.semantics(mergeDescendants = true) { selected = on }, Alignment.Center) {
                            BasicText(stringResource(t), style = fonts.label.copy(color = if (on) skin.active else skin.text), maxLines = 1)
                        }
                    }
                }
                Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
                    if (image != null) Image(image, r.name, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                    else Column(Modifier.widthIn(max = 420.dp).cell(skin).padding(24.dp), Arrangement.spacedBy(20.dp), Alignment.CenterHorizontally) {
                        val help = when { format == Format.PHOTO -> Res.string.share_photo_help; r.adjustments.lutId != null -> Res.string.share_file_lut; else -> Res.string.share_file_help }
                        BasicText(stringResource(help), style = fonts.body.copy(color = skin.text, textAlign = TextAlign.Center))
                        if (format == Format.PHOTO) MetalButton(if (loading) "…" else stringResource(Res.string.share_choose), enabled = !loading) { choose() }
                    }
                    NoticeBar(model, Modifier.align(Alignment.TopCenter))
                }
                // Le QR Code ne transporte pas la LUT : autant le dire avant l'envoi.
                if (r.adjustments.lutId != null && format != Format.FILE) BasicText(stringResource(Res.string.share_lut_note), Modifier.fillMaxWidth(), style = fonts.label.copy(color = skin.text, textAlign = TextAlign.Center))
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
                    if (format == Format.PHOTO && photo != null) PhysicalKey({ choose() }, stringResource(Res.string.share_choose), size = 50.dp) { GlyphIcon(Glyph.IMPORT, skin.buttonInk, size = 24.dp) }
                    if (format != Format.FILE) MetalButton(stringResource(Res.string.share_save), Modifier.weight(1f), enabled = image != null) {
                        model.click(); image?.let { scope.launch { model.say(if (model.platform.saveImage(it, "IROLUMA-$file")) Notice.IMAGE_SAVED else Notice.NO_SPACE) } }
                    }
                    MetalButton(stringResource(Res.string.g_share), Modifier.weight(1f), enabled = image != null || format == Format.FILE) {
                        model.click()
                        if (format == Format.FILE) scope.launch { model.platform.shareRecipeFile("$file.${RecipeFile.EXTENSION}", model.recipes.recipeFile(r)) }
                        else image?.let { model.platform.shareImage(it, "IROLUMA-$file") }
                    }
                }
            }
        }
        if (confirm) Confirm(r.name, stringResource(Res.string.recipe_delete), { confirm = false }) { model.back(); model.recipes.deleteRecipe(id) }
    }
}

/** Une recette venue d'ailleurs : on la voit entière avant de l'accepter. */
@Composable
fun ReceivedRecipeScreen(model: AppModel, s: AppSettings, skins: Map<String, Skin>) {
    val shared by model.recipes.received.collectAsState()
    val x = remember { shared } ?: return
    val now = shared ?: x
    val fonts = LocalFonts.current; val skin = LocalSkin.current
    val premium by model.premium.collectAsState()
    val r = remember(now) { Recipe("", now.name, now.filmId, now.adjustments, now.lens, frameId = now.frameId) }
    val sheet = recipeSheet(model, r); val art = rememberArt(skins)
    val image = remember(r, art) { art.card(sheet) }
    val locked = !premium.premium && (now.lut != null || Entitlements.needsPremium(r, model.content))
    Page(model, stringResource(Res.string.recipe_received)) {
        Column(Modifier.weight(1f).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)).padding(14.dp), Arrangement.spacedBy(12.dp)) {
            Image(image, sheet.name + ". " + sheet.film.fullName + ", " + sheet.lensLabel + ". " + sheet.rows.joinToString { it.first + " " + it.second }, Modifier.weight(1f).fillMaxWidth(), contentScale = ContentScale.Fit)
            val note = when { locked -> Res.string.recipe_needs_premium; now.usesLut && now.lut == null -> Res.string.recipe_lut_missing; else -> null }
            if (note != null) BasicText(stringResource(note), Modifier.fillMaxWidth(), style = fonts.label.copy(color = skin.text, textAlign = TextAlign.Center))
            if (locked) MetalButton(stringResource(Res.string.recipe_see_premium), Modifier.fillMaxWidth()) { model.click(); model.open(Screen.Premium) }
            else MetalButton(stringResource(Res.string.recipe_use), Modifier.fillMaxWidth()) { model.click(); model.recipes.keepReceived() }
        }
    }
}

@Composable
fun ImportRecipeScreen(model: AppModel) = Page(model, stringResource(Res.string.recipe_import)) {
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 620.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(18.dp), Arrangement.spacedBy(16.dp)) {
            BasicText(stringResource(Res.string.import_help), Modifier.fillMaxWidth().cell(skin).padding(20.dp), style = fonts.body.copy(color = skin.text))
            MetalButton(stringResource(Res.string.scan_title), Modifier.fillMaxWidth()) { model.click(); model.codes.scan(true) }
            MetalButton(stringResource(Res.string.import_image), Modifier.fillMaxWidth()) { model.click(); model.recipes.importRecipe(true) }
            MetalButton(stringResource(Res.string.import_file), Modifier.fillMaxWidth()) { model.click(); model.recipes.importRecipe(false) }
        }
        NoticeBar(model, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 24.dp))
    }
}
