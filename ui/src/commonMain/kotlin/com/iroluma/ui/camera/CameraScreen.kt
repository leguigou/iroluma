package com.iroluma.ui.camera

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.iroluma.core.model.CaptureMode
import com.iroluma.core.model.FlashMode
import com.iroluma.core.camera.*
import com.iroluma.core.data.AppSettings
import com.iroluma.core.data.Content
import com.iroluma.core.look.DisplayStyle
import com.iroluma.core.look.Finder
import com.iroluma.core.look.Indicators
import com.iroluma.core.look.Osd
import com.iroluma.core.look.OsdState
import com.iroluma.core.look.Print
import com.iroluma.core.look.PrintFrame
import com.iroluma.core.look.PrintLayout
import com.iroluma.core.render.Framing
import com.iroluma.ui.*
import com.iroluma.ui.design.*
import com.iroluma.ui.res.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import org.jetbrains.compose.resources.stringResource
import kotlin.math.abs
import kotlin.math.roundToInt

private val PLATE = 122.dp
private val DRAWER = 322.dp

@Composable
fun CameraScreen(model: AppModel, s: AppSettings, skins: Map<String, Skin>) {
    val e by model.engine.collectAsState()
    val panel by model.panel.collectAsState()
    val recording = e.recording is RecordingState.Active
    // Pendant la prise, seuls l'essentiel et l'arrêt restent en évidence.
    val quiet = recording && s.minimalWhileRecording

    model.platform.OnBack(panel != Panel.NONE) { model.back() }

    BoxWithConstraints(Modifier.fillMaxSize().background(Color(0xFF0B0B0C))) {
        val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val w = maxWidth; val h = maxHeight
        if (w <= h) {
            val leather = (h * .215f).coerceIn(150.dp, 200.dp) + bottomInset
            val body = PLATE + leather
            Box(Modifier.fillMaxWidth().height(if (s.fullscreen) h else h - body + 12.dp)) { ViewfinderArea(model, s, e, quiet, false) }
            if (s.fullscreen) FloatingControls(model, e, Modifier.align(Alignment.BottomCenter).padding(bottom = bottomInset + 18.dp))
            else BodyColumn(model, s, e, panel, skins, quiet, leather, bottomInset, h - leather - 40.dp, Modifier.align(Alignment.BottomCenter))
        } else {
            val side = 340.dp
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxHeight()) { ViewfinderArea(model, s, e, quiet, true) }
                if (!s.fullscreen) Box(Modifier.width(side).fillMaxHeight()) {
                    val leather = if (panel == Panel.NONE) h - PLATE + 10.dp else 140.dp + bottomInset
                    BodyColumn(model, s, e, panel, skins, quiet, leather, bottomInset, h - leather + 10.dp, Modifier.align(Alignment.BottomCenter), endInset = true)
                }
            }
            if (s.fullscreen) FloatingControls(model, e, Modifier.align(Alignment.CenterEnd).padding(end = 24.dp), vertical = true)
        }
        // Le boîtier masqué emporte les paramètres avec lui : son retour doit toujours être sous les yeux.
        if (s.fullscreen && !e.recording.isBusy) PhysicalKey(
            { model.click(); model.edit { it.copy(fullscreen = false) } }, stringResource(Res.string.show_body),
            // En paysage, le bord droit appartient au déclencheur et à la molette.
            if (w <= h) Modifier.align(Alignment.TopEnd).safeDrawingPadding().padding(top = 46.dp, end = 16.dp) else Modifier.align(Alignment.BottomStart).safeDrawingPadding().padding(start = 16.dp, bottom = 16.dp),
            size = 46.dp,
        ) { GlyphIcon(Glyph.BODY, LocalSkin.current.buttonInk, size = 27.dp) }
        val scanning by model.scanning.collectAsState()
        if (scanning) ScanView(model)
        // Jamais pendant une prise ni par-dessus un tiroir ouvert.
        val found by model.found.collectAsState()
        FoundCard(model, found?.takeIf { !scanning && !e.recording.isBusy && panel == Panel.NONE }, Modifier.align(if (w <= h) Alignment.TopCenter else Alignment.TopStart).safeDrawingPadding().padding(top = 48.dp, start = 18.dp, end = 18.dp))
        UpdateCard(model, !scanning && found == null && !e.recording.isBusy && panel == Panel.NONE, Modifier.align(if (w <= h) Alignment.TopCenter else Alignment.TopStart).safeDrawingPadding().padding(top = 48.dp, start = 18.dp, end = 18.dp))
    }
}

/** Le boîtier : plaque de commandes (qui s'ouvre en tiroir) au-dessus du cuir. */
@Composable
private fun BodyColumn(
    model: AppModel, s: AppSettings, e: EngineState, panel: Panel, skins: Map<String, Skin>, quiet: Boolean,
    leatherHeight: Dp, bottomInset: Dp, maxDrawer: Dp, modifier: Modifier, endInset: Boolean = false,
) {
    val skin = LocalSkin.current; val motion = LocalMotion.current
    val height by animateDpAsState(
        if (panel == Panel.NONE) PLATE else minOf((if (panel == Panel.LOOK) TUNE else DRAWER) + if (s.recipeModified && panel != Panel.BODY && panel != Panel.FINDER) RECIPE_BAR else 0.dp, maxDrawer),
        if (motion) spring(dampingRatio = .86f, stiffness = 420f) else snap(), label = "drawer",
    )
    // En paysage, le tiroir ne peut pas grandir : la barre de recette prend alors la place de la réglette.
    val tight = maxDrawer < DRAWER
    val end = if (endInset) WindowInsets.displayCutout.union(WindowInsets.navigationBars).asPaddingValues().calculateEndPadding(LayoutDirection.Ltr) else 0.dp
    Box(modifier.fillMaxWidth()) {
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(leatherHeight).leather(skin, 21.dp).padding(end = end)) {
            LeatherRow(model, e, Modifier.fillMaxWidth().padding(bottom = bottomInset, top = 12.dp).align(Alignment.Center))
        }
        Box(Modifier.padding(bottom = leatherHeight - 12.dp).fillMaxWidth().height(height).shadow(10.dp, RoundedCornerShape(14.dp), clip = false)) {
            AnimatedContent(panel, transitionSpec = {
                val d = if (motion) 160 else 0
                fadeIn(tween(d, d / 2)) togetherWith fadeOut(tween(d / 2)) using null
            }, modifier = Modifier.fillMaxSize(), label = "panel") { p ->
                when (p) {
                    Panel.NONE -> ControlPlate(model, s, e, quiet, end)
                    Panel.QUICK -> Drawer(stringResource(Res.string.q_title), { model.toggle(Panel.QUICK) }) { QuickPanel(model, s, e) }
                    Panel.LOOK -> TuneDrawer(model, s, e, maxDrawer < TUNE + if (s.recipeModified) RECIPE_BAR else 0.dp)
                    Panel.FILMS -> KitDrawer(model, Panel.FILMS) { FilmsPanel(model, s, tight) }
                    Panel.LENSES -> KitDrawer(model, Panel.LENSES) { LensesPanel(model, s, tight) }
                    Panel.BODY -> KitDrawer(model, Panel.BODY) { BodyPanel(model, s, skins) }
                    Panel.FINDER -> KitDrawer(model, Panel.FINDER) { FindersPanel(model, s, tight) }
                }
            }
        }
    }
}

@Composable
private fun ControlPlate(model: AppModel, s: AppSettings, e: EngineState, quiet: Boolean, end: Dp) {
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    val film = model.content.profile(s.profileId)
    val lens = model.content.lens(s.lens.id)
    // Une recette choisie donne son nom à la plaque ; sa pellicule passe à la seconde ligne, à côté de l'objectif.
    val name = s.recipe?.name ?: film.fullName; val under = listOfNotNull(film.fullName.takeIf { s.recipe != null }, lens.name).joinToString(" · ")
    val a11yFilm = listOfNotNull(s.recipe?.name).joinToString("") { "$it, " } + stringResource(Res.string.a11y_film, film.fullName) + ", " + stringResource(Res.string.a11y_lens, lens.name)
    val dim by animateFloatAsState(if (quiet) .38f else 1f, label = "dim")
    BoxWithConstraints(Modifier.fillMaxSize().metalPlate(skin).padding(end = end)) {
        // En paysage la plaque est étroite : elle se resserre pour que les noms se lisent en entier.
        val narrow = maxWidth < 345.dp
        Column {
        Row(Modifier.fillMaxWidth().height(64.dp).padding(horizontal = if (narrow) 8.dp else 14.dp), verticalAlignment = Alignment.CenterVertically) {
            PhysicalKey({ model.toggle(Panel.QUICK) }, stringResource(Res.string.q_title), Modifier.alpha(dim), size = 44.dp) {
                BasicText("Q", style = fonts.value.copy(color = skin.buttonInk, fontSize = 22.sp))
            }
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
        val manual by model.manual.collectAsState()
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
private fun LeatherRow(model: AppModel, e: EngineState, modifier: Modifier) {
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
        model::shutter, model::press, model::release, size = size, photo = photo,
    )
}

/** À droite du déclencheur : changer de caméra, y compris pendant une pause. */
@Composable
private fun SwitchKey(model: AppModel, e: EngineState) {
    val skin = LocalSkin.current
    val both = e.capabilities.lenses.map { it.facing }.distinct().size > 1
    DialKey(model::switchCamera, stringResource(Res.string.a11y_switch), enabled = both && (!e.recording.isBusy || (e.recording as? RecordingState.Active)?.paused == true)) { GlyphIcon(Glyph.SWITCH, skin.buttonInk, size = 33.dp) }
}

/** Termine la vidéo : prend la place et la taille de la miniature pendant une prise. */
@Composable
private fun DoneKey(model: AppModel) {
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    Column(
        Modifier.size(68.dp).shadow(6.dp, RoundedCornerShape(10.dp)).metalPlate(skin, 10.dp).clickable(role = Role.Button, onClick = model::finish).semantics(mergeDescendants = true) {},
        Arrangement.Center, Alignment.CenterHorizontally,
    ) {
        GlyphIcon(Glyph.CHECK, skin.engraving, size = 27.dp)
        BasicText(stringResource(Res.string.done), Modifier.padding(top = 2.dp), style = fonts.engraved.copy(color = skin.engraving, fontSize = 14.sp, letterSpacing = 0.sp), maxLines = 1)
    }
}

/** Dernière prise, et dessous le choix entre film et photo. */
@Composable
private fun LeftHand(model: AppModel, e: EngineState) {
    val s by model.settings.collectAsState(); val framed = s?.let { model.content.profile(it.profileId).frame } != null
    val photo = e.active.mode == CaptureMode.PHOTO
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        if (e.recording is RecordingState.Active) DoneKey(model) else LastFrame(model, e)
        ModeSwitch(photo, stringResource(Res.string.a11y_mode), stringResource(if (photo) Res.string.mode_photo else Res.string.mode_video), !e.recording.isBusy,
            { model.setMode(if (photo) CaptureMode.VIDEO else CaptureMode.PHOTO) }, Modifier.padding(top = 2.dp), locked = framed)
    }
}

/** Miniature de la dernière prise, dans un cadre métallique. */
@Composable
private fun LastFrame(model: AppModel, e: EngineState) {
    val skin = LocalSkin.current
    val library by model.library.collectAsState()
    val last = library.firstOrNull()
    val image by produceState<ImageBitmap?>(null, last?.uri) { value = last?.let { model.platform.thumbnail(it.uri) } }
    val label = stringResource(Res.string.a11y_gallery)
    val shape = RoundedCornerShape(10.dp)
    Box(
        Modifier.size(68.dp).alpha(if (e.recording.isBusy) .4f else 1f).shadow(6.dp, shape)
            .background(Brush.verticalGradient(listOf(skin.edgeLight, skin.buttonBottom, skin.edgeLight.copy(alpha = .9f))), shape)
            .clickable(remember { MutableInteractionSource() }, null, enabled = !e.recording.isBusy, role = Role.Button, onClick = model::openGallery)
            .semantics { contentDescription = label }.padding(2.5.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF141414)),
        Alignment.Center,
    ) {
        image?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } ?: GlyphIcon(Glyph.CARTRIDGE, Color(0xFF6B6B6B), size = 26.dp)
    }
}

/** Mode plein écran : seules les commandes indispensables flottent sur l'image. */
@Composable
private fun FloatingControls(model: AppModel, e: EngineState, modifier: Modifier, vertical: Boolean = false) {
    if (vertical) Column(modifier, Arrangement.spacedBy(26.dp), Alignment.CenterHorizontally) { SwitchKey(model, e); Shutter(model, e, 96.dp); LeftHand(model, e) }
    else Row(modifier, Arrangement.spacedBy(38.dp), Alignment.CenterVertically) { LeftHand(model, e); Shutter(model, e, 96.dp); SwitchKey(model, e) }
}

// ---------------------------------------------------------------- Viseur

/** Le bord blanc d'une photo instantanée se glisse comme l'image : une pellicule par geste. */
private fun Modifier.paperSwipe(model: AppModel) = pointerInput(model) {
    var total = 0f; var done = false
    detectHorizontalDragGestures(onDragStart = { total = 0f; done = false }) { change, dx ->
        change.consume(); total += dx
        if (!done && abs(total) > size.width * .18f) { done = true; if (!model.engine.value.recording.isBusy) model.stepFilm(if (total < 0) 1 else -1) }
    }
}

@Composable
private fun ViewfinderArea(model: AppModel, chosen: AppSettings, e: EngineState, quiet: Boolean, landscape: Boolean) {
    val content by model.contents.collectAsState()
    val s = model.framed(chosen); val print = content.profile(s.profileId).print(s.capture.format); val frame = print?.frame
    val permissions by model.platform.permissions.collectAsState()
    BoxWithConstraints(Modifier.fillMaxSize(), Alignment.TopCenter) {
        // Zone exacte de l'image enregistrée : ce qui est hors cadre reste noir.
        // Une photo instantanée se compose dans son bord blanc ; l'image garde la même place dans la mise en page.
        val ratio = s.capture.shape(landscape).ratio
        val sheet = if (print?.mat == true) print.layout(ratio, 1f) else null
        // L'image commence sous la barre d'état : l'heure du téléphone cacherait une date ou un témoin écrit tout en haut.
        val bar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding().value
        val (pw, ph) = Framing.fit(maxWidth.value, maxHeight.value - maxOf(bar, if (sheet != null) 34f else 0f), sheet?.ratio ?: ratio)
        // Une carte a ses propres mesures : l'image prend la taille de son emplacement, pas l'inverse.
        val k = pw / (sheet?.width ?: ratio); val cell = sheet?.cells?.first(); val iw = (cell?.w ?: ratio) * k; val ih = (cell?.h ?: 1f) * k
        val art = seasonArt(model, print?.card?.takeIf { sheet != null }?.art?.get(""))
        val gap = maxHeight.value - ph
        // En plein écran vertical, le zoom reste au-dessus du déclencheur flottant.
        val clear = if (s.fullscreen && maxWidth < maxHeight) (126 - if (gap > 72) gap / 2 else 0f).coerceAtLeast(14f) else 14f
        // La bague de zoom passe au-dessus d'une date écrite en bas, où qu'on l'ait placée.
        val written = s.overlay.on(model.content.profile(s.profileId)); val unit = minOf(iw, ih) / 1000f
        val clock = remember { OsdState(model.platform.clock(model.platform.nowMs()), 0, null) }
        val rim = written.border.insets(iw / unit, ih / unit).bottom * unit
        val ring = zoomRingWidth(e.capabilities.zoomMin, e.capabilities.zoomMax).value / 2
        val texts = listOfNotNull(Osd.block(written, clock, iw / unit, ih / unit, s.watermark)) + written.captions.mapNotNull { Osd.block(written, it, iw / unit, ih / unit, s.watermark) }
        val block = texts.filter { b ->
            (b.y + b.h) * unit > ih - rim - clear - 60 && b.x * unit < iw / 2 + ring && (b.x + b.w) * unit > iw / 2 - ring && b.y * unit > ih * .55f
        }.minByOrNull { it.y }
        // Sur une image étroite, elle passe aussi au-dessus de la signature, qui occupe le coin bas droit.
        val signed = s.watermark && iw / 2 + ring > iw - minOf(iw, ih) * .27f
        val zoomLift = maxOf(clear + rim, if (signed) rim + 78f * unit else 0f, if (block != null) ih - block.y * unit + 26f * unit else 0f)
        when {
            permissions.camera == Permission.DENIED || permissions.camera == Permission.BLOCKED ->
                Message(stringResource(Res.string.perm_camera_title), stringResource(Res.string.perm_camera_text),
                    stringResource(if (permissions.camera == Permission.BLOCKED) Res.string.perm_settings else Res.string.perm_allow)) {
                    if (permissions.camera == Permission.BLOCKED) model.platform.openSystemSettings() else model.platform.requestCamera()
                }
            e.status == EngineStatus.NO_CAMERA -> Message(stringResource(Res.string.no_camera), null, null) {}
            e.status == EngineStatus.ERROR -> Message(stringResource(Res.string.camera_error), null, stringResource(Res.string.retry)) { model.camera.configure(model.captureConfig(s)) }
            // Un petit reste de hauteur va derrière la barre d'état ; l'image touche alors le boîtier.
            permissions.camera == Permission.GRANTED -> Box(
                if (gap > 72) Modifier.align(Alignment.Center).size(pw.dp, ph.dp)
                else Modifier.align(Alignment.BottomCenter).size(pw.dp, ph.dp),
            ) {
                if (sheet != null) Box(Modifier.fillMaxSize().paperSwipe(model).drawBehind {
                    val paper = Color(sheet.paper); drawRect(Brush.verticalGradient(listOf(lerp(paper, Color.White, .4f), paper, lerp(paper, Color.Black, .06f))))
                })
                if (sheet != null && sheet.marks.isNotEmpty()) OsdPaths(sheet.marks, minOf(iw, ih).dp, Modifier.fillMaxSize())
                val place = Modifier.offset(((cell?.x ?: 0f) * k).dp, ((cell?.y ?: 0f) * k).dp).size(iw.dp, ih.dp)
                val label = stringResource(Res.string.a11y_viewfinder); val above = print?.card?.above != false
                if (!above) CardArt(art)
                Box(place.then(if ((cell?.r ?: 0f) > 0f) Modifier.clip(RoundedCornerShape((cell!!.r * k).dp)) else Modifier)) { model.platform.Viewfinder(Modifier.fillMaxSize().semantics { contentDescription = label }) }
                // Le dessin passe sur l'image comme au tirage, et sous les commandes.
                if (above) CardArt(art)
                Box(place) {
                if (frame?.ghost == true) e.poses.firstOrNull()?.let { Ghost(model, frame, it) }
                if (frame == PrintFrame.PASSPORT) FaceGuide()
                Overlays(model, s, e, zoomLift.dp)
                if (frame == PrintFrame.SLIT) SlitLine(model)
                if (print?.gathered == true) PoseSheet(model, print, s, e, landscape, Modifier.align(Alignment.TopStart).padding(start = 14.dp, top = 56.dp))
                }
            }
        }
        Hud(model, s, e, quiet, landscape)
        NoticeBar(model, Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 46.dp))
        val diag by model.diagnostics.collectAsState()
        if (diag) DiagnosticsView(model, Modifier.align(Alignment.CenterStart))
    }
}

@Composable
private fun Message(title: String, text: String?, action: String?, onAction: () -> Unit) {
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    Column(Modifier.fillMaxSize().padding(36.dp), Arrangement.Center, Alignment.CenterHorizontally) {
        IrolumaLogo(Color(0xFFF1F0EE), width = 150.dp)
        BasicText(title, Modifier.padding(top = 30.dp), style = fonts.title.copy(color = Color.White, textAlign = TextAlign.Center))
        text?.let { BasicText(it, Modifier.padding(top = 10.dp), style = fonts.body.copy(color = Color(0xFFB9B7B2), textAlign = TextAlign.Center)) }
        action?.let {
            Box(Modifier.padding(top = 24.dp).heightIn(min = 48.dp).metalPlate(skin, 9.dp).clickable(role = Role.Button, onClick = onAction).padding(horizontal = 24.dp, vertical = 13.dp)) {
                BasicText(it, style = fonts.engraved.copy(color = skin.engraving))
            }
        }
    }
}

@Composable
private fun BoxScope.Overlays(model: AppModel, s: AppSettings, e: EngineState, zoomLift: Dp) {
    val state by rememberUpdatedState(e)
    val motion = LocalMotion.current
    // Un viseur optique a son repère au milieu exact de l'image.
    val home = if (s.finder == Finder.NONE) Offset(.5f, .47f) else Offset(.5f, .5f)
    var focus by remember(home) { mutableStateOf(home) }
    var touched by remember { mutableStateOf(0) }
    val pulse = remember { Animatable(1f) }
    LaunchedEffect(touched) { if (touched > 0 && motion) { pulse.snapTo(1.35f); pulse.animateTo(1f, spring(dampingRatio = .6f, stiffness = 500f)) } }
    // Le repère revient au centre une fois l'autofocus continu repris (5 s côté moteur).
    LaunchedEffect(touched, e.focusLocked, home) { if (touched > 0 && !e.focusLocked) { delay(5000); focus = home } }

    Box(
        Modifier.fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { o -> focus = Offset(o.x / size.width, o.y / size.height); touched++; model.tick(); model.camera.focusAt(focus.x, focus.y, false) },
                    onLongPress = { o -> focus = Offset(o.x / size.width, o.y / size.height); touched++; model.click(); model.camera.focusAt(focus.x, focus.y, true) },
                )
            }
            .pointerInput(Unit) {
                // Un seul geste à la fois : pincer, changer de pellicule ou régler l'exposition.
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var total = Offset.Zero; var mode = 0; var ev0 = 0f; var film = false
                    do {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.count { it.pressed }
                        if (pressed >= 2) {
                            mode = 3
                            val z = event.calculateZoom()
                            if (z != 1f) model.camera.setZoom(state.zoom * z)
                            event.changes.forEach { it.consume() }
                        } else if (mode != 3) {
                            total += event.calculatePan()
                            if (mode == 0 && total.getDistance() > viewConfiguration.touchSlop * 1.6f) {
                                mode = if (abs(total.x) > abs(total.y)) 1 else 2; ev0 = state.ev
                            }
                            if (mode == 1 && !film && abs(total.x) > size.width * .18f) { film = true; if (!state.recording.isBusy) model.stepFilm(if (total.x < 0) 1 else -1) }
                            if (mode == 2 && state.capabilities.evStep > 0) {
                                val c = state.capabilities; val step = c.evStep
                                val target = ((ev0 - total.y / size.height * 4f) / step).roundToInt() * step
                                val v = target.coerceIn(maxOf(-2f, c.evMin), minOf(2f, c.evMax))
                                if (abs(v - state.ev) > step / 2) { model.tick(); model.camera.setExposure(v) }
                            }
                            if (mode != 0) event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                    down.consume()
                }
            }
            .drawBehind {
                if (s.grid) for (i in 1..2) {
                    val c = Color.White.copy(alpha = .38f)
                    drawLine(c, Offset(size.width * i / 3, 0f), Offset(size.width * i / 3, size.height)); drawLine(c, Offset(0f, size.height * i / 3), Offset(size.width, size.height * i / 3))
                }
                // Le viseur optique a les siens ; les équerres ne reviennent que là où l'on a touché.
                if (s.finder != Finder.NONE && (focus == home || s.finder == Finder.AUTOFOCUS_94 && pointAt(focus, size) != null)) return@drawBehind
                // Repères de mise au point : quatre équerres.
                val bw = size.minDimension * .115f * pulse.value; val bh = bw * .94f; val l = bw * .34f
                val c = Offset(focus.x * size.width, focus.y * size.height)
                val color = if (e.focusLocked) Color(0xFFF0A81C) else Color.White
                for (sx in listOf(-1f, 1f)) for (sy in listOf(-1f, 1f)) {
                    val p = c + Offset(sx * bw, sy * bh)
                    for (pass in 0..1) {
                        val col = if (pass == 0) Color.Black.copy(alpha = .3f) else color.copy(alpha = .92f)
                        val sw = if (pass == 0) 3.6.dp.toPx() else 2.dp.toPx()
                        drawLine(col, p, p - Offset(sx * l, 0f), sw); drawLine(col, p, p - Offset(0f, sy * l), sw)
                    }
                }
            },
    )
    if (s.overlay.indicators == Indicators.VIEWFINDER) {
        // Dans la vidéo, c'est le moteur qui les dessine : les tracer ici aussi les doublerait.
        val battery by model.platform.batteryPercent.collectAsState(); val charging by model.platform.charging.collectAsState()
        val elapsed = (e.recording as? RecordingState.Active)?.let { (it.elapsedMs / 1000).toInt() }
        OsdView(s.overlay.on(model.content.profile(s.profileId)), OsdState(remember { model.platform.clock(model.platform.nowMs()) }, elapsed, battery, charging, photo = e.active.mode == CaptureMode.PHOTO), false, true, s.watermark, Modifier.fillMaxSize())
    }
    val photo = e.active.mode == CaptureMode.PHOTO
    // Les réglages choisis : en photo, ceux du cadrage ont déjà perdu leurs témoins de vidéo.
    val distances = photo && e.status == EngineStatus.RUNNING && model.settings.collectAsState().value?.let(model::showsDistance) == true
    if (distances) {
        val distance by remember { model.camera.reading.map { it.distance }.distinctUntilChanged() }.collectAsState(model.camera.reading.value.distance)
        distance?.let { DistanceView(s.overlay.on(model.content.profile(s.profileId)), it, remember { model.platform.clock(model.platform.nowMs()) }, s.watermark, Modifier.fillMaxSize()) }
    }
    if (s.finder != Finder.NONE && e.status == EngineStatus.RUNNING) {
        val reading by model.camera.reading.collectAsState()
        val lens = e.capabilities.lenses.let { l -> l.firstOrNull { it.id == e.active.lensId } ?: l.firstOrNull { it.facing == e.active.facing } }
        FinderView(
            s.finder,
            FinderState(
                reading.shutterNs, reading.aperture, reading.focus,
                reading.light, lens?.focalEquivalent?.let { it * e.zoom }, focus,
                gauge = if (photo) distances && reading.distance != null else s.overlay.on(model.content.profile(s.profileId)).let { it.style == DisplayStyle.CINE && it.indicators != Indicators.OFF },
            ),
            Modifier.fillMaxSize(), top = 50.dp, bottom = zoomLift + if (e.capabilities.zoomMax > e.capabilities.zoomMin) 54.dp else 6.dp,
        )
    }
    // L'obturateur : l'image se ferme un instant au déclenchement.
    val slit by remember { model.camera.slit.map { it != null }.distinctUntilChanged() }.collectAsState(false)
    val shot = e.active.mode == CaptureMode.PHOTO && e.recording is RecordingState.Finalizing && !slit
    val curtain = remember { Animatable(0f) }
    LaunchedEffect(shot) { if (shot) { curtain.snapTo(1f); curtain.animateTo(0f, tween(260, 60)) } else curtain.snapTo(0f) }
    if (curtain.value > 0f) Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black, alpha = curtain.value) })
    if (s.level) LevelView(model, Modifier.fillMaxSize())
    ZoomRing(e.zoom, e.capabilities.zoomMin, e.capabilities.zoomMax, stringResource(Res.string.a11y_zoom), model.camera::setZoom, model::tick, Modifier.align(Alignment.BottomCenter).padding(bottom = zoomLift))
}

/** La première pose, en transparence sur l'image en direct : même calcul que la photo finie. */
@Composable
private fun Ghost(model: AppModel, frame: PrintFrame, uri: String) {
    val first by produceState<ImageBitmap?>(null, uri) { value = model.platform.photo(uri, 1280) }
    val image = first ?: return
    val filter = remember(frame) {
        val k = PrintFrame.DOUBLE_LIGHT
        ColorFilter.colorMatrix(if (frame == PrintFrame.DOUBLE) ColorMatrix().apply { setToScale(k, k, k, 1f) }
        else ColorMatrix(floatArrayOf(.299f, .587f, .114f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)))
    }
    Spacer(Modifier.fillMaxSize().drawBehind {
        // Une pose prise dans l'autre sens est recadrée au centre, comme au tirage.
        val k = minOf(image.width / size.width, image.height / size.height); val w = size.width * k; val h = size.height * k
        if (frame == PrintFrame.DOUBLE) drawRect(Color.Black, alpha = 1f - PrintFrame.DOUBLE_LIGHT) else drawRect(Color.Cyan, blendMode = BlendMode.Multiply)
        drawImage(image, IntOffset(((image.width - w) / 2).roundToInt(), ((image.height - h) / 2).roundToInt()), IntSize(w.roundToInt(), h.roundToInt()),
            IntOffset.Zero, IntSize(size.width.roundToInt(), size.height.roundToInt()), colorFilter = filter, blendMode = if (frame == PrintFrame.DOUBLE) BlendMode.Screen else BlendMode.Plus)
    })
}

/** Où placer le visage d'une photo d'identité. Repère d'interface : jamais dans le fichier. */
@Composable
private fun FaceGuide() = Spacer(Modifier.fillMaxSize().drawBehind {
    val h = size.minDimension * .74f; val w = h * .74f; val at = Offset((size.width - w) / 2, size.height * .46f - h / 2)
    for ((c, t) in listOf(Color.Black.copy(alpha = .28f) to 3.4f, Color.White.copy(alpha = .75f) to 1.6f))
        drawOval(c, at, Size(w, h), style = Stroke(t.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(9.dp.toPx(), 6.dp.toPx()))))
})

/** La fente d'une photo qui se construit : au-dessus l'image est figée, au-dessous elle est encore en direct. */
@Composable
private fun SlitLine(model: AppModel) {
    val at by model.camera.slit.collectAsState()
    Spacer(Modifier.fillMaxSize().drawBehind {
        val y = (at ?: return@drawBehind) * size.height
        drawLine(Color.Black.copy(alpha = .35f), Offset(0f, y), Offset(size.width, y), 4.dp.toPx())
        drawLine(Color(0xFFF0A81C), Offset(0f, y), Offset(size.width, y), 1.5.dp.toPx())
    })
}

/** Dessin d'une carte, sur toute la place. Il laisse passer les gestes. */
@Composable
private fun CardArt(art: ImageBitmap?) {
    art ?: return
    Spacer(Modifier.fillMaxSize().drawBehind { drawImage(art, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()), filterQuality = FilterQuality.Medium) })
}

/** Les poses déjà prises, sur la feuille qui les attend. */
@Composable
private fun PoseSheet(model: AppModel, print: Print, s: AppSettings, e: EngineState, landscape: Boolean, modifier: Modifier) {
    val fonts = LocalFonts.current
    val frame = print.frame; val shots = print.shots; val n = e.poses.size.coerceAtMost(shots)
    val ratio = s.capture.shape(landscape).ratio; val side = if (frame == PrintFrame.MEMORY) 32f else 40f
    val w = if (ratio > 1f) side * ratio else side; val h = if (ratio > 1f) side else side / ratio
    // Deux poses fondues en une seule image n'ont pas de feuille : elles se comptent côte à côte.
    val l = if (frame.ghost) PrintLayout.of(PrintFrame.HALF, w, h) else print.layout(w, h)
    // Une carte garde ses mesures : on la réduit à la place d'une petite feuille.
    val k = if (print.card == null) 1f else minOf(128f / l.height, 104f / l.width)
    val art = seasonArt(model, print.card?.art?.get(""), 512); val above = print.card?.above != false
    val label = stringResource(Res.string.booth_progress, n, shots)
    Column(modifier) {
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
            Box(Modifier.size((l.width * k).dp, (l.height * k).dp).shadow(6.dp, RoundedCornerShape(2.dp)).background(Color(l.paper)).semantics { contentDescription = label }) {
                if (!above) CardArt(art)
                l.cells.forEachIndexed { at, c ->
                    // Un emplacement de plus que de poses reprend les premières.
                    val i = at % shots; val uri = e.poses.getOrNull(i)
                    val image by produceState<ImageBitmap?>(null, uri) { value = uri?.let { model.platform.thumbnail(it) } }
                    Box(Modifier.offset((c.x * k).dp, (c.y * k).dp).size((c.w * k).dp, (c.h * k).dp).clip(RoundedCornerShape((c.r * k).dp)).background(Color(0xFF26231F)).then(if (i == n) Modifier.border(2.dp, Color(0xFFF0A81C), RoundedCornerShape((c.r * k).dp)) else Modifier), Alignment.Center) {
                        image?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                            ?: BasicText("${i + 1}", style = fonts.value.copy(color = if (i == n) Color(0xFFF0A81C) else Color(0xFF8A857C), fontSize = if (side < 40f || k < 1f) 14.sp else 17.sp))
                    }
                }
                if (above) CardArt(art)
            }
            // Une pose ratée se refait sans recommencer les autres.
            if (n > 0) {
                val undo = stringResource(Res.string.booth_undo)
                Box(Modifier.size(48.dp).clickable(enabled = !e.recording.isBusy, role = Role.Button) { model.click(); model.camera.dropPose() }.semantics { contentDescription = undo }, Alignment.Center) {
                    Box(Modifier.size(34.dp).background(Color.Black.copy(alpha = .55f), CircleShape), Alignment.Center) { GlyphIcon(Glyph.TRASH, Color.White, size = 19.dp) }
                }
            }
        }
        // Sans ce pas de côté, il n'y aurait aucun relief.
        if (frame == PrintFrame.STEREO && n == 1) BasicText(
            stringResource(Res.string.stereo_step), Modifier.padding(top = 8.dp).widthIn(max = 210.dp).background(Color.Black.copy(alpha = .6f), RoundedCornerShape(5.dp)).padding(horizontal = 9.dp, vertical = 6.dp),
            style = fonts.body.copy(color = Color.White, fontSize = 14.sp),
        )
    }
}

@Composable
private fun LevelView(model: AppModel, modifier: Modifier) {
    val roll by model.platform.roll.collectAsState(null)
    val r = roll ?: return
    Box(modifier.drawBehind {
        val straight = abs(r) < .8f
        val color = if (straight) Color(0xFFF0A81C) else Color.White.copy(alpha = .85f)
        val l = size.minDimension * .2f; val g = l * .3f
        rotate(-r) {
            drawLine(color, center - Offset(l, 0f), center - Offset(g, 0f), 2.dp.toPx()); drawLine(color, center + Offset(g, 0f), center + Offset(l, 0f), 2.dp.toPx())
        }
    })
}

/** Informations de prise de vue. Dessinées par l'interface : jamais présentes dans le fichier. */
@Composable
private fun BoxScope.Hud(model: AppModel, s: AppSettings, e: EngineState, quiet: Boolean, landscape: Boolean) {
    val fonts = LocalFonts.current
    val rec = e.recording as? RecordingState.Active
    val photo = e.active.mode == CaptureMode.PHOTO
    // Un affichage de caméscope montre déjà le compteur et la batterie.
    val replaced = e.status == EngineStatus.RUNNING && s.overlay.indicators != Indicators.OFF && s.overlay.on(model.content.profile(s.profileId)).style != DisplayStyle.CINE
    Box(
        Modifier.fillMaxWidth().align(Alignment.TopCenter)
            .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = .42f), Color.Transparent)))
            .windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Top + WindowInsetsSides.Start)).padding(horizontal = 22.dp, vertical = 11.dp),
    ) {
        if (!quiet && e.status == EngineStatus.RUNNING) Row(Modifier.align(Alignment.CenterStart), Arrangement.spacedBy(12.dp)) {
            if (photo) e.still?.takeIf { !replaced }?.let { BasicText("${it.megapixels} MP", style = fonts.hud) }
            else if (!replaced) { BasicText(e.active.resolution.label, style = fonts.hud); BasicText("${e.active.fps}p", style = fonts.hud) }
            if (!s.audio && !photo) GlyphIcon(Glyph.MIC_OFF, Color(0xFFF0A81C), size = 19.dp)
        }
        if (!replaced && !photo) Row(Modifier.align(Alignment.Center), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            if (rec?.paused == true) GlyphIcon(Glyph.PAUSE, Color(0xFFF0A81C), size = 17.dp)
            else if (rec != null) {
                val blink = if (LocalMotion.current) { val t = rememberInfiniteTransition(label = "rec"); t.animateFloat(1f, .25f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "rec").value } else 1f
                Box(Modifier.size(11.dp).alpha(blink).background(Color(0xFFE5191C), CircleShape))
            }
            BasicText(formatTimecode(rec?.elapsedMs ?: 0), style = fonts.hud.copy(fontSize = 19.sp))
        }
        // Jamais de batterie ici : le téléphone l'affiche déjà. La touche du flash garde sa place, grisée quand il ne peut pas servir.
        val manual by model.manual.collectAsState()
        // L'affichage de caméscope occupe les coins : le milieu, lui, est libre.
        Row(Modifier.align(if (replaced) Alignment.Center else Alignment.CenterEnd), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            if (e.status == EngineStatus.RUNNING) LightKey(model, s, photo, e.capabilities.flash && !(photo && manual.manualExposure))
        }
        if (e.focusLocked) BasicText(stringResource(Res.string.ae_af_lock), Modifier.align(Alignment.BottomCenter).offset(y = 24.dp).background(Color(0xFFF0A81C), RoundedCornerShape(3.dp)).clickable { model.camera.clearFocusLock() }.padding(horizontal = 7.dp, vertical = 2.dp),
            style = fonts.label.copy(color = Color.Black, fontSize = 12.sp))
    }
}

/** Éclair barré, éclair et « A », éclair plein. La zone à toucher dépasse le dessin, sans grossir le bandeau. */
@Composable
private fun LightKey(model: AppModel, s: AppSettings, photo: Boolean, usable: Boolean) {
    val lamp by model.lamp.collectAsState()
    val mode = if (!usable) FlashMode.OFF else if (photo) s.flash else if (lamp) FlashMode.ON else FlashMode.OFF
    val label = stringResource(when (mode) {
        FlashMode.OFF -> if (photo) Res.string.flash_off else Res.string.lamp_off
        FlashMode.AUTO -> Res.string.flash_auto
        FlashMode.ON -> if (photo) Res.string.flash_on else Res.string.lamp_on
    })
    Box(Modifier.size(30.dp, 22.dp), Alignment.Center) {
        Box(Modifier.requiredSize(54.dp, 48.dp).semantics { contentDescription = label; role = Role.Button }.pointerInput(Unit) { detectTapGestures { model.nextLight() } })
        val color = if (mode == FlashMode.OFF) Color.White else Color(0xFFF0A81C)
        GlyphIcon(when (mode) { FlashMode.OFF -> Glyph.FLASH_OFF; FlashMode.AUTO -> Glyph.FLASH_AUTO; FlashMode.ON -> Glyph.FLASH }, color.copy(alpha = if (usable) 1f else .4f), size = 24.dp)
    }
}

@Composable
fun NoticeBar(model: AppModel, modifier: Modifier, /** Faux là où l'avancement s'affiche déjà. */ progress: Boolean = true) {
    val notice by model.notice.collectAsState()
    val export by model.platform.exporter.state.collectAsState()
    val fonts = LocalFonts.current; val skin = LocalSkin.current
    LaunchedEffect(notice?.first) { notice?.let { delay(3200); model.dismissNotice(it.first) } }
    val running = export as? com.iroluma.core.data.ExportState.Running
    val referral by model.platform.referral.state.collectAsState()
    val text = notice?.second?.let { if (it == Notice.GUEST_TAKE) stringResource(it.text, "${referral.takes}", "${com.iroluma.core.data.GUEST_TAKES}") else stringResource(it.text) } ?: running?.takeIf { progress }?.let { stringResource(Res.string.developing) + " ${(it.progress * 100).roundToInt()} %" } ?: return
    Box(modifier.padding(horizontal = 28.dp).background(skin.panel.copy(alpha = .93f), RoundedCornerShape(7.dp)).border(1.dp, skin.cellEdge, RoundedCornerShape(7.dp)).padding(horizontal = 15.dp, vertical = 9.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
        BasicText(text, style = fonts.label.copy(color = skin.text, textAlign = TextAlign.Center))
    }
}

private val Notice.text get() = when (this) {
    Notice.UNSUPPORTED -> Res.string.unsupported
    Notice.SAVED -> Res.string.saved
    Notice.UNLOCKED -> Res.string.un_done
    Notice.TRIAL_ON -> Res.string.trial_on
    Notice.UNLOCK_USED -> Res.string.un_used
    Notice.UNLOCK_UNKNOWN -> Res.string.un_unknown
    Notice.UNLOCK_OFFLINE -> Res.string.un_offline
    Notice.INVITED -> Res.string.rf_joined
    Notice.GUEST_TAKE -> Res.string.rf_progress
    Notice.GIFT -> Res.string.rf_gift
    Notice.FRIEND -> Res.string.rf_friend
    Notice.TIER_REACHED -> Res.string.rf_reached
    Notice.BE_SPONSOR -> Res.string.rf_be_sponsor
    Notice.SPONSOR_MOVED -> Res.string.rf_moved
    Notice.UP_TO_DATE -> Res.string.up_latest
    Notice.NO_SPACE -> Res.string.err_space
    Notice.INTERRUPTED -> Res.string.err_interrupted
    Notice.TOO_SHORT -> Res.string.err_short
    Notice.FAILED -> Res.string.err_record
    Notice.EXPORT_FAILED -> Res.string.err_export
    Notice.PUBLISH_FAILED -> Res.string.err_publish
    Notice.LUT_ERROR -> Res.string.err_lut
    Notice.IMPORT_ERROR -> Res.string.err_import
    Notice.HEAT -> Res.string.warn_heat
    Notice.PHOTO_ONLY -> Res.string.photo_only
    Notice.FILM_ENDED -> Res.string.film_ended
    Notice.SWITCH_REFUSED -> Res.string.switch_refused
    Notice.WIDE_REFUSED -> Res.string.wide_refused
    Notice.AUDIO_LOST -> Res.string.warn_audio
    Notice.MIC_DENIED -> Res.string.mic_denied
    Notice.RECIPE_UNREADABLE -> Res.string.recipe_unreadable
    Notice.RECIPE_NEWER -> Res.string.recipe_newer
    Notice.IMAGE_SAVED -> Res.string.image_saved
    Notice.CACHE_CLEARED -> Res.string.cache_done
    Notice.CACHE_IN_USE -> Res.string.cache_partly
    Notice.BODIES_FULL -> Res.string.body_full
    Notice.OVERLAYS_FULL -> Res.string.tpl_full
    Notice.RECIPE_SAVED -> Res.string.recipe_saved
    Notice.FLASH_OFF -> Res.string.flash_off
    Notice.FLASH_AUTO -> Res.string.flash_auto
    Notice.FLASH_ON -> Res.string.flash_on
    Notice.LAMP_OFF -> Res.string.lamp_off
    Notice.FLASH_MANUAL -> Res.string.flash_manual
    Notice.LAMP_ON -> Res.string.lamp_on
    Notice.LOCKED -> Res.string.locked_recording
    Notice.DELETE_FAILED -> Res.string.g_delete_failed
    Notice.ORIGINALS_DELETED -> Res.string.org_done
}

/** Mesures réelles du moteur, disponibles en construction de développement. */
@Composable
private fun DiagnosticsView(model: AppModel, modifier: Modifier) {
    val d by model.camera.diagnostics.collectAsState()
    fun f(v: Float) = "${(v * 10).roundToInt() / 10f}"
    BasicText(
        "preview ${f(d.previewFps)} fps\ninput ${f(d.inputFps)} fps\nrecord ${f(d.recordFps)} fps\nrender ${f(d.renderMs)} ms\ndropped ${d.droppedFrames}\n${d.resolution}\nthermal ${d.thermal}\nmem ${d.memoryMb} MB",
        modifier.padding(8.dp).background(Color.Black.copy(alpha = .6f)).padding(8.dp), style = LocalFonts.current.label.copy(color = Color(0xFF9FE8A0), fontSize = 12.sp),
    )
}
