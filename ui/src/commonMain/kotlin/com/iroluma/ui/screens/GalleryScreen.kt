package com.iroluma.ui.screens

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iroluma.core.data.*
import com.iroluma.core.render.Framing
import com.iroluma.core.render.PhotoZoom
import com.iroluma.ui.design.*
import com.iroluma.ui.parts.*
import com.iroluma.ui.res.*
import com.iroluma.ui.state.AppModel
import com.iroluma.ui.state.Screen
import com.iroluma.ui.state.ShareTarget
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

private val filmBase = Color(0xFF17100B)
private val edgeInk = Color(0xFFE79A2E)

/** Planche contact : bandes de film perforées, numéros de vue exposés dans la marge. */
@Composable
fun GalleryScreen(model: AppModel) {
    val library by model.library.collectAsState()
    var favorites by remember { mutableStateOf(false) }
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    val shown = if (favorites) library.filter { it.favorite } else library
    Page(model, stringResource(Res.string.gallery_title), trailing = {
        PhysicalKey({ model.click(); favorites = !favorites }, stringResource(if (favorites) Res.string.g_all else Res.string.g_favorites), size = 40.dp) { GlyphIcon(if (favorites) Glyph.STAR_ON else Glyph.STAR, skin.buttonInk, size = 22.dp) }
        PhysicalKey({ model.click(); model.gallery.importVideo() }, stringResource(Res.string.g_import), size = 40.dp) { GlyphIcon(Glyph.IMPORT, skin.buttonInk, size = 22.dp) }
    }) {
        DevelopBand(model)
        Box(Modifier.fillMaxSize().background(Color(0xFFE9E6DF))) {
            if (shown.isEmpty()) BasicText(stringResource(Res.string.g_empty), Modifier.align(Alignment.Center).padding(44.dp), style = fonts.body.copy(color = Color(0xFF3A3630), textAlign = TextAlign.Center))
            BoxWithConstraints {
                val columns = if (maxWidth > 700.dp) 5 else 3
                val rows = shown.chunked(columns)
                LazyColumn(contentPadding = PaddingValues(top = 18.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    itemsIndexed(rows) { r, row -> Strip(model, row, r * columns, shown.size, columns) }
                }
            }
            NoticeBar(model, Modifier.align(Alignment.BottomCenter).padding(bottom = 30.dp).navigationBarsPadding(), progress = false)
        }
    }
}

/** Développements en cours ou arrêtés. Rien ne s'affiche quand tout est rangé. */
@Composable
private fun DevelopBand(model: AppModel) {
    val jobs by model.developments.jobs.collectAsState(); val export by model.platform.exporter.state.collectAsState()
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    val running = export as? ExportState.Running; val stopped = jobs.count { it.stopped }
    if (running == null && stopped == 0) return
    Column(Modifier.fillMaxWidth().background(skin.panel).padding(horizontal = 14.dp, vertical = 8.dp), Arrangement.spacedBy(6.dp)) {
        if (running != null) Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                BasicText(stringResource(Res.string.dev_running, "${(running.progress * 100).roundToInt()} %"), style = fonts.body.copy(color = skin.text))
                val waiting = jobs.count { !it.stopped && it.id != running.jobId }
                if (waiting > 0) BasicText(stringResource(Res.string.dev_waiting, "$waiting"), style = fonts.label.copy(color = skin.textMuted))
            }
            MetalButton(stringResource(Res.string.cancel)) { model.click(); model.developments.cancelDevelopment() }
        }
        if (stopped > 0) {
            BasicText(stringResource(Res.string.dev_stopped, "$stopped"), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = fonts.body.copy(color = skin.text))
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                MetalButton(stringResource(Res.string.dev_drop), Modifier.weight(1f)) { model.developments.dropStoppedJobs() }
                MetalButton(stringResource(Res.string.dev_resume), Modifier.weight(1f)) { model.developments.resumeJobs() }
            }
        }
    }
}

@Composable
private fun Strip(model: AppModel, row: List<MediaEntry>, first: Int, total: Int, columns: Int) {
    val fonts = LocalFonts.current
    val ink = fonts.label.copy(color = edgeInk, fontSize = 11.sp, letterSpacing = 1.sp)
    Column(Modifier.fillMaxWidth().background(filmBase).drawBehind {
        val w = 6.5.dp.toPx(); val h = 8.dp.toPx(); val step = 13.5.dp.toPx(); val m = 4.dp.toPx()
        var x = step * .3f
        while (x < size.width) {
            drawRoundRect(Color(0xFFE9E6DF), Offset(x, m), Size(w, h), CornerRadius(1.6.dp.toPx())); drawRoundRect(Color(0xFFE9E6DF), Offset(x, size.height - m - h), Size(w, h), CornerRadius(1.6.dp.toPx())); x += step
        }
    }.padding(vertical = 14.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), Arrangement.SpaceBetween) { BasicText("IROLUMA", style = ink); BasicText("▸ ${total - first}", style = ink) }
        Row(Modifier.padding(horizontal = 5.dp, vertical = 2.dp), Arrangement.spacedBy(5.dp)) {
            row.forEach { m -> Frame(model, m, Modifier.weight(1f)) }
            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
        }
        Row(Modifier.padding(horizontal = 5.dp), Arrangement.spacedBy(5.dp)) {
            row.forEachIndexed { i, m -> BasicText("${total - first - i}" + if (m.photo) "" else "  ${formatDuration(m.durationMs)}", Modifier.weight(1f).padding(start = 6.dp), style = ink, maxLines = 1) }
            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun Frame(model: AppModel, m: MediaEntry, modifier: Modifier) {
    val image by produceState<ImageBitmap?>(null, m.uri) { value = model.platform.thumbnail(m.uri) }
    val film = m.profileId?.let { model.content.profile(it).fullName } ?: stringResource(Res.string.kind_imported)
    val label = "$film, ${model.platform.formatDate(m.createdAt)}" + if (m.photo) ", " + stringResource(Res.string.mode_photo) else ", ${formatDuration(m.durationMs)}"
    Box(modifier.aspectRatio(1f).clip(RoundedCornerShape(3.dp)).background(Color(0xFF070504)).clickable(role = Role.Button) { model.tick(); model.open(Screen.Player(m.id)) }.semantics { contentDescription = label }) {
        image?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        if (m.favorite) GlyphIcon(Glyph.STAR_ON, Color(0xFFF0A81C), Modifier.align(Alignment.TopEnd).padding(5.dp), size = 17.dp)
        if (m.kind == MediaKind.ORIGINAL) GlyphIcon(Glyph.DEVELOP, Color.White, Modifier.align(Alignment.BottomEnd).padding(5.dp), size = 17.dp)
    }
}

@Composable
fun PlayerScreen(model: AppModel, id: String) {
    val library by model.library.collectAsState()
    val m = library.firstOrNull { it.id == id } ?: return Box(Modifier.fillMaxSize().background(Color.Black)).also { LaunchedEffect(id) { model.back() } }
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    val player = remember(id) { if (m.photo) null else model.platform.player(m.uri) }
    DisposableEffect(player) { player?.play(); onDispose { player?.release() } }
    var info by remember { mutableStateOf(false) }
    val targets by model.sharing.targets.collectAsState()
    // Un réseau ne s'ouvre pas de lui-même une fois l'écran quitté.
    DisposableEffect(Unit) { onDispose { model.sharing.closeShare() } }
    var confirm by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize()) {
        Page(model, model.platform.formatDate(m.createdAt)) {
            Box(Modifier.weight(1f).fillMaxWidth().background(Color.Black)) {
                if (player != null) VideoFrame(model, player, m, null) else PhotoFrame(model, m)
                if (info) InfoCard(model, m, Modifier.align(Alignment.BottomCenter))
                else if (targets.isNotEmpty()) PublishCard(model, m, targets, Modifier.align(Alignment.BottomCenter))
                NoticeBar(model, Modifier.align(Alignment.TopCenter).padding(top = 14.dp))
            }
            Column(Modifier.metalPlate(skin, 0.dp).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)).padding(horizontal = 6.dp, vertical = 6.dp)) {
                if (player != null) Transport(model, player, skin.engraving)
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), Arrangement.SpaceEvenly) {
                    @Composable fun key(g: Glyph, l: String, a: () -> Unit) = PhysicalKey({ model.click(); a() }, l, size = 46.dp) { GlyphIcon(g, skin.buttonInk, size = 25.dp) }
                    key(if (m.favorite) Glyph.STAR_ON else Glyph.STAR, stringResource(Res.string.favorite)) { model.gallery.toggleMediaFavorite(id) }
                    if (player != null) key(Glyph.DEVELOP, stringResource(Res.string.develop_title)) { player.pause(); model.open(Screen.Develop(id)) }
                    key(Glyph.SHARE, stringResource(Res.string.g_share)) { player?.pause(); info = false; model.sharing.toggleShare(m) }
                    key(Glyph.INFO, stringResource(Res.string.g_info)) { model.sharing.closeShare(); info = !info }
                    key(Glyph.TRASH, stringResource(Res.string.delete)) { player?.pause(); confirm = true }
                }
            }
        }
        if (confirm) Confirm(
            stringResource(if (m.kind == MediaKind.IMPORTED) Res.string.g_remove_confirm else Res.string.g_delete_confirm), stringResource(Res.string.delete), { confirm = false },
        ) { model.gallery.deleteMedia(id) }
    }
}

/** Photo de la planche : deux doigts pour l'agrandir, un pour s'y déplacer, double appui pour s'approcher ou revenir. */
@Composable
private fun PhotoFrame(model: AppModel, m: MediaEntry) {
    val image by produceState<ImageBitmap?>(null, m.uri) { value = model.platform.photo(m.uri) }
    var zoom by remember(m.uri) { mutableStateOf(PhotoZoom()) }
    // Une image plus fine n'occupe la mémoire que si l'on s'approche.
    val near = zoom.scale > 1.5f; var approached by remember(m.uri) { mutableStateOf(false) }
    LaunchedEffect(near) { if (near) approached = true }
    val fine by produceState<ImageBitmap?>(null, m.uri, approached) { if (approached) value = model.platform.photo(m.uri, FINE_SIDE) }
    val label = stringResource(Res.string.mode_photo); val motion = LocalMotion.current; val scope = rememberCoroutineScope()
    var glide by remember { mutableStateOf<Job?>(null) }
    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds()) {
        val vw = constraints.maxWidth.toFloat(); val vh = constraints.maxHeight.toFloat()
        val (w, h) = Framing.fit(vw, vh, m.width.toFloat() / m.height.coerceAtLeast(1))
        fun held(z: PhotoZoom) = z.within(w, h, vw, vh)
        Box(Modifier.fillMaxSize()
            .pointerInput(m.uri, vw, vh) { detectTransformGestures { c, pan, k, _ -> glide?.cancel(); zoom = held(zoom.by(k, c.x - vw / 2, c.y - vh / 2, pan.x, pan.y)) } }
            .pointerInput(m.uri, vw, vh) {
                detectTapGestures(onDoubleTap = { p ->
                    val from = zoom; val to = held(from.toggled(p.x - vw / 2, p.y - vh / 2)); glide?.cancel()
                    if (!motion) zoom = to else glide = scope.launch { animate(0f, 1f, animationSpec = tween(220)) { f, _ -> zoom = held(from.towards(to, f)) } }
                })
            }) {
            // L'écran peut avoir tourné depuis le dernier geste : le cadre se vérifie à chaque dessin.
            (fine ?: image)?.let { Image(it, label, Modifier.fillMaxSize().graphicsLayer { val z = held(zoom); scaleX = z.scale; scaleY = z.scale; translationX = z.x; translationY = z.y }, contentScale = ContentScale.Fit) }
        }
    }
}

private const val FINE_SIDE = 4096

@Composable
fun BoxScope.VideoFrame(model: AppModel, player: PlayerController, m: MediaEntry, cropRatio: Float?) {
    BoxWithConstraints(Modifier.fillMaxSize(), Alignment.Center) {
        val ratio = m.width.toFloat() / m.height.coerceAtLeast(1)
        val (w, h) = Framing.fit(maxWidth.value, maxHeight.value, ratio)
        Box(Modifier.size(w.dp, h.dp)) {
            model.platform.VideoSurface(player, Modifier.fillMaxSize())
            // Hors cadre assombri : exactement la zone que l'export retirera.
            if (cropRatio != null) Box(Modifier.fillMaxSize().drawBehind {
                val shade = Color.Black.copy(alpha = .72f)
                val (cw, ch) = Framing.fit(size.width, size.height, cropRatio)
                val x = (size.width - cw) / 2; val y = (size.height - ch) / 2
                if (x > .5f) { drawRect(shade, Offset.Zero, Size(x, size.height)); drawRect(shade, Offset(size.width - x, 0f), Size(x, size.height)) }
                if (y > .5f) { drawRect(shade, Offset.Zero, Size(size.width, y)); drawRect(shade, Offset(0f, size.height - y), Size(size.width, y)) }
            })
        }
    }
}

@Composable
fun Transport(model: AppModel, player: PlayerController, ink: Color) {
    val st by player.state.collectAsState()
    val fonts = LocalFonts.current; val skin = LocalSkin.current
    val steps = 101
    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        PhysicalKey({ model.click(); if (st.playing) player.pause() else player.play() }, stringResource(if (st.playing) Res.string.e_pause else Res.string.e_play), size = 40.dp) { GlyphIcon(if (st.playing) Glyph.PAUSE else Glyph.PLAY, skin.buttonInk, size = 22.dp) }
        val i = if (st.durationMs > 0) (st.positionMs * (steps - 1) / st.durationMs).toInt().coerceIn(0, steps - 1) else 0
        DialRuler(steps, i, stringResource(Res.string.i_duration), formatDuration(st.positionMs), { player.seekTo(st.durationMs * it / (steps - 1)) }, Modifier.weight(1f))
        BasicText("${formatDuration(st.positionMs)} / ${formatDuration(st.durationMs)}", Modifier.padding(end = 6.dp), style = fonts.label.copy(color = ink, fontFeatureSettings = "tnum"))
    }
}

@Composable
private fun InfoCard(model: AppModel, m: MediaEntry, modifier: Modifier) {
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    val kind = stringResource(when (m.kind) { MediaKind.DEVELOPED -> Res.string.kind_developed; MediaKind.ORIGINAL -> Res.string.kind_original; MediaKind.IMPORTED -> Res.string.kind_imported })
    val rows = buildList {
        add(stringResource(Res.string.i_date) to model.platform.formatDate(m.createdAt)); add(stringResource(Res.string.i_kind) to kind)
        m.profileId?.let { add(stringResource(Res.string.i_film) to model.content.profile(it).fullName + (m.adjustments?.let { a -> "  ${(a.intensity * 100).roundToInt()} %" } ?: "")) }
        m.frameId?.let { add(stringResource(Res.string.frames_title) to model.content.profile(it).fullName) }
        if (!m.photo) add(stringResource(Res.string.i_duration) to formatDuration(m.durationMs))
        m.original?.let { add(stringResource(Res.string.kind_original) to formatBytes(m.originalBytes)) }
        add(stringResource(Res.string.i_dimensions) to "${m.width} × ${m.height}"); add(stringResource(Res.string.i_size) to formatBytes(m.sizeBytes))
    }
    Column(modifier.fillMaxWidth().padding(12.dp).cell(skin).padding(16.dp), Arrangement.spacedBy(8.dp)) {
        rows.forEach { (k, v) -> Row { BasicText(k, Modifier.weight(.4f), style = fonts.label.copy(color = skin.textMuted)); BasicText(v, Modifier.weight(.6f), style = fonts.label.copy(color = skin.text)) } }
        MetalButton(stringResource(Res.string.bk_send_one), Modifier.fillMaxWidth()) { model.backups.sendProject(m.id) }
    }
}

/** Publier : un geste par réseau, et la signature IROLUMA assurée si l'image ne la porte pas encore. */
@Composable
private fun PublishCard(model: AppModel, m: MediaEntry, targets: List<ShareTarget>, modifier: Modifier) {
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    val s = model.settings.collectAsState().value ?: return
    val premium by model.premium.collectAsState(); val progress by model.sharing.preparing.collectAsState()
    // Le choix d'une publication ne change pas le réglage de l'appareil.
    var sign by remember(m.id, s.watermark) { mutableStateOf(s.watermark) }
    // Téléphone couché, la hauteur manque : les trois touches tiennent sur une ligne.
    BoxWithConstraints(modifier.fillMaxWidth().padding(12.dp)) { val wide = maxWidth > 560.dp; Column(Modifier.fillMaxWidth().cell(skin).verticalScroll(rememberScrollState()).padding(vertical = 14.dp), Arrangement.spacedBy(10.dp)) {
        val p = progress
        if (p != null) {
            BasicText(stringResource(Res.string.pub_preparing, "${(p * 100).roundToInt()} %"), Modifier.fillMaxWidth().padding(16.dp).semantics { liveRegion = LiveRegionMode.Polite }, style = fonts.body.copy(color = skin.text, textAlign = TextAlign.Center))
            MetalButton(stringResource(Res.string.cancel), Modifier.fillMaxWidth().padding(horizontal = 16.dp)) { model.click(); model.sharing.cancelPublish() }
            return@Column
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), Arrangement.spacedBy(10.dp)) {
            for (t in targets) MetalButton(t.label, Modifier.weight(1f)) { model.sharing.publish(m, t, sign) }
            if (wide) OtherApp(model, m, Modifier.weight(1.4f))
        }
        if (m.signable) {
            if (m.isSigned) BasicText(stringResource(Res.string.pub_signed), Modifier.fillMaxWidth().padding(horizontal = 16.dp), style = fonts.label.copy(color = skin.textMuted, textAlign = TextAlign.Center))
            else Switch(model, stringResource(Res.string.pub_sign), sign, locked = !premium.premium) { on -> if (on || model.requirePremium()) sign = on }
        }
        if (!wide) OtherApp(model, m, Modifier.fillMaxWidth().padding(horizontal = 16.dp))
    } }
}

@Composable
private fun OtherApp(model: AppModel, m: MediaEntry, modifier: Modifier) = MetalButton(stringResource(Res.string.pub_other), modifier) { model.click(); model.platform.share(m.uri) }
