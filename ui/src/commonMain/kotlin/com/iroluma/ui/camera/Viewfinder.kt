package com.iroluma.ui.camera

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import com.iroluma.core.camera.*
import com.iroluma.core.data.AppSettings
import com.iroluma.core.look.DisplayStyle
import com.iroluma.core.look.Finder
import com.iroluma.core.look.Indicators
import com.iroluma.core.look.Osd
import com.iroluma.core.look.OsdState
import com.iroluma.core.look.PrintFrame
import com.iroluma.core.model.CaptureMode
import com.iroluma.core.render.Framing
import com.iroluma.ui.design.*
import com.iroluma.ui.parts.NoticeBar
import com.iroluma.ui.parts.seasonArt
import com.iroluma.ui.res.*
import com.iroluma.ui.state.AppModel
import com.iroluma.ui.state.Permission
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import org.jetbrains.compose.resources.stringResource

// ---------------------------------------------------------------- Viseur

/** Le bord blanc d'une photo instantanée se glisse comme l'image : une pellicule par geste. */
private fun Modifier.paperSwipe(model: AppModel) = pointerInput(model) {
    var total = 0f; var done = false
    detectHorizontalDragGestures(onDragStart = { total = 0f; done = false }) { change, dx ->
        change.consume(); total += dx
        if (!done && abs(total) > size.width * .18f) { done = true; if (!model.engine.value.recording.isBusy) model.films.stepFilm(if (total < 0) 1 else -1) }
    }
}

@Composable
internal fun ViewfinderArea(model: AppModel, chosen: AppSettings, e: EngineState, quiet: Boolean, landscape: Boolean) {
    val content by model.contents.collectAsState()
    val s = model.shooting.framed(chosen); val print = content.profile(s.profileId).print(s.capture.format); val frame = print?.frame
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
            e.status == EngineStatus.ERROR -> Message(stringResource(Res.string.camera_error), null, stringResource(Res.string.retry)) { model.camera.configure(model.shooting.captureConfig(s)) }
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
                            if (mode == 1 && !film && abs(total.x) > size.width * .18f) { film = true; if (!state.recording.isBusy) model.films.stepFilm(if (total.x < 0) 1 else -1) }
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
    val distances = photo && e.status == EngineStatus.RUNNING && model.settings.collectAsState().value?.let(model.shooting::showsDistance) == true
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

/** Où placer le visage d'une photo d'identité. Repère d'interface : jamais dans le fichier. */
@Composable
private fun FaceGuide() = Spacer(Modifier.fillMaxSize().drawBehind {
    val h = size.minDimension * .74f; val w = h * .74f; val at = Offset((size.width - w) / 2, size.height * .46f - h / 2)
    for ((c, t) in listOf(Color.Black.copy(alpha = .28f) to 3.4f, Color.White.copy(alpha = .75f) to 1.6f))
        drawOval(c, at, Size(w, h), style = Stroke(t.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(9.dp.toPx(), 6.dp.toPx()))))
})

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
