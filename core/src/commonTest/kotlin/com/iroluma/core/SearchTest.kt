package com.iroluma.core

import com.iroluma.core.data.Search
import kotlin.test.*

class SearchTest {
    @Test fun ignoresAccentsCaseAndOrder() {
        val t = listOf("Date et affichage d'époque", "Größe", "解像度")
        for (q in listOf("", "  ", "EPOQUE", "époque date", "d’epoque", "grosse", "解像")) assertTrue(Search.matches(q, t), q)
        assertFalse(Search.matches("date zoom", t))
    }
}
