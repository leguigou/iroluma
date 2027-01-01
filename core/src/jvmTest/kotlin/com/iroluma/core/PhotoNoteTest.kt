package com.iroluma.core

import com.iroluma.core.camera.EngineState
import com.iroluma.core.data.PhotoNotes
import com.iroluma.core.data.RecipeCode
import com.iroluma.core.look.*
import com.iroluma.core.model.*
import java.io.File
import kotlin.test.*
import kotlinx.coroutines.test.runTest

class PhotoNoteTest {
    /** Tout ce qu'il faut pour refaire la même photo se relit dans ses informations. */
    @Test fun photoCarriesItsWholeRecipe() {
        val film = com.iroluma.core.data.Content.parseProfile(File("../ui/src/commonMain/composeResources/files/profiles/mono-1600.json").readText())
        val lens = com.iroluma.core.data.Content.parseLens(File("../ui/src/commonMain/composeResources/files/lenses/swirl.json").readText())
        val a = LookAdjustments(grain = .32f, exposure = -.15f, imperfections = 1.4f, contrast = .2f, temperature = 6200, lutId = "x")
        val r = Recipe("1", "桜 & Zoé", film.id, a, LensChoice(lens.id, .6f))
        val n = PhotoNotes.of(r, film, lens, "Été", true, EngineState(active = CaptureConfig(format = AspectFormat.R4_3), zoom = 2f, ev = -.3f), ManualControls(iso = 400, shutterNs = 8_000_000), Distance.of(2f, 10f, true))
        assertTrue(n.text.all { it == '\n' || it in ' '..'~' }, n.text)
        listOf("Taken with IROLUMA", "Film: ${film.name}", "Lens: ${lens.name} 60%", "Grain: 32%", "Imperfections: 140%", "Artistic exposure: -15%", "Frame: 4:3", "Exposure correction: -0.3 EV", "Manual ISO: 400", "Manual shutter: 1/125 s", "LUT: ?t?", "Focus distance (estimate): about 50 cm")
            .forEach { assertTrue(it in n.text.lines(), "$it absent de\n${n.text}") }
        val back = assertNotNull(RecipeCode.parse(assertNotNull(PhotoNotes.link(n.text))))
        assertEquals("桜 & Zoé", back.name); assertEquals(film.id, back.filmId); assertEquals(LensChoice(lens.id, .6f), back.lens)
        assertEquals(a.copy(lutId = null), back.adjustments); assertTrue(back.usesLut)
        assertNull(PhotoNotes.link(null)); assertNull(PhotoNotes.link("https://example.com/r/#v=1&f=x"))
    }
}
