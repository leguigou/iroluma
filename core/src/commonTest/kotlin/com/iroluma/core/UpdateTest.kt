package com.iroluma.core

import com.iroluma.core.data.UpdateInfo
import kotlin.test.*

class UpdateTest {
    private val sha = "a".repeat(64)
    /** Forme exacte produite par server/app.py. */
    private fun json(code: Int = 12, file: String = "iroluma-0.1.0-12.apk", sum: String = sha, size: Long = 15_000_000) =
        """{"versionCode":$code,"versionName":"0.1.0","file":"$file","size":$size,"sha256":"$sum","uploadedAt":"2026-12-30T06:00:00Z","note":"build 12 · abc","apkUrl":"https://iroluma.deloffre.fr/apk/latest.apk"}"""

    @Test fun readsServerAnswer() { val u = assertNotNull(UpdateInfo.parse(json())); assertEquals(12, u.versionCode); assertEquals("iroluma-0.1.0-12.apk", u.file) }

    @Test fun refusesDoubtfulAnswers() {
        assertNull(UpdateInfo.parse("""{"error": "aucun APK versionne"}""")); assertNull(UpdateInfo.parse("<html>")); assertNull(UpdateInfo.parse(""))
        assertNull(UpdateInfo.parse(json(file = "../x.apk"))); assertNull(UpdateInfo.parse(json(file = "a/b.apk"))); assertNull(UpdateInfo.parse(json(file = "x.exe")))
        assertNull(UpdateInfo.parse(json(sum = ""))); assertNull(UpdateInfo.parse(json(code = 0))); assertNull(UpdateInfo.parse(json(size = 0)))
    }
}
