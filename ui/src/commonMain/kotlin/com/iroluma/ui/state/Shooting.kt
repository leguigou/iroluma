package com.iroluma.ui.state

import com.iroluma.core.camera.*
import com.iroluma.core.data.*
import com.iroluma.core.look.*
import com.iroluma.core.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

/** Prise de vue : déclencheur, modes, formats, lumière, réglages manuels, et ce que le moteur répond. */
class Shooting internal constructor(private val app: AppModel, private val scope: CoroutineScope) {
    /** Appelé une fois, au démarrage : rend la caméra telle qu'on l'a laissée, puis relaie réglages et événements. */
    internal fun start() {
        scope.launch {
            // Les derniers réglages d'abord, la caméra ensuite : elle s'ouvre telle qu'on l'a laissée.
            app.settings.filterNotNull().first().lastShot.let { l -> _manual.value = l.manual; app.camera.setManual(l.manual); app.camera.restore(l.zoom, l.ev) }
            launch { remember() }
            app.settings.filterNotNull().map(::captureConfig).distinctUntilChanged().collect { app.camera.configure(it) }
        }
        scope.launch { combine(app.settings.filterNotNull().map { it.flash }, _lamp) { f, l -> f to l }.distinctUntilChanged().collect { (f, l) -> app.camera.setLight(f, l) } }
        // La lampe chauffe et vide la batterie : elle ne se rallume jamais seule en revenant à la vidéo ou à la caméra arrière.
        scope.launch { app.engine.map { it.active.mode == CaptureMode.VIDEO && it.capabilities.flash }.distinctUntilChanged().collect { if (!it) _lamp.value = false } }
        scope.launch { app.settings.filterNotNull().map { (it.finder != Finder.NONE).let { f -> (f || showsDistance(it)) to f } }.distinctUntilChanged().collect { (on, light) -> app.camera.setReading(on, light) } }
        scope.launch { app.settings.filterNotNull().map { it.quality }.distinctUntilChanged().collect { app.camera.setQuality(it) } }
        scope.launch { app.camera.events.collect(::onEvent) }
    }

    private val _manual = MutableStateFlow(ManualControls())
    val manual: StateFlow<ManualControls> = _manual
    private val _lamp = MutableStateFlow(false)
    /** Lampe allumée en vidéo. Jamais mémorisée d'une séance à l'autre. */
    val lamp: StateFlow<Boolean> = _lamp

    private val _sheet = MutableStateFlow(false)
    /** La feuille des poses, agrandie à la demande. Repliée, elle ne couvre rien de l'image. */
    val sheet: StateFlow<Boolean> = _sheet
    fun toggleSheet() { app.tick(); _sheet.update { !it } }

    /** Zoom, exposition et réglages manuels, une fois le geste terminé. */
    private suspend fun remember() {
        combine(app.engine.filter { it.status == EngineStatus.RUNNING }, _manual) { e, m -> LastShot(e.zoom, e.ev, m) }.distinctUntilChanged().collectLatest { l ->
            delay(800)
            if (app.settings.value?.lastShot != l) app.platform.settings.update { it.copy(lastShot = l) }
        }
    }
    fun setManual(t: (ManualControls) -> ManualControls) { _manual.update(t); app.camera.setManual(_manual.value) }

    // --- Capture
    fun shutter() {
        // Comme sur un appareil : déclencher range la photo qu'on regardait et prend la suivante.
        app.reveal.dismiss(); _sheet.value = false
        // Une touche de volume peut déclencher pendant la recherche : la touche d'arrêt ne doit jamais rester masquée.
        if (app.codes.scanning.value) return app.codes.scan(false)
        if (app.camera.slit.value != null) { haptic(); return app.camera.hurrySlit() }
        val s = app.settings.value ?: return
        val e = app.engine.value
        when (val r = e.recording) {
            is RecordingState.Active -> if (r.paused) { haptic(); app.camera.resumeRecording() } else pause()
            RecordingState.Idle -> {
                if (e.status != EngineStatus.RUNNING) return
                if (app.platform.freeSpaceBytes() < MIN_FREE_BYTES) return app.say(Notice.NO_SPACE)
                if (framed(s).capture.mode == CaptureMode.PHOTO) {
                    // Le viseur passe encore d'un mode à l'autre.
                    if (e.active.mode != CaptureMode.PHOTO) return
                    shutterFeedback(); app.closePanel()
                    val print = app.content.print(s); val frame = print?.frame
                    val written = app.content.written(s).copy(indicators = Indicators.OFF).let { if (frame == PrintFrame.MEMORY) it.copy(date = false, time = false, counter = false) else it }
                    val finish = if (print?.late != true) null else LookResolver.resolve(app.content.profile(Content.ORIGINAL), LookAdjustments(), watermark = s.watermark, overlay = written)
                    return app.camera.takePhoto(PhotoRequest(developed = frame != null || s.photoSaveMode != SaveMode.ORIGINAL, original = s.photoSaveMode != SaveMode.EFFECTS && frame != PrintFrame.SLIT, note = photoNote(s, e), print = print, finish = finish))
                }
                val mic = app.platform.permissions.value.microphone
                if (s.audio && mic == Permission.UNKNOWN) { app.platform.requestMicrophone(); return }
                if (s.audio && mic != Permission.GRANTED) app.say(Notice.MIC_DENIED)
                shutterFeedback()
                app.closePanel()
                app.camera.startRecording(RecordingRequest(audio = s.audio && mic == Permission.GRANTED, applyEffects = s.saveMode == SaveMode.EFFECTS))
            }
            else -> Unit
        }
    }
    private fun photoNote(s: AppSettings, e: EngineState): PhotoNote {
        val film = app.content.profile(s.profileId)
        val name = s.recipe?.takeIf { !s.recipeModified }?.name ?: film.name
        return PhotoNotes.of(Recipe("", name, s.profileId, s.adjustments, s.lens, frameId = framed(s).let(app.content::mount)?.takeIf { it.isFrame }?.id), film, app.content.lens(s.lens.id), s.luts.firstOrNull { it.id == s.adjustments.lutId }?.name, app.content.written(s).date, e, _manual.value,
            // Pendant que l'objectif cherche, sa distance ne veut rien dire.
            app.camera.reading.value.takeIf { it.focus != FocusState.SEARCHING }?.distance, app.content.mount(s)?.takeIf { it.isFrame })
    }
    private fun haptic() { if (app.settings.value?.haptics == true) app.platform.haptics.shutter() }
    private fun pause() { haptic(); app.camera.pauseRecording() }

    private var held = false
    /** Le doigt se pose : la prise démarre ou reprend tout de suite. */
    fun press() {
        val r = app.engine.value.recording
        held = app.camera.slit.value != null || r == RecordingState.Idle || (r as? RecordingState.Active)?.paused == true
        if (held) shutter()
    }
    /** Le doigt se lève. Un appui long filme tant qu'il dure ; un appui bref lance la prise mains libres, le suivant la suspend. */
    fun release(heldMs: Long) {
        val r = app.engine.value.recording
        if (r != RecordingState.Starting && (r as? RecordingState.Active)?.paused != false) return
        if (!held || heldMs >= HOLD_MS) pause()
    }
    /** Clôt la vidéo, en cours ou suspendue. */
    fun finish() { if (app.engine.value.recording is RecordingState.Active) { shutterFeedback(); app.camera.stopRecording() } }

    fun captureConfig(s: AppSettings) = framed(s).capture.copy(rawVideo = s.saveMode != SaveMode.EFFECTS)

    /** Formats que le cadre en place permet. */
    fun shapes(s: AppSettings) = app.content.mount(s)?.shapes ?: AspectFormat.SHAPES
    /** Place du format en vigueur dans [shapes]. */
    fun shapeIndex(s: AppSettings) = framed(s).capture.format.let { f -> shapes(s).let { l -> l.indexOf(f).takeIf { it >= 0 } ?: l.indexOf(f.oriented(false)) } }
    /** Le format d'une carte a un sens ; les autres suivent le téléphone et se lisent dans le sens large. */
    fun shapeLabels(s: AppSettings) = shapes(s).map { if (app.content.mount(s)?.cards?.isNotEmpty() == true) it.label else it.oriented(true).label }

    /**
     * Réglages en vigueur. Un cadre impose son format, sans toucher aux choix enregistrés :
     * ils reviennent quand on le retire. Quand il réunit plusieurs poses, date et signature vont sur la photo finie, pas sur chacune.
     * En photo, les témoins de vidéo s'effacent aussi.
     */
    fun framed(s: AppSettings): AppSettings {
        val f = app.content.print(s) ?: return if (s.capture.mode == CaptureMode.PHOTO) s.copy(overlay = s.overlay.still) else s
        val c = s.capture.copy(mode = CaptureMode.PHOTO, format = f.card?.shape ?: f.frame.shape(s.capture.format), fixed = f.card != null)
        return if (f.late) s.copy(capture = c, watermark = false, overlay = Overlay(tape = false)) else s.copy(capture = c, overlay = s.overlay.still)
    }

    /** L'échelle de distance remplace, en photo, la réserve de film. Elle disparaît sans témoins, et laisse sa place à la feuille d'un cadre à plusieurs poses. */
    fun showsDistance(s: AppSettings) = s.overlay.indicators != Indicators.OFF && framed(s).capture.mode == CaptureMode.PHOTO && app.content.print(s)?.gathered != true

    fun setMode(mode: CaptureMode) {
        if (app.settings.value?.let { app.content.profile(it.profileId).photoOnly } == true) return app.say(Notice.PHOTO_ONLY)
        if (app.engine.value.recording.isBusy) return app.say(Notice.LOCKED)
        app.reveal.dismiss(); app.click(); app.edit { app.content.withMode(it, mode) }
    }

    /** Photo : désactivé, automatique, forcé. Vidéo : lampe allumée ou éteinte, aussi pendant une prise. */
    fun nextLight() {
        val e = app.engine.value; if (!e.capabilities.flash) return app.say(Notice.UNSUPPORTED)
        // Un flash ne part pas quand la pose est réglée à la main.
        if (e.active.mode == CaptureMode.PHOTO && manual.value.manualExposure) return app.say(Notice.FLASH_MANUAL)
        app.click()
        if (e.active.mode == CaptureMode.VIDEO) { _lamp.update { !it }; return app.say(if (_lamp.value) Notice.LAMP_ON else Notice.LAMP_OFF) }
        val next = when (app.settings.value?.flash ?: return) { FlashMode.OFF -> FlashMode.AUTO; FlashMode.AUTO -> FlashMode.ON; FlashMode.ON -> FlashMode.OFF }
        app.edit { it.copy(flash = next) }
        app.say(when (next) { FlashMode.OFF -> Notice.FLASH_OFF; FlashMode.AUTO -> Notice.FLASH_AUTO; FlashMode.ON -> Notice.FLASH_ON })
    }

    private fun shutterFeedback() {
        if (app.settings.value?.haptics == true) app.platform.haptics.shutter()
        val s = app.settings.value ?: return
        // En vidéo, le bruit est réservé à l'arrêt, sauf si le micro est coupé : au démarrage il s'entendrait dans la prise.
        val quietTake = !s.audio || app.platform.permissions.value.microphone != Permission.GRANTED
        val sound = s.soundOf(app.content.gear(framed(s)))
        if (s.shutterSound && sound != ShutterSound.NONE && (app.engine.value.recording is RecordingState.Active || app.engine.value.active.mode == CaptureMode.PHOTO || quietTake)) app.platform.sounds.shutter(sound)
    }
    /** Aussi pendant une pause : la vidéo continue avec l'autre caméra, dans le même fichier. */
    fun switchCamera() {
        val r = app.engine.value.recording
        if (r.isBusy && (r as? RecordingState.Active)?.paused != true) return app.say(Notice.LOCKED)
        app.reveal.dismiss(); app.click(); setManual { ManualControls() }
        app.edit { s -> s.withCapture { it.copy(facing = if (it.facing == LensFacing.BACK) LensFacing.FRONT else LensFacing.BACK, lensId = null) } }
    }

    private var rawPhoto: CapturedMedia? = null
    private suspend fun onEvent(e: EngineEvent) {
        when (e) {
            is EngineEvent.CodeRead -> app.codes.onCode(e.text)
            is EngineEvent.Saved -> {
                val s = app.settings.value ?: return
                val m = e.media
                // L'original d'une photo rejoint la galerie du téléphone ; la planche ne montre que la photo développée, qui suit et s'en souvient.
                if (m.photo && !e.applyEffects && s.photoSaveMode == SaveMode.BOTH) { rawPhoto = m; return }
                // Une photo qui réunit plusieurs poses n'a pas d'« original » unique.
                val raw = rawPhoto?.takeIf { m.photo && app.content.print(s)?.gathered != true }; rawPhoto = null
                val both = s.saveMode == SaveMode.BOTH && !e.applyEffects && !m.photo
                val now = app.platform.nowMs()
                val entry = MediaEntry("m$now", m.uri, now, m.durationMs, m.sizeBytes, m.width, m.height,
                    if (e.applyEffects) MediaKind.DEVELOPED else MediaKind.ORIGINAL, s.profileId, s.adjustments, s.lens, photo = m.photo, original = raw?.uri, originalBytes = raw?.sizeBytes ?: 0, frameId = app.content.mount(s)?.takeIf { it.isFrame }?.id)
                    .marked(e.applyEffects && s.watermark, if (e.applyEffects) app.content.written(s) else Overlay())
                // Avant la planche : la miniature sait ainsi qu'elle attend la nouvelle image.
                app.reveal.offer(entry)
                // La prise et sa demande de développement s'écrivent d'un bloc.
                val job = if (both) app.developments.newJob(entry, s, s.profileId, s.adjustments, s.lens) else null
                app.platform.media.edit { l -> l.copy(entries = l.entries.filter { it.uri != entry.uri } + entry, jobs = l.jobs + listOfNotNull(job)) }
                app.platform.beta.took(m.photo)
                val guest = app.platform.referral.state.value.guest
                if (guest) app.platform.referral.take()
                // La cinquième prise peut déjà avoir annoncé la période offerte : ne pas l'effacer.
                // Montrée en grand, la photo porte déjà ce message sous elle.
                if (!guest) { if (app.reveal.fresh.value?.open != true) app.say(Notice.SAVED) } else if (app.platform.referral.state.value.guest) app.say(Notice.GUEST_TAKE)
                job?.let { app.developments.launchJob(it) }
            }
            is EngineEvent.Failed -> app.say(when (e.error) {
                RecordError.NO_SPACE -> Notice.NO_SPACE
                RecordError.INTERRUPTED -> Notice.INTERRUPTED
                RecordError.NO_DATA -> Notice.TOO_SHORT
                else -> Notice.FAILED
            })
            EngineEvent.AudioLost -> app.say(Notice.AUDIO_LOST)
            EngineEvent.ThermalWarning -> app.say(Notice.HEAT)
            EngineEvent.SwitchRefused -> {
                val f = app.engine.value.active.facing
                app.edit { s -> if (s.capture.facing == f) s else s.withCapture { it.copy(facing = f, lensId = null) } }
                app.say(Notice.SWITCH_REFUSED)
            }
            EngineEvent.WideRefused -> app.say(Notice.WIDE_REFUSED)
            is EngineEvent.FocusResult -> Unit
        }
    }

    private companion object { const val HOLD_MS = 400L; const val MIN_FREE_BYTES = 250L * 1024 * 1024 }
}
