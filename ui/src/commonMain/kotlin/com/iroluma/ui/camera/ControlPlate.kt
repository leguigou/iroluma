package com.iroluma.ui.camera

import com.iroluma.core.data.mount
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.iroluma.core.camera.*
import com.iroluma.core.data.AppSettings
import com.iroluma.core.data.Content
import com.iroluma.core.model.CaptureMode
import com.iroluma.ui.design.*
import com.iroluma.ui.res.*
import com.iroluma.ui.state.AppModel
import com.iroluma.ui.state.Notice
import com.iroluma.ui.state.Panel
import com.iroluma.ui.state.Screen
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun ControlPlate(model: AppModel, s: AppSettings, e: EngineState, quiet: Boolean, end: Dp, fn: State<Float>) {
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    val film = model.content.profile(s.profileId)
    val lens = model.content.lens(s.lens.id)
    // Une recette choisie donne son nom à la plaque ; sa pellicule passe à la seconde ligne, à côté de l'objectif.
    // Le cadre en place s'y lit aussi, sauf quand son style lui a déjà donné son nom.
    val frame = model.content.mount(model.shooting.framed(s))?.takeIf { it.id != film.id }
    val name = s.recipe?.name ?: film.fullName; val under = listOfNotNull(film.fullName.takeIf { s.recipe != null }, frame?.fullName, lens.name).joinToString(" · ")
    val a11yFilm = listOfNotNull(s.recipe?.name).joinToString("") { "$it, " } + stringResource(Res.string.a11y_film, film.fullName) + (frame?.let { ", " + stringResource(Res.string.a11y_frame, it.fullName) } ?: "") + ", " + stringResource(Res.string.a11y_lens, lens.name)
    val dim by animateFloatAsState(if (quiet) .38f else 1f, label = "dim")
    BoxWithConstraints(Modifier.fillMaxSize().metalPlate(skin).padding(end = end)) {
        // En paysage la plaque est étroite : elle se resserre pour que les noms se lisent en entier.
        val narrow = maxWidth < 345.dp
        Column {
        Row(Modifier.fillMaxWidth().height(64.dp).padding(horizontal = if (narrow) 8.dp else 14.dp), verticalAlignment = Alignment.CenterVertically) {
            FnDial(fn, { model.toggle(Panel.QUICK) }, stringResource(Res.string.q_title), Modifier.alpha(dim))
            Box(Modifier.padding(horizontal = if (narrow) 7.dp else 14.dp).size(3.dp, 32.dp).groove(skin, true))
            Row(
                Modifier.weight(1f).fillMaxHeight().alpha(dim).clickable(remember { MutableInteractionSource() }, null, role = Role.Button) { model.toggle(Panel.FILMS) }
                    .semantics(mergeDescendants = true) { contentDescription = a11yFilm },
                Arrangement.Center, Alignment.CenterVertically,
            ) {
                GlyphIcon(Glyph.CARTRIDGE, skin.filmIcon, size = if (narrow) 26.dp else 32.dp)
                Column(Modifier.padding(start = if (narrow) 7.dp else 11.dp, end = if (narrow) 0.dp else 5.dp).weight(1f, fill = false)) {
                    BasicText(name.uppercase(), style = fonts.engraved.copy(color = skin.engraving, fontSize = 17.sp), maxLines = 1, overflow = TextOverflow.Ellipsis, autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(10.sp, 17.sp, .5.sp))
                    BasicText(under.uppercase(), style = fonts.label.copy(color = skin.engraving.copy(alpha = .78f), fontSize = 12.sp, letterSpacing = if (narrow) .5.sp else 1.sp), maxLines = 1, overflow = TextOverflow.Ellipsis, autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(9.sp, 12.sp, .5.sp))
                }
                if (!narrow) GlyphIcon(Glyph.CHEVRON, skin.engraving, size = 21.dp)
            }
            Box(Modifier.padding(horizontal = if (narrow) 4.dp else 9.dp).size(3.dp, 32.dp).groove(skin, true))
            Box(
                Modifier.size(48.dp).alpha(dim).clickable(remember { MutableInteractionSource() }, null, role = Role.Button) { if (e.recording.isBusy) model.say(Notice.LOCKED) else { model.click(); model.open(Screen.Settings) } },
                Alignment.Center,
            ) { val l = stringResource(Res.string.settings_title); GlyphIcon(Glyph.GEAR, skin.icon, Modifier.semantics { contentDescription = l }, size = 29.dp) }
        }
        Box(Modifier.fillMaxWidth().height(2.dp).groove(skin, false))
        val manual by model.shooting.manual.collectAsState()
        val caps = e.capabilities
        Box {
            ExposureRuler(
                e.ev, caps.evMin, caps.evMax, if (manual.manualExposure) 0f else caps.evStep, stringResource(Res.string.a11y_ev),
                onChange = model.camera::setExposure, onTick = model::tick,
            )
            // Au bout de la réglette : elle laisse la place aux valeurs de la pellicule, vignettage, grain, contraste…
            if (s.profileId != Content.ORIGINAL) {
                val tune = stringResource(Res.string.look_edit)
                Box(Modifier.align(Alignment.CenterEnd).padding(end = 4.dp).size(48.dp).alpha(dim).clickable(remember { MutableInteractionSource() }, null, role = Role.Button) { model.toggle(Panel.LOOK) }.semantics { contentDescription = tune }, Alignment.Center) {
                    GlyphIcon(Glyph.TUNE, skin.icon, size = 25.dp)
                }
            }
        }
    } }
}

@Composable
internal fun LeatherRow(model: AppModel, e: EngineState, modifier: Modifier) {
    Row(modifier, Arrangement.SpaceEvenly, Alignment.CenterVertically) {
        LeftHand(model, e)
        Shutter(model, e, 122.dp)
        SwitchKey(model, e)
    }
}

@Composable
private fun Shutter(model: AppModel, e: EngineState, size: Dp) {
    val take = e.recording as? RecordingState.Active
    val photo = e.active.mode == CaptureMode.PHOTO
    // Une photo à fente s'achève d'un second appui : la touche reste vivante.
    val slit by remember { model.camera.slit.map { it != null }.distinctUntilChanged() }.collectAsState(false)
    ShutterButton(
        take != null, take?.paused == true, !slit && (e.recording is RecordingState.Finalizing || e.recording is RecordingState.Starting),
        stringResource(when { take?.paused == true -> Res.string.a11y_resume; take != null -> Res.string.a11y_pause; slit -> Res.string.a11y_slit; photo -> Res.string.a11y_photo; else -> Res.string.a11y_record }),
        model.shooting::shutter, model.shooting::press, model.shooting::release, size = size, photo = photo,
    )
}

/** À droite du déclencheur : changer de caméra, y compris pendant une pause. */
@Composable
private fun SwitchKey(model: AppModel, e: EngineState) {
    val skin = LocalSkin.current
    val both = e.capabilities.lenses.map { it.facing }.distinct().size > 1
    DialKey(model.shooting::switchCamera, stringResource(Res.string.a11y_switch), enabled = both && (!e.recording.isBusy || (e.recording as? RecordingState.Active)?.paused == true)) { GlyphIcon(Glyph.SWITCH, skin.buttonInk, size = 33.dp) }
}

/** Termine la vidéo : prend la place et la taille de la miniature pendant une prise. */
@Composable
private fun DoneKey(model: AppModel) {
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    Column(
        Modifier.size(68.dp).shadow(6.dp, RoundedCornerShape(10.dp)).metalPlate(skin, 10.dp).clickable(role = Role.Button, onClick = model.shooting::finish).semantics(mergeDescendants = true) {},
        Arrangement.Center, Alignment.CenterHorizontally,
    ) {
        GlyphIcon(Glyph.CHECK, skin.engraving, size = 27.dp)
        BasicText(stringResource(Res.string.done), Modifier.padding(top = 2.dp), style = fonts.engraved.copy(color = skin.engraving, fontSize = 14.sp, letterSpacing = 0.sp), maxLines = 1)
    }
}

/** Dernière prise, et dessous le choix entre film et photo. */
@Composable
private fun LeftHand(model: AppModel, e: EngineState) {
    val s by model.settings.collectAsState(); val framed = s?.let { model.content.profile(it.profileId).photoOnly } == true
    val photo = e.active.mode == CaptureMode.PHOTO
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        if (e.recording is RecordingState.Active) DoneKey(model) else LastFrame(model, e)
        ModeSwitch(photo, stringResource(Res.string.a11y_mode), stringResource(if (photo) Res.string.mode_photo else Res.string.mode_video), !e.recording.isBusy,
            { model.shooting.setMode(if (photo) CaptureMode.VIDEO else CaptureMode.PHOTO) }, Modifier.padding(top = 2.dp), locked = framed)
    }
}

/** Miniature de la dernière prise, dans un cadre métallique. */
@Composable
private fun LastFrame(model: AppModel, e: EngineState) {
    val skin = LocalSkin.current
    val library by model.library.collectAsState()
    val last = library.firstOrNull()
    val image by produceState<ImageBitmap?>(null, last?.uri) { value = last?.let { model.platform.thumbnail(it.uri) } }
    // Tant que la nouvelle image n'est pas arrivée, la miniature garde la précédente.
    val fresh by model.reveal.fresh.collectAsState(); val coming = fresh != null
    var shown by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(coming, image) { if (!coming) shown = image }
    val tray = LocalTray.current; val motion = LocalMotion.current
    val bump = remember { Animatable(1f) }; var waited by remember { mutableStateOf(false) }
    LaunchedEffect(coming) { if (coming) waited = true else if (waited && motion) { bump.snapTo(1.12f); bump.animateTo(1f, spring(dampingRatio = .45f, stiffness = 500f)) } }
    val label = stringResource(Res.string.a11y_gallery)
    val shape = RoundedCornerShape(10.dp)
    Box(
        Modifier.size(68.dp).onGloballyPositioned { tray.bounds = it.boundsInRoot() }.graphicsLayer { scaleX = bump.value; scaleY = bump.value }.alpha(if (e.recording.isBusy) .4f else 1f).shadow(6.dp, shape)
            .background(Brush.verticalGradient(listOf(skin.edgeLight, skin.buttonBottom, skin.edgeLight.copy(alpha = .9f))), shape)
            .clickable(remember { MutableInteractionSource() }, null, enabled = !e.recording.isBusy, role = Role.Button, onClick = model.gallery::openGallery)
            .semantics { contentDescription = label }.padding(2.5.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF141414)),
        Alignment.Center,
    ) {
        shown?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } ?: GlyphIcon(Glyph.CARTRIDGE, Color(0xFF6B6B6B), size = 26.dp)
    }
}

/** Mode plein écran : seules les commandes indispensables flottent sur l'image. */
@Composable
internal fun FloatingControls(model: AppModel, e: EngineState, modifier: Modifier, vertical: Boolean = false) {
    if (vertical) Column(modifier, Arrangement.spacedBy(26.dp), Alignment.CenterHorizontally) { SwitchKey(model, e); Shutter(model, e, 96.dp); LeftHand(model, e) }
    else Row(modifier, Arrangement.spacedBy(38.dp), Alignment.CenterVertically) { LeftHand(model, e); Shutter(model, e, 96.dp); SwitchKey(model, e) }
}
