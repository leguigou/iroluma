@file:androidx.annotation.OptIn(ExperimentalCamera2Interop::class, androidx.camera.video.ExperimentalPersistentRecording::class, androidx.camera.core.ExperimentalMirrorMode::class)

package com.iroluma.engine.camera

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest as R
import android.hardware.camera2.CameraMetadata as M
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.hardware.camera2.params.ColorSpaceTransform
import android.hardware.camera2.params.RggbChannelVector
import android.os.Build
import android.os.Debug
import android.os.PowerManager
import android.provider.MediaStore
import android.util.Log
import android.util.Rational
import android.view.Surface
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.core.*
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.*
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.Observer
import com.iroluma.core.camera.*
import com.iroluma.core.camera.CameraEngine
import com.iroluma.core.look.ResolvedLook
import com.iroluma.core.model.*
import com.iroluma.core.render.Framing
import com.iroluma.core.render.PixelSize
import com.iroluma.engine.gl.LookSlot
import com.iroluma.core.look.DateOrder
import com.iroluma.core.look.Print
import com.iroluma.core.look.PrintFrame
import com.iroluma.engine.gl.CodeScanner
import com.iroluma.engine.media.PhotoLab
import com.iroluma.engine.media.PoseRoll
import com.iroluma.engine.media.PrintLab
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

private class FilmEffect(targets: Int, p: FilmSurfaceProcessor, onError: (Throwable) -> Unit) :
    CameraEffect(targets, p.executor, p, { onError(it) })

/**
 * Capture Android sur CameraX. La session n'existe que lorsque le viseur est à l'écran :
 * quitter l'écran caméra libère le capteur. Appels sur le fil principal.
 */
class AndroidCameraEngine(private val app: Context, private val scope: CoroutineScope) : CameraEngine {
    /** Poses en attente, une réserve par pellicule : changer de pellicule n'en perd aucune. */
    /** Poses en attente de ce tirage, s'il en réunit plusieurs. */
    private fun roll(p: Print?) = p?.takeIf { it.gathered }?.let { PoseRoll(app, it) }
    private fun poses() = roll(rendered?.print)?.list().orEmpty().map { android.net.Uri.fromFile(it).toString() }
    private val _state = MutableStateFlow(EngineState())
    override val state: StateFlow<EngineState> = _state
    private val _events = MutableSharedFlow<EngineEvent>(extraBufferCapacity = 16)
    override val events: SharedFlow<EngineEvent> = _events
    private val _diagnostics = MutableStateFlow(Diagnostics())
    override val diagnostics: StateFlow<Diagnostics> = _diagnostics
    private val _reading = MutableStateFlow(CameraReading())
    override val reading: StateFlow<CameraReading> = _reading
    @Volatile private var readings = false
    override fun setReading(on: Boolean, light: Boolean) {
        readings = on
        processor.onLight = if (on && light) { ev -> _reading.update { it.copy(light = ev) }; if (!readings) _reading.value = CameraReading() } else null
        if (!on) _reading.value = CameraReading() else if (!light) _reading.update { it.copy(light = null) }
    }

    /** Ce que la caméra écrit à côté de chaque image. Lu cinq fois par seconde au plus : à chaque image, ce serait du travail et de la mémoire pour rien. */
    private val meter = object : CameraCaptureSession.CaptureCallback() {
        private var last = 0L
        private var lens: Triple<String, Float?, Boolean>? = null
        /** L'objectif qui a pris l'image : derrière une caméra multiple, il change avec le zoom, et chacun a sa mise au point. */
        private fun distance(session: CameraCaptureSession, result: TotalCaptureResult): com.iroluma.core.look.Distance? {
            val id = (if (Build.VERSION.SDK_INT >= 29) result.get(CaptureResult.LOGICAL_MULTI_CAMERA_ACTIVE_PHYSICAL_ID) else null) ?: session.device.id
            val l = lens?.takeIf { it.first == id } ?: CapabilityReader.focusScale(app, id).let { (near, metric) -> Triple(id, near, metric) }.also { lens = it }
            return com.iroluma.core.look.Distance.of(result.get(CaptureResult.LENS_FOCUS_DISTANCE), l.second, l.third)
        }
        override fun onCaptureCompleted(session: CameraCaptureSession, request: CaptureRequest, result: TotalCaptureResult) {
            if (!readings) return
            val now = System.nanoTime(); if (now - last < READING_NS) return
            last = now
            val shutter = result.get(CaptureResult.SENSOR_EXPOSURE_TIME)?.takeIf { it > 0 }; val aperture = result.get(CaptureResult.LENS_APERTURE)?.takeIf { it > 0 }
            val focus = when (result.get(CaptureResult.CONTROL_AF_STATE)) {
                CaptureResult.CONTROL_AF_STATE_PASSIVE_FOCUSED, CaptureResult.CONTROL_AF_STATE_FOCUSED_LOCKED -> FocusState.SHARP
                CaptureResult.CONTROL_AF_STATE_PASSIVE_SCAN, CaptureResult.CONTROL_AF_STATE_ACTIVE_SCAN -> FocusState.SEARCHING
                CaptureResult.CONTROL_AF_STATE_PASSIVE_UNFOCUSED, CaptureResult.CONTROL_AF_STATE_NOT_FOCUSED_LOCKED -> FocusState.MISSED
                else -> FocusState.UNKNOWN
            }
            val distance = distance(session, result)
            _reading.update { it.copy(shutterNs = shutter, aperture = aperture, focus = focus, distance = distance) }
            // Coupé pendant la lecture : ne pas laisser une mesure périmée.
            if (!readings) _reading.value = CameraReading()
        }
    }

    private val main = ContextCompat.getMainExecutor(app)
    private val io = Executors.newSingleThreadExecutor()
    private val look = LookSlot()
    private val processor = FilmSurfaceProcessor(look) { s -> main.execute { _state.update { it.copy(output = s) } } }.also {
        val manager = app.getSystemService(android.os.BatteryManager::class.java)
        it.battery = { manager?.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { p -> p in 0..100 } }
    }
    private val onEffectError: (Throwable) -> Unit = { Log.e(TAG, "Effet", it); main.execute { fail() } }
    /** Viseur et fichier développés d'un seul passage : CameraX partage le même flux. */
    private val developed = FilmEffect(CameraEffect.PREVIEW or CameraEffect.VIDEO_CAPTURE, processor, onEffectError)
    /** Original demandé : le viseur est développé, l'encodeur reçoit le flux brut de la caméra. */
    private val previewOnly = FilmEffect(CameraEffect.PREVIEW, processor, onEffectError)

    private var provider: ProcessCameraProvider? = null
    private var owner: LifecycleOwner? = null
    private var view: PreviewView? = null
    private var rotation = Surface.ROTATION_0
    private var landscape = false
    /** Zoom et exposition à rendre après un quart de tour ou un changement de format, une fois la caméra ouverte. */
    private var keep: Pair<Float, Float>? = null
    private var config: CaptureConfig? = null
    private var camera: Camera? = null
    private var video: VideoCapture<Recorder>? = null
    private var recording: Recording? = null
    private var still: ImageCapture? = null
    private var shooting = false
    private var rendered: ResolvedLook? = null
    private var manual = ManualControls()
    private var aeLock = false
    private var tier = QualityTier.BALANCED
    private var hot = false
    private var stateObserver: Pair<CameraInfo, Observer<CameraState>>? = null

    /** Début de la période où des images sont attendues : liaison de la caméra ou retour à l'écran. */
    private var since = 0L
    private val returning = LifecycleEventObserver { _, e ->
        if (e == Lifecycle.Event.ON_START) since = System.nanoTime()
        // Une prise qui survit au changement de caméra survivrait aussi au départ de l'écran : la clore, pour ne rien perdre.
        if (e == Lifecycle.Event.ON_STOP) interrupt()
    }
    private val cameras = app.getSystemService(CameraManager::class.java)
    private var recovery: Job? = null
    private var attempts = 0

    init {
        processor.onCode = { _events.tryEmit(EngineEvent.CodeRead(it)) }
        scope.launch(Dispatchers.Main) { watch() }
        // Caméra rendue par une autre application ou service caméra relancé : on repart sans attendre un geste.
        cameras?.registerAvailabilityCallback(object : CameraManager.AvailabilityCallback() {
            override fun onCameraAvailable(cameraId: String) {
                if (view != null && _state.value.status.let { it == EngineStatus.ERROR || it == EngineStatus.NO_CAMERA }) { attempts = 0; recover("caméra $cameraId de retour") }
            }
        }, android.os.Handler(android.os.Looper.getMainLooper()))
        if (Build.VERSION.SDK_INT >= 29) app.getSystemService(PowerManager::class.java)?.addThermalStatusListener(main) { onThermal(it) }
        scope.launch {
            while (isActive) { delay(1000); if (camera != null) measure(); withContext(Dispatchers.Main) { supervise() } }
        }
    }

    // --- Rattachement à l'écran

    fun attach(owner: LifecycleOwner, view: PreviewView, rotation: Int, landscape: Boolean) {
        this.owner?.lifecycle?.removeObserver(returning)
        refused = false
        this.owner = owner; this.view = view; this.rotation = rotation; this.landscape = landscape
        owner.lifecycle.addObserver(returning)
        rebind()
    }

    fun detach(view: PreviewView) {
        if (this.view !== view) return
        owner?.lifecycle?.removeObserver(returning)
        this.view = null; owner = null
        recovery?.cancel(); attempts = 0
        interrupt()
        unbind()
        _state.update { it.copy(status = EngineStatus.IDLE) }
    }

    /** @param landscape forme de la fenêtre : c'est elle qui donne le sens de l'image. */
    fun setRotation(rotation: Int, landscape: Boolean) {
        if (rotation == this.rotation && landscape == this.landscape) return
        this.rotation = rotation; this.landscape = landscape
        if (recording == null && !shooting) rebind()
    }

    override fun configure(config: CaptureConfig) {
        this.config = config
        attempts = 0
        if (recording == null && !shooting) rebind()
        else if (pausing && boundTo.let { it != null && (it.facing != config.facing || it.lensId != config.lensId) }) { if (stuck) _events.tryEmit(EngineEvent.SwitchRefused) else swap(config) }
    }

    /** Change de caméra pendant une pause. La même sortie vidéo est rattachée à l'autre caméra : un seul fichier. */
    private fun swap(wanted: CaptureConfig) {
        val p = provider ?: return; val owner = owner ?: return; val view = view ?: return; val v = video ?: return; val before = boundTo ?: return
        val held = if (wide) aux!!.factor else 1f; val ev = _state.value.ev
        // Relevée avant tout essai : une caméra refusée laisse la sienne dans la sortie vidéo.
        val size = v.resolutionInfo?.resolution
        _state.update { it.copy(status = EngineStatus.STARTING) }
        try { bind(p, owner, view, wanted, v, size) } catch (e: Exception) {
            Log.w(TAG, "Caméra refusée pendant la prise", e)
            // La prise en cours passe avant : on reste sur la caméra d'origine, jusqu'à la fin.
            stuck = true; keep = held to ev; wide = held != 1f
            _events.tryEmit(EngineEvent.SwitchRefused)
            try { bind(p, owner, view, before, v, size) } catch (e: Exception) {
                Log.e(TAG, "Session", e)
                // Détacher d'abord : clore une prise pendant que CameraX prépare sa nouvelle surface ferait planter l'application.
                unbind(); recover("session refusée")
            }
        }
    }

    private fun unbind() {
        stateObserver?.let { (i, o) -> i.cameraState.removeObserver(o) }; stateObserver = null
        provider?.unbindAll(); camera = null; video = null; still = null
    }

    private fun rebind() {
        val p = provider
        if (p == null) {
            val f = ProcessCameraProvider.getInstance(app)
            f.addListener({ try { provider = f.get(); rebind() } catch (e: Exception) { Log.e(TAG, "Provider", e); recover("initialisation") } }, main)
            return
        }
        val owner = owner ?: return; val view = view ?: return; val wanted = config ?: return
        if (!granted(android.Manifest.permission.CAMERA)) return
        _state.update { it.copy(status = EngineStatus.STARTING) }
        try {
            bind(p, owner, view, wanted)
        } catch (e: Exception) { Log.e(TAG, "Session", e); recover("session refusée") }
    }

    /**
     * Seules les images font foi. L'état publié par CameraX peut rester faux quand le fil principal est chargé
     * (une ouverture annoncée puis jamais publiée) : s'y fier relancerait une caméra saine, en pleine prise.
     */
    private fun supervise() {
        if (camera == null || view == null || recovery?.isActive == true) return
        if (owner?.lifecycle?.currentState?.isAtLeast(Lifecycle.State.STARTED) != true) return
        val now = System.nanoTime(); val frame = processor.lastFrameNanos
        when {
            now - maxOf(frame, since) > STALL_NS -> if (_state.value.status.let { it != EngineStatus.ERROR && it != EngineStatus.NO_CAMERA }) recover("aucune image reçue", stalled = true)
            frame > since -> {
                if (_state.value.status == EngineStatus.STARTING) _state.update { it.copy(status = EngineStatus.RUNNING) }
                giveBack()
                if (now - since > STABLE_NS) attempts = 0
            }
        }
    }

    /**
     * Repart de zéro après une panne. Si le service caméra d'Android redémarre, CameraX 1.5 peut garder une liste
     * de caméras vide jusqu'à la fin du processus : seule une nouvelle instance la relit.
     */
    @SuppressLint("VisibleForTests")
    private fun recover(reason: String, final: EngineStatus = EngineStatus.ERROR, stalled: Boolean = false) {
        // Une même panne produit plusieurs erreurs d'affilée : une seule reprise à la fois.
        if (view == null || recovery?.isActive == true) return
        if (attempts >= MAX_ATTEMPTS) { Log.w(TAG, "Abandon : $reason"); _state.update { it.copy(status = final) }; return }
        // L'ultra grand-angle ne répond pas : la caméra principale, elle, doit rester utilisable.
        // Elle garde sa place sur la bague, et un nouvel essai se fait en y retournant.
        if (wide && attempts > 0) { refused = true; attempts = 0; keep = 1f to _state.value.ev; _events.tryEmit(EngineEvent.WideRefused) }
        val wait = 400L shl attempts++
        Log.w(TAG, "Reprise $attempts dans $wait ms : $reason")
        _state.update { it.copy(status = EngineStatus.STARTING) }
        recovery = scope.launch(Dispatchers.Main) {
            if (stalled) {
                // Un simple à-coup : si les images reviennent, ne rien relancer. Une prise tout juste commencée y serait perdue.
                val seen = processor.lastFrameNanos
                if (withTimeoutOrNull(wait + RETURN_MS) { while (processor.lastFrameNanos == seen) delay(50); true } == true) {
                    Log.i(TAG, "Images revenues, reprise annulée"); attempts = (attempts - 1).coerceAtLeast(0)
                    _state.update { if (it.status == EngineStatus.STARTING) it.copy(status = EngineStatus.RUNNING) else it }
                    return@launch
                }
            } else delay(wait)
            // Clore d'abord la prise en cours, pour garder ce qui a été filmé.
            if (recording != null) { stopRecording(); withTimeoutOrNull(4_000) { while (recording != null) delay(50) } }
            unbind()
            val old = provider; provider = null
            if (old != null) old.shutdownAsync().addListener({ rebind() }, main) else main.execute { rebind() }
        }
    }

    /**
     * @param running sortie d'une prise suspendue, à garder telle quelle avec son sens et son format
     * @param size taille d'image de cette prise
     */
    private fun bind(p: ProcessCameraProvider, owner: LifecycleOwner, view: PreviewView, wanted: CaptureConfig, running: VideoCapture<Recorder>? = null, size: android.util.Size? = null) {
        val rotation = running?.targetRotation ?: rotation; val shape = if (running != null) _state.value.active.format else wanted.shape(landscape)
        unbind()
        val infos = p.availableCameraInfos.mapNotNull { i -> CapabilityReader.lens(i)?.let { it to i } }
        if (infos.isEmpty()) { recover("aucune caméra listée", EngineStatus.NO_CAMERA); return }
        // L'ultra grand-angle choisi dans les réglages est celui que la bague atteint déjà : le prendre pour base ferait disparaître le reste de l'échelle.
        val first = infos.firstOrNull { it.first.facing == wanted.facing }
        val reached = first?.let { (l, i) -> WideLens.of(infos.map { it.first }, l, i.zoomState.value?.minZoomRatio ?: 1f)?.id }
        val (base, baseInfo) = infos.firstOrNull { it.first.id == wanted.lensId && it.first.id != reached }
            ?: infos.firstOrNull { it.first.facing == wanted.facing } ?: infos.first()
        val before = _state.value
        // Même caméra : tourner le téléphone ne doit pas faire perdre le cadrage.
        keep = if (bound == base.id) (keep ?: (before.zoom to before.ev)) else if (bound == null) last else null
        aux = if (pretendWide) infos.firstOrNull { it.first.facing != base.facing }?.let { WideLens(it.first.id, .5f) }
            else WideLens.of(infos.map { it.first }, base, baseInfo.zoomState.value?.minZoomRatio ?: 1f)
        wide = aux != null && !refused && WideLens.wanted(keep?.first ?: 1f, wide && bound == base.id)
        val (lens, info) = if (wide) infos.first { it.first.id == aux!!.id } else base to baseInfo
        val selector = CameraSelector.Builder().addCameraFilter { l -> l.filter { CapabilityReader.id(it) == lens.id } }.build()
        val caps = CapabilityReader.read(info, infos.map { it.first })
        val c = caps.clamp(wanted).copy(facing = base.facing, format = shape)

        val fourThirds = c.format.prefersFourThirdsSensor
        val photo = if (c.mode == CaptureMode.PHOTO) photoCapture(fourThirds, caps.photoSize(c.photoMegapixels)) else null
        // Le viseur suit le même choix que le fichier : ce qu'on y lit est ce qui sera enregistré. (Avant Android 13, CameraX le garde en miroir.)
        val mirror = if (c.mirrorSelfie) MirrorMode.MIRROR_MODE_ON_FRONT_ONLY else MirrorMode.MIRROR_MODE_OFF
        processor.mirrored = c.mirrorSelfie && lens.facing == LensFacing.FRONT
        val recorder = Recorder.Builder().setExecutor(io)
            .setQualitySelector(QualitySelector.from(c.resolution.quality, FallbackStrategy.lowerQualityOrHigherThan(c.resolution.quality)))
            .setTargetVideoEncodingBitRate(bitrate(c))
            .setAspectRatio(if (fourThirds) AspectRatio.RATIO_4_3 else AspectRatio.RATIO_16_9).build()
        val v = running ?: VideoCapture.Builder(recorder).setTargetRotation(rotation)
            .setMirrorMode(mirror)
            .apply { CapabilityReader.fpsRange(info, c.fps)?.let(::setTargetFrameRate) }
            .apply { if (c.stabilization) setVideoStabilizationEnabled(true) }.build()
        val preview = Preview.Builder().setTargetRotation(rotation).setMirrorMode(mirror).setResolutionSelector(
            ResolutionSelector.Builder().setAspectRatioStrategy(if (fourThirds) AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY else AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY).build(),
        ).also { Camera2Interop.Extender(it).setSessionCaptureCallback(meter) }.build()
        // En mode photo, la caméra n'a que deux flux à fournir : la pleine définition est alors possible partout.
        // Le ViewPort impose le même recadrage au viseur et au fichier.
        val group = UseCaseGroup.Builder().addUseCase(preview).addUseCase(photo ?: v).addEffect(if (c.rawVideo || photo != null) previewOnly else developed)
            .setViewPort(ViewPort.Builder(Rational(c.format.w, c.format.h), rotation).setScaleType(ViewPort.FILL_CENTER).build()).build()
        val cam = p.bindToLifecycle(owner, selector, group)
        // Une prise garde sa taille. Si l'autre caméra en impose une différente, CameraX plante à la reprise : mieux vaut refuser maintenant.
        if (size != null) running?.resolutionInfo?.resolution.let { check(it == size) { "l'autre caméra filme en $it, la prise en $size" } }
        preview.surfaceProvider = view.surfaceProvider
        boundTo = wanted
        camera = cam; video = v.takeIf { photo == null }; still = photo; since = System.nanoTime()
        processor.stats.reset()
        // Les bornes de zoom ne sont fiables qu'une fois la caméra liée.
        val z = cam.cameraInfo.zoomState.value
        hardware = (z?.minZoomRatio ?: caps.zoomMin)..(z?.maxZoomRatio ?: caps.zoomMax)
        full = if (wide) baseInfo.zoomState.value?.maxZoomRatio ?: 1f else hardware.endInclusive
        val range = zoomRange()
        _state.update {
            it.copy(
                active = c, capabilities = caps.copy(zoomMin = range.start, zoomMax = range.endInclusive, flash = cam.cameraInfo.hasFlashUnit()),
                zoom = (z?.zoomRatio ?: 1f) * scale, ev = 0f, focusLocked = false, output = null,
                still = photo?.resolutionInfo?.let { i -> Framing.rotated(i.cropRect.width(), i.cropRect.height(), i.rotationDegrees) },
            )
        }
        aeLock = false
        bound = base.id
        keep?.let { (zoom, ev) -> _state.update { it.copy(zoom = zoom.coerceIn(it.capabilities.zoomMin, it.capabilities.zoomMax), ev = ev) } }
        applyManual(); applyLight()
        val obs = Observer<CameraState> { s ->
            val err = s.error
            when {
                err != null && err.type == CameraState.ErrorType.CRITICAL -> recover("erreur caméra ${err.code}")
                s.type == CameraState.Type.OPEN -> { _state.update { it.copy(status = EngineStatus.RUNNING) }; giveBack(); applyLight() }
            }
        }
        cam.cameraInfo.cameraState.observeForever(obs); stateObserver = cam.cameraInfo to obs
    }

    /** Le grain fin est ce que la compression efface en premier : le débit usuel d'un téléphone ne suffit pas. Le matériel borne la demande. */
    private fun bitrate(c: CaptureConfig): Int {
        val side = c.resolution.shortSide.toLong(); val long = if (c.format.prefersFourThirdsSensor) side * 4 / 3 else side * 16 / 9
        return (side * long * c.fps * .4f).toLong().coerceIn(8_000_000, 72_000_000).toInt()
    }

    /** Au plus douze millions de points : au-delà, le développement demanderait trop de mémoire. */
    /** [size] : taille 4:3 choisie. Une photo 16:9 garde la même largeur, et donc un peu moins de points. */
    private fun photoCapture(fourThirds: Boolean, size: PixelSize?) = ImageCapture.Builder().setTargetRotation(rotation)
        .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).setJpegQuality(100).setFlashMode(ImageCapture.FLASH_MODE_OFF)
        .setResolutionSelector(ResolutionSelector.Builder()
            .setAspectRatioStrategy(if (fourThirds) AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY else AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY)
            .setResolutionStrategy(ResolutionStrategy(size?.let { android.util.Size(it.width, it.height) } ?: android.util.Size(4080, 3060), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER)).build())
        .build()

    /** Ultra grand-angle vendu comme une caméra à part, et s'il est en service. [bound] reste la caméra principale. */
    private var aux: WideLens? = null
    private var wide = false
    private var refused = false
    private var hardware = 1f..1f
    private var full = 1f
    /** Rapport entre le zoom affiché et celui de la caméra ouverte. */
    private val scale get() = if (wide) aux!!.factor else 1f
    /** Une prise qui tourne ne change pas de caméra : le zoom reste dans les bornes de celle qui filme. */
    private val fixed get() = shooting || recording != null && (!pausing || stuck)
    /** L'autre caméra n'a pas pu continuer cette prise : ne plus essayer avant la fin. */
    private var stuck = false
    private fun zoomRange(): ClosedFloatingPointRange<Float> {
        val a = aux
        return if (a == null) hardware else if (fixed) hardware.start * scale..hardware.endInclusive * scale else a.factor..full
    }
    private fun updateRange() { val r = zoomRange(); _state.update { it.copy(capabilities = it.capabilities.copy(zoomMin = r.start, zoomMax = r.endInclusive)) } }
    /** Essais seulement : l'émulateur n'a pas d'ultra grand-angle, la caméra opposée en tient lieu. */
    @androidx.annotation.VisibleForTesting var pretendWide = false

    private var bound: String? = null
    private var boundTo: CaptureConfig? = null
    private var last: Pair<Float, Float>? = null
    override fun restore(zoom: Float, ev: Float) { last = zoom to ev }
    private fun giveBack() {
        val (zoom, ev) = keep ?: return
        keep = null
        setZoom(zoom); if (ev != 0f) setExposure(ev)
    }

    private fun fail() { _state.update { it.copy(status = EngineStatus.ERROR) } }
    private fun granted(p: String) = ContextCompat.checkSelfPermission(app, p) == android.content.pm.PackageManager.PERMISSION_GRANTED

    // --- Réglages

    override fun setLook(look: ResolvedLook) {
        val other = look.print != rendered?.print
        rendered = look; this.look.set(look)
        if (other) _state.update { it.copy(poses = poses()) }
    }
    override fun setQuality(tier: QualityTier) { this.tier = tier; processor.tier = if (hot) QualityTier.ECO else tier }
    @Volatile private var watched = ScanPath()
    override fun setScanning(on: Boolean) {
        processor.scanned = ScanPath(); watched = ScanPath(); processor.searching = on
    }

    /**
     * Seconde voie de lecture, indépendante de la première : l'image affichée dans le viseur. Deux fois par seconde et sans effets
     * sur l'écran « Filmer un QR Code », une fois par seconde avec les effets de la pellicule dans le viseur au repos. Jamais pendant une prise.
     */
    private suspend fun watch() {
        var pixels = IntArray(0); var light = ByteArray(0)
        while (true) {
            delay(if (processor.searching) 500 else 1000)
            if (_state.value.status != EngineStatus.RUNNING || _state.value.recording.isBusy || shooting) continue
            val b = view?.takeIf { it.isShown }?.bitmap ?: continue
            val text = withContext(Dispatchers.Default) {
                val begin = System.nanoTime(); val w = b.width; val h = b.height
                if (pixels.size != w * h) { pixels = IntArray(w * h); light = ByteArray(w * h) }
                b.getPixels(pixels, 0, w, 0, 0, w, h); b.recycle()
                for (i in light.indices) light[i] = (pixels[i] shr 8).toByte()
                val seen = CodeScanner.levels(light, w, h)
                CodeScanner.decode(light, w, h).also { watched = seen.copy(images = watched.images + 1, ms = ((System.nanoTime() - begin) / 1_000_000).toInt()) }
            }
            if (text != null) _events.tryEmit(EngineEvent.CodeRead(text))
        }
    }
    override fun setBypassPreview(bypass: Boolean) { processor.bypassPreview = bypass }

    private var flash = FlashMode.OFF
    private var lamp = false
    override fun setLight(flash: FlashMode, lamp: Boolean) { this.flash = flash; this.lamp = lamp; applyLight() }
    /** À refaire à chaque ouverture : la caméra oublie sa lampe en se fermant. */
    private fun applyLight() {
        val cam = camera?.takeIf { it.cameraInfo.hasFlashUnit() } ?: return
        still?.flashMode = when (flash) { FlashMode.OFF -> ImageCapture.FLASH_MODE_OFF; FlashMode.AUTO -> ImageCapture.FLASH_MODE_AUTO; FlashMode.ON -> ImageCapture.FLASH_MODE_ON }
        val on = lamp && still == null
        if (on != (cam.cameraInfo.torchState.value == TorchState.ON)) cam.cameraControl.enableTorch(on)
    }

    override fun setZoom(ratio: Float) {
        // Un geste pendant la réouverture l'emporte sur la valeur à rendre.
        keep = keep?.copy(first = ratio)
        val cam = camera ?: return; val caps = _state.value.capabilities
        val z = ratio.coerceIn(caps.zoomMin, caps.zoomMax)
        _state.update { it.copy(zoom = z) }
        // Pendant une réouverture, la valeur gardée sera rendue une fois la caméra prête.
        if (aux != null && !fixed && keep == null && WideLens.wanted(z, wide) != wide) {
            refused = false
            keep = z to _state.value.ev
            val c = config
            if (recording != null && c != null) swap(c) else rebind()
            return
        }
        cam.cameraControl.setZoomRatio((z / scale).coerceIn(hardware.start, hardware.endInclusive))
    }

    override fun setExposure(ev: Float) {
        keep = keep?.copy(second = ev)
        val cam = camera ?: return; val s = cam.cameraInfo.exposureState
        if (!s.isExposureCompensationSupported) return
        val i = (ev / s.exposureCompensationStep.toFloat()).roundToInt().coerceIn(s.exposureCompensationRange.lower, s.exposureCompensationRange.upper)
        cam.cameraControl.setExposureCompensationIndex(i)
        _state.update { it.copy(ev = i * s.exposureCompensationStep.toFloat()) }
    }

    override fun setManual(controls: ManualControls) { manual = controls; applyManual() }

    private fun applyManual() {
        val cam = camera ?: return
        val caps = _state.value.capabilities; val fps = _state.value.active.fps
        val o = CaptureRequestOptions.Builder()
        // Une cadence fixe empêcherait une photo de poser plus longtemps quand la lumière manque.
        if (still == null) CapabilityReader.fpsRange(cam.cameraInfo, fps)?.let { o.setCaptureRequestOption(R.CONTROL_AE_TARGET_FPS_RANGE, it) }
        if (manual.manualExposure && caps.isoRange != null && caps.shutterRangeNs != null) {
            // ISO et pose se règlent ensemble : la valeur laissée en auto prend un point de départ neutre.
            val frame = 1_000_000_000L / fps
            val shutter = (manual.shutterNs ?: (frame / 2)).coerceIn(caps.shutterRangeNs!!).coerceAtMost(frame)
            o.setCaptureRequestOption(R.CONTROL_AE_MODE, M.CONTROL_AE_MODE_OFF)
            o.setCaptureRequestOption(R.SENSOR_SENSITIVITY, (manual.iso ?: 400).coerceIn(caps.isoRange!!))
            o.setCaptureRequestOption(R.SENSOR_EXPOSURE_TIME, shutter)
            o.setCaptureRequestOption(R.SENSOR_FRAME_DURATION, frame)
        } else if (aeLock) o.setCaptureRequestOption(R.CONTROL_AE_LOCK, true)

        val k = manual.kelvin
        if (k != null && caps.kelvin) whitePoint(cam.cameraInfo, k)?.let { (gains, matrix) ->
            o.setCaptureRequestOption(R.CONTROL_AWB_MODE, M.CONTROL_AWB_MODE_OFF)
            o.setCaptureRequestOption(R.COLOR_CORRECTION_MODE, M.COLOR_CORRECTION_MODE_TRANSFORM_MATRIX)
            o.setCaptureRequestOption(R.COLOR_CORRECTION_GAINS, gains)
            o.setCaptureRequestOption(R.COLOR_CORRECTION_TRANSFORM, matrix)
        } else if (manual.whiteBalance != WhiteBalance.AUTO) o.setCaptureRequestOption(R.CONTROL_AWB_MODE, CapabilityReader.awbMode(manual.whiteBalance))

        manual.focus?.takeIf { caps.manualFocus }?.let {
            o.setCaptureRequestOption(R.CONTROL_AF_MODE, M.CONTROL_AF_MODE_OFF)
            // Progression quadratique : plus de finesse vers l'infini.
            o.setCaptureRequestOption(R.LENS_FOCUS_DISTANCE, it * it * CapabilityReader.minFocusDistance(cam.cameraInfo))
        }
        Camera2CameraControl.from(cam.cameraControl).setCaptureRequestOptions(o.build())
    }

    private fun whitePoint(info: CameraInfo, kelvin: Int): Pair<RggbChannelVector, ColorSpaceTransform>? {
        val c = CapabilityReader.calibration(info) ?: return null
        val t = kelvin.toDouble()
        val g = ColorTemperature.gains(t, ColorTemperature.interpolate(c.matrix1, c.kelvin1, c.matrix2, c.kelvin2, t)) ?: return null
        val m = ColorTemperature.cameraToSrgb(ColorTemperature.interpolate(c.forward1, c.kelvin1, c.forward2, c.kelvin2, t))
        val r = Array(9) { android.util.Rational((m[it] * 10_000).roundToInt(), 10_000) }
        return RggbChannelVector(g[0], g[1], g[1], g[2]) to ColorSpaceTransform(r)
    }

    override fun focusAt(x: Float, y: Float, lock: Boolean) {
        val cam = camera ?: return; val v = view ?: return
        if (aeLock) { aeLock = false; applyManual() }
        val point = v.meteringPointFactory.createPoint(x * v.width, y * v.height)
        val action = FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE)
            .apply { if (lock) disableAutoCancel() else setAutoCancelDuration(5, TimeUnit.SECONDS) }.build()
        if (!cam.cameraInfo.isFocusMeteringSupported(action)) { _events.tryEmit(EngineEvent.FocusResult(false)); return }
        _state.update { it.copy(focusLocked = false) }
        val f = cam.cameraControl.startFocusAndMetering(action)
        f.addListener({
            val ok = runCatching { f.get().isFocusSuccessful }.getOrNull()
            if (lock && ok != null && camera === cam) { aeLock = true; applyManual(); _state.update { it.copy(focusLocked = true) } }
            _events.tryEmit(EngineEvent.FocusResult(ok == true))
        }, main)
    }

    override fun clearFocusLock() {
        aeLock = false; camera?.cameraControl?.cancelFocusAndMetering(); applyManual(); _state.update { it.copy(focusLocked = false) }
    }

    // --- Enregistrement

    @OptIn(ExperimentalPersistentRecording::class)
    @SuppressLint("MissingPermission")
    override fun startRecording(request: RecordingRequest) {
        val v = video ?: return
        if (_state.value.recording != RecordingState.Idle) return
        val name = "IROLUMA_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, name); put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= 29) put(MediaStore.Video.Media.RELATIVE_PATH, if (request.applyEffects) FOLDER else CAMERA_ROLL)
        }
        val options = MediaStoreOutputOptions.Builder(app.contentResolver, MediaStore.Video.Media.EXTERNAL_CONTENT_URI).setContentValues(values).build()
        val audio = request.audio && granted(android.Manifest.permission.RECORD_AUDIO)
        processor.recording = true; processor.paused = false; pausing = false; interrupted = false; stuck = false
        processor.stats.reset()
        _state.update { it.copy(recording = RecordingState.Starting) }
        var lost = false
        try {
            recording = v.output.prepareRecording(app, options).asPersistentRecording().apply { if (audio) withAudioEnabled() }.start(main) { e ->
                when (e) {
                    is VideoRecordEvent.Start -> _state.update { it.copy(recording = RecordingState.Active(0, audio, pausing)) }
                    is VideoRecordEvent.Status -> {
                        val ms = e.recordingStats.recordedDurationNanos / 1_000_000
                        _state.update { if (it.recording is RecordingState.Active) it.copy(recording = RecordingState.Active(ms, audio, pausing)) else it }
                        val bad = e.recordingStats.audioStats.audioState.let { it == AudioStats.AUDIO_STATE_ENCODER_ERROR || it == AudioStats.AUDIO_STATE_SOURCE_ERROR }
                        if (audio && bad && !lost) { lost = true; _events.tryEmit(EngineEvent.AudioLost) }
                    }
                    is VideoRecordEvent.Finalize -> finalized(e, request)
                }
            }
            updateRange()
        } catch (e: Exception) {
            Log.e(TAG, "Enregistrement", e); recording = null; processor.recording = false
            _state.update { it.copy(recording = RecordingState.Idle) }; _events.tryEmit(EngineEvent.Failed(RecordError.UNKNOWN))
        }
    }

    private var pausing = false
    private var interrupted = false
    private fun interrupt() { slitShot?.let(processor::cancelSlit); if (recording == null || _state.value.recording == RecordingState.Finalizing) return; interrupted = true; stopRecording() }
    override fun pauseRecording() = pause(true)
    override fun resumeRecording() = pause(false)

    /** Valable aussi pendant le démarrage : CameraX retient la demande et commence suspendu. */
    private fun pause(on: Boolean) {
        val r = recording ?: return
        if (on == pausing || _state.value.recording == RecordingState.Finalizing) return
        pausing = on; processor.paused = on
        if (on) r.pause() else r.resume()
        updateRange()
        _state.update { s -> (s.recording as? RecordingState.Active)?.let { s.copy(recording = it.copy(paused = on)) } ?: s }
    }

    override fun stopRecording() {
        val r = recording ?: return
        _state.update { it.copy(recording = RecordingState.Finalizing) }
        r.stop()
    }

    private fun finalized(e: VideoRecordEvent.Finalize, request: RecordingRequest) {
        recording?.close(); recording = null; stuck = false
        val out = _state.value.output ?: PixelSize(0, 0)
        val uri = e.outputResults.outputUri
        // Ces erreurs interrompent la prise mais laissent un fichier lisible.
        val usable = e.error in setOf(
            VideoRecordEvent.Finalize.ERROR_NONE, VideoRecordEvent.Finalize.ERROR_SOURCE_INACTIVE, VideoRecordEvent.Finalize.ERROR_INSUFFICIENT_STORAGE,
            VideoRecordEvent.Finalize.ERROR_FILE_SIZE_LIMIT_REACHED, VideoRecordEvent.Finalize.ERROR_DURATION_LIMIT_REACHED,
        ) && e.recordingStats.numBytesRecorded > 0 && uri != android.net.Uri.EMPTY
        _state.update { it.copy(recording = RecordingState.Idle) }
        processor.recording = false
        if (usable) scope.launch {
            val size = withContext(Dispatchers.IO) { displaySize(uri) } ?: out
            _events.emit(EngineEvent.Saved(CapturedMedia(uri.toString(), e.recordingStats.recordedDurationNanos / 1_000_000, e.recordingStats.numBytesRecorded, size.width, size.height), request.applyEffects))
        }
        if (e.error != VideoRecordEvent.Finalize.ERROR_NONE) {
            Log.w(TAG, "Fin d'enregistrement : ${e.error}", e.cause)
            _events.tryEmit(EngineEvent.Failed(when (e.error) {
                VideoRecordEvent.Finalize.ERROR_INSUFFICIENT_STORAGE -> RecordError.NO_SPACE
                VideoRecordEvent.Finalize.ERROR_SOURCE_INACTIVE -> RecordError.INTERRUPTED
                VideoRecordEvent.Finalize.ERROR_NO_VALID_DATA -> RecordError.NO_DATA
                VideoRecordEvent.Finalize.ERROR_ENCODING_FAILED -> RecordError.ENCODER
                else -> RecordError.UNKNOWN
            }))
        } else if (interrupted) _events.tryEmit(EngineEvent.Failed(RecordError.INTERRUPTED))
        catchUp()
    }

    /** Une rotation ou un réglage demandé pendant la prise s'applique maintenant. */
    private fun catchUp() {
        updateRange()
        val s = _state.value
        val wanted = config
        if (wanted != null && (wanted.facing != boundTo?.facing || wanted.lensId != boundTo?.lensId)) rebind()
        else if (wanted != null && s.capabilities.clamp(wanted).copy(format = wanted.shape(landscape)) != s.active.copy(lensId = wanted.lensId, facing = wanted.facing)) rebind()
        else view?.display?.rotation?.let { if (it != (video?.targetRotation ?: still?.targetRotation)) { rotation = it; rebind() } }
    }

    // --- Photo

    override fun takePhoto(request: PhotoRequest) {
        val capture = still ?: return; val look = rendered ?: return
        if (shooting || _state.value.recording != RecordingState.Idle) return
        val active = _state.value.active
        val mirror = active.mirrorSelfie && active.facing == LensFacing.FRONT
        val takenAt = System.currentTimeMillis()
        shooting = true
        _state.update { it.copy(recording = RecordingState.Finalizing) }
        if (request.print?.frame == PrintFrame.SLIT) return slitScan(request, look, takenAt)
        val roll = roll(request.print)
        // La feuille n'avait pas pu être tirée la fois d'avant : on réessaie, sans reprendre de pose.
        if (roll?.full == true) {
            io.execute { val saved = try { listOf(gather(roll, request, takenAt)) } catch (e: Throwable) { listOf(failed(e)) }; main.execute { done(saved) } }
            return
        }
        capture.takePicture(io, object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image: ImageProxy) {
                val saved = mutableListOf<EngineEvent>()
                try {
                    val time = image.imageInfo.timestamp
                    val raw = image.use { i -> i.toBitmap().let { b -> PhotoLab.upright(b, i.cropRect, i.imageInfo.rotationDegrees, mirror).also { if (it !== b) b.recycle() } } }
                    if (request.original) saved += EngineEvent.Saved(PhotoLab.save(app, raw, takenAt, true, null), false)
                    // Kaléidoscope et négatif sont des images entières : elles se développent comme une photo ordinaire.
                    val print = request.print?.takeIf { it.paper || it.gathered }
                    if (print != null) {
                        val small = PrintLab.reduce(raw, PrintLab.side(print)).also { if (it !== raw) raw.recycle() }
                        val image = PhotoLab.develop(small, look, time, takenAt); small.recycle()
                        if (roll != null) {
                            roll.add(image, takenAt); image.recycle()
                            if (roll.full) saved += gather(roll, request, takenAt)
                        } else saved += finished(PrintLab.print(app, print, image.width, image.height) { image }, request, takenAt)
                    } else if (request.developed) saved += EngineEvent.Saved(PhotoLab.save(app, PhotoLab.develop(raw, look, time, takenAt), takenAt, false, request.note), true)
                } catch (e: Throwable) {
                    saved += failed(e)
                }
                main.execute { done(saved) }
            }
            override fun onError(e: ImageCaptureException) { Log.e(TAG, "Photo ${e.imageCaptureError}", e); main.execute { done(listOf(EngineEvent.Failed(RecordError.UNKNOWN))) } }
        })
    }

    /** La mémoire peut manquer sur un petit téléphone : la prise échoue, l'application continue. */
    private fun failed(e: Throwable): EngineEvent {
        if (e !is Exception && e !is OutOfMemoryError) throw e
        Log.e(TAG, "Photo", e); return EngineEvent.Failed(RecordError.UNKNOWN)
    }

    /** Les poses ne sont effacées qu'une fois la photo finie dans la galerie. */
    private fun gather(roll: PoseRoll, request: PhotoRequest, takenAt: Long): EngineEvent =
        finished(roll.sheet(request.finish?.overlay?.order ?: DateOrder.YMD), request, takenAt).also { roll.clear() }

    /** Date et signature se posent sur l'image finie, quand la pellicule en réunit plusieurs. */
    private fun finished(image: Bitmap, request: PhotoRequest, takenAt: Long): EngineEvent {
        val finish = request.finish?.takeIf { !it.isNeutral }
        return EngineEvent.Saved(PhotoLab.save(app, if (finish == null) image else PhotoLab.develop(image, finish, takenAt * 1_000_000 % 3_600_000_000_000, takenAt), takenAt, false, request.note), true)
    }

    override fun dropPose() {
        if (shooting) return
        roll(rendered?.print)?.removeLast(); _state.update { it.copy(poses = poses()) }
    }

    // --- Photo à fente

    private val _slit = MutableStateFlow<Float?>(null)
    override val slit: StateFlow<Float?> = _slit
    private var slitShot: FilmSurfaceProcessor.SlitShot? = null
    override fun hurrySlit() { slitShot?.scan?.hurry = true }

    /** Les lignes viennent du flux du viseur : l'appareil photo, lui, ne sait donner qu'un instant. Le développement est celui de toutes les photos. */
    private fun slitScan(request: PhotoRequest, look: ResolvedLook, takenAt: Long) {
        _slit.value = 0f
        val shot = FilmSurfaceProcessor.SlitShot({ p -> _slit.update { if (it == null) null else p } }) { raw ->
            main.execute { _slit.value = null; slitShot = null }
            io.execute {
                val saved = if (raw == null) EngineEvent.Failed(RecordError.INTERRUPTED) else try {
                    EngineEvent.Saved(PhotoLab.save(app, PhotoLab.develop(raw, look, takenAt * 1_000_000 % 3_600_000_000_000, takenAt), takenAt, false, request.note), true)
                } catch (e: Throwable) { failed(e) }
                main.execute { done(listOf(saved)) }
            }
        }
        slitShot = shot; processor.startSlit(shot)
        // Une caméra lente finit sa photo ; une caméra muette pendant six secondes ne doit pas bloquer le déclencheur.
        scope.launch {
            while (slitShot === shot) { val before = _slit.value; delay(6000); if (slitShot === shot && _slit.value == before) { processor.cancelSlit(shot); break } }
        }
    }

    private fun done(events: List<EngineEvent>) {
        shooting = false
        _state.update { it.copy(recording = RecordingState.Idle, poses = poses()) }
        events.forEach(_events::tryEmit)
        catchUp()
    }

    /** Dimensions réelles du fichier, une fois sa rotation appliquée. */
    private fun displaySize(uri: android.net.Uri): PixelSize? {
        val r = android.media.MediaMetadataRetriever()
        return try {
            r.setDataSource(app, uri)
            fun int(key: Int) = r.extractMetadata(key)?.toIntOrNull()
            val w = int(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH) ?: return null
            val h = int(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT) ?: return null
            Framing.rotated(w, h, int(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION) ?: 0)
        } catch (e: Exception) { Log.w(TAG, "Dimensions", e); null } finally { r.release() }
    }

    // --- Surveillance

    private fun onThermal(status: Int) {
        val now = status >= PowerManager.THERMAL_STATUS_SEVERE
        if (now == hot) return
        hot = now; processor.tier = if (hot) QualityTier.ECO else tier
        _state.update { it.copy(thermalThrottled = hot) }
        if (hot) _events.tryEmit(EngineEvent.ThermalWarning)
    }

    private fun measure() {
        val s = processor.stats.take(1f)
        val rt = Runtime.getRuntime()
        _diagnostics.value = Diagnostics(
            previewFps = s[1], inputFps = s[0], recordFps = if (_state.value.recording is RecordingState.Active) s[2] else 0f, renderMs = s[3],
            droppedFrames = processor.stats.dropped, resolution = _state.value.output?.toString().orEmpty(),
            thermal = if (Build.VERSION.SDK_INT >= 29) app.getSystemService(PowerManager::class.java).currentThermalStatus.toString() else "n/a",
            memoryMb = ((rt.totalMemory() - rt.freeMemory() + Debug.getNativeHeapAllocatedSize()) / 1_048_576).toInt(),
            scan = ScanReport(processor.scanned, watched),
        )
    }

    companion object {
        private const val TAG = "IrolumaCamera"
        /** Délai laissé aux images pour revenir avant de relancer la caméra. */
        private const val RETURN_MS = 1_200L
        private const val READING_NS = 200_000_000L
        private const val STALL_NS = 8_000_000_000L
        private const val STABLE_NS = 12_000_000_000L
        private const val MAX_ATTEMPTS = 5
        /** Un seul album pour les vidéos et les photos développées. */
        const val FOLDER = "DCIM/IROLUMA"
        /** Les originaux rejoignent les autres prises du téléphone. */
        const val CAMERA_ROLL = "DCIM/Camera"
    }
}
