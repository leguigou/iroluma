package com.iroluma.core

import com.iroluma.core.data.Gift
import com.iroluma.core.data.Season
import java.io.File
import kotlin.test.*

class GiftTest {
    private val text = File(System.getProperty("iroluma.root"), "tools/cadre-testeur-exemple.json").readText()

    @Test fun theFrameOfTheSiteIsRead() {
        val g = assertNotNull(Gift.parse(text)); assertEquals("VIP Mars", g.film.name); assertTrue(g.film.isFrame)
        val card = g.film.cards.single(); assertEquals(2, card.shots); assertTrue(card.cells.all { it.x >= 0 && it.x + it.w <= card.width && it.y + it.h <= card.height })
        assertTrue(Season.kept(g.film).kept)
    }

    @Test fun anythingElseIsRefused() {
        assertNull(Gift.parse("<html>")); assertNull(Gift.parse("{}")); assertNull(Gift.parse("[]")); assertNull(Gift.parse(text.replace("\"schema\":1", "\"schema\":2")))
        assertNull(Gift.parse(text.replace("ev-vip-mars", "../reglages")), "le nom devient un nom de fichier")
        assertNull(Gift.parse(text.replace(Regex("\"files\":\\{[^}]*\\}"), "\"files\":{}")), "chaque dessin annonce sa taille")
    }
}
