package com.iroluma.core

import com.iroluma.core.data.*
import kotlin.test.*

class BetaTest {
    private val code = "Ab3_-Ab3_-Ab3_-Ab3_-Ab3_-Ab"

    @Test fun theCodeIsReadFromTheSiteOnly() {
        for (t in listOf(BetaCode.LINK + code, " ${BetaCode.LINK}$code\n", BetaCode.SCHEME + code)) assertEquals(code, BetaCode.parse(t))
        for (t in listOf(BetaCode.LINK, BetaCode.LINK + code + "x", "https://exemple.test/beta/#$code", TrialCode.LINK + code, UnlockCode.LINK + code)) assertNull(BetaCode.parse(t), t)
        assertNull(TrialCode.parse(BetaCode.LINK + code)); assertNull(UnlockCode.parse(BetaCode.LINK + code)); assertNull(RecipeCode.parse(BetaCode.LINK + code)); assertNull(BodyCode.parse(BetaCode.LINK + code))
    }

    @Test fun aReportIsCompleteWithBothTexts() {
        assertFalse(Report(ReportKind.BUG, " ", "b").complete); assertFalse(Report(ReportKind.BUG, "a", "\n").complete); assertTrue(Report(ReportKind.BUG, "a", "b").complete)
    }
}
