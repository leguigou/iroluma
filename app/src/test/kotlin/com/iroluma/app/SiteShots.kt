package com.iroluma.app

import android.content.ContentProvider
import android.graphics.*
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.iroluma.core.data.*
import com.iroluma.core.look.*
import com.iroluma.engine.media.PrintLab
import com.iroluma.ui.IrolumaApp
import com.iroluma.ui.design.CartridgeView
import com.iroluma.ui.design.LocalFonts
import com.iroluma.ui.design.rememberFonts
import com.iroluma.ui.res.Res
import com.iroluma.ui.state.AppModel
import com.iroluma.ui.state.Panel
import com.iroluma.ui.state.Screen
import java.io.File
import kotlinx.coroutines.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*

/** Images du site : lancées par tools/site_shots.sh, qui donne le dossier des photos. Sans lui, rien à produire. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w384dp-h832dp-450dpi")
class SiteShots {
    private val dir = System.getenv("IROLUMA_SITE_PHOTOS")?.let(::File)

    private fun content(): Content {
        @Suppress("UNCHECKED_CAST")
        Robolectric.setupContentProvider(Class.forName("org.jetbrains.compose.resources.AndroidContextProvider") as Class<ContentProvider>)
        return runBlocking { Content.load { Res.readBytes("files/$it").decodeToString() } }
    }

    private fun shot(name: String, s: AppSettings, panel: Panel = Panel.NONE, recording: Boolean = false, premium: Boolean = false, act: (AppModel) -> Unit = {}) {
        demoPhotos = dir ?: return
        try {
            val job = Job(); val m = AppModel(DemoPlatform(s.copy(animations = false, language = "en"), premium, recording), content(), CoroutineScope(Dispatchers.Unconfined + job))
            if (panel != Panel.NONE) m.toCamera(panel); act(m)
            captureRoboImage("build/site/$name.png") { IrolumaApp(m) }; job.cancel()
        } finally { demoPhotos = null }
    }

    private val base = AppSettings()
    @Test fun viewfinder() = shot("viseur", base)
    @Test fun recording() = shot("prise", base.copy(themeId = "graphite", profileId = "vhs-1995"), recording = true, premium = true)
    @Test fun films() = shot("pellicules", base.copy(themeId = "classic-silver"), Panel.FILMS, premium = true)
    @Test fun quick() = shot("reglages", base.copy(themeId = "midnight", profileId = "night-800"), Panel.QUICK, premium = true)
    @Test fun sakura() = shot("sakura", base.copy(themeId = "sakura", profileId = "sakura-100"), premium = true)
    @Test fun forest() = shot("forest", base.copy(themeId = "forest", profileId = "jade-400"), premium = true)
    @Test fun midnight() = shot("midnight", base.copy(themeId = "midnight", profileId = "night-800"), premium = true)
    @Test fun overlays() = shot("incrustations", base.copy(overlay = OVERLAY, overlays = listOf(OverlayCode.encode(OVERLAY, "Summer 87").code))) { it.open(Screen.Display) }

    /** Les cartouches de l'application, détourées. */
    @Test fun cartridges() {
        if (dir == null) return
        content().profiles.forEach { p -> captureRoboImage("build/site/cartouche-${p.id}.png") { androidx.compose.runtime.CompositionLocalProvider(LocalFonts provides rememberFonts()) { Box(Modifier.padding(6.dp)) { CartridgeView(p) } } } }
    }

    /**
     * Les pellicules photo, réunies par le vrai tirage à partir de la scène de démonstration. Une image fixe n'a ni relief ni mouvement :
     * le décalage entre les deux yeux et le balayage du téléphone pendant le Slit Scan sont donnés ici à la main.
     */
    @Test fun sheets() {
        val from = dir ?: return
        content().profiles.filter { it.frame != null && it.frame !in listOf(PrintFrame.INSTANT, PrintFrame.BOOTH, PrintFrame.KALEIDO, PrintFrame.NEGATIVE) }.forEach { film ->
            val f = film.frame!!; val scene = BitmapFactory.decodeFile(File(from, "${film.id}.png").path); val w = scene.width; val h = scene.height
            /** Partie de la scène : place, largeur, proportions. */
            fun part(x: Float, y: Float, side: Float, ratio: Float): Bitmap { val b = (side * w).toInt(); return Bitmap.createScaledBitmap(Bitmap.createBitmap(scene, (x * w).toInt(), (y * h).toInt(), b, minOf(b / ratio, h * (1 - y)).toInt()), (900 * ratio).toInt(), 900, true) }
            /** Chaque ligne glisse de [by] points. */
            fun rows(by: (Float) -> Float) = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { o ->
                val c = Canvas(o); for (y in 0 until h) { val d = by(y / h.toFloat()); c.drawBitmap(scene, Rect(0, y, w, y + 1), RectF(d - w * .1f, y.toFloat(), w * 1.1f + d, y + 1f), Paint(Paint.FILTER_BITMAP_FLAG)) }
            }
            val day = 1_752_000_000_000L
            val out = when (f) {
                PrintFrame.STEREO -> PrintLab.compose(f, w, h) { i -> if (i == 0) rows { 0f } else rows { y -> if (y < .5f) 0f else -(y - .5f) * w * .05f } }
                PrintFrame.DOUBLE -> PrintLab.compose(f, w, h) { i -> if (i == 0) scene.copy(Bitmap.Config.ARGB_8888, false) else Bitmap.createScaledBitmap(Bitmap.createBitmap(scene, w * 3 / 10, h * 5 / 10, w * 5 / 10, h * 5 / 10), w, h, true) }
                PrintFrame.SLIT -> rows { y -> w * .09f * kotlin.math.sin(y * 15f) }
                PrintFrame.HALF -> PrintLab.compose(f, 675, 900) { i -> if (i == 0) part(0f, 0f, 1f, .75f) else part(.45f, .3f, .55f, .75f) }
                PrintFrame.MEMORY -> PrintLab.compose(f, 900, 900, List(4) { day + it * 9 * 86_400_000L }, DateOrder.DMY) { i -> listOf(part(.1f, .05f, .9f, 1f), part(0f, .42f, .6f, 1f), part(.25f, .5f, .66f, 1f), part(.5f, .22f, .5f, 1f))[i] }
                PrintFrame.PASSPORT -> PrintLab.compose(f, 700, 900) { part(.3f, .48f, .5f, 7 / 9f) }
                else -> PrintLab.compose(f, w, h) { scene.copy(Bitmap.Config.ARGB_8888, false) }
            }
            // Posée sur fond sombre, au format des autres images de la page.
            val page = Bitmap.createBitmap(1200, 1200 * h / w, Bitmap.Config.ARGB_8888); val full = !f.paper; val c = Canvas(page).apply { drawColor(0xFF14100D.toInt()) }
            val k = minOf(page.width / out.width.toFloat(), page.height / out.height.toFloat()) * if (full) 1f else .94f; val a = out.width * k; val b = out.height * k
            c.drawBitmap(out, null, RectF((page.width - a) / 2, (page.height - b) / 2, (page.width + a) / 2, (page.height + b) / 2), Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
            File("build/site").mkdirs(); File("build/site/planche-${film.id}.png").outputStream().use { page.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    private companion object {
        val OVERLAY = Overlay(DisplayStyle.CAMCORDER, date = true, time = true, order = DateOrder.DMY, year = 1987, month = 8, day = 15, spot = Spot(.5f, .8f), captions = listOf(Caption("SUMMER 87", Spot(.5f, .13f), .75f)), border = FilmBorder(BorderKind.SUPER8, .5f, BorderColor.AMBER))
    }
}
