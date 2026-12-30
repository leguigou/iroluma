package com.iroluma.app

import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureRoboImage
import com.iroluma.core.data.AppSettings
import com.iroluma.core.data.*
import com.iroluma.core.look.LensChoice
import com.iroluma.core.model.AspectFormat
import com.iroluma.core.model.CaptureConfig
import com.iroluma.ui.*
import com.iroluma.ui.res.Res
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import android.content.ContentProvider
import org.robolectric.Robolectric
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Captures de référence des écrans. `./gradlew :app:recordRoborazziDebug` les écrit dans app/build/screens. */
@OptIn(ExperimentalRoborazziApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = A54)
class ScreenshotTest {
    private fun shot(name: String, s: AppSettings = AppSettings(), panel: Panel = Panel.NONE, screen: Screen? = null, premium: Boolean = true, recording: Boolean = false, update: UpdateState = UpdateState.None) {
        // Robolectric n'instancie pas le ContentProvider qui initialise les ressources Compose.
        @Suppress("UNCHECKED_CAST")
        Robolectric.setupContentProvider(Class.forName("org.jetbrains.compose.resources.AndroidContextProvider") as Class<ContentProvider>)
        val content = runBlocking { Content.load { Res.readBytes("files/$it").decodeToString() } }
        val job = Job()
        val model = AppModel(DemoPlatform(s.copy(animations = false), premium, recording, update), content, CoroutineScope(Dispatchers.Unconfined + job))
        if (panel != Panel.NONE) model.toCamera(panel)
        screen?.let(model::open)
        captureRoboImage("build/screens/$name.png") { IrolumaApp(model) }
        job.cancel()
    }

    private val fr = AppSettings(language = "fr")

    @Test fun silver() = shot("01-classic", fr.copy(themeId = "classic-silver"))
    @Test fun graphite() = shot("02-graphite", fr.copy(themeId = "graphite"))
    @Test fun heritage() = shot("03-heritage", fr.copy(themeId = "heritage"))
    @Test fun sakura() = shot("24-sakura", fr.copy(themeId = "sakura"))
    @Test fun forest() = shot("25-forest", fr.copy(themeId = "forest"))
    @Test fun midnight() = shot("26-midnight", fr.copy(themeId = "midnight"))
    @Test fun burgundy() = shot("27-burgundy", fr.copy(themeId = "burgundy"))
    @Test fun titanium() = shot("28-titanium", fr.copy(themeId = "titanium"))
    @Test fun lightBodySettings() = shot("29-sakura-parametres", fr.copy(themeId = "sakura"), screen = Screen.Settings)
    @Test fun lightBodyPremium() = shot("30-sakura-premium", fr.copy(themeId = "sakura"), screen = Screen.Premium, premium = false)
    @Test fun lenses() = shot("31-objectifs", fr.copy(lens = LensChoice("anamorphic", .8f)), Panel.LENSES)
    @Test fun lensesFree() = shot("32-objectifs-gratuit", AppSettings(language = "de", themeId = "classic-silver"), Panel.LENSES, premium = false)
    @Test fun developLens() = shot("33-developper-pellicule", fr, screen = Screen.Develop("m2"))
    @Test fun quick() = shot("04-menu-q", fr, Panel.QUICK)
    @Test fun films() = shot("05-pellicules", fr, Panel.FILMS)
    @Test fun eras() = shot("20-epoca", fr.copy(profileId = "epoca-1960"), Panel.FILMS)
    private val info = UpdateInfo(42, "0.1.0", "iroluma-0.1.0-42.apk", 15_300_000, "a".repeat(64))
    @Test fun update() = shot("21-mise-a-jour", fr, update = UpdateState.Available(info))
    @Test fun updateLoading() = shot("22-mise-a-jour-telechargement", fr.copy(themeId = "heritage"), update = UpdateState.Downloading(info, .62f))
    @Test @Config(qualifiers = "w800dp-h360dp-land-420dpi") fun updateLandscape() = shot("23-mise-a-jour-paysage", AppSettings(language = "de", capture = CaptureConfig(format = AspectFormat.R16_9)), update = UpdateState.Ready(info))
    @Test fun body() = shot("06-boitier", fr, Panel.BODY)
    @Test fun recording() = shot("07-enregistrement", fr, recording = true)
    @Test fun settings() = shot("08-parametres", fr, screen = Screen.Settings)
    @Test fun gallery() = shot("09-planche-contact", fr, screen = Screen.Gallery)
    @Test fun develop() = shot("10-developpement", fr.copy(themeId = "heritage"), screen = Screen.Develop("m2"))
    @Test fun premium() = shot("11-premium", fr, screen = Screen.Premium, premium = false)
    @Test fun japanese() = shot("12-japonais", AppSettings(language = "ja"), Panel.QUICK)
    @Test fun german() = shot("13-allemand", AppSettings(language = "de"), screen = Screen.Settings)
    @Test fun tall() = shot("14-format-9-16", fr.copy(capture = CaptureConfig(format = AspectFormat.R9_16), grid = true, level = true))
    @Test fun fullscreen() = shot("15-plein-ecran", fr.copy(capture = CaptureConfig(format = AspectFormat.R9_16), fullscreen = true))
    @Test fun player() = shot("16-lecture", fr, screen = Screen.Player("m2"))
    @Test @Config(qualifiers = "w800dp-h360dp-land-420dpi") fun landscape() = shot("17-paysage", fr.copy(capture = CaptureConfig(format = AspectFormat.R16_9)))
    @Test @Config(qualifiers = "w800dp-h360dp-land-420dpi") fun landscapeQuick() = shot("18-paysage-q", fr, Panel.QUICK)
    @Test @Config(qualifiers = "w360dp-h640dp-320dpi") fun small() = shot("19-petit-ecran", fr, Panel.FILMS)
}

private const val A54 = "w384dp-h832dp-450dpi"
