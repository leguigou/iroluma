package com.iroluma.core

import com.iroluma.core.data.*
import com.iroluma.core.data.RecipeCode
import kotlin.test.*

class SiteTest {
    /** Tous les liens partent de la même adresse : en changer ne demande qu'une ligne. */
    @Test fun everyLinkFollowsTheSite() {
        listOf(RecipeCode.LINK, BodyCode.LINK, BodyCode.WORKSHOP, OverlayCode.LINK, OverlayCode.WORKSHOP, UnlockCode.LINK, InviteCode.LINK, SponsorKey.LINK, Site.UNLOCK, Site.UNLOCK_STORE, Site.PRIVACY).forEach { assertTrue(it.startsWith("https://" + Site.HOST + "/"), it) }
    }

    @Test fun formerAddressesAreStillRead() {
        assertEquals("/b/#x", Site.path("https://${Site.HOST}/b/#x")); assertEquals("/b/#x", Site.path("https://ancien.example/b/#x", listOf("ancien.example")))
        listOf("https://ancien.example/b/#x", "http://${Site.HOST}/b/#x", "https://${Site.HOST}.pirate.example/b/#x", "https://pirate.example/https://${Site.HOST}/b/#x", "").forEach { assertNull(Site.path(it), it) }
    }
}
