package com.iroluma.app

import com.iroluma.core.camera.*
import com.iroluma.core.data.*
import com.iroluma.core.look.*
import com.iroluma.core.model.*
import com.iroluma.ui.design.lens
import com.iroluma.ui.state.*
import java.io.File
import kotlin.test.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import org.junit.Test

class AppModelTest {
    private val content = runBlocking { Content.load { File("../ui/src/commonMain/composeResources/files/$it").readText() } }
    private fun model(p: DemoPlatform) = AppModel(p, content, CoroutineScope(Dispatchers.Unconfined))

    @Test fun shutterStartsAndStops() {
        val p = DemoPlatform(); val m = model(p)
        m.shooting.shutter(); assertIs<RecordingState.Active>(m.engine.value.recording)
        m.shooting.finish(); assertEquals(RecordingState.Idle, m.engine.value.recording)
    }

    /** Sans passer par « Filmer un QR Code » : le viseur propose, l'utilisateur décide. */
    @Test fun codeSeenByTheViewfinderIsOffered() = runBlocking {
        val p = DemoPlatform(); val m = model(p); val code = BodyCode.LINK + "v=1&n=Azur&m=cfcdca&c=204a70"
        p.camera.events.emit(EngineEvent.CodeRead("https://example.com")); assertNull(m.codes.found.value)
        p.camera.events.emit(EngineEvent.CodeRead(code)); assertEquals("Azur", m.codes.found.value?.name); assertEquals(Screen.Camera, m.screen.value)
        m.codes.dismissFound(); p.camera.events.emit(EngineEvent.CodeRead(code)); assertNull(m.codes.found.value, "refusé, il ne revient pas aussitôt")
        p.now += 10_000; p.camera.events.emit(EngineEvent.CodeRead(code)); assertEquals("Azur", m.codes.found.value?.name, "visé de nouveau plus tard"); m.codes.dismissFound()
        val other = "https://iroluma.deloffre.fr/r/#v=1&n=Zoe&f=jade-400"
        p.camera.events.emit(EngineEvent.CodeRead(other)); m.codes.openFound(); assertEquals(Screen.RecipeReceived, m.screen.value); assertNull(m.codes.found.value)
        m.back(); m.shooting.shutter(); p.camera.events.emit(EngineEvent.CodeRead(other)); assertNull(m.codes.found.value, "jamais pendant une prise")
    }

    @Test fun clearingTheCacheSaysSo() = runBlocking {
        val p = DemoPlatform(); val m = model(p)
        m.gallery.readStorage(); assertEquals(103_400_000L, m.gallery.storage.value?.used)
        m.gallery.clearCache(); assertEquals(0L, m.gallery.storage.value?.used); assertEquals(Notice.CACHE_CLEARED, m.notice.value?.second)
    }

    @Test fun storageCountsOnlyWhatTheAppRecorded() {
        fun e(id: String, bytes: Long, kind: MediaKind, photo: Boolean, ms: Long = 0) = MediaEntry(id, id, 0, ms, bytes, 1, 1, kind, photo = photo)
        val l = listOf(e("a", 10, MediaKind.DEVELOPED, true), e("b", 20, MediaKind.ORIGINAL, false, 1000), e("c", 30, MediaKind.DEVELOPED, false, 2000), e("d", 99, MediaKind.IMPORTED, false, 9000))
        assertEquals(MediaUsage(1, 10), MediaUsage.of(l) { it.photo }); assertEquals(MediaUsage(2, 50, 3000), MediaUsage.of(l) { !it.photo })
    }

    @Test fun onlyTemporaryFilesInUseAreKept() {
        val dir = java.nio.file.Files.createTempDirectory("cache").toFile(); val now = System.currentTimeMillis()
        fun file(name: String, n: Int, age: Long = 3_600_000) = java.io.File(dir, name).apply { parentFile.mkdirs(); writeBytes(ByteArray(n)); setLastModified(now - age) }
        file("updates/iroluma.apk", 100); file("develop-1.mp4", 20); file("share/a.png", 3); file("photo1.jpg", 4); file("photo2.jpg", 5, 0)
        val c = CacheFiles(dir)
        assertEquals(mapOf(CacheKind.UPDATES to 100L, CacheKind.EXPORTS to 20L, CacheKind.SHARED to 3L, CacheKind.OTHER to 9L), c.sizes())
        assertEquals(107L, c.clear(setOf(CacheKind.EXPORTS), now)); assertEquals(listOf("develop-1.mp4", "photo2.jpg"), dir.list()!!.sorted())
        dir.deleteRecursively()
    }

    @Test fun cameraChangesDuringAPauseOnly() = runBlocking {
        val p = DemoPlatform(); val m = model(p); fun facing() = m.settings.value!!.capture.facing
        m.shooting.shutter(); m.shooting.switchCamera(); assertEquals(LensFacing.BACK, facing()); assertEquals(Notice.LOCKED, m.notice.value?.second)
        m.shooting.shutter(); assertTrue((m.engine.value.recording as RecordingState.Active).paused)
        m.shooting.switchCamera(); assertEquals(LensFacing.FRONT, facing()); assertTrue(m.engine.value.recording is RecordingState.Active)
        m.shooting.finish(); assertEquals(RecordingState.Idle, m.engine.value.recording)
    }

    @Test fun filmedBodyIsInstalledOnceThenDeleted() = runBlocking {
        val p = DemoPlatform(premiumOwned = false); val m = model(p); val code = BodyCode.LINK + "v=1&n=Azur&m=cfcdca&c=204a70"
        repeat(2) {
            m.codes.scan(true); p.camera.events.emit(EngineEvent.CodeRead(code))
            assertEquals(Screen.Body(null), m.screen.value); m.workshop.keepBody(); assertEquals(Screen.Camera, m.screen.value)
        }
        val b = m.settings.value!!.customBodies.single(); assertEquals(b.id, m.settings.value!!.themeId); assertEquals("Azur", m.workshop.bodyName(m.settings.value!!))
        // Remettre les réglages à zéro ne fait pas perdre un boîtier.
        m.resetAll(); assertEquals(1, m.settings.value!!.bodies.size)
        m.edit { it.copy(themeId = b.id) }; m.workshop.deleteBody(b)
        assertTrue(m.settings.value!!.bodies.isEmpty()); assertEquals("heritage", m.settings.value!!.themeId)
    }

    @Test fun filmedOverlayIsKeptOnceNamedAndDeleted() = runBlocking {
        val p = DemoPlatform(premiumOwned = false); val m = model(p); fun s() = m.settings.value!!
        val t = OverlayCode.encode(Overlay(DisplayStyle.CAMCORDER, date = true, tape = false, captions = listOf(Caption("NICE 87"))), "Nice")
        p.camera.events.emit(EngineEvent.CodeRead(t.link)); assertEquals(FoundKind.OVERLAY, m.codes.found.value?.kind); assertEquals("Nice", m.codes.found.value?.name); m.codes.dismissFound()
        repeat(2) {
            m.codes.scan(true); p.camera.events.emit(EngineEvent.CodeRead(t.link))
            assertEquals(Screen.OverlayCard(null), m.screen.value); m.workshop.keepOverlay(); assertEquals(Screen.Camera, m.screen.value)
        }
        assertEquals(t, s().templates.single()); assertEquals(t.overlay, s().overlay)
        m.workshop.renameOverlay(t.id, "Été"); assertEquals("Été", s().templates.single().name); assertEquals(t.id, s().templates.single().id)
        m.workshop.useOverlay(null); assertFalse(s().overlay.stamped); assertEquals(1, s().overlays.size)
        // Enregistrer son propre réglage ouvre sa fiche ; une seule année choisie garde le jour et le mois du moment.
        m.edit { it.copy(overlay = it.overlay.copy(date = true, year = 1987)) }; m.workshop.saveOverlay { "Incrustation $it" }
        val mine = s().templates.last(); assertEquals("Incrustation 1", mine.name); assertEquals(Screen.OverlayCard(mine.id), m.screen.value); assertEquals(mine.overlay, s().overlay); assertTrue(mine.overlay.month != null)
        m.resetAll(); assertEquals(2, s().overlays.size)
        m.workshop.deleteOverlay(mine.id); assertEquals(listOf(t.id), s().templates.map { it.id }); assertFalse(m.screen.value is Screen.OverlayCard)
        m.edit { it.copy(overlays = List(OverlayCode.MAX) { i -> OverlayCode.encode(Overlay(vivid = i), "n").code }) }; m.codes.receive(t.link); m.workshop.keepOverlay()
        assertEquals(Notice.OVERLAYS_FULL, m.notice.value?.second); assertEquals(OverlayCode.MAX, s().overlays.size)
    }

    /** Le site explique le parrainage puis renvoie ici ; rien ne part vers lui sans un geste. */
    @Test fun theSiteOpensTheReferralScreen() = runBlocking {
        val p = DemoPlatform(); val m = model(p)
        repeat(2) { m.codes.receive("iroluma://referral"); assertEquals(Screen.Referral, m.screen.value) }
        assertTrue(p.asked.isEmpty()); m.back(); assertEquals(Screen.Camera, m.screen.value)
        m.shooting.shutter(); m.codes.receive("iroluma://referral"); assertEquals(Screen.Camera, m.screen.value)
    }

    @Test fun holdingFilmsAndLettingGoPauses() {
        val m = model(DemoPlatform()); fun paused() = (m.engine.value.recording as RecordingState.Active).paused
        m.shooting.press(); assertFalse(paused()); m.shooting.release(2_000); assertTrue(paused())
        m.shooting.press(); assertFalse(paused()); m.shooting.release(900); assertTrue(paused())
        // Appui bref : la prise continue sans le doigt, l'appui suivant la suspend.
        m.shooting.press(); m.shooting.release(120); assertFalse(paused())
        m.shooting.press(); assertFalse(paused()); m.shooting.release(100); assertTrue(paused())
        m.shooting.finish(); assertEquals(RecordingState.Idle, m.engine.value.recording)
    }

    @Test fun lastSettingsComeBack() = runBlocking {
        val p = DemoPlatform(); val m = model(p)
        m.camera.setZoom(2f); m.camera.setExposure(-.5f); m.shooting.setManual { it.copy(whiteBalance = WhiteBalance.entries.last()) }
        val saved = withTimeout(5_000) { p.settings.settings.first { it.lastShot.zoom == 2f && it.lastShot.manual != ManualControls() } }
        val again = model(DemoPlatform(saved))
        assertEquals(2f to -.5f, again.engine.value.let { it.zoom to it.ev }); assertEquals(saved.lastShot.manual, again.shooting.manual.value)
    }

    @Test fun interruptedDevelopmentRestartsOnce() = runBlocking {
        val p = DemoPlatform()
        p.media.add(MediaEntry("lost", "x:1", 9_000, 5_000, 10, 1080, 1440, MediaKind.ORIGINAL, "jade-400", pending = true)); model(p)
        assertEquals("lost", p.exporter.last?.source?.id); assertEquals("jade-400", p.exporter.last?.look?.profile?.id)
        assertFalse(p.media.library.first().entries.first { it.id == "lost" }.pending)
    }

    /** L'application se ferme en plein développement : la demande revient entière, avec recadrage et coupe. */
    @Test fun interruptedExportComesBackAsItWasAsked() = runBlocking {
        val p = DemoPlatform(AppSettings(exportQuality = ExportQuality.entries.last())); val m = model(p); val s = m.settings.value!!
        val e = p.media.library.first().entries.first { it.kind == MediaKind.ORIGINAL }
        m.developments.develop(m.developments.newJob(e, s, "epoca-1980", LookAdjustments(intensity = .4f), LensChoice()).copy(format = AspectFormat.entries.last(), startMs = 1000, endMs = 3000))
        val asked = p.exporter.last!!; assertEquals(s.exportQuality, asked.quality)
        p.exporter.state.value = ExportState.Running(e.id, .4f, asked.jobId); assertEquals(1, p.media.library.first().jobs.single().tries)
        p.exporter.last = null; p.exporter.state.value = ExportState.Idle; model(p)
        assertEquals(asked.copy(look = p.exporter.last!!.look), p.exporter.last); assertEquals("epoca-1980", p.exporter.last!!.look.profile.id); assertEquals(.4f, p.exporter.last!!.look.adjustments.intensity)
    }

    @Test fun stoppedExportWaitsForADecision() = runBlocking {
        val p = DemoPlatform(); val m = model(p); val e = p.media.library.first().entries.first { it.kind == MediaKind.ORIGINAL }
        m.developments.develop(m.developments.newJob(e, m.settings.value!!, "jade-400", LookAdjustments(), LensChoice())); val id = p.exporter.last!!.jobId
        p.exporter.results.emit(ExportState.Failed(e.id, id)); assertEquals(Notice.EXPORT_FAILED, m.notice.value?.second); assertTrue(m.developments.jobs.value.single().stopped)
        p.exporter.last = null; model(p); assertNull(p.exporter.last, "un échec ne repart pas tout seul")
        m.developments.resumeJobs(); assertEquals(id, p.exporter.last?.jobId); assertFalse(m.developments.jobs.value.single().stopped)
        p.exporter.state.value = ExportState.Running(e.id, .1f, id); m.developments.cancelDevelopment(); assertTrue(m.developments.jobs.value.isEmpty()); assertEquals(1, p.exporter.cancelled)
    }

    @Test fun originalLeavesOnlyAfterTheNewVideoIsStored() = runBlocking {
        val p = DemoPlatform(); val m = model(p); val e = p.media.library.first().entries.first { it.kind == MediaKind.ORIGINAL }
        m.open(Screen.Player(e.id)); m.open(Screen.Develop(e.id))
        fun has() = m.library.value.any { it.id == e.id }
        m.developments.develop(m.developments.newJob(e, m.settings.value!!, "jade-400", LookAdjustments(), LensChoice()).copy(dropOriginal = true)); val id = p.exporter.last!!.jobId
        p.exporter.results.emit(ExportState.Failed(e.id, id)); assertTrue(has(), "un échec garde l'original")
        m.developments.resumeJobs(); p.exporter.results.emit(ExportState.Done(e.copy(id = "new", uri = "x:new", kind = MediaKind.DEVELOPED, sourceId = e.id), id))
        assertFalse(has()); assertEquals(Screen.Player("new"), m.screen.value, "l'écran ne reste pas sur une vidéo disparue")
    }

    @Test fun backupTravelsToAnotherPhone() = runBlocking {
        val recipe = Recipe("r1", "Été", "jade-400", LookAdjustments(intensity = .5f))
        val p = DemoPlatform(AppSettings(recipes = listOf(recipe), haptics = false)); val m = model(p)
        m.backups.save(m.backups.plan(m.settings.value!!, m.library.value, BackupChoice(projects = BackupScope.ALL)))
        assertEquals(Backups.Report(false, BackupResult(BackupEnd.DONE, 8)), m.backups.report.value); assertTrue(p.vault.name.endsWith(".iroluma"))
        // L'autre téléphone a déjà sa recette et une prise.
        val q = DemoPlatform(AppSettings(recipes = listOf(recipe.copy(id = "z", name = "Mienne")))); val n = model(q)
        q.media.edit { l -> l.copy(entries = l.entries.take(1)) }; q.vault.file = p.vault.file
        n.codes.receive(Backups.PREFIX + "content://x/1"); assertEquals(Screen.Restore, n.screen.value)
        q.vault.stop = 3; n.backups.restore(preferences = false, collection = true, projects = true)
        assertEquals(BackupResult(BackupEnd.DONE, 3, 4), n.backups.report.value?.result); assertTrue(n.settings.value!!.haptics, "préférences non demandées")
        assertEquals(listOf("Mienne", "Été"), n.settings.value!!.recipes.map { it.name })
        // Reprise : seuls les manquants arrivent.
        q.vault.stop = 99; n.backups.open("x"); n.backups.restore(true, true, true)
        assertEquals(BackupResult(BackupEnd.DONE, 4, 0), n.backups.report.value?.result); assertEquals(8, n.library.value.size); assertFalse(n.settings.value!!.haptics); assertEquals(2, n.settings.value!!.recipes.size)
        n.shooting.shutter(); n.codes.receive(Backups.PREFIX + "content://x/1"); assertEquals(Notice.LOCKED, n.notice.value?.second)
    }

    @Test fun leftoversGoAtTheNextStart() {
        val dir = java.nio.file.Files.createTempDirectory("cache").toFile(); val now = System.currentTimeMillis()
        fun file(name: String, age: Long) = java.io.File(dir, name).apply { parentFile.mkdirs(); writeBytes(ByteArray(3)); setLastModified(now - age) }
        file("develop-1.mp4", 60_000); file("develop-2.mp4", 0); file("share/a.iroluma", 90_000_000); file("share/b.png", 60_000); file("updates/x.apk", 90_000_000)
        CacheFiles(dir).sweep(now); assertEquals(listOf("a", "b").drop(1), java.io.File(dir, "share").list()!!.map { it.substringBefore('.') }); assertEquals(listOf("develop-2.mp4", "share", "updates"), dir.list()!!.sorted())
        dir.deleteRecursively()
    }

    @Test fun refusesToRecordWithoutSpace() {
        val p = DemoPlatform().apply { free = 1000 }; val m = model(p)
        m.shooting.shutter()
        assertEquals(RecordingState.Idle, m.engine.value.recording); assertEquals(Notice.NO_SPACE, m.notice.value?.second)
    }

    @Test fun sessionSettingsAreLockedWhileRecording() {
        val m = model(DemoPlatform(recording = true))
        m.capture { it.copy(format = AspectFormat.R1_1) }
        assertEquals(AspectFormat.R3_4, m.settings.value!!.capture.format); assertEquals(Notice.LOCKED, m.notice.value?.second)
    }

    @Test fun refusedSwitchFollowsTheRealCamera() = runBlocking {
        val p = DemoPlatform(AppSettings(capture = CaptureConfig(facing = LensFacing.FRONT))); val m = model(p)
        p.camera.state.value = p.camera.state.value.let { it.copy(active = it.active.copy(facing = LensFacing.BACK)) }
        p.camera.events.emit(EngineEvent.SwitchRefused)
        assertEquals(LensFacing.BACK, m.settings.value!!.capture.facing); assertEquals(Notice.SWITCH_REFUSED, m.notice.value?.second)
    }

    /** Un cadre appelle la photo et impose son format, sans effacer celui qu'on avait choisi. En vidéo il attend, puis revient. */
    @Test fun framesOnlyServeInPhotos() {
        val chosen = CaptureConfig(format = AspectFormat.R9_16)
        val p = DemoPlatform(AppSettings(capture = chosen)); val m = model(p)
        fun s() = m.settings.value!!
        assertTrue(m.films.selectFilm(content.profile("photobooth")))
        assertEquals(CaptureMode.PHOTO, m.shooting.captureConfig(s()).mode); assertEquals(AspectFormat.R3_4, m.shooting.captureConfig(s()).format); assertEquals(AspectFormat.R9_16, s().capture.format)
        m.shooting.setMode(CaptureMode.VIDEO); assertEquals(CaptureMode.VIDEO, m.shooting.captureConfig(s()).mode); assertEquals(AspectFormat.R9_16, m.shooting.captureConfig(s()).format); assertNull(m.films.look.value!!.print); assertEquals("photobooth", s().frameId)
        m.shooting.setMode(CaptureMode.PHOTO); assertEquals(PrintFrame.BOOTH, m.films.look.value!!.print?.frame)
        // Ni date ni signature sur chaque pose : elles vont sur la feuille.
        assertFalse(m.films.look.value!!.watermark); assertFalse(m.films.look.value!!.overlay.baked)
        repeat(3) { m.shooting.shutter() }
        assertEquals(3, m.engine.value.poses.size); p.camera.dropPose(); assertEquals(2, m.engine.value.poses.size)
        val asked = p.camera.photos.last(); assertEquals(PrintFrame.BOOTH, asked.print?.frame); assertTrue(asked.developed && asked.finish!!.watermark)
        m.films.selectFilm(content.profile("instant-camera")); m.shooting.shutter()
        assertEquals(PrintFrame.INSTANT, p.camera.photos.last().print?.frame); assertNull(p.camera.photos.last().finish)
        m.films.selectFrame(null); assertEquals(CaptureMode.PHOTO, m.shooting.captureConfig(s()).mode); assertEquals(AspectFormat.R9_16, m.shooting.captureConfig(s()).format); assertEquals("soleil-200", s().profileId, "le style suggéré part avec son cadre")
        // Pendant une vidéo, on ne pose pas de cadre : la caméra devrait se rouvrir.
        m.shooting.setMode(CaptureMode.VIDEO)
        m.shooting.shutter(); assertFalse(m.films.selectFilm(content.profile("instant-camera"))); assertEquals(Notice.LOCKED, m.notice.value?.second); assertEquals("soleil-200", s().profileId)
    }

    /** Cadre et pellicule se choisissent séparément : changer l'un ne touche jamais l'autre. */
    @Test fun frameAndFilmAreIndependent() {
        val p = feast(AppSettings(profileId = "mono-80")); val m = model(p)
        fun s() = m.settings.value!!
        fun look() = m.films.look.value!!
        assertTrue(m.films.selectFrame(m.content.profile("ev-midnight"))); assertEquals("mono-80", s().profileId); assertEquals("mono-80", look().profile.id); assertEquals("ev-midnight", s().frameId); assertTrue(look().print?.card != null)
        // Entre deux poses, la pellicule change, la feuille commencée reste.
        m.shooting.shutter(); m.films.selectFilm(content.profile("jade-400").takeIf { m.content.available(it.id) } ?: content.profile("super-8")); assertEquals(1, m.engine.value.poses.size); assertEquals("ev-midnight", s().frameId)
        // Le style suggéré se prend et se rend.
        val mine = s().profileId; m.films.frameStyle(true); assertEquals("ev-midnight", s().profileId); m.films.frameStyle(false); assertEquals(mine, s().profileId); assertEquals("ev-midnight", s().frameId)
        // Glisser sur l'image parcourt les pellicules, jamais les cadres.
        repeat(content.profiles.size) { m.films.stepFilm(1); assertFalse(m.content.profile(s().profileId).isFrame); assertFalse(m.content.profile(s().profileId).camcorder, s().profileId); assertEquals("ev-midnight", s().frameId) }
        // Les miroirs viennent du cadre, avec n'importe quelle pellicule.
        m.films.selectFilm(content.profile("mono-80")); m.films.selectFrame(content.profile("kaleido")); assertEquals("mono-80", look().profile.id); assertTrue(look().effects.mirrors > 0f)
        m.films.selectFrame(null); assertEquals(0f, look().effects.mirrors); assertNull(look().print); assertEquals("mono-80", s().profileId)
        // La photo se souvient des deux.
        m.films.selectFrame(content.profile("instant-camera")); runBlocking { p.camera.events.emit(EngineEvent.Saved(CapturedMedia("x:cadre", 0, 10, 3000, 4000, photo = true), applyEffects = true)) }
        m.library.value.first { it.uri == "x:cadre" }.let { assertEquals("mono-80" to "instant-camera", it.profileId to it.frameId) }
    }

    /** Un style de caméscope attend le retour en vidéo ; choisi exprès en photo, il reste. */
    @Test fun camcordersStayInVideo() {
        val m = model(DemoPlatform(AppSettings(profileId = "super-8"))); fun id() = m.settings.value!!.profileId
        m.films.selectFilm(content.profile("vhs-1995")); m.adjust { it.copy(grain = .7f) }
        m.shooting.setMode(CaptureMode.PHOTO); assertEquals("super-8", id()); m.shooting.setMode(CaptureMode.VIDEO); assertEquals("vhs-1995", id()); assertEquals(.7f, m.settings.value!!.adjustments.grain)
        m.shooting.setMode(CaptureMode.PHOTO); m.films.selectFilm(content.profile("mono-80")); m.shooting.setMode(CaptureMode.VIDEO); assertEquals("mono-80", id(), "le dernier choix l'emporte")
        m.shooting.setMode(CaptureMode.PHOTO); m.films.selectFilm(content.profile("vhs-1995")); assertEquals("vhs-1995", id()); m.adjust { it.copy(grain = .2f) }; assertEquals("vhs-1995", id())
        // Un négatif n'existe qu'en photo.
        m.films.selectFilm(content.profile("negative-color")); m.shooting.setMode(CaptureMode.VIDEO); assertEquals(Notice.PHOTO_ONLY, m.notice.value?.second)
    }

    /** Une recette retient la pellicule et le cadre ; celles d'avant gardent leur image. */
    @Test fun recipesRememberBoth() {
        val old = Recipe("o", "Avant", "photobooth"); val m = model(DemoPlatform(AppSettings(profileId = "mono-80", recipes = listOf(old))))
        fun s() = m.settings.value!!
        m.recipes.selectRecipe(old); assertEquals("photobooth" to "photobooth", s().profileId to s().frameId); assertFalse(s().recipeModified); assertEquals(PrintFrame.BOOTH, m.films.look.value!!.print?.frame)
        m.films.selectFrame(null); m.films.selectFilm(content.profile("super-8")); m.films.selectFrame(content.profile("postcard")); m.recipes.saveRecipe { "R$it" }
        val kept = s().recipes.last(); assertEquals("super-8" to "postcard", kept.profileId to kept.frameId); assertFalse(s().recipeModified); m.toCamera()
        m.films.selectFrame(content.profile("half-frame")); assertTrue(s().recipeModified); m.recipes.revertRecipe(); assertEquals("postcard", s().frameId); assertFalse(s().recipeModified)
        m.films.selectFrame(null); m.films.selectFilm(content.profile("mono-80")); m.codes.receive(RecipeCode.link(kept)); m.recipes.keepReceived(); assertEquals("super-8" to "postcard", s().profileId to s().frameId)
        m.codes.receive(RecipeCode.link(kept.copy(frameId = "ev-inconnu"))); assertNull(m.recipes.received.value!!.frameId)
    }

    /** Chaque pellicule photo dit ce qui se fait pose par pose et ce qui se pose une fois sur l'image finie. */
    @Test fun gatheredFilmsSignOnce() {
        val p = DemoPlatform(AppSettings(photoSaveMode = SaveMode.BOTH, overlay = Overlay(date = true, time = true, order = DateOrder.DMY))); val m = model(p)
        for (f in content.profiles.filter { it.frame != null }) {
            val frame = f.frame!!; m.films.selectFrame(null); assertTrue(m.films.selectFilm(f), f.id); assertEquals(CaptureMode.PHOTO, m.shooting.captureConfig(m.settings.value!!).mode); val before = p.camera.photos.size
            assertEquals(!frame.late, m.films.look.value!!.watermark, f.id); assertEquals(if (frame.late) false else true, m.films.look.value!!.overlay.stamped, f.id)
            m.shooting.shutter(); val r = p.camera.photos.last(); assertEquals(before + 1, p.camera.photos.size); assertEquals(frame, r.print?.frame); assertTrue(r.developed)
            assertEquals(frame.late, r.finish != null, f.id); assertEquals(frame != PrintFrame.SLIT, r.original, f.id)
            // La bande de souvenirs date déjà chaque pose : la date du jour ne s'y ajoute pas, mais son ordre compte.
            r.finish?.let { assertEquals(frame != PrintFrame.MEMORY, it.overlay.date, f.id); assertEquals(DateOrder.DMY, it.overlay.order) }
            if (frame == PrintFrame.SLIT) { m.shooting.press(); assertNull(m.camera.slit.value, "le second appui achève la photo"); assertEquals(before + 1, p.camera.photos.size) }
            p.camera.state.value = p.camera.state.value.copy(poses = emptyList())
        }
    }

    /** L'ultra grand-angle muet ne disparaît plus en silence. */
    @Test fun aFailedWideLensSaysSo() = runBlocking { val p = DemoPlatform(); val m = model(p); p.camera.events.emit(EngineEvent.WideRefused); assertEquals(Notice.WIDE_REFUSED, m.notice.value?.second) }

    @Test fun eachFilmHasItsShutterSound() {
        val p = DemoPlatform(AppSettings(profileId = "photobooth")); val m = model(p); val film = content.profile("photobooth")
        m.shooting.shutter(); assertEquals(listOf(ShutterSound.BOOTH), p.played)
        m.films.setSound(film, ShutterSound.MEDIUM); m.shooting.shutter(); assertEquals(listOf(ShutterSound.BOOTH, ShutterSound.MEDIUM, ShutterSound.MEDIUM), p.played)
        // Le choix ne vaut que pour cette pellicule, et l'interrupteur général coupe tout.
        m.films.selectFilm(content.profile("instant-camera")); m.shooting.shutter(); assertEquals(ShutterSound.INSTANT, p.played.last())
        val n = p.played.size; m.edit { it.copy(shutterSound = false) }; m.shooting.shutter(); assertEquals(n, p.played.size)
        m.films.setSound(film, ShutterSound.BOOTH); assertTrue(m.settings.value!!.shutterSound && m.settings.value!!.filmSounds.isEmpty())
    }

    /** En vidéo, rien au démarrage si le micro enregistre : le bruit irait dans le film. */
    @Test fun shutterSoundStaysOutOfTheTake() {
        val p = DemoPlatform(AppSettings(profileId = "super-8")); val m = model(p)
        m.shooting.shutter(); assertTrue(p.played.isEmpty()); m.shooting.finish(); assertEquals(listOf(ShutterSound.CINE), p.played)
        val q = DemoPlatform(AppSettings(profileId = "super-8", audio = false)); model(q).shooting.shutter(); assertEquals(listOf(ShutterSound.CINE), q.played)
    }

    @Test fun deniedMicrophoneRecordsSilently() {
        val p = DemoPlatform().apply { permissions.value = PermissionState(Permission.GRANTED, Permission.BLOCKED) }; val m = model(p)
        m.shooting.shutter()
        assertEquals(false, (m.engine.value.recording as RecordingState.Active).hasAudio)
    }

    @Test fun savedVideoEntersLibraryAndBothModeDevelopsIt() = runBlocking {
        val p = DemoPlatform(AppSettings(saveMode = SaveMode.BOTH, profileId = "jade-400")); val m = model(p)
        p.camera.events.emit(EngineEvent.Saved(CapturedMedia("x:1", 5000, 10, 1080, 1440), applyEffects = false))
        val e = p.media.library.first().entries.last()
        assertEquals(MediaKind.ORIGINAL, e.kind); assertEquals("jade-400", p.exporter.last?.look?.profile?.id); assertEquals(e, p.exporter.last?.source)
        assertEquals(Notice.SAVED, m.notice.value?.second)
    }

    @Test fun photoModeTakesPhotosAndNeverRecords() = runBlocking {
        val p = DemoPlatform(AppSettings(profileId = "jade-400")); val m = model(p)
        val before = p.media.library.first().entries.size
        m.shooting.setMode(CaptureMode.PHOTO); m.shooting.shutter()
        val asked = p.camera.photos.single(); assertEquals(PhotoRequest(developed = true, original = true), asked.copy(note = null))
        assertEquals("jade-400", RecipeCode.parse(PhotoNotes.link(asked.note?.text)!!)?.filmId); assertEquals(RecordingState.Idle, m.engine.value.recording)
        val shot = CapturedMedia("x:1", 0, 10, 3000, 4000, photo = true)
        p.camera.events.emit(EngineEvent.Saved(shot, applyEffects = false)); p.camera.events.emit(EngineEvent.Saved(shot.copy(uri = "x:2"), applyEffects = true))
        val l = p.media.library.first().entries; assertEquals(before + 1, l.size, "l'original reste dans la galerie du téléphone")
        assertTrue(l.last().photo); assertEquals("x:2" to MediaKind.DEVELOPED, l.last().uri to l.last().kind)
        assertEquals("x:1", l.last().original); m.gallery.deleteSpareOriginals(); assertNull(m.library.value.first { it.uri == "x:2" }.original)
        // La photo est déjà développée : rien ne part au laboratoire vidéo.
        assertNull(p.exporter.last)
        m.shooting.setMode(CaptureMode.VIDEO); m.shooting.shutter(); assertTrue(m.engine.value.recording is RecordingState.Active)
    }

    @Test fun originalPhotoIsKeptUnlessTurnedOff() = runBlocking {
        assertEquals(SaveMode.BOTH, AppSettings().photoSaveMode)
        val p = DemoPlatform(AppSettings(profileId = "jade-400", photoSaveMode = SaveMode.EFFECTS)); val m = model(p); val before = p.media.library.first().entries.size
        m.shooting.setMode(CaptureMode.PHOTO); m.shooting.shutter(); assertEquals(PhotoRequest(developed = true, original = false), p.camera.photos.single().copy(note = null))
        p.camera.events.emit(EngineEvent.Saved(CapturedMedia("x:1", 0, 10, 3000, 4000, photo = true), applyEffects = true))
        val l = p.media.library.first().entries; assertEquals(before + 1, l.size); assertNull(l.last().original)
        // L'ancien choix « originale seule » garde désormais les deux ; « développée seule » reste coupé.
        fun kept(s: SaveMode) = model(DemoPlatform(AppSettings(version = 11, photoSaveMode = s))).settings.value!!.photoSaveMode
        assertEquals(SaveMode.BOTH, kept(SaveMode.ORIGINAL)); assertEquals(SaveMode.EFFECTS, kept(SaveMode.EFFECTS))
    }

    /** Les mesures ne sont relevées que pour un viseur qui les montre. */
    @Test fun readingsOnlyForAFinder() {
        val p = DemoPlatform(); val m = model(p); assertFalse(p.camera.readings)
        m.edit { it.copy(finder = Finder.REFLEX_82) }; assertTrue(p.camera.readings)
        m.edit { it.copy(finder = Finder.NONE) }; assertFalse(p.camera.readings)
        // En photo, l'échelle de distance suffit : pas de mesure de lumière, et rien si les témoins sont coupés.
        m.edit { it.copy(capture = it.capture.copy(mode = CaptureMode.PHOTO)) }; assertTrue(p.camera.readings && !p.camera.metering)
        m.edit { it.copy(overlay = it.overlay.copy(indicators = Indicators.OFF)) }; assertFalse(p.camera.readings)
    }

    @Test fun premiumFilmOpensOfferInFreeVersion() {
        val m = model(DemoPlatform(premiumOwned = false))
        m.films.selectFilm(content.profile("night-800"))
        assertEquals(Screen.Premium, m.screen.value); assertEquals("soleil-200", m.settings.value!!.profileId)
        m.back(); m.films.stepFilm(1); assertFalse(content.profile(m.settings.value!!.profileId).premium)
    }

    @Test fun changingFilmKeepsBodyAndGlobalTweaks() {
        val m = model(DemoPlatform(AppSettings(themeId = "heritage", adjustments = LookAdjustments(grain = .9f), overlay = Overlay(date = true))))
        m.films.selectFilm(content.profile("super-8"))
        val s = m.settings.value!!
        assertEquals("heritage", s.themeId); assertNull(s.adjustments.grain); assertTrue(s.overlay.date)
    }

    @Test fun eachFilmKeepsItsOwnAdjustments() {
        val m = model(DemoPlatform()); fun s() = m.settings.value!!
        fun pick(id: String) = m.films.selectFilm(content.profile(id))
        pick("super-8"); m.adjust { it.copy(intensity = .4f, imperfections = 2f) }
        pick("mono-80"); assertEquals(1f, s().adjustments.intensity); assertEquals(1f, s().adjustments.imperfections)
        m.adjust { it.copy(intensity = .7f, grain = .5f) }
        pick("super-8"); assertEquals(.4f, s().adjustments.intensity); assertEquals(2f, s().adjustments.imperfections); assertNull(s().adjustments.grain)
        pick("super-8"); assertEquals(.4f, s().adjustments.intensity)
        pick("mono-80"); assertEquals(.7f, s().adjustments.intensity); assertEquals(.5f, s().adjustments.grain)
    }

    @Test fun recipeDoesNotOverwriteFilmAdjustments() {
        val m = model(DemoPlatform()); fun s() = m.settings.value!!
        m.films.selectFilm(content.profile("super-8")); m.adjust { it.copy(intensity = .3f) }; m.recipes.saveRecipe { "R$it" }
        m.films.selectFilm(content.profile("mono-80")); m.films.selectFilm(content.profile("super-8")); assertEquals(.3f, s().adjustments.intensity)
        m.adjust { it.copy(intensity = .8f) }
        m.recipes.selectRecipe(s().recipes.first()); assertEquals(.3f, s().adjustments.intensity)
        m.films.selectFilm(content.profile("super-8")); assertEquals(.8f, s().adjustments.intensity)
    }

    @Test fun recipesAreNumberedAndSurviveReset() {
        val m = model(DemoPlatform())
        repeat(2) { m.recipes.saveRecipe { n -> "Recette $n" } }
        assertEquals(listOf("Recette 1", "Recette 2"), m.settings.value!!.recipes.map { it.name })
        m.resetAll(); assertEquals(2, m.settings.value!!.recipes.size)
    }

    @Test fun startupFilmReplacesLastUsed() {
        assertEquals("mono-80", model(DemoPlatform(AppSettings(defaultProfileId = "mono-80", profileId = "jade-400"))).settings.value!!.profileId)
    }

    @Test fun lensIsIndependentAndGivesTheFormatBack() {
        val m = model(DemoPlatform()); fun s() = m.settings.value!!
        m.films.selectLens(content.lens("swirl")); m.edit { it.withLensIntensity(.4f) }
        m.films.selectFilm(content.profile("jade-400")); assertEquals(LensChoice("swirl", .4f), s().lens)
        m.films.selectLens(content.lens("anamorphic")); assertEquals(AspectFormat.R239_1, s().capture.format); assertEquals(1f, s().lens.intensity)
        assertTrue(m.films.look.value!!.optics.streak > 0f)
        m.films.selectLens(content.lens("swirl")); assertEquals(AspectFormat.R3_4, s().capture.format); assertEquals(.4f, s().lens.intensity)
        // Un format choisi à la main reste en place.
        m.films.selectLens(content.lens("anamorphic")); m.capture { it.copy(format = AspectFormat.R1_1) }
        m.films.selectLens(content.lens("classic-35")); assertEquals(AspectFormat.R1_1, s().capture.format)
    }

    @Test fun recipeCarriesItsLens() {
        val m = model(DemoPlatform()); fun s() = m.settings.value!!
        m.films.selectLens(content.lens("soft-mist")); m.edit { it.withLensIntensity(.6f) }; m.recipes.saveRecipe { "R$it" }
        m.films.selectLens(content.lens("classic-35")); m.recipes.selectRecipe(s().recipes.first())
        assertEquals(LensChoice("soft-mist", .6f), s().lens)
    }

    @Test fun signatureOnlyLeavesWithPremium() {
        val free = model(DemoPlatform(AppSettings(watermark = false), premiumOwned = false))
        assertTrue(free.films.look.value!!.watermark); free.toggleWatermark(false); assertEquals(Screen.Premium, free.screen.value)
        val paid = model(DemoPlatform()); assertTrue(paid.films.look.value!!.watermark)
        paid.toggleWatermark(false); assertFalse(paid.films.look.value!!.watermark)
    }

    @Test fun sharingSignsOnlyWhatNeedsIt() {
        val p = DemoPlatform(); val m = model(p); fun e(id: String) = m.library.value.first { it.id == id }
        m.sharing.share(e("m0")); assertEquals("demo:0", p.sent.last()); assertTrue(p.copies.isEmpty(), "déjà signée : part telle quelle")
        m.sharing.share(e("m2")); assertEquals("copie:m2", p.sent.last())
        p.copies.last().let { assertTrue(it.watermark); assertEquals(Corner.TOP_LEFT, it.markAt); assertEquals(Content.ORIGINAL, it.profile.id); assertFalse(it.overlay.baked) }
        val alien = e("m2").copy(kind = MediaKind.IMPORTED); m.sharing.share(alien); assertEquals("demo:2", p.sent.last(), "une vidéo importée ne se signe pas")
        assertNull(m.sharing.preparing.value); assertEquals(9 - 1, m.library.value.size, "la planche ne garde pas la copie"); assertEquals(3, p.sent.size)
    }

    @Test fun sharingFollowsTheSignatureSetting() {
        fun sent(premium: Boolean): String { val p = DemoPlatform(AppSettings(watermark = false), premiumOwned = premium); val m = model(p); m.sharing.share(m.library.value.first { it.id == "m2" }); return p.sent.single() }
        assertEquals("demo:2", sent(true), "signature coupée : le fichier intact"); assertEquals("copie:m2", sent(false), "sans Premium, elle reste")
    }

    @Test fun unfinishedCopyIsNeverShared() {
        val p = DemoPlatform(); val m = model(p); val e = m.library.value.first { it.id == "m2" }
        p.holdCopy = .4f; m.sharing.share(e); assertEquals(.4f, m.sharing.preparing.value)
        m.sharing.share(e); assertEquals(1, p.copies.size, "un seul envoi à la fois")
        m.sharing.cancel(); assertNull(m.sharing.preparing.value); assertTrue(p.sent.isEmpty(), "annulée ou écran quitté : rien ne part")
        p.holdCopy = null; p.copyFails = true; m.sharing.share(e); assertEquals(Notice.PUBLISH_FAILED, m.notice.value?.second); assertTrue(p.sent.isEmpty())
        // Un développement en cours garde l'encodeur : la copie attend son tour.
        p.copyFails = false; p.copies.clear(); p.exporter.state.value = ExportState.Running("x", .5f); m.sharing.share(e); assertTrue(p.copies.isEmpty())
        p.exporter.state.value = ExportState.Idle; assertEquals("copie:m2", p.sent.last())
    }

    @Test fun sortingStaysInTheReel() {
        val m = model(DemoPlatform()); val ids = m.library.value.map { it.id }; val g = m.gallery
        assertEquals(ids, g.order(ids[0])); m.library.value.filter { it.favorite }.let { f ->
            g.showFavorites(true); assertEquals(f.map { it.id }, g.order(f.first().id)); assertEquals(ids, g.order(ids.first { id -> f.none { it.id == id } }), "hors des favoris, toute la planche")
        }
        g.openGallery(); assertFalse(g.favorites.value); m.open(Screen.Player(ids[0])); g.turnTo(ids[1]); assertEquals(Screen.Player(ids[1]), m.screen.value)
        g.deleteMedia(ids[1], ids[2]); assertEquals(Screen.Player(ids[2]), m.screen.value); g.deleteMedia(ids[2]); assertEquals(Screen.Gallery, m.screen.value, "plus rien après")
        g.turnTo(ids[3]); assertEquals(Screen.Gallery, m.screen.value, "aucune lecture ouverte")
        m.toCamera(); m.open(Screen.Player(ids[3])); g.deleteMedia(ids[3], ids[4]); assertEquals(Screen.Camera, m.screen.value, "ouverte depuis le viseur, on y revient")
    }

    @Test fun takesRememberTheirSignature() = runBlocking {
        val p = DemoPlatform(AppSettings(watermark = false, overlay = Overlay(DisplayStyle.CINE, date = true, corner = Corner.BOTTOM_RIGHT))); val m = model(p)
        suspend fun take(effects: Boolean): MediaEntry { p.camera.events.emit(EngineEvent.Saved(CapturedMedia("x${p.now}", 0, 1, 3000, 4000, photo = true), effects)); return m.library.value.first() }
        take(true).let { assertFalse(it.isSigned); assertEquals(Corner.BOTTOM_LEFT, it.room, "la date occupe la droite") }
        m.toggleWatermark(true); assertTrue(take(true).isSigned)
        m.edit { it.copy(photoSaveMode = SaveMode.ORIGINAL) }; assertFalse(take(false).isSigned, "un original n'est jamais signé")
    }

    private fun snap(n: Int, photo: Boolean = true) = EngineEvent.Saved(CapturedMedia("demo:$n", 0, 1, 3000, 4000, photo = photo), true)
    /** La photo se montre dès la prise, se partage de là, puis se range. */
    @Test fun aPhotoComesOutThenIsStored() = runBlocking {
        val p = DemoPlatform(); val m = model(p); val r = m.reveal
        p.camera.events.emit(snap(7)); val f = r.fresh.value!!; assertTrue(f.open); assertEquals("demo:7", f.entry.uri); assertNull(m.notice.value, "le message est déjà sous la photo")
        assertTrue(m.library.value.any { it.id == f.entry.id }, "rangée avant même d'être fermée")
        r.share(); assertEquals("demo:7", p.sent.single()); assertTrue(r.fresh.value!!.open, "elle attend après le partage")
        r.stored(); assertNotNull(r.fresh.value); r.close(); assertFalse(r.fresh.value!!.open); r.share(); assertEquals(1, p.sent.size, "fermée, elle ne se partage plus d'ici")
        r.stored(); assertNull(r.fresh.value)
    }

    /** Une photo sans signature : le retour annule d'abord la copie, puis ferme la photo. */
    @Test fun backCancelsTheCopyFirst() = runBlocking {
        val p = DemoPlatform(AppSettings(photoSaveMode = SaveMode.ORIGINAL)); val m = model(p); val r = m.reveal
        p.camera.events.emit(EngineEvent.Saved(CapturedMedia("demo:7", 0, 1, 3000, 4000, photo = true), false)); assertFalse(r.fresh.value!!.entry.isSigned)
        p.holdCopy = .3f; r.share(); assertEquals(.3f, m.sharing.preparing.value); r.back(); assertNull(m.sharing.preparing.value); assertTrue(r.fresh.value!!.open); r.back(); assertFalse(r.fresh.value!!.open); assertTrue(p.sent.isEmpty())
    }

    @Test fun theShutterNeverWaitsForThePhoto() = runBlocking {
        val p = DemoPlatform(AppSettings(profileId = "jade-400")); val m = model(p); m.shooting.setMode(CaptureMode.PHOTO)
        p.camera.events.emit(snap(7)); val n = p.camera.photos.size; m.shooting.shutter(); assertEquals(n + 1, p.camera.photos.size); assertNull(m.reveal.fresh.value)
        p.camera.events.emit(snap(8)); m.reveal.look(); assertEquals(Screen.Player(m.reveal.fresh.value!!.entry.id), m.screen.value)
        m.back(); assertTrue(m.reveal.fresh.value!!.open, "elle attend le retour"); m.reveal.look(); m.gallery.deleteMedia(m.reveal.fresh.value!!.entry.id); assertNull(m.reveal.fresh.value); assertEquals(Screen.Camera, m.screen.value)
        p.camera.events.emit(snap(9)); m.gallery.openGallery(); assertNull(m.reveal.fresh.value)
    }

    @Test fun onlyAFreePhotoTakesTheScreen() = runBlocking {
        suspend fun after(s: AppSettings = AppSettings(), e: EngineEvent = snap(7), act: (AppModel) -> Unit = {}): Reveal.Fresh? { val p = DemoPlatform(s); val m = model(p); act(m); p.camera.events.emit(e); return m.reveal.fresh.value }
        assertEquals(true, after()?.open)
        assertEquals(false, after(AppSettings(reviewPhoto = false))?.open, "réglage coupé : elle se range directement")
        assertEquals(false, after(e = snap(7, photo = false))?.open, "une vidéo se range directement")
        assertEquals(false, after { it.toggle(Panel.FILMS) }?.open, "un tiroir ouvert garde sa place")
        assertEquals(false, after { it.codes.scan(true) }?.open)
        assertNull(after { it.open(Screen.Settings) })
    }

    @Test fun formatLensIsLockedWhileRecording() {
        val m = model(DemoPlatform(recording = true))
        m.films.selectLens(content.lens("anamorphic")); assertEquals(Notice.LOCKED, m.notice.value?.second); assertEquals("classic-35", m.settings.value!!.lens.id)
        m.films.selectLens(content.lens("soft-mist")); assertEquals("soft-mist", m.settings.value!!.lens.id)
    }

    private val tokyo = Recipe("t", "Tokyo Rain", "night-800", LookAdjustments(grain = .32f, halation = .45f, temperature = 3800, saturation = .88f, contrast = .08f, vignette = .24f), LensChoice("soft-mist"))

    @Test fun receivedRecipeIsShownThenKept() {
        val m = model(DemoPlatform()); fun s() = m.settings.value!!
        m.codes.receive(RecipeCode.link(tokyo))
        // Rien ne change tant que la personne n'a pas accepté.
        assertEquals(Screen.RecipeReceived, m.screen.value); assertEquals("soleil-200", s().profileId)
        m.recipes.keepReceived()
        assertEquals(Screen.Camera, m.screen.value); assertEquals("night-800", s().profileId); assertEquals(3800, s().adjustments.temperature)
        assertEquals("soft-mist", s().lens.id); assertEquals(listOf("Tokyo Rain"), s().recipes.map { it.name })
        m.codes.receive(RecipeCode.link(tokyo)); m.recipes.keepReceived(); assertEquals(1, s().recipes.size)
    }

    @Test fun wrongOrFutureRecipeChangesNothing() {
        val m = model(DemoPlatform())
        m.codes.receive("https://example.com"); assertEquals(Notice.RECIPE_UNREADABLE, m.notice.value?.second)
        m.codes.receive(RecipeCode.link(tokyo.copy(profileId = "pellicule-2031"))); assertEquals(Notice.RECIPE_NEWER, m.notice.value?.second)
        assertEquals(Screen.Camera, m.screen.value)
        val busy = model(DemoPlatform(recording = true)); busy.codes.receive(RecipeCode.link(tokyo)); assertEquals(Screen.Camera, busy.screen.value)
    }

    @Test fun freeRecipeOpensWithoutPremium() {
        val m = model(DemoPlatform(premiumOwned = false))
        m.codes.receive(RecipeCode.link(Recipe("", "Été", "soleil-200", LookAdjustments(grain = .5f), LensChoice("vintage-28")))); m.recipes.keepReceived()
        assertEquals(.5f, m.settings.value!!.adjustments.grain); assertEquals("vintage-28", m.settings.value!!.lens.id)
        m.codes.receive(RecipeCode.link(tokyo)); m.recipes.keepReceived(); assertEquals(Screen.Premium, m.screen.value); assertEquals(1, m.settings.value!!.recipes.size)
    }

    @Test fun recipeFileBringsItsLut() = runBlocking {
        val cube = "LUT_3D_SIZE 2\n0 0 0\n1 0 0\n0 1 0\n1 1 0\n0 0 1\n1 0 1\n0 1 1\n1 1 1\n"
        val a = DemoPlatform(AppSettings(luts = listOf(LutRef("l1", "Ma LUT")))).apply { luts["l1"] = cube }
        val file = model(a).recipes.recipeFile(tokyo.copy(adjustments = tokyo.adjustments.copy(lutId = "l1")))
        val p = DemoPlatform().apply { picked = file }; val m = model(p); m.recipes.importRecipe(false); m.recipes.keepReceived()
        val s = m.settings.value!!
        assertEquals("Ma LUT", s.luts.single().name); assertEquals(cube, p.luts[s.adjustments.lutId]); assertEquals(s.luts.single().id, s.recipes.single().adjustments.lutId)
    }

    @Test fun olderSettingsGainTheNewControl() {
        val m = model(DemoPlatform(AppSettings(version = 1, quickSettings = listOf(QuickSetting.GRAIN))))
        assertEquals(listOf(QuickSetting.GRAIN, QuickSetting.TEMPERATURE, QuickSetting.DATE, QuickSetting.INDICATORS, QuickSetting.SOUND), m.settings.value!!.quickSettings)
    }

    @Test fun creatingARecipeIsFree() {
        // Réglages Premium restés en mémoire après un abonnement : la recette décrit ce que montre le viseur.
        val m = model(DemoPlatform(AppSettings(adjustments = LookAdjustments(grain = .4f, halation = .9f), lens = LensChoice("swirl")), premiumOwned = false))
        m.recipes.saveRecipe { "R$it" }
        val r = m.settings.value!!.recipes.single()
        assertEquals(Screen.RecipeCard(r.id), m.screen.value); assertEquals(.4f, r.adjustments.grain); assertNull(r.adjustments.halation); assertEquals("classic-35", r.lens!!.id)
        m.recipes.selectRecipe(r); assertTrue(m.screen.value != Screen.Premium)
    }

    @Test fun hiddenBodyComesBackOnceAfterUpdate() {
        assertFalse(model(DemoPlatform(AppSettings(version = 2, fullscreen = true))).settings.value!!.fullscreen)
        // Ensuite, c'est un réglage choisi : il est respecté.
        assertTrue(model(DemoPlatform(AppSettings(fullscreen = true))).settings.value!!.fullscreen)
        assertEquals(listOf(QuickSetting.GRAIN, QuickSetting.DATE, QuickSetting.INDICATORS, QuickSetting.SOUND), model(DemoPlatform(AppSettings(version = 2, quickSettings = listOf(QuickSetting.GRAIN)))).settings.value!!.quickSettings)
    }

    @Test fun heritageReplacesTheFormerDefaultOnce() {
        fun theme(version: Int, id: String) = model(DemoPlatform(AppSettings(version = version, themeId = id))).settings.value!!.themeId
        assertEquals("heritage", theme(3, "classic-silver")); assertEquals("forest", theme(3, "forest"))
        assertEquals("classic-silver", theme(AppSettings.VERSION, "classic-silver"))
    }

    @Test fun recipeCanBeEditedThenSavedOrReverted() {
        val r = Recipe("a", "Recette 1", "epoca-1980", LookAdjustments(grain = .3f), LensChoice("classic-35"))
        // Installation antérieure : la recette en place est reconnue à ses valeurs.
        val m = model(DemoPlatform(AppSettings(version = 4, recipes = listOf(r), profileId = r.profileId, adjustments = r.adjustments)))
        fun s() = m.settings.value!!
        assertEquals("a", s().recipeId); assertFalse(s().recipeModified)
        m.adjust { it.copy(grain = .6f) }; assertTrue(s().recipeModified); assertEquals(.3f, s().recipes.single().adjustments.grain)
        m.recipes.revertRecipe(); assertFalse(s().recipeModified); assertEquals(.3f, s().adjustments.grain)
        m.adjust { it.copy(grain = .7f) }; m.films.selectLens(content.lens("vintage-28")); m.recipes.updateRecipe()
        assertFalse(s().recipeModified); assertEquals(.7f, s().recipes.single().adjustments.grain); assertEquals("vintage-28", s().recipes.single().lens!!.id)
        assertEquals("Recette 1", s().recipes.single().name)
        // La pellicule d'origine n'hérite pas des essais faits dans la recette.
        m.films.selectFilm(content.profile("epoca-1980")); assertNull(s().adjustments.grain); assertNull(s().recipeId)
    }

    @Test fun optionsMenuOpensValuesOfTheRightItem() {
        val r = Recipe("a", "R", "epoca-1980", LookAdjustments(grain = .3f))
        val m = model(DemoPlatform(AppSettings(recipes = listOf(r)))); fun s() = m.settings.value!!
        m.toCamera(Panel.FILMS); m.showMenu(FilmMenu(r.profileId, "a")); m.back(); assertNull(m.menu.value); assertEquals(Panel.FILMS, m.panel.value)
        m.films.editLook(FilmMenu(r.profileId, "a")); assertEquals(Panel.LOOK, m.panel.value); assertEquals("a", s().recipeId)
        m.films.editLook(FilmMenu("epoca-1980")); assertNull(s().recipeId); m.adjust { it.copy(grain = .9f) }; m.films.resetFilm("epoca-1980"); assertNull(s().adjustments.grain)
        m.recipes.selectRecipe(r); m.recipes.deleteRecipe("a"); assertNull(s().recipeId); assertFalse(s().recipeModified)
        val free = model(DemoPlatform(premiumOwned = false)); free.films.editLook(FilmMenu("night-800")); assertEquals(Screen.Premium, free.screen.value); assertEquals(Panel.NONE, free.panel.value)
    }

    @Test fun dateSettingMovesToTheDisplay() {
        val a = LookAdjustments(grain = .3f, dateStamp = true)
        val s = model(DemoPlatform(AppSettings(version = 5, profileId = "jade-400", adjustments = a, recipes = listOf(Recipe("a", "R", "jade-400", a)), recipeId = "a", quickSettings = listOf(QuickSetting.GRAIN)))).settings.value!!
        assertTrue(s.overlay.date && s.overlay.time); assertFalse(s.adjustments.dateStamp); assertFalse(s.recipeModified)
        assertEquals(listOf(QuickSetting.GRAIN, QuickSetting.DATE, QuickSetting.INDICATORS, QuickSetting.SOUND), s.quickSettings)
    }

    @Test fun displayFollowsTheFilmUnlessChosen() {
        val m = model(DemoPlatform()); m.edit { it.copy(overlay = Overlay(date = true)) }
        assertEquals(DisplayStyle.CINE, m.films.look.value!!.overlay.style)
        m.films.selectFilm(content.profile("vhs-1995")); assertEquals(DisplayStyle.CAMCORDER, m.films.look.value!!.overlay.style)
        m.edit { it.copy(overlay = it.overlay.copy(style = DisplayStyle.MINIDV)) }; assertEquals(DisplayStyle.MINIDV, m.films.look.value!!.overlay.style)
    }

    @Test fun recIsInTheVideoButNeverInPhotos() {
        val m = model(DemoPlatform()); fun shown() = m.films.look.value!!.overlay.indicators
        assertEquals(Indicators.VIDEO, shown()); m.shooting.setMode(CaptureMode.PHOTO); assertEquals(Indicators.OFF, shown())
        m.shooting.setMode(CaptureMode.VIDEO); assertEquals(Indicators.VIDEO, shown())
        m.films.selectFilm(content.profile("instant-camera")); assertEquals(Indicators.OFF, shown()); m.films.selectFilm(content.profile("vhs-1995")); m.shooting.setMode(CaptureMode.VIDEO); assertEquals(Indicators.VIDEO, shown())
        // Une installation d'avant les reçoit une fois ; un « Non » choisi ensuite tient.
        fun kept(version: Int) = model(DemoPlatform(AppSettings(version = version, overlay = Overlay()))).settings.value!!.overlay.indicators
        assertTrue(model(DemoPlatform(AppSettings(version = 10, capture = CaptureConfig(mirrorSelfie = false)))).settings.value!!.capture.mirrorSelfie)
        assertFalse(model(DemoPlatform(AppSettings(capture = CaptureConfig(mirrorSelfie = false)))).settings.value!!.capture.mirrorSelfie)
        assertEquals(Indicators.VIDEO, kept(9)); assertEquals(Indicators.OFF, kept(AppSettings.VERSION))
    }

    @Test fun flashFollowsTheMode() {
        val p = DemoPlatform(); val m = model(p); m.shooting.setMode(CaptureMode.PHOTO)
        for (f in listOf(FlashMode.AUTO, FlashMode.ON, FlashMode.OFF, FlashMode.AUTO)) { m.shooting.nextLight(); assertEquals(f to false, p.camera.light); assertEquals(f, m.settings.value!!.flash) }
        m.shooting.setMode(CaptureMode.VIDEO); m.shooting.nextLight(); assertTrue(p.camera.light.second); assertEquals(Notice.LAMP_ON, m.notice.value?.second)
        // Repasser en photo éteint la lampe, qui ne se rallume pas seule ; le choix du flash reste.
        m.shooting.setMode(CaptureMode.PHOTO); assertEquals(FlashMode.AUTO to false, p.camera.light); m.shooting.setMode(CaptureMode.VIDEO); assertFalse(m.shooting.lamp.value)
        p.camera.state.update { it.copy(capabilities = it.capabilities.copy(flash = false)) }; m.shooting.nextLight(); assertFalse(m.shooting.lamp.value); assertEquals(Notice.UNSUPPORTED, m.notice.value?.second)
    }

    private val inviteLink = InviteCode.LINK + "Ab3_-Ab3_-xy"
    private fun take(n: Int) = EngineEvent.Saved(CapturedMedia("demo:n$n", 5_000, 1, 1080, 1440), true)
    @Test fun invitationNeedsAGestureThenFiveTakes() = kotlinx.coroutines.runBlocking {
        val p = DemoPlatform(premiumOwned = false); val m = model(p)
        p.camera.events.emit(take(0))
        p.camera.events.emit(EngineEvent.CodeRead(inviteLink)); assertEquals(FoundKind.INVITE, m.codes.found.value?.kind); assertTrue(p.asked.isEmpty())
        m.codes.openFound(); assertEquals(Screen.Invite("Ab3_-Ab3_-xy"), m.screen.value); assertTrue(p.asked.isEmpty(), "rien ne part avant le bouton")
        p.referralAnswer = ReferralResult.OFFLINE; m.referrals.acceptInvite("Ab3_-Ab3_-xy"); assertEquals(ReferralResult.OFFLINE, m.referrals.refusal.value)
        p.referralAnswer = ReferralResult.OK; m.referrals.acceptInvite("Ab3_-Ab3_-xy")
        assertEquals(Screen.Camera, m.screen.value); assertEquals(Notice.INVITED, m.notice.value?.second); assertFalse(m.premium.value.premium, "Premium attend la cinquième prise")
        for (n in 1..4) { p.camera.events.emit(take(n)); assertEquals(n, p.referral.state.value.takes); assertEquals(Notice.GUEST_TAKE, m.notice.value?.second) }
        assertFalse("confirm" in p.asked); assertFalse(m.premium.value.premium)
        p.camera.events.emit(take(5)); assertEquals(1, p.asked.count { it == "confirm" }); assertTrue(m.premium.value.premium); assertEquals(Notice.GIFT, m.notice.value?.second)
        p.camera.events.emit(take(6)); assertEquals(Notice.SAVED, m.notice.value?.second); assertEquals(1, p.asked.count { it == "confirm" })
    }

    @Test fun fifthTakeOfflineIsSaidLater() = kotlinx.coroutines.runBlocking {
        val p = DemoPlatform(premiumOwned = false); val m = model(p); m.referrals.acceptInvite("Ab3_-Ab3_-xy"); p.referralAnswer = ReferralResult.OFFLINE
        for (n in 1..5) p.camera.events.emit(take(n)); assertFalse(m.premium.value.premium); assertEquals(5, p.referral.state.value.takes)
        p.referralAnswer = ReferralResult.OK; m.checkForUpdates(); assertTrue(m.premium.value.premium); assertEquals(Notice.GIFT, m.notice.value?.second)
    }

    @Test fun invitationIsPastedFromSettings() {
        val p = DemoPlatform(); val m = model(p); m.open(Screen.Settings); m.referrals.openGuest(); assertEquals(Screen.Guest, m.screen.value)
        m.referrals.pasteInvite(); assertEquals(ReferralResult.NO_INVITE, m.referrals.refusal.value); assertEquals(Screen.Guest, m.screen.value)
        p.copied = "Je t'offre 7 jours de Premium sur IROLUMA :\n$inviteLink à bientôt"
        m.referrals.pasteInvite(); assertEquals(Screen.Invite("Ab3_-Ab3_-xy"), m.screen.value); assertTrue(p.asked.isEmpty())
        m.back(); assertEquals(Screen.Settings, m.screen.value)
    }

    /** Le filleul peut devenir parrain ; l'inverse est refusé. */
    @Test fun sponsorCannotBecomeAGuest() {
        assertTrue(ReferralState().canJoin); assertFalse(ReferralState(sponsor = DEMO_SPONSOR).canJoin); assertFalse(ReferralState(joined = true).canJoin)
        val p = DemoPlatform(); val m = model(p); m.referrals.acceptInvite("Ab3_-Ab3_-xy"); assertTrue(p.referral.state.value.joined)
        m.referrals.becomeSponsor(); assertNotNull(p.referral.state.value.sponsor); assertTrue(p.referral.state.value.guest, "les prises commencées comptent encore")
    }

    @Test fun threeWaysToRecover() {
        val p = DemoPlatform(); val m = model(p); val key = "Z".repeat(27)
        m.referrals.openReferral(); m.referrals.openRecover(); p.referralAnswer = ReferralResult.NONE; m.referrals.findSponsor(); assertEquals(ReferralResult.NONE, m.referrals.refusal.value); assertEquals(Screen.Recover, m.screen.value)
        p.picked = "https://example.com"; m.referrals.pickRescue(); assertEquals(ReferralResult.NO_KEY, m.referrals.refusal.value)
        p.picked = SponsorKey.LINK + key; m.referrals.pickRescue(); assertEquals(Screen.SponsorMove(key), m.screen.value); assertFalse(p.asked.any { it.startsWith("restore") })
        p.referralAnswer = ReferralResult.OK; m.referrals.moveSponsor(key); assertEquals(Screen.Referral, m.screen.value); m.back(); assertEquals(Screen.Camera, m.screen.value)
        val q = DemoPlatform(); val n = model(q); n.referrals.openReferral(); n.referrals.openRecover(); n.referrals.findSponsor(); assertEquals(Screen.Referral, n.screen.value); assertNotNull(q.referral.state.value.sponsor)
    }

    @Test fun referralWaitsForTheEndOfATake() {
        val busy = DemoPlatform(recording = true); val m = model(busy)
        m.codes.receive(inviteLink); assertEquals(Notice.LOCKED, m.notice.value?.second); assertEquals(Screen.Camera, m.screen.value)
        busy.referral.state.value = ReferralState(sponsor = DEMO_SPONSOR, joined = true, takes = 5)
        m.referrals.syncReferral(); assertTrue(busy.asked.isEmpty()); m.shooting.finish(); assertEquals(listOf("confirm"), busy.asked)
    }

    @Test fun sponsorFollowsRewards() {
        val p = DemoPlatform(premiumOwned = false); val m = model(p)
        p.referralAnswer = ReferralResult.CLOSED; m.referrals.openReferral(); m.referrals.becomeSponsor(); assertEquals(ReferralResult.CLOSED, m.referrals.refusal.value)
        p.referralAnswer = ReferralResult.OK; m.referrals.becomeSponsor(); assertNull(m.referrals.refusal.value); assertNotNull(p.referral.state.value.sponsor)
        p.referralAnswer = ReferralResult.REWARD; m.checkForUpdates(); assertEquals(Notice.TIER_REACHED, m.notice.value?.second)
        p.referralAnswer = ReferralResult.FRIEND; m.referrals.syncReferral(); assertEquals(Notice.FRIEND, m.notice.value?.second)
        p.referralAnswer = ReferralResult.MOVED; m.referrals.syncReferral(); assertEquals(Notice.SPONSOR_MOVED, m.notice.value?.second)
        val q = DemoPlatform(); val n = model(q); q.giftEnded = true; n.checkForUpdates(); assertEquals(Notice.BE_SPONSOR, n.notice.value?.second)
    }

    @Test fun rescueCodeAsksFirst() {
        val p = DemoPlatform(); val m = model(p); val key = "Z".repeat(27)
        m.codes.receive(SponsorKey.LINK + key); assertEquals(Screen.SponsorMove(key), m.screen.value); assertTrue(p.asked.isEmpty())
        m.referrals.moveSponsor(key); assertEquals(Screen.Referral, m.screen.value); assertEquals(listOf("restore:$key"), p.asked); m.back(); assertEquals(Screen.Camera, m.screen.value)
    }

    private val unlockLink = UnlockCode.LINK + "A".repeat(27)
    @Test fun filmedCodeOpensAllOfPremium() = kotlinx.coroutines.runBlocking {
        val p = DemoPlatform(AppSettings(themeId = "sakura"), premiumOwned = false); val m = model(p)
        m.toggleWatermark(false); assertTrue(m.settings.value!!.watermark); assertEquals("heritage", m.settings.value!!.themeId); m.back()
        m.codes.scan(true); assertTrue(p.camera.searching); assertEquals(Screen.Camera, m.screen.value)
        p.camera.events.emit(EngineEvent.CodeRead("https://example.com")); assertTrue(m.codes.scanning.value); assertEquals(Notice.RECIPE_UNREADABLE, m.notice.value?.second)
        p.camera.events.emit(EngineEvent.CodeRead(unlockLink)); assertFalse(m.codes.scanning.value); assertFalse(p.camera.searching)
        assertEquals(Notice.UNLOCKED, m.notice.value?.second)
        p.camera.events.emit(EngineEvent.CodeRead(unlockLink)); assertNull(m.codes.found.value, "code déjà utilisé proposé à nouveau")
        // La signature reste activée tant que la personne ne la coupe pas elle-même.
        assertTrue(m.films.look.value!!.watermark); assertEquals("sakura", m.settings.value!!.themeId)
        assertTrue(m.premium.value.premium); assertEquals(p.unlockedUntil.value, m.premium.value.until); assertTrue(m.films.selectFilm(content.profile("vhs-1995")))
        m.toggleWatermark(false); assertFalse(m.films.look.value!!.watermark); m.toggleWatermark(true); assertTrue(m.films.look.value!!.watermark); m.toggleWatermark(false)
        // L'échéance ne change rien pendant une prise ; tout se referme avec elle.
        m.shooting.shutter(); p.unlockedUntil.value = null
        assertTrue(m.premium.value.premium); assertEquals("vhs-1995", m.settings.value!!.profileId); assertFalse(m.films.look.value!!.watermark)
        m.shooting.finish(); assertFalse(m.premium.value.premium); assertNull(m.premium.value.until)
        assertTrue(m.films.look.value!!.watermark); assertEquals("heritage", m.settings.value!!.themeId); assertNotEquals("vhs-1995", m.settings.value!!.profileId)
    }

    @Test fun refusedCodeKeepsTheSignature() {
        val p = DemoPlatform(premiumOwned = false); val m = model(p)
        for ((answer, notice) in listOf(UnlockResult.USED to Notice.UNLOCK_USED, UnlockResult.UNKNOWN to Notice.UNLOCK_UNKNOWN, UnlockResult.UNREACHABLE to Notice.UNLOCK_OFFLINE)) {
            p.unlockAnswer = answer; m.codes.receive(unlockLink); assertEquals(notice, m.notice.value?.second); assertTrue(m.films.look.value!!.watermark)
        }
        val busy = model(DemoPlatform(recording = true)); busy.codes.receive(unlockLink); assertEquals(Notice.LOCKED, busy.notice.value?.second)
        busy.codes.scan(true); assertFalse(busy.codes.scanning.value)
        // Déclencher pendant la recherche la referme, sans lancer de prise par-dessus.
        m.codes.scan(true); m.shooting.shutter(); assertFalse(m.codes.scanning.value); assertFalse(p.camera.searching); assertFalse(m.engine.value.recording.isBusy)
    }

    @Test fun scannerAlsoReadsRecipes() = kotlinx.coroutines.runBlocking {
        val p = DemoPlatform(); val m = model(p); m.codes.scan(true)
        p.camera.events.emit(EngineEvent.CodeRead(RecipeCode.link(tokyo))); assertEquals(Screen.RecipeReceived, m.screen.value)
    }

    @Test fun developerSwitchStaysHidden() {
        val m = model(DemoPlatform(premiumOwned = false))
        repeat(6) { m.tapVersion() }; assertFalse(m.developer.value); m.tapVersion(); assertTrue(m.developer.value)
    }

    @Test fun formatHasNoDirection() {
        val old = AppSettings(version = 7, capture = CaptureConfig(format = AspectFormat.R16_9), formatBeforeLens = AspectFormat.R4_3)
        model(DemoPlatform(old)).settings.value!!.let { assertEquals(AspectFormat.R9_16, it.capture.format); assertEquals(AspectFormat.R3_4, it.formatBeforeLens) }
        for (f in AspectFormat.SHAPES) { assertEquals(f, f.oriented(false)); assertTrue(f.oriented(true).ratio >= 1f); assertEquals(f, f.oriented(true).oriented(false)) }
    }

    // --- Pellicules du moment
    private fun at(y: Int, m: Int, d: Int) = OsdClock(y, m, d, 9, 0, 0)
    private fun feast(s: AppSettings = AppSettings(), day: OsdClock = at(2027, 10, 31)) = DemoPlatform(s).apply { today = day; feed.catalog.value = DEMO_SEASONS }

    private fun AppModel.news() = news.items.value.map { it.id }
    private fun newsModel(known: Set<String>?, version: Int = AppSettings.VERSION) = DemoPlatform(AppSettings(version = version, known = known)).let { p -> p.today = com.iroluma.core.look.OsdClock(2027, 12, 24, 10, 0, 0); p to model(p) }
    private val shippedIds get() = (content.shipped.map { it.id } + content.lenses.map { it.id }).toSet()

    /** Première ouverture : aucune annonce. Ce qui arrive ce jour-là attend la suivante. */
    @Test fun firstOpeningAnnouncesNothing() {
        val (p, m) = newsModel(null)
        assertEquals(emptyList(), m.news()); assertEquals(shippedIds, m.settings.value!!.known)
        p.feed.catalog.value = DEMO_SEASONS; m.seasons.checkDay(); assertEquals(emptyList(), m.news())
        assertEquals(listOf("ev-christmas", "ev-ho-ho-ho", "ev-ocean-drive"), model(p).news())
    }

    /** Une nouveauté s'annonce une fois, même si la fiche est fermée sans aller voir. */
    @Test fun noveltiesAreAnnouncedOnce() {
        val (p, m) = newsModel(shippedIds)
        assertEquals(emptyList(), m.news()); p.feed.catalog.value = DEMO_SEASONS; m.seasons.checkDay(); assertEquals(3, m.news().size)
        m.news.close(); assertEquals(emptyList(), m.news()); assertEquals(emptyList(), model(p).news()); assertEquals(Panel.NONE, m.panel.value)
        // Repartie puis revenue, elle n'est plus nouvelle ; tout remettre à zéro ne la ramène pas non plus.
        m.seasons.showSeasons(false); m.seasons.showSeasons(true); m.resetAll(); assertEquals(emptyList(), m.news()); assertEquals(emptyList(), model(p).news())
    }

    /** Aller voir ouvre le bon onglet, sans rien charger, et pas pendant une prise. */
    @Test fun seeingANoveltyOpensItsDrawer() {
        val (_, m) = newsModel(shippedIds - "glamour-100" - "jade-400"); assertEquals(listOf("jade-400", "glamour-100"), m.news())
        val before = m.settings.value!!; val lens = m.news.items.value.last()
        m.shooting.shutter(); m.news.see(lens); assertEquals(Panel.NONE, m.panel.value); assertEquals(2, m.news().size); m.shooting.finish()
        m.news.see(lens); assertEquals(Panel.LENSES, m.panel.value); assertEquals(emptyList(), m.news())
        assertEquals(before.copy(known = shippedIds), m.settings.value)
    }

    /** Une mise à jour depuis une version qui n'annonçait rien montre les objectifs beauté, et eux seuls. */
    @Test fun updatingAnnouncesTheBeautyLenses() {
        assertEquals(listOf("beauty-85", "glamour-100", "bokeh-75", "star-6", "nocturne-50", "prism", "miniature"), newsModel(null, version = 12).second.news())
    }

    /** Un cadre offert a son propre écran : il ne s'annonce pas deux fois. */
    @Test fun aGiftIsNotAnnouncedTwice() {
        val (p, m) = newsModel(shippedIds); p.program.gifts.value = listOf(DEMO_GIFT.film); assertTrue(m.content.available(DEMO_GIFT.film.id)); assertEquals(emptyList(), m.news())
    }

    /** Le mode essai montre tout : rien n'y est annoncé. */
    @Test fun trialAnnouncesNothing() {
        val (p, m) = newsModel(shippedIds); p.feed.trial.value = true; p.feed.catalog.value = DEMO_SEASONS; m.seasons.checkDay(); assertEquals(emptyList(), m.news())
    }

    @Test fun seasonFilmsComeAndGoOnTheirDates() {
        val p = feast(day = at(2027, 9, 30)); val m = model(p); fun ids() = m.content.profiles.map { it.id }.filter { it.startsWith("ev-") }
        assertEquals(listOf("ev-autumn", "ev-ocean-drive"), ids()); assertFalse(m.content.available("jade-400"), "masquée à distance")
        p.today = at(2027, 10, 1); m.seasons.checkDay(); assertEquals(listOf("ev-midnight", "ev-autumn", "ev-ocean-drive"), ids()); assertEquals("Minuit", m.content.profile("ev-midnight").name)
        p.today = at(2027, 12, 24); m.seasons.checkDay(); assertEquals(listOf("ev-christmas", "ev-ho-ho-ho", "ev-ocean-drive"), ids())
        m.seasons.showSeasons(false); assertEquals(emptyList(), ids()); assertTrue(m.content.available("jade-400"), "sans ces pellicules, rien n'est masqué"); m.seasons.showSeasons(true); assertEquals(3, ids().size)
        m.edit { it.copy(language = "ja") }; assertEquals("クリスマス", m.content.profile("ev-christmas").name); assertEquals("ja", p.feed.asked.last())
    }

    /** Un code vu en passant est proposé ; ouvert, il montre tout. Jamais pendant une prise. */
    @Test fun theTrialCodeShowsEveryFilm() = runBlocking<Unit> {
        val link = com.iroluma.core.data.TrialCode.LINK + "T".repeat(27); val p = DemoPlatform(AppSettings(seasonFilms = false)); val m = model(p)
        p.camera.events.emit(EngineEvent.CodeRead(link)); assertEquals(FoundKind.TRIAL, m.codes.found.value?.kind); assertFalse(m.seasons.trial.value)
        m.codes.openFound(); assertTrue(m.seasons.trial.value); assertEquals(Notice.TRIAL_ON, m.notice.value?.second); assertTrue(m.settings.value!!.seasonFilms)
        p.feed.asked.clear(); m.seasons.returned(); assertEquals(1, p.feed.asked.size); m.seasons.leaveTrial(); assertFalse(m.seasons.trial.value); m.seasons.returned(); assertEquals(1, p.feed.asked.size)
        p.feed.answer = com.iroluma.core.data.TrialResult.UNKNOWN; m.codes.receive(link); assertEquals(Notice.UNLOCK_UNKNOWN, m.notice.value?.second); assertFalse(m.seasons.trial.value)
        p.feed.answer = com.iroluma.core.data.TrialResult.OK; m.shooting.shutter(); assertTrue(m.engine.value.recording.isBusy); m.codes.receive(link); assertEquals(Notice.LOCKED, m.notice.value?.second); assertFalse(m.seasons.trial.value)
    }

    private val betaLink = com.iroluma.core.data.BetaCode.LINK + "B".repeat(27)

    /** Filmer le QR Code ne suffit pas : l'accord se donne sur son écran. Un refus s'y lit, sans rien activer. */
    @Test fun aTesterAgreesFirst() = runBlocking<Unit> {
        val p = DemoPlatform(AppSettings()); val m = model(p)
        p.camera.events.emit(EngineEvent.CodeRead(betaLink)); assertEquals(FoundKind.BETA, m.codes.found.value?.kind); m.codes.openFound()
        assertEquals(Screen.BetaJoin("B".repeat(27)), m.screen.value); assertTrue(p.program.asked.isEmpty()); assertTrue(p.program.journal.isEmpty(), "rien n'est noté avant l'accord")
        p.program.answer = BetaResult.EXCLUDED; m.betaTests.join("B".repeat(27), "Lou"); assertEquals(BetaResult.EXCLUDED, m.betaTests.refusal.value); assertNull(p.program.pass.value)
        p.program.answer = BetaResult.OK; m.betaTests.join("B".repeat(27), "Lou"); assertEquals(Screen.Camera, m.screen.value); assertEquals(Notice.BETA_ON, m.notice.value?.second)
        m.open(Screen.Settings); assertTrue("écran Settings" in p.program.journal)
        m.toCamera(); m.shooting.shutter(); m.codes.receive(betaLink); assertEquals(Notice.LOCKED, m.notice.value?.second); assertEquals(Screen.Camera, m.screen.value)
        p.program.asked.clear(); m.betaTests.sync(); m.betaTests.visible(false); assertEquals(listOf("cachée"), p.program.asked, "rien ne part pendant une prise")
    }

    @Test fun aReportNeedsASubjectAndAMessage() {
        val p = DemoPlatform(AppSettings()); val m = model(p); p.program.pass.value = BetaPass("Mars", 1)
        m.open(Screen.Settings); m.betaTests.write(); m.betaTests.edit { it.copy(subject = "Le zoom saute") }; m.betaTests.send(); assertTrue(p.program.reports.isEmpty())
        m.back(); m.betaTests.write(); m.betaTests.edit { it.copy(kind = ReportKind.IDEA, message = "Entre 1x et 2x") }; m.betaTests.send()
        assertEquals(Report(ReportKind.IDEA, "Le zoom saute", "Entre 1x et 2x"), p.program.reports.single()); assertEquals(Screen.Settings, m.screen.value); assertEquals(Notice.REPORT_SENT, m.notice.value?.second); assertEquals("", m.betaTests.draft.value.subject)
        assertFalse(p.program.journal.any { "zoom saute" in it }, "le journal ne contient aucun texte saisi")
        p.program.network = BetaSync.WAITING; m.betaTests.write(); m.betaTests.edit { it.copy(subject = "a", message = "b") }; m.betaTests.send(); assertEquals(Notice.REPORT_KEPT, m.notice.value?.second)
    }

    /** Fin de période ou exclusion : l'application redevient celle de tout le monde, et le dit une fois. Partir de soi-même ne demande pas d'annonce. */
    @Test fun theBetaTestEnds() {
        val p = DemoPlatform(AppSettings()); val m = model(p); p.program.pass.value = BetaPass("Mars", 1)
        m.open(Screen.Settings); m.open(Screen.Beta); m.say(Notice.FAILED); assertTrue("panne:FAILED" in p.program.asked)
        p.program.network = BetaSync.ENDED; m.betaTests.sync(); assertEquals(Screen.Settings, m.screen.value); assertEquals(Notice.BETA_ENDED, m.notice.value?.second)
        p.program.journal.clear(); m.toCamera(); m.say(Notice.FAILED); assertTrue(p.program.journal.isEmpty()); assertEquals(1, p.program.asked.count { it.startsWith("panne") })
        val q = DemoPlatform(AppSettings()); val n = model(q); q.program.pass.value = BetaPass("Mars", 1); n.open(Screen.Beta); n.betaTests.leave(); assertEquals(Screen.Camera, n.screen.value); assertNull(n.notice.value); assertNull(q.program.pass.value)
    }

    /** Le cadre des testeurs : annoncé sur le viseur au repos, rangé en tête, et gardé même sans les pellicules du moment. */
    @Test fun aThankYouFrame() {
        val p = DemoPlatform(AppSettings()); val m = model(p); val id = DEMO_GIFT.film.id
        m.shooting.shutter(); p.program.gift = DEMO_GIFT.film; m.betaTests.sync(); assertEquals(Screen.Camera, m.screen.value); assertNotNull(p.program.gift, "rien pendant une prise"); m.shooting.finish()
        m.betaTests.sync(); assertEquals(Screen.BetaGift(id), m.screen.value); assertTrue("cadeau:fr" in p.program.asked)
        m.betaTests.useGift(id); assertEquals(Screen.Camera, m.screen.value); assertEquals(id, m.settings.value!!.frameId)
        assertTrue(m.content.seasons.first().kept); m.seasons.showSeasons(false); assertEquals(listOf(id), m.content.seasons.map { it.film.id }); assertEquals(id, m.settings.value!!.frameId)
        // Ailleurs que sur le viseur, un simple message : rien ne s'ouvre sous les doigts.
        val q = DemoPlatform(AppSettings()); val n = model(q); n.open(Screen.Settings); q.program.gift = DEMO_GIFT.film; n.betaTests.sync(); assertEquals(Screen.Settings, n.screen.value); assertEquals(Notice.BETA_GIFT, n.notice.value?.second)
    }

    /** Le dernier jour passé, la pellicule choisie laisse la place à une autre, et cela se dit. */
    @Test fun anEndedFilmGivesWay() {
        val p = feast(); val m = model(p); assertTrue(m.films.selectFilm(m.content.profile("ev-midnight")))
        p.today = at(2027, 11, 1); m.seasons.checkDay()
        assertEquals("soleil-200", m.settings.value!!.profileId); assertNull(m.settings.value!!.frameId); assertEquals(Notice.FRAME_ENDED, m.notice.value?.second); assertFalse(m.films.selectFilm(m.content.profile("ev-midnight")))
        p.today = at(2027, 10, 5); m.seasons.checkDay(); assertEquals("soleil-200", m.settings.value!!.profileId, "elle ne revient pas d'elle-même")
        // Fermée pendant des semaines : au retour, l'application n'est pas restée sur une pellicule finie.
        val q = feast(AppSettings(profileId = "ev-midnight"), at(2027, 12, 2)); val n = model(q); assertEquals("soleil-200", n.settings.value!!.profileId); assertEquals("soleil-200", n.films.look.value!!.profile.id)
        // La pellicule choisie avec le cadre ne s'en va pas avec lui.
        val r = feast(AppSettings(profileId = "mono-80", frameId = "ev-midnight", capture = CaptureConfig(mode = CaptureMode.PHOTO)), at(2027, 12, 2)); val o = model(r); assertEquals("mono-80", o.settings.value!!.profileId); assertNull(o.settings.value!!.frameId); assertEquals(Notice.FRAME_ENDED, o.notice.value?.second)
    }

    /** Une prise ou une carte commencée se termine avec sa pellicule, même après minuit ou si le site la retire. */
    @Test fun nothingChangesDuringATake() {
        val p = feast(); val m = model(p); m.films.selectFilm(m.content.profile("ev-midnight")); m.shooting.shutter(); assertEquals(1, m.engine.value.poses.size)
        p.today = at(2027, 11, 1); m.seasons.checkDay(); assertEquals("ev-midnight", m.settings.value!!.profileId)
        m.shooting.shutter(); assertEquals(0, m.engine.value.poses.size); assertEquals("soleil-200", m.settings.value!!.profileId)
        val q = feast(AppSettings(profileId = "jade-400")); q.feed.catalog.value = SeasonCatalog.EMPTY; val n = model(q); n.shooting.shutter(); assertTrue(n.engine.value.recording is RecordingState.Active)
        q.feed.catalog.value = DEMO_SEASONS; val asked = q.feed.asked.size; n.checkForUpdates(); assertEquals("jade-400", n.settings.value!!.profileId); assertEquals(asked, q.feed.asked.size, "aucune demande pendant une prise")
        n.shooting.finish(); assertEquals("soleil-200", n.settings.value!!.profileId)
    }

    /** La carte impose son format et le nombre de photos ; retirer le cadre rend le format d'avant. */
    @Test fun aCardDecidesTheShape() {
        val p = feast(AppSettings(capture = CaptureConfig(mode = CaptureMode.PHOTO, format = AspectFormat.R9_16))); val m = model(p); fun c() = m.shooting.captureConfig(m.settings.value!!)
        m.films.selectFilm(m.content.profile("ev-midnight")); assertEquals(CaptureMode.PHOTO, c().mode); assertEquals(AspectFormat.R4_3, c().format)
        assertTrue(c().fixed); assertEquals(AspectFormat.R4_3, c().shape(landscape = false), "le sens est celui de la carte, téléphone debout ou couché")
        m.shooting.shutter(); val asked = p.camera.photos.last().print!!; assertEquals(2, asked.shots); assertEquals("fr", if (asked.card!!.art!!.get("") == DEMO_SEASONS.seasons[1].film.localized("fr").cards[0].art!!.get("")) "fr" else "autre")
        assertFalse(m.films.look.value!!.watermark); assertTrue(p.camera.photos.last().finish!!.watermark)
        p.camera.dropPose(); m.films.selectFrame(null); assertEquals(AspectFormat.R9_16, c().format)
    }
}
