package com.iroluma.app

import android.content.ContentProvider
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.iroluma.core.data.*
import com.iroluma.core.look.*
import com.iroluma.ui.*
import com.iroluma.ui.design.*
import com.iroluma.ui.res.Res
import kotlinx.coroutines.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*
import java.io.File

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

    private companion object {
        val OVERLAY = Overlay(DisplayStyle.CAMCORDER, date = true, time = true, order = DateOrder.DMY, year = 1987, month = 8, day = 15, spot = Spot(.5f, .8f), captions = listOf(Caption("SUMMER 87", Spot(.5f, .13f), .75f)), border = FilmBorder(BorderKind.SUPER8, .5f, BorderColor.AMBER))
    }
}
