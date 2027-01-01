package com.iroluma.app

import android.content.ContentProvider
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureRoboImage
import com.iroluma.core.camera.*
import com.iroluma.core.data.*
import com.iroluma.core.data.AppSettings
import com.iroluma.core.look.*
import com.iroluma.core.model.AspectFormat
import com.iroluma.core.model.CaptureConfig
import com.iroluma.core.model.CaptureMode
import com.iroluma.ui.IrolumaApp
import com.iroluma.ui.design.lens
import com.iroluma.ui.design.metalPlate
import com.iroluma.ui.res.Res
import com.iroluma.ui.state.*
import kotlin.test.assertEquals
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Captures de référence des écrans. `./gradlew :app:recordRoborazziDebug` les écrit dans app/build/screens. */
@OptIn(ExperimentalRoborazziApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = A54)
class ScreenshotTest {
    private fun shot(name: String, s: AppSettings = AppSettings(), panel: Panel = Panel.NONE, screen: Screen? = null, premium: Boolean = true, recording: Boolean = false, update: UpdateState = UpdateState.None, act: (AppModel) -> Unit = {}) {
        // Robolectric n'instancie pas le ContentProvider qui initialise les ressources Compose.
        @Suppress("UNCHECKED_CAST")
        Robolectric.setupContentProvider(Class.forName("org.jetbrains.compose.resources.AndroidContextProvider") as Class<ContentProvider>)
        val content = runBlocking { Content.load { Res.readBytes("files/$it").decodeToString() } }
        val job = Job()
        val model = AppModel(DemoPlatform(s.copy(animations = false), premium, recording, update), content, CoroutineScope(Dispatchers.Unconfined + job))
        if (panel != Panel.NONE) model.toCamera(panel)
        screen?.let(model::open)
        act(model)
        captureRoboImage("build/screens/$name.png") { IrolumaApp(model) }
        job.cancel()
    }

    private val fr = AppSettings(language = "fr")

    /** Glisser dans le bord blanc, sous l'image, change de pellicule ; un geste vertical ne change rien. */
    @Test fun swipeOnThePaper() {
        @Suppress("UNCHECKED_CAST")
        Robolectric.setupContentProvider(Class.forName("org.jetbrains.compose.resources.AndroidContextProvider") as Class<ContentProvider>)
        val content = runBlocking { Content.load { Res.readBytes("files/$it").decodeToString() } }
        val job = Job(); val model = AppModel(DemoPlatform(fr.copy(animations = false, profileId = "instant-camera")), content, CoroutineScope(Dispatchers.Unconfined + job))
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        org.robolectric.Shadows.shadowOf(app.packageManager).addActivityIfNotPresent(android.content.ComponentName(app, androidx.activity.ComponentActivity::class.java))
        val a = Robolectric.buildActivity(androidx.activity.ComponentActivity::class.java).setup().get()
        a.setContent { IrolumaApp(model) }
        fun idle() = org.robolectric.shadows.ShadowLooper.idleMainLooper(100, java.util.concurrent.TimeUnit.MILLISECONDS)
        idle(); val v = a.window.decorView; val y = v.height * .6f
        fun drag(x0: Float, y0: Float, x1: Float, y1: Float) {
            val t = android.os.SystemClock.uptimeMillis()
            fun send(action: Int, i: Int) { val e = android.view.MotionEvent.obtain(t, t + i * 16, action, v.width * (x0 + (x1 - x0) * i / 20), y0 + (y1 - y0) * i / 20, 0); v.dispatchTouchEvent(e); e.recycle(); idle() }
            send(android.view.MotionEvent.ACTION_DOWN, 0); for (i in 1..20) send(android.view.MotionEvent.ACTION_MOVE, i); send(android.view.MotionEvent.ACTION_UP, 20)
        }
        val film = { model.settings.value!!.profileId }
        drag(.5f, y, .5f, y - 60); kotlin.test.assertEquals("instant-camera", film())
        drag(.8f, y, .2f, y); kotlin.test.assertNotEquals("instant-camera", film(), "glissement ignoré à ${v.width}×${v.height}, y=$y")
        // Téléphone ralenti : le geste entier arrive d'un bloc, ou en un seul déplacement.
        fun late(steps: Int) {
            model.films.selectFilm(content.profile("instant-camera")); idle()
            val t = android.os.SystemClock.uptimeMillis(); val e = android.view.MotionEvent.obtain(t, t, android.view.MotionEvent.ACTION_DOWN, v.width * .8f, y, 0); v.dispatchTouchEvent(e)
            val m = android.view.MotionEvent.obtain(t, t + 16, android.view.MotionEvent.ACTION_MOVE, v.width * (.8f - .6f / steps), y, 0)
            for (i in 2..steps) m.addBatch(t + i * 16, v.width * (.8f - .6f * i / steps), y, 1f, 1f, 0)
            v.dispatchTouchEvent(m); v.dispatchTouchEvent(android.view.MotionEvent.obtain(t, t + steps * 16 + 1, android.view.MotionEvent.ACTION_UP, v.width * .2f, y, 0)); idle()
        }
        for (n in listOf(1, 20)) { late(n); kotlin.test.assertNotEquals("instant-camera", film(), "geste en $n points arrivé d'un bloc") }
        job.cancel()
    }

    /** Dans l'éditeur, la date suit le doigt, s'arrête au bord et reste où on la lâche. */
    @Test fun editorDragsTheDate() {
        @Suppress("UNCHECKED_CAST")
        Robolectric.setupContentProvider(Class.forName("org.jetbrains.compose.resources.AndroidContextProvider") as Class<ContentProvider>)
        val content = runBlocking { Content.load { Res.readBytes("files/$it").decodeToString() } }
        val job = Job(); val model = AppModel(DemoPlatform(fr.copy(animations = false, overlay = Overlay(DisplayStyle.CAMCORDER, date = true, time = true, spot = Spot(.5f, .5f)))), content, CoroutineScope(Dispatchers.Unconfined + job))
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        org.robolectric.Shadows.shadowOf(app.packageManager).addActivityIfNotPresent(android.content.ComponentName(app, androidx.activity.ComponentActivity::class.java))
        val a = Robolectric.buildActivity(androidx.activity.ComponentActivity::class.java).setup().get()
        model.open(Screen.Display); a.setContent { IrolumaApp(model) }
        fun idle() = org.robolectric.shadows.ShadowLooper.idleMainLooper(100, java.util.concurrent.TimeUnit.MILLISECONDS)
        idle(); val v = a.window.decorView; val y = v.height * .28f
        fun drag(dx: Float, dy: Float): Spot {
            val t = android.os.SystemClock.uptimeMillis()
            fun send(action: Int, i: Int) { val e = android.view.MotionEvent.obtain(t, t + i * 16, action, v.width * .5f + dx * i / 20, y + dy * i / 20, 0); v.dispatchTouchEvent(e); e.recycle(); idle() }
            send(android.view.MotionEvent.ACTION_DOWN, 0); for (i in 1..20) send(android.view.MotionEvent.ACTION_MOVE, i); send(android.view.MotionEvent.ACTION_UP, 20)
            return model.settings.value!!.overlay.spot!!
        }
        val up = drag(0f, -v.width * .2f); kotlin.test.assertTrue(up.x == .5f && up.y in .1f..<.4f, "vers le haut : $up")
        val down = drag(-v.width * .1f, v.width * .3f); kotlin.test.assertTrue(down.x < .45f && down.y > up.y + .2f, "vers le bas à gauche : $down")
        val edge = drag(-v.width * 1f, 0f); kotlin.test.assertTrue(edge.x > .1f && edge.x < down.x, "au bord : $edge")
        // Choisir un coin rend la date à l'appareil.
        model.edit { it.copy(overlay = it.overlay.copy(corner = Corner.TOP_LEFT, spot = null)) }; idle()
        kotlin.test.assertNull(model.settings.value!!.overlay.spot); job.cancel()
    }

    private val vacances = Overlay(DisplayStyle.CAMCORDER, date = true, time = true, spot = Spot(.5f, .8f), indicators = Indicators.OFF, border = FilmBorder(BorderKind.SUPER8, .4f, BorderColor.AMBER), year = 1987, month = 8, day = 15, order = DateOrder.DMY, tape = false, captions = listOf(Caption("VACANCES 87", Spot(.5f, .14f), .6f)))
    private val noel = Overlay(DisplayStyle.DIGITAL, date = true, border = FilmBorder(BorderKind.PAPER, .5f, BorderColor.CREAM), color = DisplayColor.RED, tape = false, captions = listOf(Caption("JOYEUX NOEL", Spot(.5f, .5f), .7f)))
    private val rangees = listOf(OverlayCode.encode(vacances, "Vacances 87"), OverlayCode.encode(noel, "Noël en famille"))
    @Test fun editorTemplates() = shot("131-editeur-modeles", fr.copy(overlay = rangees[0].overlay, overlays = rangees.map { it.code }), screen = Screen.Display)
    @Test fun editorTemplateCard() = shot("132-modele-partage", fr.copy(overlay = rangees[0].overlay, overlays = rangees.map { it.code }), screen = Screen.OverlayCard(rangees[0].id))
    @Test fun editorTemplateReceived() = shot("133-modele-recu", fr) { it.codes.receive(rangees[1].link) }
    @Test fun editorTemplateAdd() = shot("134-modele-ajout", fr, screen = Screen.OverlayAdd)
    @Test fun editorOnPicture() = shot("135-viseur-modele", fr.copy(overlay = rangees[0].overlay))
    @Test fun editorPremiumReferral() = shot("136-premium-parrainage", fr, screen = Screen.Premium)
    @Test fun silver() = shot("01-classic", fr.copy(themeId = "classic-silver"))
    @Test fun graphite() = shot("02-graphite", fr.copy(themeId = "graphite"))
    @Test fun heritage() = shot("03-heritage", fr.copy(themeId = "heritage"))
    @Test fun sakura() = shot("24-sakura", fr.copy(themeId = "sakura"))
    @Test fun forest() = shot("25-forest", fr.copy(themeId = "forest"))
    /** La molette Fn sur les huit boîtiers : au repos, en chemin, tournée. En gros caractères, « Fn » reste dans la molette. */
    @Test fun fnDial() {
        @Suppress("UNCHECKED_CAST")
        Robolectric.setupContentProvider(Class.forName("org.jetbrains.compose.resources.AndroidContextProvider") as Class<ContentProvider>)
        org.robolectric.RuntimeEnvironment.setFontScale(1.8f)
        val content = runBlocking { Content.load { Res.readBytes("files/$it").decodeToString() } }
        captureRoboImage("build/screens/211-molette-fn.png") {
            val skins = com.iroluma.ui.design.rememberSkins(content.themes); val fonts = com.iroluma.ui.design.rememberFonts()
            androidx.compose.foundation.layout.Column {
                skins.values.forEach { skin ->
                    androidx.compose.runtime.CompositionLocalProvider(com.iroluma.ui.design.LocalSkin provides skin, com.iroluma.ui.design.LocalFonts provides fonts) {
                        androidx.compose.foundation.layout.Row(Modifier.metalPlate(skin, 0.dp).padding(14.dp), androidx.compose.foundation.layout.Arrangement.spacedBy(20.dp)) {
                            listOf(0f, 20f, 45f).forEach { a -> com.iroluma.ui.design.FnDial(androidx.compose.runtime.remember { androidx.compose.runtime.mutableFloatStateOf(a) }, {}, "") }
                        }
                    }
                }
            }
        }
    }

    @Test fun midnight() = shot("26-midnight", fr.copy(themeId = "midnight"))
    @Test fun burgundy() = shot("27-burgundy", fr.copy(themeId = "burgundy"))
    @Test fun titanium() = shot("28-titanium", fr.copy(themeId = "titanium"))
    @Test fun lightBodySettings() = shot("29-sakura-parametres", fr.copy(themeId = "sakura"), screen = Screen.Settings)
    @Test fun lightBodyPremium() = shot("30-sakura-premium", fr.copy(themeId = "sakura"), screen = Screen.Premium, premium = false)
    @Test fun lenses() = shot("31-objectifs", fr.copy(lens = LensChoice("anamorphic", .8f)), Panel.LENSES)
    @Test fun lensesFree() = shot("32-objectifs-gratuit", AppSettings(language = "de", themeId = "classic-silver"), Panel.LENSES, premium = false)
    @Test fun developLens() = shot("33-developper-pellicule", fr, screen = Screen.Develop("m2"))
    private val tokyo = Recipe("t", "Tokyo Rain", "night-800", LookAdjustments(grain = .32f, halation = .45f, temperature = 3800, saturation = .88f, contrast = .08f, vignette = .24f), LensChoice("soft-mist"))
    @Test fun recipe() = shot("34-recette", fr.copy(recipes = listOf(tokyo)), screen = Screen.RecipeCard("t"))
    @Test fun recipeOnThePlate() = shot("137-recette-plaque", fr.copy(recipes = listOf(tokyo), profileId = "night-800", adjustments = tokyo.adjustments, lens = tokyo.lens!!, recipeId = "t"))
    @Test @Config(qualifiers = "w891dp-h411dp-land-420dpi") fun recipeOnThePlateWide() = shot("138-recette-plaque-paysage", fr.copy(recipes = listOf(tokyo.copy(name = "Été indien à la mer 2026")), profileId = "epoca-1980", adjustments = tokyo.adjustments, lens = tokyo.lens!!, recipeId = "t"))
    @Test fun recipeInStrip() = shot("35-recettes-tiroir", fr.copy(recipes = listOf(tokyo), profileId = "night-800", adjustments = tokyo.adjustments, lens = tokyo.lens!!, recipeId = "t"), Panel.FILMS)
    @Test fun recipeImport() = shot("36-recette-import", fr.copy(themeId = "forest"), screen = Screen.RecipeImport)
    @Test fun recipeReceived() = shot("37-recette-recue", AppSettings(language = "ja"), premium = false) { it.codes.receive(RecipeCode.link(tokyo)) }

    /** Les trois images partagées : le QR Code doit se relire dans chacune, même réduite comme sur un réseau social. */
    @Test fun sharedImagesAreReadable() {
        @Suppress("UNCHECKED_CAST")
        Robolectric.setupContentProvider(Class.forName("org.jetbrains.compose.resources.AndroidContextProvider") as Class<ContentProvider>)
        val content = runBlocking { Content.load { Res.readBytes("files/$it").decodeToString() } }
        val images = mutableMapOf<String, android.graphics.Bitmap>()
        captureRoboImage("build/partage.png") {
            val fonts = com.iroluma.ui.design.rememberFonts(); val skins = com.iroluma.ui.design.rememberSkins(content.themes); val resolver = androidx.compose.ui.platform.LocalFontFamilyResolver.current
            androidx.compose.foundation.layout.Box(Modifier.size(20.dp).background(Color.Black))
            if (skins.isNotEmpty()) {
                val art = com.iroluma.ui.design.RecipeArt(resolver, fonts, skins.getValue("heritage"))
                val lens = content.lens("soft-mist")
                val rows = listOf("Grain" to "32 %", "Halation" to "45 %", "Vignettage" to "24 %", "Contraste" to "+8 %", "Saturation" to "−12 %", "Teinte" to "3800 K")
                val sheet = com.iroluma.ui.design.RecipeSheet(tokyo.name, content.profile("night-800"), lens, lens.name, rows, Recipes.qr(RecipeCode.link(tokyo)), "Recette", "Scannez avec l'appareil photo du téléphone pour obtenir cette recette", "iroluma.deloffre.fr")
                val photo = ImageBitmap(1080, 1350).also { androidx.compose.ui.graphics.drawscope.CanvasDrawScope().draw(androidx.compose.ui.unit.Density(1f), androidx.compose.ui.unit.LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(it), androidx.compose.ui.geometry.Size(1080f, 1350f)) { demoScene() } }
                images["fiche"] = art.card(sheet).asAndroidBitmap(); images["photo"] = art.poster(sheet, photo).asAndroidBitmap(); images["qr"] = art.code(sheet).asAndroidBitmap()
            }
        }
        assertEquals(3, images.size)
        for ((name, b) in images) {
            java.io.File("build/screens/partage-$name.png").outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            for (w in listOf(1080, 720)) {
                val small = if (w == 1080) b else android.graphics.Bitmap.createScaledBitmap(b, w, w * b.height / b.width, true)
                assertEquals(RecipeCode.link(tokyo), Recipes.decode(small), "$name à $w px")
            }
        }
    }
    private val edited get() = fr.copy(recipes = listOf(tokyo), profileId = "night-800", adjustments = tokyo.adjustments.copy(grain = .5f), lens = tokyo.lens!!, recipeId = "t")
    @Test fun recipeOptions() = shot("40-options-recette", edited, Panel.FILMS) { it.showMenu(FilmMenu("night-800", "t")) }
    @Test fun filmOptions() = shot("41-options-pellicule", fr, Panel.FILMS) { it.showMenu(FilmMenu("soleil-200")) }
    @Test fun allFilms() = shot("100-toutes-les-pellicules", fr.copy(recipes = listOf(tokyo), favoriteProfiles = setOf("super-8", "vhs-1995", "jade-400")), screen = Screen.Films)
    @Test fun allFilmsJapanese() = shot("101-toutes-les-pellicules-ja", AppSettings(language = "ja", themeId = "graphite"), screen = Screen.Films, premium = false)
    @Test fun shutterSounds() = shot("102-son-declencheur", fr.copy(profileId = "chrome-64", quickSettings = listOf(com.iroluma.core.data.QuickSetting.SOUND, com.iroluma.core.data.QuickSetting.FORMAT, com.iroluma.core.data.QuickSetting.DATE)), Panel.QUICK)
    @Test fun surveillance() = shot("103-surveillance", fr.copy(profileId = "cctv", overlay = Overlay(indicators = Indicators.VIEWFINDER)), recording = true)
    @Test fun allFilmsForest() = shot("104-toutes-les-pellicules-bandes", fr.copy(themeId = "forest", favoriteProfiles = setOf("peephole", "cctv", "photobooth")), screen = Screen.Films)
    @Test fun foreignCode() = shot("105-code-etranger", fr) { m -> m.codes.scan(true); runBlocking { (m.camera as DemoCamera).events.emit(EngineEvent.CodeRead("https://example.com")) } }
    private fun lost(m: com.iroluma.ui.state.AppModel) { m.codes.scan(true)
        (m.camera as DemoCamera).diagnostics.value = Diagnostics(scan = ScanReport(ScanPath(24, 1080, 810, 18, 231, 41), ScanPath(14, 1080, 1440, 12, 240, 63))) }
    @Test fun scanWithoutResult() = shot("106-qr-introuvable", fr) { lost(it) }
    @Test @Config(qualifiers = "w800dp-h360dp-land-420dpi") fun scanWithoutResultLandscape() = shot("107-qr-introuvable-paysage", fr) { lost(it) }
    private val photo get() = fr.copy(capture = com.iroluma.core.model.CaptureConfig(mode = com.iroluma.core.model.CaptureMode.PHOTO))
    @Test fun flashAuto() = shot("108-flash-auto", photo.copy(flash = com.iroluma.core.model.FlashMode.AUTO))
    @Test fun lamp() = shot("109-lampe", fr, recording = true) { it.shooting.nextLight() }
    @Test fun lowBattery() = shot("110-batterie-faible", fr) { (it.platform.batteryPercent as kotlinx.coroutines.flow.MutableStateFlow).value = 9 }
    @Test fun closedByTheLens() = shot("117-non-disponible", fr.copy(quickSettings = listOf(QuickSetting.KELVIN, QuickSetting.FOCUS, QuickSetting.RESOLUTION, QuickSetting.FPS, QuickSetting.FORMAT, QuickSetting.CONTRAST)), Panel.QUICK) {
        (it.camera as DemoCamera).state.update { s -> s.copy(capabilities = s.capabilities.copy(kelvin = false, manualFocus = false)) }; it.say(Notice.UNSUPPORTED)
    }
    @Test fun flashWithManualExposure() = shot("165-flash-pose-manuelle", photo.copy(flash = com.iroluma.core.model.FlashMode.ON)) { it.shooting.setManual { c -> c.copy(shutterNs = 8_000_000) }; it.shooting.nextLight() }
    @Test fun noFlash() = shot("111-sans-flash", fr) { (it.camera as DemoCamera).state.update { s -> s.copy(capabilities = s.capabilities.copy(flash = false)) } }
    @Test fun charging() = shot("96-en-charge") { (it.platform.charging as kotlinx.coroutines.flow.MutableStateFlow).value = true }
    @Test fun chargingCamcorder() = shot("97-en-charge-camescope", fr.copy(profileId = "vhs-1995", overlay = osd(DisplayStyle.AUTO))) { (it.platform.charging as kotlinx.coroutines.flow.MutableStateFlow).value = true }
    @Test fun chargingMiniDv() = shot("98-en-charge-minidv", fr.copy(overlay = osd(DisplayStyle.MINIDV))) { (it.platform.charging as kotlinx.coroutines.flow.MutableStateFlow).value = true }
    @Test fun chargingDigital() = shot("99-en-charge-numerique", fr.copy(overlay = osd(DisplayStyle.DIGITAL))) { (it.platform.charging as kotlinx.coroutines.flow.MutableStateFlow).value = true }
    @Test fun filmValues() = shot("90-valeurs-pellicule", fr.copy(filmAdjustments = mapOf("soleil-200" to com.iroluma.core.look.LookAdjustments(vignette = .6f)), adjustments = com.iroluma.core.look.LookAdjustments(vignette = .6f)), Panel.LOOK)
    @Test @Config(qualifiers = "w800dp-h360dp-land-420dpi") fun landscapeValues() = shot("91-paysage-valeurs", edited, Panel.LOOK)
    @Test fun instant() = shot("92-instant-camera", fr.copy(profileId = "instant-camera"))
    /** Les réglages montrent le choix qu'on vient de faire, même caméra à l'arrêt. */
    @Test fun settingsFollowTheChoice() = shot("180-reglages-choix", fr, screen = Screen.Settings) { m ->
        (m.camera as DemoCamera).asleep = true; m.capture { it.copy(resolution = com.iroluma.core.model.VideoResolution.HD720) }; m.capture { it.copy(fps = 60) }; m.capture { it.copy(photoMegapixels = 5) }
    }
    @Test fun stereo() = shot("166-stereo", fr.copy(profileId = "stereo-3d")) { it.shooting.shutter() }
    @Test fun kaleido() = shot("167-kaleido", fr.copy(profileId = "kaleido"))
    @Test fun slitScan() = shot("168-slit-scan", fr.copy(profileId = "slit-scan")) { it.shooting.shutter() }
    @Test fun doubleExposure() = shot("169-double-exposure", fr.copy(profileId = "double-exposure")) { it.shooting.shutter() }
    @Test fun halfFrame() = shot("170-half-frame", fr.copy(profileId = "half-frame")) { it.shooting.shutter() }
    @Test fun postcard() = shot("171-postcard", fr.copy(profileId = "postcard"))
    @Test fun passport() = shot("172-passport", fr.copy(profileId = "passport"))
    @Test fun memoryStrip() = shot("173-memory-strip", fr.copy(profileId = "memory-strip")) { m -> repeat(2) { m.shooting.shutter() } }
    @Test fun negativeColor() = shot("174-negative", fr.copy(profileId = "negative-color"))
    @Test @Config(qualifiers = "w800dp-h360dp-land-420dpi") fun landscapeStereo() = shot("175-paysage-stereo", AppSettings(language = "de", profileId = "stereo-3d")) { it.shooting.shutter() }
    @Test @Config(qualifiers = "w800dp-h360dp-land-420dpi") fun landscapeMemory() = shot("176-paysage-memory", fr.copy(profileId = "memory-strip")) { it.shooting.shutter() }
    @Test @Config(qualifiers = "w800dp-h360dp-land-420dpi") fun landscapePostcard() = shot("177-paysage-postcard", fr.copy(profileId = "postcard"))
    @Test @Config(qualifiers = "w360dp-h640dp-320dpi") fun smallStereo() = shot("178-petit-ecran-stereo", AppSettings(language = "ja", profileId = "stereo-3d")) { it.shooting.shutter() }
    @Test fun fisheye() = shot("179-objectif-fisheye", fr.copy(lens = LensChoice("fisheye")), Panel.LENSES)
    @Test fun photobooth() = shot("93-photobooth", fr.copy(profileId = "photobooth")) { m -> repeat(2) { m.shooting.shutter() } }
    /** Noms entiers sur la plaque étroite, date de la cassette au-dessus du zoom. */
    @Test @Config(qualifiers = "w800dp-h360dp-land-420dpi") fun landscapeTape() = shot("124-paysage-vhs", fr.copy(profileId = "vhs-1995", lens = LensChoice("portrait-50")))
    @Test @Config(qualifiers = "w800dp-h360dp-land-420dpi") fun landscapeBooth() = shot("94-paysage-photobooth", fr.copy(profileId = "photobooth")) { m -> repeat(2) { m.shooting.shutter() } }
    @Test @Config(qualifiers = "w800dp-h360dp-land-420dpi") fun landscapeInstant() = shot("95-paysage-instant", fr.copy(profileId = "instant-camera"))
    @Test fun recipeValues() = shot("42-valeurs-recette", edited, Panel.LOOK)
    @Test fun recipeEditedStrip() = shot("43-recette-modifiee", edited, Panel.FILMS)
    @Test @Config(qualifiers = "w800dp-h360dp-land-420dpi") fun landscapeEdited() = shot("44-paysage-modifiee", edited, Panel.FILMS)
    @Test @Config(qualifiers = "w800dp-h360dp-land-420dpi") fun landscapeOptions() = shot("45-paysage-options", edited, Panel.FILMS) { it.showMenu(FilmMenu("night-800", "t")) }
    private fun osd(style: DisplayStyle, ind: Indicators = Indicators.VIEWFINDER) = Overlay(style, date = true, time = true, indicators = ind)
    @Test fun osdCine() = shot("50-ecran-cine", fr.copy(overlay = osd(DisplayStyle.CINE)), recording = true)
    @Test fun osdCamcorder() = shot("51-ecran-camescope", fr.copy(overlay = osd(DisplayStyle.CAMCORDER)), recording = true)
    @Test fun osdMiniDv() = shot("52-ecran-minidv", fr.copy(overlay = osd(DisplayStyle.MINIDV)))
    @Test fun osdDigital() = shot("53-ecran-numerique", fr.copy(overlay = osd(DisplayStyle.DIGITAL)), recording = true)
    @Test fun osdInVideo() = shot("59-ecran-dans-la-video", fr.copy(profileId = "vhs-1995", overlay = osd(DisplayStyle.AUTO, Indicators.VIDEO)), recording = true)
    @Test @Config(qualifiers = "w800dp-h360dp-land-420dpi") fun osdLandscape() = shot("60-ecran-paysage", fr.copy(overlay = osd(DisplayStyle.CAMCORDER)), recording = true)
    @Test fun osdNoMark() = shot("65-date-sans-signature", fr.copy(watermark = false, overlay = osd(DisplayStyle.CINE)), recording = true)
    @Test fun osdVerticalLeft() = shot("66-date-verticale-gauche", fr.copy(overlay = osd(DisplayStyle.CAMCORDER).copy(direction = Direction.VERTICAL)))
    @Test fun osdVerticalCine() = shot("67-date-verticale-cine", fr.copy(overlay = osd(DisplayStyle.CINE).copy(corner = Corner.BOTTOM_LEFT)))
    // Éditeur d'incrustations : date choisie et placée, écritures, couleurs, bordures.
    private fun edited(b: BorderKind, c: BorderColor, f: StampFont, spot: Spot?) = Overlay(DisplayStyle.CINE, date = true, time = true, counter = true, font = f, year = 1987, month = 8, day = 15, spot = spot, border = FilmBorder(b, .5f, c), indicators = Indicators.VIDEO)
    @Test fun editorSpot() = shot("125-editeur-place", fr.copy(overlay = edited(BorderKind.NONE, BorderColor.BLACK, StampFont.VHS, Spot(.5f, .7f)).copy(color = DisplayColor.CUSTOM, opacity = .7f)), screen = Screen.Display)
    @Test fun editorPerforated() = shot("126-viseur-perforations", fr.copy(overlay = edited(BorderKind.PERFORATED, BorderColor.BLACK, StampFont.FILM, null)))
    @Test fun editorSuper8() = shot("127-viseur-super8", fr.copy(profileId = "super-8", overlay = edited(BorderKind.SUPER8, BorderColor.BLACK, StampFont.DIGITAL, null)))
    @Test fun editorGate() = shot("128-viseur-fenetre", fr.copy(profileId = "vhs-1995", overlay = edited(BorderKind.GATE, BorderColor.AMBER, StampFont.AUTO, Spot(.5f, .8f))))
    @Test @Config(qualifiers = "w800dp-h360dp-land-420dpi") fun editorWide() = shot("129-viseur-perforations-paysage", fr.copy(overlay = edited(BorderKind.PERFORATED, BorderColor.CREAM, StampFont.AUTO, Spot(1f, 1f))))
    @Test @Config(qualifiers = "w411dp-h3000dp-port-420dpi") fun editorWhole() = shot("130-editeur-entier", fr.copy(overlay = edited(BorderKind.PAPER, BorderColor.WHITE, StampFont.FILM, Spot(.4f, .3f)).copy(color = DisplayColor.CUSTOM)), screen = Screen.Display)
    @Test fun displayCine() = shot("54-affichage-cine", fr.copy(overlay = osd(DisplayStyle.CINE)), screen = Screen.Display)
    @Test fun displayCamcorder() = shot("55-affichage-camescope", fr.copy(overlay = osd(DisplayStyle.CAMCORDER).copy(order = DateOrder.DMY, corner = Corner.BOTTOM_LEFT)), screen = Screen.Display)
    @Test fun displayMiniDv() = shot("56-affichage-minidv", fr.copy(overlay = osd(DisplayStyle.MINIDV)), screen = Screen.Display)
    @Test fun displayDigital() = shot("57-affichage-numerique", AppSettings(language = "ja", overlay = osd(DisplayStyle.DIGITAL)), screen = Screen.Display)
    @Test @Config(qualifiers = "w800dp-h360dp-land-420dpi") fun displayLandscape() = shot("58-affichage-paysage", fr.copy(overlay = osd(DisplayStyle.CINE)), screen = Screen.Display)
    @Test fun fullscreen34() = shot("39-plein-ecran-34", fr.copy(profileId = "epoca-1950", themeId = "graphite", fullscreen = true))
    @Test fun quick() = shot("04-menu-q", fr, Panel.QUICK)
    @Test fun framesNone() = shot("212-cadres-aucun", fr.copy(capture = CaptureConfig(mode = CaptureMode.PHOTO)), Panel.FRAMES)
    @Test fun framesStyle() = shot("213-cadre-et-pellicule", fr.copy(capture = CaptureConfig(mode = CaptureMode.PHOTO), profileId = "chrome-64", frameId = "instant-camera", favoriteProfiles = setOf("instant-camera")), Panel.FRAMES)
    @Test fun framesWaiting() = shot("214-cadre-en-video", AppSettings(language = "de", themeId = "classic-silver", frameId = "postcard"), Panel.FRAMES, premium = false)
    @Test @Config(qualifiers = "w800dp-h360dp-land-420dpi") fun framesLandscape() = shot("215-paysage-cadres", fr.copy(capture = CaptureConfig(mode = CaptureMode.PHOTO), frameId = "photobooth"), Panel.FRAMES)
    @Test @Config(qualifiers = "w360dp-h640dp-320dpi") fun framesSmall() = shot("216-petit-ecran-cadres", AppSettings(capture = CaptureConfig(mode = CaptureMode.PHOTO), language = "es", frameId = "postcard"), Panel.FRAMES)
    @Test fun allFrames() = shot("217-tous-les-cadres", fr.copy(capture = CaptureConfig(mode = CaptureMode.PHOTO), frameId = "half-frame", favoriteProfiles = setOf("photobooth")), screen = Screen.Frames)
    @Test fun filmsInPhoto() = shot("218-pellicules-en-photo", fr.copy(capture = CaptureConfig(mode = CaptureMode.PHOTO), profileId = "super-8"), Panel.FILMS)
    @Test fun films() = shot("05-pellicules", fr, Panel.FILMS)
    @Test fun eras() = shot("20-epoca", fr.copy(profileId = "epoca-1960"), Panel.FILMS)
    private val info = UpdateInfo(42, "0.1.0", "iroluma-0.1.0-42.apk", 15_300_000, "a".repeat(64))
    @Test fun update() = shot("21-mise-a-jour", fr, update = UpdateState.Available(info))
    @Test fun updateLoading() = shot("22-mise-a-jour-telechargement", fr.copy(themeId = "heritage"), update = UpdateState.Downloading(info, .62f))
    @Test @Config(qualifiers = "w800dp-h360dp-land-420dpi") fun updateLandscape() = shot("23-mise-a-jour-paysage", AppSettings(language = "de", capture = CaptureConfig(format = AspectFormat.R16_9)), update = UpdateState.Ready(info))
    @Test fun body() = shot("06-boitier", fr, Panel.BODY)
    @Test fun recording() = shot("07-enregistrement", fr, recording = true)
    @Test @Config(qualifiers = "w411dp-h2600dp-port-420dpi") fun settingsToTheEnd() = shot("71-parametres-entiers", fr, screen = Screen.Settings, premium = false)
    @Test fun settingsScrolled() = shot("89-parametres-fondu", fr, screen = Screen.Settings, premium = false) { it.settingsScroll = 150 }
    @Test fun settings() = shot("08-parametres", fr, screen = Screen.Settings)
    @Test fun gallery() = shot("09-planche-contact", fr, screen = Screen.Gallery)
    @Test fun develop() = shot("10-developpement", fr.copy(themeId = "heritage"), screen = Screen.Develop("m2"))
    private fun plan(p: OfferPeriod, renews: Boolean): (AppModel) -> Unit = { m -> (m.platform.purchases.state as kotlinx.coroutines.flow.MutableStateFlow).value = PurchaseState(premium = true, plan = p, renews = renews) }
    @Test fun premiumYearly() = shot("112-premium-annuel", fr, screen = Screen.Premium, act = plan(OfferPeriod.YEARLY, true))
    @Test fun signatureLocked() = shot("139-signature-verrouillee", fr, screen = Screen.Settings, premium = false) { it.settingsQuery = "signature" }
    @Test fun signatureInPremium() = shot("140-signature-premium", fr, screen = Screen.Settings) { it.settingsQuery = "watermark" }
    @Test fun premiumCancelled() = shot("113-premium-resilie", fr.copy(language = "de"), screen = Screen.Premium, act = plan(OfferPeriod.MONTHLY, false))
    @Test fun premiumInSettings() = shot("114-premium-parametres", fr, screen = Screen.Settings, act = plan(OfferPeriod.LIFETIME, true))
    @Test fun premiumByCode() = shot("115-premium-code", fr, screen = Screen.Settings, premium = false) { it.codes.receive(UnlockCode.LINK + "A".repeat(27)); it.open(Screen.Settings) }
    @Test fun premiumByCodePage() = shot("116-premium-code-page", fr, screen = Screen.Settings, premium = false) { it.codes.receive(UnlockCode.LINK + "A".repeat(27)); it.open(Screen.Premium) }
    private fun sponsor(m: AppModel, s: Sponsorship = DEMO_SPONSOR) { (m.platform.referral.state as kotlinx.coroutines.flow.MutableStateFlow).value = ReferralState(sponsor = s) }
    @Test fun referralStart() = shot("118-parrainage-accord", fr, screen = Screen.Referral, premium = false)
    @Test fun referralClosed() = shot("119-parrainage-ferme", fr.copy(language = "de"), screen = Screen.Referral, premium = false) { (it.platform as DemoPlatform).referralAnswer = ReferralResult.CLOSED; it.referrals.becomeSponsor() }
    @Test fun referralCount() = shot("120-parrainage-compteur", fr, screen = Screen.Referral, premium = false) { sponsor(it) }
    @Test fun referralReached() = shot("121-parrainage-palier", AppSettings(language = "ja"), screen = Screen.Referral) { sponsor(it, DEMO_SPONSOR.copy(guests = 11, months = 6, until = 4_000_000_000_000)) }
    @Test fun invitation() = shot("122-invitation", fr, screen = Screen.Invite("Ab3_-Ab3_-xy"), premium = false)
    private fun guest(takes: Int): (AppModel) -> Unit = { (it.platform as DemoPlatform).referral.state.value = ReferralState(joined = true, takes = takes) }
    @Test fun guestProgress() = shot("137-filleul-prises", fr, screen = Screen.Premium, premium = false, act = guest(3))
    @Test fun guestAccepted() = shot("138-filleul-invitation", fr, screen = Screen.Invite("Ab3_-Ab3_-xy"), premium = false, act = guest(4))
    @Test fun haveInvitation() = shot("142-j-ai-une-invitation", fr, screen = Screen.Guest, premium = false) { it.referrals.pasteInvite() }
    @Test fun invitationForASponsor() = shot("143-invitation-parrain", fr, screen = Screen.Invite("Ab3_-Ab3_-xy"), premium = false) { sponsor(it) }
    @Test fun settingsGuest() = shot("144-parametres-filleul", fr, screen = Screen.Settings, premium = false, act = guest(3))
    @Test fun settingsSponsor() = shot("145-parametres-parrain", fr, screen = Screen.Settings, premium = false) { sponsor(it) }
    @Test fun rescue() = shot("139-parrainage-secours", fr, screen = Screen.Referral, premium = false) { sponsor(it); it.open(Screen.Rescue) }
    @Test fun recover() = shot("140-parrainage-recuperer", fr, screen = Screen.Recover, premium = false) { (it.platform as DemoPlatform).referralAnswer = ReferralResult.NONE; it.referrals.findSponsor() }
    @Test fun recoverGerman() = shot("141-parrainage-recuperer-de", fr.copy(language = "de"), screen = Screen.Recover, premium = false)
    @Test fun sponsorMove() = shot("123-parrainage-deplacer", fr, screen = Screen.SponsorMove("Z".repeat(27)), premium = false) { (it.platform as DemoPlatform).referralAnswer = ReferralResult.TOO_SOON; it.referrals.moveSponsor("Z".repeat(27)) }
    @Test fun premium() = shot("11-premium", fr, screen = Screen.Premium, premium = false)
    @Test fun japanese() = shot("12-japonais", AppSettings(language = "ja"), Panel.QUICK)
    private fun search(name: String, q: String, s: AppSettings = fr) = shot(name, s, screen = Screen.Settings) { it.settingsQuery = q }
    @Test fun searchDate() = search("61-recherche-date", "epoque")
    @Test fun searchSound() = search("62-recherche-son", "son")
    @Test fun searchHour() = search("63-recherche-heure", "heure")
    @Test @Config(qualifiers = "w800dp-h360dp-land-420dpi") fun wideWithoutChoosing() = shot("73-large-automatique", fr)
    @Test @Config(qualifiers = "w800dp-h360dp-land-420dpi") fun fullscreenWide() = shot("74-plein-ecran-large", fr.copy(capture = CaptureConfig(format = AspectFormat.R9_16), fullscreen = true))
    private val azur = BodyCode.decode("v=1&n=Azur&m=c9ced6&t=2&c=1f5673&g=2&s=e8d9b0&l=e07a1f&a=e07a1f&b=e9e2d2&k=40&h=70")!!
    private val worn = fr.copy(bodies = listOf(azur.code), themeId = azur.id)
    @Test fun customBody() = shot("81-boitier-personnel", worn)
    @Test fun customBodyList() = shot("82-boitier-liste", worn, Panel.BODY)
    @Test fun customBodyReceived() = shot("83-boitier-recu", fr) { it.codes.receive(azur.link) }
    @Test fun customBodyShared() = shot("84-boitier-partage", worn, screen = Screen.Body(azur.id))
    @Test fun premiumCodeInViewfinder() = shot("88-recette-premium", fr, premium = false) { m -> runBlocking { (m.camera as DemoCamera).events.emit(EngineEvent.CodeRead(RecipeCode.link(tokyo))) } }
    private fun AppModel.demo() = platform as DemoPlatform
    @Test fun backup() = shot("141-sauvegarde", fr) { it.open(Screen.Backup) }
    @Test fun backupRunning() = shot("142-sauvegarde-en-cours", fr) { it.demo().vault.hold = .42f; it.open(Screen.Backup); it.backups.save(it.backups.plan(it.settings.value!!, it.library.value, BackupChoice())) }
    private fun other(m: AppModel) { m.demo().vault.file = BackupRead.Ok(Backup.plan(1_760_000_000_000, "", fr.copy(recipes = listOf(tokyo)), Library(entries = m.library.value.map { if (it.id == "m1") it else it.copy(createdAt = it.createdAt + 5) }), BackupChoice(projects = BackupScope.ALL)), true) }
    @Test fun restore() = shot("143-restauration", fr) { other(it); it.backups.open("x") }
    @Test fun restored() = shot("144-restauration-finie", fr) { other(it); it.demo().vault.stop = 5; it.backups.open("x"); it.backups.restore(true, true, true) }
    @Test fun restoreNewer() = shot("145-sauvegarde-recente", fr.copy(language = "de")) { it.demo().vault.file = BackupRead.Newer; it.backups.open("x") }
    @Test fun galleryDeveloping() = shot("146-planche-developpements", fr, screen = Screen.Gallery) { m ->
        val job = DevelopJob("a", "m2", "jade-400"); kotlinx.coroutines.runBlocking { m.demo().media.edit { it.copy(jobs = listOf(job, job.copy(id = "b"), job.copy(id = "c", stopped = true))) } }
        m.demo().exporter.state.value = ExportState.Running("m2", .37f, "a")
    }
    @Test fun developKeepsOriginal() = shot("147-original-garde", fr, screen = Screen.Develop("m2"))
    /** Informations d'une prise, ouvertes d'un appui, avec l'envoi du projet. */
    @Test fun projectInfo() {
        @Suppress("UNCHECKED_CAST")
        Robolectric.setupContentProvider(Class.forName("org.jetbrains.compose.resources.AndroidContextProvider") as Class<ContentProvider>)
        val content = runBlocking { Content.load { Res.readBytes("files/$it").decodeToString() } }
        val job = Job(); val model = AppModel(DemoPlatform(fr.copy(animations = false)), content, CoroutineScope(Dispatchers.Unconfined + job)); model.open(Screen.Player("p1"))
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        org.robolectric.Shadows.shadowOf(app.packageManager).addActivityIfNotPresent(android.content.ComponentName(app, androidx.activity.ComponentActivity::class.java))
        val a = Robolectric.buildActivity(androidx.activity.ComponentActivity::class.java).setup().get(); a.setContent { IrolumaApp(model) }
        fun idle() = org.robolectric.shadows.ShadowLooper.idleMainLooper(100, java.util.concurrent.TimeUnit.MILLISECONDS)
        fun tap(x: Float, y: Float) { val v = a.window.decorView; val t = android.os.SystemClock.uptimeMillis(); for ((i, k) in listOf(android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_UP).withIndex()) { v.dispatchTouchEvent(android.view.MotionEvent.obtain(t, t + i * 40, k, v.width * x, v.height * y, 0)); idle() } }
        idle(); tap(.5f, .955f); a.window.decorView.captureRoboImage("build/screens/148-projet-infos.png")
        tap(.5f, .8f); kotlin.test.assertEquals(Screen.Backup, model.screen.value); kotlin.test.assertEquals(listOf("p1"), (model.platform as DemoPlatform).vault.written!!.items.map { it.entry.id })
        job.cancel()
    }
    /** Deux doigts qui s'écartent agrandissent la photo ; un double appui revient à l'image entière. */
    @Test fun pinchOnAPhoto() {
        @Suppress("UNCHECKED_CAST")
        Robolectric.setupContentProvider(Class.forName("org.jetbrains.compose.resources.AndroidContextProvider") as Class<ContentProvider>)
        val content = runBlocking { Content.load { Res.readBytes("files/$it").decodeToString() } }
        val job = Job(); val p = DemoPlatform(fr.copy(animations = false)); val model = AppModel(p, content, CoroutineScope(Dispatchers.Unconfined + job)); model.open(Screen.Player("p1"))
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        org.robolectric.Shadows.shadowOf(app.packageManager).addActivityIfNotPresent(android.content.ComponentName(app, androidx.activity.ComponentActivity::class.java))
        val a = Robolectric.buildActivity(androidx.activity.ComponentActivity::class.java).setup().get(); a.setContent { IrolumaApp(model) }
        fun idle(ms: Long = 16) = org.robolectric.shadows.ShadowLooper.idleMainLooper(ms, java.util.concurrent.TimeUnit.MILLISECONDS)
        idle(200); val v = a.window.decorView; val cx = v.width * .72f; val cy = v.height * .4f
        val t = android.os.SystemClock.uptimeMillis(); var at = t
        fun send(action: Int, vararg xs: Float) {
            val props = Array(xs.size) { i -> android.view.MotionEvent.PointerProperties().apply { id = i; toolType = android.view.MotionEvent.TOOL_TYPE_FINGER } }
            val coords = Array(xs.size) { i -> android.view.MotionEvent.PointerCoords().apply { x = xs[i]; y = cy; pressure = 1f; size = 1f } }
            at += 16; v.dispatchTouchEvent(android.view.MotionEvent.obtain(t, at, action, xs.size, props, coords, 0, 0, 1f, 1f, 0, 0, android.view.InputDevice.SOURCE_TOUCHSCREEN, 0)); idle()
        }
        val second = 1 shl android.view.MotionEvent.ACTION_POINTER_INDEX_SHIFT
        send(android.view.MotionEvent.ACTION_DOWN, cx - 60); send(android.view.MotionEvent.ACTION_POINTER_DOWN or second, cx - 60, cx + 60)
        for (i in 1..20) send(android.view.MotionEvent.ACTION_MOVE, cx - 60 - i * 8, cx + 60 + i * 8)
        send(android.view.MotionEvent.ACTION_POINTER_UP or second, cx - 220, cx + 220); send(android.view.MotionEvent.ACTION_UP, cx - 220); idle(400)
        v.captureRoboImage("build/screens/151-photo-agrandie.png"); kotlin.test.assertEquals(listOf(2400, 4096), p.photoSides, "l'image fine arrive en s'approchant")
        repeat(2) { val d = android.os.SystemClock.uptimeMillis(); v.dispatchTouchEvent(android.view.MotionEvent.obtain(d, d, android.view.MotionEvent.ACTION_DOWN, cx, cy, 0)); idle(20); v.dispatchTouchEvent(android.view.MotionEvent.obtain(d, d + 20, android.view.MotionEvent.ACTION_UP, cx, cy, 0)); idle(80) }
        idle(500); v.captureRoboImage("build/screens/152-photo-entiere.png"); job.cancel()
    }
    private fun finder(name: String, s: AppSettings, r: com.iroluma.core.camera.CameraReading? = null, act: (AppModel) -> Unit = {}) = shot(name, s) { m -> r?.let { (m.camera as DemoCamera).reading.value = it }; act(m) }
    private fun lit(m: AppModel, light: Float) { (m.camera.reading as kotlinx.coroutines.flow.MutableStateFlow).let { it.value = it.value.copy(light = light) } }
    @Test fun finderReflex82() = finder("153-viseur-reflex-82", fr.copy(finder = Finder.REFLEX_82))
    @Test fun finderReflex82Blurred() = finder("154-viseur-reflex-82-flou", fr.copy(finder = Finder.REFLEX_82), com.iroluma.core.camera.CameraReading(16_000_000, 1.8f, com.iroluma.core.camera.FocusState.SEARCHING)) { lit(it, 1f) }
    @Test fun finderRangefinder() = finder("155-viseur-telemetre-84", fr.copy(finder = Finder.RANGEFINDER_84))
    @Test fun finderReflex76() = finder("156-viseur-reflex-76", fr.copy(finder = Finder.REFLEX_76)) { lit(it, 1f) }
    @Test fun finderRangefinderUnder() = finder("181-viseur-telemetre-84-flou", fr.copy(finder = Finder.RANGEFINDER_84), com.iroluma.core.camera.CameraReading(16_000_000, 1.8f, com.iroluma.core.camera.FocusState.SEARCHING)) { lit(it, -1.4f) }
    @Test @Config(qualifiers = "w800dp-h360dp-land-420dpi") fun finderWideRangefinder() = finder("182-viseur-telemetre-paysage", fr.copy(finder = Finder.RANGEFINDER_84, capture = CaptureConfig(format = AspectFormat.R16_9)))
    /** Photo, affichage de caméscope et viseur ensemble : la touche du flash ne recouvre aucun témoin. */
    @Test fun finderWithDigital() = finder("183-viseur-reflex-76-numerique", fr.copy(finder = Finder.REFLEX_76, capture = CaptureConfig(mode = CaptureMode.PHOTO), overlay = osd(DisplayStyle.DIGITAL))) { lit(it, -2.4f) }
    @Test fun photoMiniDv() = shot("184-photo-minidv", fr.copy(capture = CaptureConfig(mode = CaptureMode.PHOTO), overlay = osd(DisplayStyle.MINIDV)))
    @Test fun photoCamcorder() = shot("185-photo-camescope", fr.copy(capture = CaptureConfig(mode = CaptureMode.PHOTO), overlay = osd(DisplayStyle.CAMCORDER)))
    @Test @Config(qualifiers = "w800dp-h360dp-land-420dpi") fun finderWideReflex76() = finder("186-viseur-reflex-76-paysage", fr.copy(finder = Finder.REFLEX_76)) { lit(it, .5f) }
    @Test fun finderMedium() = finder("188-viseur-moyen-format-57", fr.copy(finder = Finder.MEDIUM_57))
    @Test fun finderMediumBlurred() = finder("189-viseur-moyen-format-57-flou", fr.copy(finder = Finder.MEDIUM_57), com.iroluma.core.camera.CameraReading(16_000_000, 1.8f, com.iroluma.core.camera.FocusState.SEARCHING))
    @Test fun finderInstant() = finder("190-viseur-instantane-77", fr.copy(finder = Finder.INSTANT_77)) { lit(it, -1.6f) }
    @Test @Config(qualifiers = "w800dp-h360dp-land-420dpi") fun finderWideMedium() = finder("191-viseur-moyen-format-paysage", fr.copy(finder = Finder.MEDIUM_57))
    @Test @Config(qualifiers = "w800dp-h360dp-land-420dpi") fun finderWideInstant() = finder("192-viseur-instantane-paysage", fr.copy(finder = Finder.INSTANT_77))
    @Test fun findersMedium() = shot("193-viseurs-moyen-format", fr.copy(finder = Finder.MEDIUM_57), Panel.FINDER)
    @Test @Config(qualifiers = "w360dp-h640dp-320dpi") fun findersInstantSmall() = shot("194-viseurs-instantane-petit", AppSettings(language = "de", finder = Finder.MEDIUM_57), Panel.FINDER)
    @Test @Config(qualifiers = "w360dp-h640dp-320dpi") fun findersNeedleSmall() = shot("195-viseurs-aiguille-petit", AppSettings(language = "es", finder = Finder.REFLEX_76), Panel.FINDER)
    private fun far(m: AppModel, power: Float, metric: Boolean = true) { (m.camera.reading as kotlinx.coroutines.flow.MutableStateFlow).let { it.value = it.value.copy(distance = com.iroluma.core.look.Distance.of(power, 10f, metric)) } }
    @Test fun distanceNear() = finder("196-distance-pres", photo) { far(it, 2.5f) }
    @Test fun distanceUncalibrated() = finder("197-distance-sans-chiffres", photo) { far(it, 1f, false) }
    @Test fun distanceBesideDate() = finder("198-distance-date-a-gauche", photo.copy(overlay = Overlay(date = true, corner = Corner.TOP_LEFT, indicators = Indicators.VIDEO))) { far(it, 0f) }
    @Test fun distanceCine() = finder("199-distance-reflex-82", photo.copy(finder = Finder.REFLEX_82, overlay = Overlay(indicators = Indicators.VIEWFINDER))) { far(it, .5f) }
    @Test @Config(qualifiers = "w800dp-h360dp-land-420dpi") fun distanceWide() = finder("200-distance-paysage", photo) { far(it, 1f) }
    @Test fun finderAutofocus() = finder("157-viseur-autofocus-94", fr.copy(finder = Finder.AUTOFOCUS_94, themeId = "midnight")) { lit(it, -1f) }
    @Test @Config(qualifiers = "w800dp-h360dp-land-420dpi") fun finderWide() = finder("158-viseur-paysage", fr.copy(finder = Finder.REFLEX_82, capture = CaptureConfig(format = AspectFormat.R16_9)))
    @Test @Config(qualifiers = "w800dp-h360dp-land-420dpi") fun finderWideAutofocus() = finder("159-viseur-autofocus-paysage", fr.copy(finder = Finder.AUTOFOCUS_94, capture = CaptureConfig(format = AspectFormat.R16_9)))
    @Test fun finders() = shot("160-viseurs", fr.copy(finder = Finder.RANGEFINDER_84), Panel.FINDER)
    @Test @Config(qualifiers = "w360dp-h640dp-320dpi") fun findersSmall() = shot("161-viseurs-petit-ecran", AppSettings(language = "ja", finder = Finder.REFLEX_82), Panel.FINDER)
    @Test @Config(qualifiers = "w800dp-h360dp-land-420dpi") fun findersWide() = shot("162-viseurs-paysage", AppSettings(language = "de", finder = Finder.AUTOFOCUS_94), Panel.FINDER)
    @Test fun saveOriginalPhoto() = search("163-photo-originale", "photo originale", fr)
    @Test fun saveDevelopedOnly() = search("164-photo-developpee-seule", "photo originale", fr.copy(photoSaveMode = com.iroluma.core.model.SaveMode.EFFECTS))
    @Test fun spareOriginals() = shot("149-originaux-inutiles", fr) { m -> kotlinx.coroutines.runBlocking { m.demo().media.edit { l -> l.copy(entries = l.entries.map { if (it.id == "p1") it.copy(original = "x", originalBytes = 9_400_000) else it }) } }; m.open(Screen.Cache) }
    @Test @Config(qualifiers = "w891dp-h411dp-land-420dpi") fun backupWide() = shot("150-sauvegarde-paysage", fr.copy(language = "ja")) { it.open(Screen.Backup) }
    @Test fun cache() = shot("87-cache", fr) { it.open(Screen.Cache) }
    @Test fun codeInViewfinder() = shot("86-code-dans-le-viseur", fr) { m -> runBlocking { (m.camera as DemoCamera).events.emit(EngineEvent.CodeRead(azur.link)) } }
    @Test fun customBodyAdd() = shot("85-boitier-ajout", fr, screen = Screen.BodyAdd)
    @Test fun paused() = shot("79-pause", fr, recording = true) { it.camera.pauseRecording() }
    @Test @Config(qualifiers = "w800dp-h360dp-land-420dpi") fun recordingWide() = shot("80-enregistrement-large", fr.copy(themeId = "midnight"), recording = true)
    @Test fun photoMode() = shot("75-photo", fr.copy(themeId = "heritage", capture = CaptureConfig(mode = CaptureMode.PHOTO)))
    @Test @Config(qualifiers = "w800dp-h360dp-land-420dpi") fun photoWide() = shot("76-photo-large", fr.copy(capture = CaptureConfig(mode = CaptureMode.PHOTO)))
    @Test fun photoViewer() = shot("77-photo-lecture", fr, screen = Screen.Player("p1"))
    @Test fun photoFullscreen() = shot("78-photo-plein-ecran", fr.copy(fullscreen = true, capture = CaptureConfig(mode = CaptureMode.PHOTO)))
    @Test fun zoom() = shot("72-zoom", fr.copy(themeId = "forest")) { it.camera.setZoom(1.4f) }
    @Test fun scan() = shot("68-filmer-qr", fr) { it.codes.scan(true) }
    @Test @Config(qualifiers = "w800dp-h360dp-land-420dpi") fun scanLandscape() = shot("69-filmer-qr-paysage", fr) { it.codes.scan(true) }
    @Test fun unlocked() = shot("70-premium-par-code", fr, screen = Screen.Settings, premium = false) { it.codes.receive(UnlockCode.LINK + "A".repeat(27)); it.open(Screen.Settings); it.settingsQuery = "premium" }
    @Test fun searchNothing() = search("64-recherche-vide", "zzz", fr.copy(themeId = "sakura"))
    @Test fun german() = shot("13-allemand", AppSettings(language = "de"), screen = Screen.Settings)
    @Test fun tall() = shot("14-format-9-16", fr.copy(capture = CaptureConfig(format = AspectFormat.R9_16), grid = true, level = true))
    @Test fun fullscreen() = shot("15-plein-ecran", fr.copy(capture = CaptureConfig(format = AspectFormat.R9_16), fullscreen = true))
    /** Écran de lecture, panneau de publication ouvert. */
    private fun publishing(name: String, id: String, s: AppSettings = fr, premium: Boolean = true, act: (AppModel, com.iroluma.core.data.MediaEntry) -> Unit = { _, _ -> }) =
        shot(name, s, screen = Screen.Player(id), premium = premium) { m -> val e = m.library.value.first { it.id == id }; m.sharing.toggleShare(e); act(m, e) }
    @Test fun publishSigned() = publishing("180-publier", "p1")
    @Test fun publishOriginal() = publishing("181-publier-original", "m2")
    @Test fun publishFree() = publishing("182-publier-gratuit", "m2", premium = false)
    @Test fun publishGerman() = publishing("183-publier-allemand", "m2", AppSettings(language = "de"))
    @Test fun publishPreparing() = publishing("184-publier-copie", "m2") { m, e -> m.demo().holdCopy = .42f; m.sharing.publish(e, m.sharing.targets.value.first(), true) }
    @Test @Config(qualifiers = "w800dp-h360dp-land-420dpi") fun publishLandscape() = publishing("185-publier-paysage", "m2")
    /** Avec les animations : la photo sort du boîtier, puis glisse dans la miniature, et l'écran redevient libre. */
    @Test fun photoTravels() {
        @Suppress("UNCHECKED_CAST")
        Robolectric.setupContentProvider(Class.forName("org.jetbrains.compose.resources.AndroidContextProvider") as Class<ContentProvider>)
        val content = runBlocking { Content.load { Res.readBytes("files/$it").decodeToString() } }
        val job = Job(); val model = AppModel(DemoPlatform(fr.copy(capture = CaptureConfig(mode = CaptureMode.PHOTO))).apply { reduceMotion = false }, content, CoroutineScope(Dispatchers.Unconfined + job))
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        org.robolectric.Shadows.shadowOf(app.packageManager).addActivityIfNotPresent(android.content.ComponentName(app, androidx.activity.ComponentActivity::class.java))
        // Sans ce pas à pas, l'horloge d'essai court d'un trait jusqu'à la fin de l'animation.
        org.robolectric.shadows.ShadowChoreographer.setPaused(true)
        org.robolectric.shadows.ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16))
        val a = Robolectric.buildActivity(androidx.activity.ComponentActivity::class.java).setup().get()
        a.setContent { IrolumaApp(model) }
        fun idle(ms: Long) = repeat((ms / 16).toInt()) { org.robolectric.shadows.ShadowLooper.idleMainLooper(16, java.util.concurrent.TimeUnit.MILLISECONDS) }
        fun see(n: String) = a.window.decorView.captureRoboImage("build/screens/$n.png")
        idle(500); runBlocking { model.demo().camera.events.emit(EngineEvent.Saved(CapturedMedia("demo:1", 0, 1, 3000, 4000, photo = true), true)) }
        idle(160); kotlin.test.assertFalse(model.reveal.fresh.value!!.out, "encore en train de sortir"); see("249-trajet-sortie"); idle(1200); kotlin.test.assertTrue(model.reveal.fresh.value!!.out, "la photo est sortie")
        model.reveal.close(); idle(260); kotlin.test.assertNotNull(model.reveal.fresh.value, "encore en route"); see("250-trajet-miniature"); idle(700)
        kotlin.test.assertNull(model.reveal.fresh.value, "rangée"); see("251-trajet-fin"); job.cancel()
    }
    private val reflex = fr.copy(finder = Finder.REFLEX_82)
    @Test fun sheetOffThePicture() = season("252-planche-hors-image", "chrome-64", christmas, reflex) { it.films.selectFrame(it.content.profile("ev-christmas")) }
    @Test fun sheetStarted() = season("253-planche-deux-poses", "chrome-64", christmas, reflex) { m -> m.films.selectFrame(m.content.profile("ev-christmas")); repeat(2) { m.shooting.shutter() } }
    @Test fun sheetOpened() = season("254-planche-agrandie", "chrome-64", christmas, reflex) { m -> m.films.selectFrame(m.content.profile("ev-christmas")); m.shooting.shutter(); m.shooting.toggleSheet() }
    /** Photo montrée en grand dès la prise. [n] : image de démonstration. */
    private fun result(name: String, s: AppSettings = fr, n: Int = 1, w: Int = 3000, h: Int = 4000, act: (AppModel) -> Unit = {}) =
        shot(name, s.copy(capture = CaptureConfig(mode = CaptureMode.PHOTO))) { m -> runBlocking { m.demo().camera.events.emit(EngineEvent.Saved(CapturedMedia("demo:$n", 0, 1, w, h, photo = true), true)) }; act(m) }
    @Test fun resultShown() = result("240-resultat")
    @Test fun resultShare() = result("241-resultat-partager") { it.reveal.share() }
    @Test fun resultGerman() = result("242-resultat-allemand", AppSettings(language = "de", themeId = "graphite"))
    @Test @Config(qualifiers = "w800dp-h360dp-land-420dpi") fun resultLandscape() = result("243-resultat-paysage", AppSettings(language = "it"))
    @Test fun resultFullscreen() = result("244-resultat-plein-ecran", fr.copy(fullscreen = true))
    @Test @Config(qualifiers = "w800dp-h360dp-land-420dpi") fun resultFullscreenLandscape() = result("245-resultat-plein-ecran-paysage", fr.copy(fullscreen = true))
    @Test @Config(qualifiers = "w360dp-h640dp-320dpi") fun resultSmall() = result("246-resultat-petit-ecran", AppSettings(language = "es"))
    @Test @Config(qualifiers = "w800dp-h360dp-land-420dpi") fun photoViewerLandscape() = shot("247-photo-lecture-paysage", fr, screen = Screen.Player("p1"))
    @Test fun videoViewerGerman() = shot("248-video-lecture-allemand", AppSettings(language = "de"), screen = Screen.Player("m2"))
    private fun season(name: String, id: String, day: com.iroluma.core.look.OsdClock, s: AppSettings = fr, screen: Screen? = null, panel: Panel = Panel.NONE, act: (AppModel) -> Unit = {}) = shot(name, s, panel, screen) { m ->
        val p = m.platform as DemoPlatform; p.feed.catalog.value = DEMO_SEASONS; p.today = day; m.seasons.checkDay(); m.films.selectFilm(m.content.profile(id)); act(m) }
    private val christmas = com.iroluma.core.look.OsdClock(2027, 12, 29, 10, 24, 35)
    @Test fun seasonGallery() = season("201-pellicules-du-moment", "ev-christmas", christmas, screen = Screen.Films)
    @Test fun seasonGalleryJapanese() = season("202-pellicules-du-moment-ja", "ev-christmas", christmas, AppSettings(language = "ja", themeId = "graphite"), Screen.Films)
    @Test fun seasonStrip() = season("203-tiroir-du-moment", "ev-ho-ho-ho", christmas, panel = Panel.FILMS)
    @Test fun seasonOptions() = season("204-options-du-moment", "ev-christmas", christmas, panel = Panel.FILMS) { it.showMenu(FilmMenu("ev-christmas")) }
    @Test fun seasonFrames() = season("219-cadres-du-moment", "mono-80", christmas, fr.copy(capture = CaptureConfig(mode = CaptureMode.PHOTO)), panel = Panel.FRAMES) { it.films.selectFrame(it.content.profile("ev-christmas")) }
    @Test fun seasonFramesJapanese() = season("220-cadres-du-moment-ja", "mono-80", christmas, AppSettings(language = "ja", themeId = "graphite"), Screen.Frames) { it.films.selectFrame(it.content.profile("ev-ho-ho-ho")) }
    @Test fun seasonOnFinder() = season("221-viseur-cadre-et-pellicule", "mono-80", christmas) { it.films.selectFrame(it.content.profile("ev-ho-ho-ho")) }
    @Test fun oceanOnFinder() = season("223-viseur-ocean-drive", "flamingo-400", christmas) { it.films.selectFrame(it.content.profile("ev-ocean-drive")) }
    @Test fun oceanFrames() = season("224-cadres-ocean-drive", "flamingo-400", christmas, fr.copy(capture = CaptureConfig(mode = CaptureMode.PHOTO)), panel = Panel.FRAMES) { it.films.selectFrame(it.content.profile("ev-ocean-drive")) }
    @Test @Config(qualifiers = "w360dp-h640dp-320dpi") fun framesItalian() = shot("222-petit-ecran-cadres-it", AppSettings(language = "it", frameId = "stereo-3d"), Panel.FRAMES)
    @Test fun seasonFinder() = season("205-viseur-minuit", "ev-midnight", com.iroluma.core.look.OsdClock(2027, 10, 20, 21, 0, 0)) { it.shooting.shutter() }
    @Test fun seasonFinderStrip() = season("206-viseur-noel", "ev-christmas", christmas) { m -> repeat(2) { m.shooting.shutter() } }
    @Test @Config(qualifiers = "w800dp-h360dp-land-420dpi") fun seasonLandscape() = season("207-paysage-jungle", "ev-jungle", com.iroluma.core.look.OsdClock(2027, 8, 1, 10, 0, 0)) { it.shooting.shutter() }
    @Test fun seasonEnded() = season("208-pellicule-finie", "ev-christmas", christmas) { m -> (m.platform as DemoPlatform).today = com.iroluma.core.look.OsdClock(2028, 1, 1, 0, 0, 5); m.seasons.checkDay() }
    /** Mode essai : la liste telle que le site l'envoie, dates neutralisées. Toutes sont là, quel que soit le jour. */
    private fun trial(name: String, screen: Screen, act: (AppModel) -> Unit = {}) = shot(name, fr, screen = screen) { m ->
        val text = java.io.File("../tools/films-exemple.json").readText().replace(Regex("\"from\":\"[0-9-]+\""), "\"from\":\"2020-01-01\"").replace(Regex("\"until\":\"[0-9-]+\""), "\"until\":\"2099-12-31\"").replace("\"showEnd\":true", "\"showEnd\":false")
        val p = m.platform as DemoPlatform; p.feed.trial.value = true; p.feed.catalog.value = com.iroluma.core.data.SeasonCatalog.parse(text)!!; p.today = christmas; m.seasons.checkDay(); check(m.content.seasons.size == 13); act(m) }
    @Test @Config(qualifiers = "w384dp-h1100dp-420dpi") fun seasonTrial() = trial("209-mode-essai", Screen.Films)
    @Test fun seasonTrialSetting() = trial("210-mode-essai-reglage", Screen.Settings) { it.settingsQuery = "essai" }
    @Test fun player() = shot("16-lecture", fr, screen = Screen.Player("m2"))
    @Test @Config(qualifiers = "w800dp-h360dp-land-420dpi") fun landscape() = shot("17-paysage", fr.copy(capture = CaptureConfig(format = AspectFormat.R16_9)))
    @Test @Config(qualifiers = "w800dp-h360dp-land-420dpi") fun landscapeQuick() = shot("18-paysage-q", fr, Panel.QUICK)
    @Test @Config(qualifiers = "w360dp-h640dp-320dpi") fun small() = shot("19-petit-ecran", fr, Panel.FILMS)

    private fun tester(m: AppModel) { (m.platform as DemoPlatform).program.pass.value = BetaPass("Version de mars", 1_806_530_400_000) }
    @Test fun betaJoin() = shot("225-beta-accord", fr, screen = Screen.BetaJoin("B".repeat(27)))
    @Test fun betaRefused() = shot("226-beta-refus", fr.copy(language = "de"), screen = Screen.BetaJoin("B".repeat(27))) { (it.platform as DemoPlatform).program.answer = BetaResult.TOO_EARLY; it.betaTests.join("B".repeat(27), "Lou") }
    @Test fun betaSettings() = shot("227-beta-parametres", fr, screen = Screen.Settings, act = ::tester)
    @Test fun betaMine() = shot("228-beta-participation", fr, screen = Screen.Beta, act = ::tester)
    @Test fun betaReport() = shot("229-beta-signaler", fr, screen = Screen.Report) { tester(it); it.betaTests.edit { r -> r.copy(subject = "Le zoom saute", message = "En passant de 1x à 2x, l'image se fige une seconde.") } }
    private fun gifted(m: AppModel) { (m.platform as DemoPlatform).program.gifts.value = listOf(DEMO_GIFT.film) }
    @Test fun betaGift() = shot("231-cadre-testeur", fr, screen = Screen.BetaGift(DEMO_GIFT.film.id), act = ::gifted)
    @Test @Config(qualifiers = "w384dp-h1100dp-420dpi") fun betaGiftFilms() = shot("232-cadre-testeur-liste", fr.copy(capture = CaptureConfig(mode = CaptureMode.PHOTO)), screen = Screen.Frames, act = ::gifted)
    @Test fun betaGiftFinder() = shot("233-cadre-testeur-viseur", fr) { gifted(it); it.betaTests.useGift(DEMO_GIFT.film.id); it.shooting.shutter() }
    @Test fun betaReportEmpty() = shot("230-beta-signaler-ja", AppSettings(language = "ja"), screen = Screen.Report, act = ::tester)
}

private const val A54 = "w384dp-h832dp-450dpi"
