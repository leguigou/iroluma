package com.iroluma.app

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.iroluma.core.data.UpdateState
import kotlinx.coroutines.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import kotlin.test.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class SiteUpdateTest {
    private val app = ApplicationProvider.getApplicationContext<Context>()
    private val apk = ByteArray(200_000) { (it * 7).toByte() }
    private val sha = MessageDigest.getInstance("SHA-256").digest(apk).joinToString("") { "%02x".format(it) }
    private var requests = 0
    private fun json(code: Int, sum: String = sha) = """{"versionCode":$code,"versionName":"0.1.0","file":"iroluma-0.1.0-$code.apk","size":${apk.size},"sha256":"$sum"}"""
    private fun manager(json: String?, data: ByteArray = apk) = SiteUpdateManager(app, CoroutineScope(Dispatchers.Unconfined), { null }, installed = 10, io = Dispatchers.Unconfined) { name: String ->
        requests++
        (if (name == "latest.json") json?.byteInputStream() ?: throw IOException("hors ligne") else data.inputStream()) as InputStream
    }

    @Test fun announcesOnlyNewerVersions() {
        manager(json(11)).let { it.check(); assertIs<UpdateState.Available>(it.state.value) }
        manager(json(10)).let { it.check(); assertEquals(UpdateState.UpToDate, it.state.value) }
        manager("""{"error":"aucun APK versionne"}""").let { it.check(); assertEquals(UpdateState.UpToDate, it.state.value) }
    }

    @Test fun reportsUnreachableSite() { val m = manager(null); m.check(); assertEquals(UpdateState.Unreachable, m.state.value) }

    @Test fun downloadsAndVerifies() {
        val m = manager(json(11)); m.check(); m.download(); assertIs<UpdateState.Ready>(m.state.value)
        assertContentEquals(apk, java.io.File(app.cacheDir, "updates/iroluma.apk").readBytes())
    }

    @Test fun refusesAlteredFile() {
        for (bad in listOf(apk.copyOf().also { it[5] = 0 }, apk.copyOf(1000), apk + 1)) {
            val m = manager(json(11), bad); m.check(); m.download(); assertIs<UpdateState.Failed>(m.state.value)
            assertFalse(java.io.File(app.cacheDir, "updates/iroluma.apk").exists())
        }
    }

    @Test fun refusingOnlyLastsUntilNextStart() {
        val m = manager(json(11)); m.check(); m.later(); assertEquals(UpdateState.None, m.state.value)
        m.check(); assertIs<UpdateState.Available>(m.state.value); assertEquals(2, requests)
    }
}
