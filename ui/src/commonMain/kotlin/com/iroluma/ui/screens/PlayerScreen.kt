package com.iroluma.ui.screens

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iroluma.core.data.*
import com.iroluma.core.look.ResolvedLook
import com.iroluma.core.render.Framing
import com.iroluma.core.render.PhotoZoom
import com.iroluma.ui.design.*
import com.iroluma.ui.parts.*
import com.iroluma.ui.res.*
import com.iroluma.ui.state.AppModel
import com.iroluma.ui.state.Screen
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/** Lecture : une prise à l'écran, les autres d'un glissement du doigt, dans l'ordre de la planche. */
@Composable
fun PlayerScreen(model: AppModel, id: String) {
    val library by model.library.collectAsState()
    // Ordre figé à l'ouverture : un favori retiré ou un développement fini ne déplace rien sous le doigt.
    var order by remember { mutableStateOf(model.gallery.order(id)) }
    if (id !in order && library.any { it.id == id }) order = model.gallery.order(id)
    val reel = remember(library, order) { library.associateBy { it.id }.let { all -> order.mapNotNull(all::get) } }
    if (reel.isEmpty()) return Box(Modifier.fillMaxSize().background(Color.Black)).also { LaunchedEffect(Unit) { model.gallery.closePlayer() } }
    key(order) { Reel(model, reel, reel.indexOfFirst { it.id == id }.coerceAtLeast(0)) }
}

@Composable
private fun Reel(model: AppModel, reel: List<MediaEntry>, start: Int) {
    val skin = LocalSkin.current
    val pager = rememberPagerState(start) { reel.size }
    val at = pager.currentPage.coerceAtMost(reel.lastIndex); val m = reel[at]; val id = m.id
    LaunchedEffect(id) { model.gallery.turnTo(id) }
    // Le lecteur ne s'ouvre qu'une fois la vidéo en place, pour ne pas freiner le glissement.
    val still = pager.settledPage == pager.currentPage
    val player = remember(id, still) { if (m.photo || !still) null else model.platform.player(m.uri) }
    DisposableEffect(player) { player?.play(); onDispose { player?.release() } }
    var info by remember { mutableStateOf(false) }
    // La liste des applications ne s'ouvre pas d'elle-même une fois l'image quittée.
    DisposableEffect(id) { onDispose { model.sharing.cancel() } }
    var confirm by remember(id) { mutableStateOf(false) }
    Box(Modifier.fillMaxSize()) {
        Page(model, model.platform.formatDate(m.createdAt)) {
            Box(Modifier.weight(1f).fillMaxWidth().background(Color.Black)) {
                HorizontalPager(pager, Modifier.fillMaxSize(), pageSpacing = 12.dp, key = { reel.getOrNull(it)?.id ?: it }) { page ->
                    val shown = reel.getOrNull(page) ?: return@HorizontalPager
                    if (shown.photo) PhotoFrame(model, shown) else Box(Modifier.fillMaxSize()) { Poster(model, shown); if (player != null && shown.id == id) VideoFrame(model, player, shown, null) }
                }
                if (info) InfoCard(model, m, Modifier.align(Alignment.BottomCenter))
                else PreparingCard(model, Modifier.align(Alignment.BottomCenter))
                NoticeBar(model, Modifier.align(Alignment.TopCenter).padding(top = 14.dp))
            }
            Column(Modifier.metalPlate(skin, 0.dp).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)).padding(horizontal = 6.dp, vertical = 6.dp)) {
                if (!m.photo) Transport(model, player ?: remember(id) { Waiting(m.durationMs) }, skin.engraving)
                val share: @Composable (Modifier) -> Unit = { at -> ActionKey(Glyph.SHARE, stringResource(Res.string.g_share), true, at) { model.click(); player?.pause(); info = false; model.sharing.share(m) } }
                // Partager d'abord : sur toute la largeur, ou au milieu des touches quand la hauteur manque.
                BoxWithConstraints { val wide = maxWidth > 560.dp; Column {
                if (!wide) share(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 6.dp))
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
                    @Composable fun key(g: Glyph, l: String, a: () -> Unit) = PhysicalKey({ model.click(); a() }, l, size = 46.dp) { GlyphIcon(g, skin.buttonInk, size = 25.dp) }
                    key(if (m.favorite) Glyph.STAR_ON else Glyph.STAR, stringResource(Res.string.favorite)) { model.gallery.toggleMediaFavorite(id) }
                    if (!m.photo) key(Glyph.DEVELOP, stringResource(Res.string.develop_title)) { player?.pause(); model.open(Screen.Develop(id)) }
                    if (wide) share(Modifier.width(260.dp))
                    key(Glyph.INFO, stringResource(Res.string.g_info)) { model.sharing.cancel(); info = !info }
                    key(Glyph.TRASH, stringResource(Res.string.delete)) { player?.pause(); confirm = true }
                }
                } }
            }
        }
        if (confirm) Confirm(
            stringResource(if (m.kind == MediaKind.IMPORTED) Res.string.g_remove_confirm else Res.string.g_delete_confirm), stringResource(Res.string.delete), { confirm = false },
        ) { model.gallery.deleteMedia(id, (reel.getOrNull(at + 1) ?: reel.getOrNull(at - 1))?.id) }
    }
}

/** Tient la place du lecteur le temps d'un glissement : la barre de lecture reste là et l'image ne saute pas. */
private class Waiting(durationMs: Long) : PlayerController {
    override val state = MutableStateFlow(PlayerState(durationMs = durationMs, playing = true))
    override fun play() = Unit
    override fun pause() = Unit
    override fun seekTo(ms: Long) = Unit
    override fun setLook(look: ResolvedLook?) = Unit
    override fun release() = Unit
}

/** Première image d'une vidéo, à sa place exacte, avant que le lecteur ne la couvre. */
@Composable
private fun Poster(model: AppModel, m: MediaEntry) {
    val image by produceState<ImageBitmap?>(null, m.uri) { value = model.platform.thumbnail(m.uri) }
    BoxWithConstraints(Modifier.fillMaxSize(), Alignment.Center) {
        val (w, h) = Framing.fit(maxWidth.value, maxHeight.value, m.width.toFloat() / m.height.coerceAtLeast(1))
        image?.let { Image(it, null, Modifier.size(w.dp, h.dp), contentScale = ContentScale.Crop) }
    }
}

/** Deux doigts agrandissent, un seul déplace une image agrandie. Image entière : le doigt est laissé au glissement vers la prise voisine. */
private suspend fun PointerInputScope.detectZoom(zoomed: () -> Boolean, move: (center: Offset, pan: Offset, factor: Float) -> Unit) = awaitEachGesture {
    var pan = Offset.Zero; var factor = 1f; var moving = false
    awaitFirstDown(requireUnconsumed = false)
    do {
        val e = awaitPointerEvent(); val fingers = e.changes.count { it.pressed }
        if (fingers > 1 || fingers == 1 && zoomed()) {
            val dp = e.calculatePan(); val k = e.calculateZoom()
            if (!moving) {
                pan += dp; factor *= k
                moving = pan.getDistance() > viewConfiguration.touchSlop || abs(1 - factor) * e.calculateCentroidSize(useCurrent = false) > viewConfiguration.touchSlop
            }
            if (moving) { if (dp != Offset.Zero || k != 1f) move(e.calculateCentroid(useCurrent = false), dp, k); e.changes.forEach { if (it.positionChanged()) it.consume() } }
        }
    } while (e.changes.any { it.pressed })
}

/** Photo de la planche : deux doigts pour l'agrandir, un pour s'y déplacer, double appui pour s'approcher ou revenir. */
@Composable
private fun PhotoFrame(model: AppModel, m: MediaEntry) {
    // La miniature, déjà en mémoire, évite un écran noir pendant la lecture du fichier.
    val image by produceState<ImageBitmap?>(null, m.uri) { value = model.platform.thumbnail(m.uri); model.platform.photo(m.uri)?.let { value = it } }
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
            .pointerInput(m.uri, vw, vh) { detectZoom({ zoom.zoomed }) { c, pan, k -> glide?.cancel(); zoom = held(zoom.by(k, c.x - vw / 2, c.y - vh / 2, pan.x, pan.y)) } }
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
