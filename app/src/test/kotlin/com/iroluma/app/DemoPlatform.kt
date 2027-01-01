package com.iroluma.app

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.iroluma.core.camera.*
import com.iroluma.core.data.*
import com.iroluma.core.look.FilmProfile
import com.iroluma.core.look.OsdClock
import com.iroluma.core.look.ResolvedLook
import com.iroluma.core.look.ShutterSound
import com.iroluma.core.model.*
import com.iroluma.core.render.PixelSize
import com.iroluma.ui.state.*
import java.io.File
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.*

/** Scène dessinée réservée aux tests visuels. Absente de l'application, elle ne peut pas remplacer la caméra. */
/** Pour les captures du site (tools/site_shots.sh) : une photo passée par les vrais shaders remplace la scène dessinée. */
var demoPhotos: java.io.File? = null
fun demoPhoto(name: String): ImageBitmap? = demoPhotos?.resolve("$name.png")?.takeIf { it.exists() }?.let { android.graphics.BitmapFactory.decodeFile(it.path).asImageBitmap() }

fun androidx.compose.ui.graphics.drawscope.DrawScope.demoScene(photo: ImageBitmap? = demoPhoto("soleil-200")) {
    if (photo != null) {
        val k = maxOf(size.width / photo.width, size.height / photo.height); val cw = (size.width / k).toInt(); val ch = (size.height / k).toInt()
        return drawImage(photo, androidx.compose.ui.unit.IntOffset((photo.width - cw) / 2, (photo.height - ch) / 2), androidx.compose.ui.unit.IntSize(cw, ch), dstSize = androidx.compose.ui.unit.IntSize(size.width.toInt(), size.height.toInt()), filterQuality = androidx.compose.ui.graphics.FilterQuality.High)
    }
    val w = size.width; val h = size.height
    drawRect(Brush.verticalGradient(listOf(Color(0xFF5F95C4), Color(0xFFBCD3DF), Color(0xFFF2DDBB)), 0f, h * .58f))
    drawCircle(Color(0xFFFFF3D6), w * .06f, Offset(w * .72f, h * .30f))
    val hills = Path().apply { moveTo(0f, h * .56f); cubicTo(w * .2f, h * .48f, w * .3f, h * .53f, w * .5f, h * .50f); cubicTo(w * .7f, h * .44f, w * .85f, h * .40f, w, h * .36f); lineTo(w, h * .6f); lineTo(0f, h * .6f); close() }
    drawPath(hills, Color(0xFF5E7A6A))
    drawRect(Brush.verticalGradient(listOf(Color(0xFF3F82A6), Color(0xFF14506F)), h * .57f, h * .85f), Offset(0f, h * .57f), Size(w, h * .28f))
    drawRect(Brush.verticalGradient(listOf(Color(0xFFC2A27A), Color(0xFF7D6043)), h * .8f, h), Offset(0f, h * .8f), Size(w, h * .2f))
    drawPath(Path().apply { moveTo(w * .3f, h * .66f); lineTo(w * .3f, h * .56f); lineTo(w * .345f, h * .65f); close() }, Color.White)
}

class DemoCamera(recording: Boolean = false) : CameraEngine {
    override val state = MutableStateFlow(
        EngineState(
            status = EngineStatus.RUNNING, zoom = 1f, active = CaptureConfig(fps = 24),
            recording = if (recording) RecordingState.Active(83_000, true) else RecordingState.Idle,
            capabilities = CameraCapabilities(
                lenses = listOf(LensOption("0", LensFacing.BACK, 25), LensOption("1", LensFacing.FRONT, 26)), zoomMin = .5f, zoomMax = 10f, evMin = -2f, evMax = 2f, evStep = .1f,
                frameRates = mapOf(VideoResolution.HD720 to listOf(24, 30, 60), VideoResolution.FHD1080 to listOf(24, 30)), isoRange = 50..3200, shutterRangeNs = 100_000L..100_000_000L,
                kelvin = true, whiteBalances = WhiteBalance.entries, manualFocus = true, stabilization = false, focusMetering = true, flash = true,
                photoSizes = listOf(PixelSize(2048, 1536), PixelSize(2560, 1920), PixelSize(3264, 2448), PixelSize(4000, 3000)),
            ),
        ),
    )
    override val events = MutableSharedFlow<EngineEvent>()
    override val diagnostics = MutableStateFlow(Diagnostics())
    /** Caméra à l'arrêt, comme derrière les réglages : elle ne change plus d'état. */
    var asleep = false
    override fun configure(config: CaptureConfig) { if (!asleep) state.update { it.copy(active = it.capabilities.clamp(config), still = it.capabilities.photoSize(config.photoMegapixels)?.let { p -> PixelSize(p.height, p.width) }.takeIf { config.mode == CaptureMode.PHOTO }) } }
    val look = MutableStateFlow<ResolvedLook?>(null)
    override fun setLook(look: ResolvedLook) { this.look.value = look }
    override fun setQuality(tier: QualityTier) = Unit
    override fun setManual(controls: ManualControls) = Unit
    var light = FlashMode.OFF to false
    override fun setLight(flash: FlashMode, lamp: Boolean) { light = flash to lamp }
    override fun setZoom(ratio: Float) { state.update { it.copy(zoom = ratio) } }
    override fun setExposure(ev: Float) { state.update { it.copy(ev = ev) } }
    override fun focusAt(x: Float, y: Float, lock: Boolean) = Unit
    override fun clearFocusLock() = Unit
    var searching = false
    override fun setScanning(on: Boolean) { searching = on }
    override fun setBypassPreview(bypass: Boolean) = Unit
    override val reading = MutableStateFlow(CameraReading(8_000_000, 1.8f, FocusState.SHARP, light = 0f, distance = com.iroluma.core.look.Distance.of(.7f, 10f, true)))
    var readings = false; var metering = false
    override fun setReading(on: Boolean, light: Boolean) { readings = on; metering = light }
    override fun startRecording(request: RecordingRequest) { state.update { it.copy(recording = RecordingState.Active(0, request.audio)) } }
    var photos = mutableListOf<PhotoRequest>()
    override fun takePhoto(request: PhotoRequest) { photos += request; if (request.print?.frame == com.iroluma.core.look.PrintFrame.SLIT) slit.value = .4f
        val shots = request.print?.shots ?: 1; if (shots > 1) state.update { it.copy(poses = if (it.poses.size == shots - 1) emptyList() else it.poses + "pose:${photos.size}") } }
    override val slit = MutableStateFlow<Float?>(null)
    override fun hurrySlit() { slit.value = null }
    override fun dropPose() { state.update { it.copy(poses = it.poses.dropLast(1)) } }
    private fun paused(on: Boolean) = state.update { s -> s.copy(recording = (s.recording as RecordingState.Active).copy(paused = on)) }
    override fun pauseRecording() = paused(true)
    override fun resumeRecording() = paused(false)
    override fun restore(zoom: Float, ev: Float) { state.update { it.copy(zoom = zoom, ev = ev) } }
    override fun stopRecording() { state.update { it.copy(recording = RecordingState.Idle) } }
}

val DEMO_SPONSOR = Sponsorship("K".repeat(27), "Ab3_-Ab3_-xy", guests = 3, pending = 1, tiers = listOf(ReferralTier(5, 1), ReferralTier(10, 6), ReferralTier(15, 12)), guestDays = 7)

/** Les modèles du site, tels que le serveur les envoie. */
val DEMO_GIFT by lazy { Gift.parse(File("../tools/cadre-testeur-exemple.json").readText())!! }
val DEMO_SEASONS by lazy { SeasonCatalog.parse(File("../tools/films-exemple.json").readText())!! }

class DemoPlatform(initial: AppSettings = AppSettings(), premiumOwned: Boolean = true, recording: Boolean = false, update: UpdateState = UpdateState.None) : AppPlatform {
    override val camera = DemoCamera(recording)
    override val settings = object : SettingsRepository {
        val flow = MutableStateFlow(initial)
        override val settings: Flow<AppSettings> = flow
        override suspend fun update(transform: (AppSettings) -> AppSettings) = flow.update(transform)
    }
    override val media = object : MediaRepository {
        val flow = MutableStateFlow(Library(entries = List(7) { i ->
            MediaEntry("m$i", "demo:$i", 1_760_000_000_000 + i * 86_400_000L, 12_000L + i * 7_000, 48_000_000, 1080, 1440, if (i == 2) MediaKind.ORIGINAL else MediaKind.DEVELOPED, listOf("soleil-200", "jade-400", "super-8")[i % 3], favorite = i == 4)
        } + MediaEntry("p1", "demo:p", 1_759_900_000_000, 0, 4_200_000, 3000, 4000, MediaKind.DEVELOPED, "soleil-200", photo = true)))
        override val library: Flow<Library> = flow
        override suspend fun add(entry: MediaEntry) = flow.update { it.copy(entries = it.entries + entry) }
        override suspend fun update(id: String, transform: (MediaEntry) -> MediaEntry) = flow.update { l -> l.copy(entries = l.entries.map { if (it.id == id) transform(it) else it }) }
        override suspend fun delete(id: String): Boolean { flow.update { l -> l.copy(entries = l.entries.filter { it.id != id }, jobs = l.jobs.filter { it.sourceId != id }) }; return true }
        override suspend fun prune() = Unit
        override suspend fun edit(transform: (Library) -> Library) = flow.update(transform)
        override suspend fun deleteOriginal(id: String): Boolean { update(id) { it.copy(original = null, originalBytes = 0) }; return true }
    }
    override val exporter = DemoExporter()
    override val vault = DemoVault()
    override val purchases = object : PurchaseManager {
        override val state = MutableStateFlow(PurchaseState(premium = premiumOwned))
        override val canToggle = true
        override fun refresh() = Unit
        override fun purchase(offerId: String) = Unit
        override fun restore() = Unit
    }
    override val updates = object : UpdateManager {
        override val supported = true
        override val state = MutableStateFlow(update)
        var checks = 0
        override fun check() { checks++ }
        override fun download() = Unit
        override fun install() = Unit
        override fun later() { state.value = UpdateState.None }
    }
    val unlockedUntil = MutableStateFlow<Long?>(null)
    var unlockAnswer = UnlockResult.OK
    override val unlock = object : UnlockManager {
        override val supported = true
        override val until get() = unlockedUntil
        override suspend fun redeem(token: String): UnlockResult { if (unlockAnswer == UnlockResult.OK) unlockedUntil.value = 1_790_000_000_000; return unlockAnswer }
        override fun refresh() = Unit
    }
    var referralAnswer = ReferralResult.OK
    val asked = mutableListOf<String>()
    var giftEnded = false
    override val referral = DemoReferral()
    inner class DemoReferral : ReferralManager {
        override val supported = true
        override val state = MutableStateFlow(ReferralState())
        override suspend fun start(): ReferralResult { asked += "start"; if (referralAnswer == ReferralResult.OK) state.value = state.value.copy(sponsor = DEMO_SPONSOR.copy(guests = 0, pending = 0)); return referralAnswer }
        override suspend fun sync(): ReferralResult { if (state.value.sponsor == null) return ReferralResult.OK; asked += "sync"; return referralAnswer }
        override suspend fun join(invite: String): ReferralResult { asked += "join:$invite"; if (referralAnswer == ReferralResult.OK) { state.value = state.value.copy(joined = true) }; return referralAnswer }
        override fun take() { if (state.value.guest && state.value.takes < GUEST_TAKES) state.value = state.value.copy(takes = state.value.takes + 1) }
        override suspend fun confirm(): ReferralResult {
            if (!state.value.guest || state.value.takes < GUEST_TAKES) return ReferralResult.OK
            asked += "confirm"; if (referralAnswer == ReferralResult.OFFLINE) return referralAnswer
            state.value = state.value.copy(confirmed = true); unlockedUntil.value = 1_790_000_000_000; return ReferralResult.REWARD
        }
        override suspend fun find(): ReferralResult { asked += "find"; if (referralAnswer == ReferralResult.OK) state.value = state.value.copy(sponsor = DEMO_SPONSOR); return referralAnswer }
        override suspend fun restore(key: String): ReferralResult { asked += "restore:$key"; if (referralAnswer == ReferralResult.OK) state.value = state.value.copy(sponsor = DEMO_SPONSOR.copy(key = key)); return referralAnswer }
        override fun giftJustEnded() = giftEnded.also { giftEnded = false }
    }
    val feed = DemoSeasons()
    override val seasons get() = feed
    class DemoSeasons : SeasonFeed {
        override val supported = true
        override val catalog = MutableStateFlow(SeasonCatalog.EMPTY)
        override val past = MutableStateFlow(emptyList<FilmProfile>())
        val asked = mutableListOf<String>()
        override suspend fun load() = Unit
        override fun refresh(language: String) { asked += language }
        override val trial = MutableStateFlow(false)
        var answer = TrialResult.OK
        override suspend fun enterTrial(code: String, language: String) = answer.also { if (it == TrialResult.OK) { trial.value = true; catalog.value = DEMO_SEASONS } }
        override fun leaveTrial(language: String) { trial.value = false; catalog.value = SeasonCatalog.EMPTY }
    }
    val program = DemoBeta()
    override val beta get() = program
    class DemoBeta : BetaProgram {
        override val supported = true
        override val pass = MutableStateFlow<BetaPass?>(null)
        var answer = BetaResult.OK
        var network = BetaSync.SENT
        /** Tout ce que l'application a demandé, dans l'ordre. */
        val asked = mutableListOf<String>()
        val journal = mutableListOf<String>()
        val reports = mutableListOf<Report>()
        override suspend fun load() = Unit
        override suspend fun join(code: String, name: String) = answer.also { asked += "join:$name"; if (it == BetaResult.OK) pass.value = BetaPass("Version de mars", 1_806_530_400_000) }
        override suspend fun leave() { asked += "leave"; pass.value = null }
        override suspend fun sync(): BetaSync { if (pass.value == null) return BetaSync.NONE; asked += "sync"; if (network == BetaSync.ENDED) pass.value = null; return network }
        override suspend fun report(report: Report): BetaSync { reports += report; return network }
        override fun visible(on: Boolean) { asked += if (on) "visible" else "cachée" }
        override fun took(photo: Boolean) { asked += if (photo) "photo" else "vidéo" }
        override fun note(line: String) { journal += line }
        override fun trouble(title: String) { asked += "panne:$title" }
        override val gifts = MutableStateFlow(emptyList<com.iroluma.core.look.FilmProfile>())
        /** Ce que le site remettra à la prochaine demande. */
        var gift: com.iroluma.core.look.FilmProfile? = null
        override suspend fun claim(language: String) = gift?.also { asked += "cadeau:$language"; gift = null; gifts.value = listOf(it) }
    }
    /** Dessins de démonstration, lus dans les modèles du site. */
    override suspend fun seasonArt(name: String, side: Int): ImageBitmap? = File("../site/assets/modeles/$name").takeIf { it.isFile }?.let { android.graphics.BitmapFactory.decodeFile(it.path).asImageBitmap() }
    override fun formatDay(day: Day) = "${day.day} ${listOf("janv.", "févr.", "mars", "avr.", "mai", "juin", "juil.", "août", "sept.", "oct.", "nov.", "déc.")[day.month - 1]}"
    override val systemLanguage = "fr"
    override val haptics = object : HapticFeedbackManager { override fun tick() = Unit; override fun click() = Unit; override fun shutter() = Unit }
    val played = mutableListOf<ShutterSound>()
    override val sounds = object : SoundManager { override fun click() = Unit; override fun shutter(sound: ShutterSound) { played += sound }; override fun load() = Unit }
    override val permissions = MutableStateFlow(PermissionState(Permission.GRANTED, Permission.GRANTED))
    override fun requestCamera() = Unit
    override fun requestMicrophone() = Unit
    override fun openSystemSettings() = Unit
    override val batteryPercent = MutableStateFlow<Int?>(86)
    override val charging = MutableStateFlow(false)
    override val roll: Flow<Float> = flowOf(0f)
    override val reduceMotion = true
    override val version = "0.1.0 (32)"
    override val isDebug = false
    var now = 1_760_900_000_000
    override fun nowMs() = now++
    override fun formatDate(ms: Long) = "12 oct. 2025"
    var free = 42_000_000_000L
    override fun freeSpaceBytes() = free
    var cache = mapOf(CacheKind.UPDATES to 16_200_000L, CacheKind.EXPORTS to 84_500_000L, CacheKind.SHARED to 2_300_000L, CacheKind.OTHER to 400_000L)
    override suspend fun storage() = StorageInfo(41_300_000_000, 114_000_000_000, cache)
    override suspend fun clearCache(): Long { val n = cache.values.sum(); cache = emptyMap(); return n }
    override fun player(uri: String, develop: Boolean) = object : PlayerController {
        override val state = MutableStateFlow(PlayerState(4_000, 12_000, false, 1080, 1440))
        override fun play() = Unit
        override fun pause() = Unit
        override fun seekTo(ms: Long) = Unit
        override fun setLook(look: ResolvedLook?) = Unit
        override fun release() = Unit
    }
    val photoSides = mutableListOf<Int>()
    override suspend fun photo(uri: String, side: Int) = thumbnail(uri).also { photoSides += side }
    override suspend fun thumbnail(uri: String): ImageBitmap {
        val b = ImageBitmap(240, 240)
        androidx.compose.ui.graphics.drawscope.CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(b), Size(240f, 240f)) { demoScene() }
        return b
    }
    val sent = mutableListOf<String>()
    override fun share(uri: String) { sent += uri }
    var targets = listOf(ShareTarget("a", "Instagram"), ShareTarget("b", "Facebook"))
    override fun shareTargets(photo: Boolean) = targets
    override fun publish(uri: String, target: ShareTarget) { sent += "${target.id}:$uri" }
    /** Retient la copie en cours, pour la voir à l'écran ou l'annuler. */
    var holdCopy: Float? = null; var copyFails = false
    val copies = mutableListOf<ResolvedLook>()
    override suspend fun signedCopy(m: MediaEntry, look: ResolvedLook, progress: (Float) -> Unit): String? { copies += look; holdCopy?.let { progress(it); awaitCancellation() }; return if (copyFails) null else "copie:${m.id}" }
    override fun shareText(text: String) = Unit
    var copied: String? = null
    override fun pasteText() = copied
    override fun openLink(url: String) = Unit
    override suspend fun pickVideo(): PickedVideo? = null
    override suspend fun pickLut(): Pair<String, String>? = null
    val luts = HashMap<String, String>()
    override suspend fun saveLut(id: String, text: String) { luts[id] = text }
    override suspend fun readLut(id: String): String? = luts[id]
    var today = OsdClock(1998, 7, 14, 10, 24, 35)
    override fun clock(ms: Long) = today
    override fun qr(text: String) = Recipes.qr(text)
    var picked: String? = null
    override suspend fun pickRecipe(image: Boolean) = picked
    override suspend fun developPhoto(look: ResolvedLook, width: Int, height: Int): ImageBitmap? = null
    override fun shareImage(image: ImageBitmap, name: String) = Unit
    override suspend fun saveImage(image: ImageBitmap, name: String) = true
    override fun shareRecipeFile(name: String, text: String) = Unit
    override fun holdDisplay(viewfinder: Boolean, recording: Boolean) = Unit
    /** Remplace le moteur : la scène, puis ce qu'il inscrit dans l'image. */
    @Composable override fun Viewfinder(modifier: Modifier) {
        val look = camera.look.collectAsState().value; val o = look?.overlay; val photo = look?.let { demoPhoto("vue-" + it.profile.id) }
        Canvas(modifier) { demoScene(photo) }
        if (photo != null) return
        if (o?.baked == true) com.iroluma.ui.design.OsdView(o, com.iroluma.core.look.OsdState(clock(0), 72, 80), true, o.indicators == com.iroluma.core.look.Indicators.VIDEO, look.watermark, modifier)
    }
    @Composable override fun VideoSurface(player: PlayerController, modifier: Modifier) = Canvas(modifier) { demoScene() }
    @Composable override fun OnBack(enabled: Boolean, action: () -> Unit) = Unit
}

class DemoExporter : ExportEngine {
    override val state = MutableStateFlow<ExportState>(ExportState.Idle)
    override val results = MutableSharedFlow<ExportState>()
    var last: ExportRequest? = null
    override fun start(request: ExportRequest) { last = request }
    var cancelled = 0
    override fun cancel() { cancelled++; state.value = ExportState.Idle }
}

/** Archive en mémoire : ce qui a été écrit se relit. */
class DemoVault : BackupVault {
    var written: BackupManifest? = null; var name = ""; var answer = BackupResult(BackupEnd.DONE); var file: BackupRead = BackupRead.Unreadable; var stop = Int.MAX_VALUE
    /** Laisse le travail en cours, pour le voir à l'écran. */
    var hold: Float? = null
    private suspend fun put(m: BackupManifest, n: String, p: (Float) -> Unit): BackupResult { hold?.let { p(it); awaitCancellation() }; written = m; name = n; file = BackupRead.Ok(m, true); p(1f); return answer.copy(count = m.items.size) }
    override suspend fun save(m: BackupManifest, name: String, progress: (Float) -> Unit) = put(m, name, progress)
    override suspend fun send(m: BackupManifest, name: String, progress: (Float) -> Unit) = put(m, name, progress)
    override suspend fun pick(): String? = "demo:archive"
    override suspend fun read(uri: String) = file
    override suspend fun restore(uri: String, items: List<BackupItem>, luts: List<LutRef>, progress: (Float) -> Unit, added: suspend (MediaEntry) -> Unit): BackupResult {
        hold?.let { progress(it); awaitCancellation() }
        val done = items.take(stop); done.forEach { added(it.entry.copy(uri = "demo:" + it.file)) }
        return BackupResult(BackupEnd.DONE, done.size, items.size - done.size)
    }
}
