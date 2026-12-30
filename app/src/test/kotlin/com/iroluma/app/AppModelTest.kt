package com.iroluma.app

import com.iroluma.core.camera.*
import com.iroluma.core.data.*
import com.iroluma.core.look.LensChoice
import com.iroluma.core.look.LookAdjustments
import com.iroluma.core.model.*
import com.iroluma.ui.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Test
import java.io.File
import kotlin.test.*

class AppModelTest {
    private val content = runBlocking { Content.load { File("../ui/src/commonMain/composeResources/files/$it").readText() } }
    private fun model(p: DemoPlatform) = AppModel(p, content, CoroutineScope(Dispatchers.Unconfined))

    @Test fun shutterStartsAndStops() {
        val p = DemoPlatform(); val m = model(p)
        m.shutter(); assertIs<RecordingState.Active>(m.engine.value.recording)
        m.shutter(); assertEquals(RecordingState.Idle, m.engine.value.recording)
    }

    @Test fun refusesToRecordWithoutSpace() {
        val p = DemoPlatform().apply { free = 1000 }; val m = model(p)
        m.shutter()
        assertEquals(RecordingState.Idle, m.engine.value.recording); assertEquals(Notice.NO_SPACE, m.notice.value?.second)
    }

    @Test fun sessionSettingsAreLockedWhileRecording() {
        val m = model(DemoPlatform(recording = true))
        m.capture { it.copy(format = AspectFormat.R1_1) }
        assertEquals(AspectFormat.R3_4, m.settings.value!!.capture.format); assertEquals(Notice.LOCKED, m.notice.value?.second)
    }

    @Test fun deniedMicrophoneRecordsSilently() {
        val p = DemoPlatform().apply { permissions.value = PermissionState(Permission.GRANTED, Permission.BLOCKED) }; val m = model(p)
        m.shutter()
        assertEquals(false, (m.engine.value.recording as RecordingState.Active).hasAudio)
    }

    @Test fun savedVideoEntersLibraryAndBothModeDevelopsIt() = runBlocking {
        val p = DemoPlatform(AppSettings(saveMode = SaveMode.BOTH, profileId = "jade-400")); val m = model(p)
        p.camera.events.emit(EngineEvent.Saved(CapturedMedia("x:1", 5000, 10, 1080, 1440), applyEffects = false))
        val e = p.media.library.first().entries.last()
        assertEquals(MediaKind.ORIGINAL, e.kind); assertEquals("jade-400", p.exporter.last?.look?.profile?.id); assertEquals(e, p.exporter.last?.source)
        assertEquals(Notice.SAVED, m.notice.value?.second)
    }

    @Test fun premiumFilmOpensOfferInFreeVersion() {
        val m = model(DemoPlatform(premiumOwned = false))
        m.selectFilm(content.profile("night-800"))
        assertEquals(Screen.Premium, m.screen.value); assertEquals("soleil-200", m.settings.value!!.profileId)
        m.back(); m.stepFilm(1); assertFalse(content.profile(m.settings.value!!.profileId).premium)
    }

    @Test fun changingFilmKeepsBodyAndGlobalTweaks() {
        val m = model(DemoPlatform(AppSettings(themeId = "heritage", adjustments = LookAdjustments(grain = .9f, dateStamp = true))))
        m.selectFilm(content.profile("super-8"))
        val s = m.settings.value!!
        assertEquals("heritage", s.themeId); assertNull(s.adjustments.grain); assertTrue(s.adjustments.dateStamp)
    }

    @Test fun eachFilmKeepsItsOwnAdjustments() {
        val m = model(DemoPlatform()); fun s() = m.settings.value!!
        fun pick(id: String) = m.selectFilm(content.profile(id))
        pick("super-8"); m.adjust { it.copy(intensity = .4f, imperfections = 2f) }
        pick("mono-80"); assertEquals(1f, s().adjustments.intensity); assertEquals(1f, s().adjustments.imperfections)
        m.adjust { it.copy(intensity = .7f, grain = .5f) }
        pick("super-8"); assertEquals(.4f, s().adjustments.intensity); assertEquals(2f, s().adjustments.imperfections); assertNull(s().adjustments.grain)
        pick("super-8"); assertEquals(.4f, s().adjustments.intensity)
        pick("mono-80"); assertEquals(.7f, s().adjustments.intensity); assertEquals(.5f, s().adjustments.grain)
    }

    @Test fun recipeDoesNotOverwriteFilmAdjustments() {
        val m = model(DemoPlatform()); fun s() = m.settings.value!!
        m.selectFilm(content.profile("super-8")); m.adjust { it.copy(intensity = .3f) }; m.saveRecipe { "R$it" }
        m.selectFilm(content.profile("mono-80")); m.selectFilm(content.profile("super-8")); assertEquals(.3f, s().adjustments.intensity)
        m.adjust { it.copy(intensity = .8f) }
        m.selectRecipe(s().recipes.first()); assertEquals(.3f, s().adjustments.intensity)
        m.selectFilm(content.profile("super-8")); assertEquals(.8f, s().adjustments.intensity)
    }

    @Test fun recipesAreNumberedAndSurviveReset() {
        val m = model(DemoPlatform())
        repeat(2) { m.saveRecipe { n -> "Recette $n" } }
        assertEquals(listOf("Recette 1", "Recette 2"), m.settings.value!!.recipes.map { it.name })
        m.resetAll(); assertEquals(2, m.settings.value!!.recipes.size)
    }

    @Test fun startupFilmReplacesLastUsed() {
        assertEquals("mono-80", model(DemoPlatform(AppSettings(defaultProfileId = "mono-80", profileId = "jade-400"))).settings.value!!.profileId)
    }

    @Test fun lensIsIndependentAndGivesTheFormatBack() {
        val m = model(DemoPlatform()); fun s() = m.settings.value!!
        m.selectLens(content.lens("swirl")); m.edit { it.withLensIntensity(.4f) }
        m.selectFilm(content.profile("jade-400")); assertEquals(LensChoice("swirl", .4f), s().lens)
        m.selectLens(content.lens("anamorphic")); assertEquals(AspectFormat.R239_1, s().capture.format); assertEquals(1f, s().lens.intensity)
        assertTrue(m.look.value!!.optics.streak > 0f)
        m.selectLens(content.lens("swirl")); assertEquals(AspectFormat.R3_4, s().capture.format); assertEquals(.4f, s().lens.intensity)
        // Un format choisi à la main reste en place.
        m.selectLens(content.lens("anamorphic")); m.capture { it.copy(format = AspectFormat.R1_1) }
        m.selectLens(content.lens("classic-35")); assertEquals(AspectFormat.R1_1, s().capture.format)
    }

    @Test fun recipeCarriesItsLens() {
        val m = model(DemoPlatform()); fun s() = m.settings.value!!
        m.selectLens(content.lens("soft-mist")); m.edit { it.withLensIntensity(.6f) }; m.saveRecipe { "R$it" }
        m.selectLens(content.lens("classic-35")); m.selectRecipe(s().recipes.first())
        assertEquals(LensChoice("soft-mist", .6f), s().lens)
    }

    @Test fun signatureOnlyLeavesWithPremium() {
        val free = model(DemoPlatform(AppSettings(watermark = false), premiumOwned = false))
        assertTrue(free.look.value!!.watermark); free.toggleWatermark(false); assertEquals(Screen.Premium, free.screen.value)
        val paid = model(DemoPlatform()); assertTrue(paid.look.value!!.watermark)
        paid.toggleWatermark(false); assertFalse(paid.look.value!!.watermark)
    }

    @Test fun formatLensIsLockedWhileRecording() {
        val m = model(DemoPlatform(recording = true))
        m.selectLens(content.lens("anamorphic")); assertEquals(Notice.LOCKED, m.notice.value?.second); assertEquals("classic-35", m.settings.value!!.lens.id)
        m.selectLens(content.lens("soft-mist")); assertEquals("soft-mist", m.settings.value!!.lens.id)
    }
}
