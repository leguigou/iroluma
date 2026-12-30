package com.iroluma.core

import com.iroluma.core.data.*
import com.iroluma.core.look.*
import com.iroluma.core.model.*
import com.iroluma.core.render.*
import kotlinx.coroutines.test.runTest
import java.io.File
import kotlin.math.abs
import kotlin.test.*

class ContentTest {
    private val root = File(System.getProperty("iroluma.root"), "ui/src/commonMain/composeResources")
    private suspend fun content() = Content.load { File(root, "files/$it").readText() }

    @Test fun shippedContentIsValid() = runTest {
        val c = content()
        assertEquals(24, c.profiles.size); assertEquals(3, c.themes.size)
        assertEquals(c.profiles.size, c.profiles.map { it.id }.toSet().size)
        // Offre gratuite annoncée : cinq pellicules, un boîtier.
        assertEquals(5, c.profiles.count { !it.premium }); assertEquals(listOf(Entitlements.FREE_THEME), c.themes.filter { !it.premium }.map { it.id })
        val langs = setOf("fr", "en", "es", "it", "de", "ja")
        (c.profiles.map { it.description } + c.themes.map { it.description }).forEach { assertEquals(langs, it.values.keys) }
    }

    @Test fun filmsAreVisiblyDifferent() = runTest {
        val swatches = listOf(floatArrayOf(.8f, .6f, .5f), floatArrayOf(.3f, .5f, .2f), floatArrayOf(.4f, .6f, .85f), floatArrayOf(.12f, .12f, .13f), floatArrayOf(.93f, .92f, .9f))
        val out = content().profiles.associate { p ->
            p.id to swatches.flatMap { s -> s.copyOf().also { LutBaker.apply(LookResolver.resolve(p, LookAdjustments()), it) }.toList() }
        }
        val ids = out.keys.toList()
        for (i in ids.indices) for (j in i + 1 until ids.size) {
            val d = out.getValue(ids[i]).zip(out.getValue(ids[j])).sumOf { (a, b) -> abs(a - b).toDouble() } / 15
            assertTrue(d > .012, "${ids[i]} et ${ids[j]} trop proches ($d)")
        }
    }

    @Test fun invalidContentIsRejected() {
        val ok = File(root, "files/profiles/super-8.json").readText()
        assertFailsWith<ContentException> { Content.parseProfile(ok, "autre") }
        assertFailsWith<ContentException> { Content.parseProfile(ok.replace("\"schema\": 1", "\"schema\": 9")) }
        assertFailsWith<ContentException> { Content.parseProfile(ok.replace(Regex("\"dust\": [0-9.]+"), "\"dust\": 3")) }
        assertFailsWith<ContentException> { Content.parseProfile("{") }
        val th = File(root, "files/themes/heritage.json").readText()
        assertFailsWith<ContentException> { Content.parseTheme(th.replaceFirst(Regex("#[0-9A-F]{6}"), "rouge")) }
    }

    @Test fun freeVersionIsEnforcedWithoutLosingChoices() = runTest {
        val c = content()
        val s = AppSettings(profileId = "night-800", themeId = "heritage", capture = CaptureConfig(resolution = VideoResolution.UHD4K),
            adjustments = LookAdjustments(lutId = "x", halation = .9f, grain = .2f))
        val e = Entitlements.enforce(s, c, false)
        assertFalse(c.profile(e.profileId).premium); assertEquals("classic-silver", e.themeId); assertEquals(VideoResolution.FHD1080, e.capture.resolution)
        assertNull(e.adjustments.lutId); assertEquals(.2f, e.adjustments.grain); assertEquals(s, Entitlements.enforce(s, c, true))
    }

    @Test fun settingsRoundTripAndTolerateUnknownFields() {
        val s = AppSettings(recipes = listOf(Recipe("1", "Été", "soleil-200", LookAdjustments(grain = .3f))), language = "ja")
        val json = IrolumaJson.encodeToString(AppSettings.serializer(), s)
        assertEquals(s, IrolumaJson.decodeFromString(AppSettings.serializer(), json.replaceFirst("{", "{\"futur\":1,")))
        assertEquals(AppSettings(), IrolumaJson.decodeFromString(AppSettings.serializer(), "{}"))
    }

    @Test fun translationsAreComplete() {
        fun strings(dir: String): Map<String, String> = Regex("<string name=\"(\\w+)\">(.*?)</string>", RegexOption.DOT_MATCHES_ALL)
            .findAll(File(root, "$dir/strings.xml").readText()).associate { it.groupValues[1] to it.groupValues[2] }
        val base = strings("values")
        assertTrue(base.size > 100)
        val arg = Regex("%\\d\\\$[sd]")
        for (l in listOf("fr", "es", "it", "de", "ja")) {
            val t = strings("values-$l")
            assertEquals(base.keys, t.keys, "clés $l")
            base.forEach { (k, v) -> assertEquals(arg.findAll(v).map { it.value }.sorted().toList(), arg.findAll(t.getValue(k)).map { it.value }.sorted().toList(), "$l/$k") }
        }
    }

    /** Alimente tools/shader-lab : shaders, LUT cuites et uniformes réels, pour un rendu WebGL2 hors téléphone. */
    @Test fun exportShaderLab() = runTest {
        val dir = File(System.getProperty("iroluma.shaderLabOut") ?: return@runTest).apply { mkdirs() }
        fun q(s: String) = kotlinx.serialization.json.JsonPrimitive(s).toString()
        File(dir, "grain.bin").writeBytes(GrainTexture.generate())
        val looks = content().profiles.joinToString(",") { p ->
            val r = LookResolver.resolve(p, LookAdjustments()); val lut = LutBaker.bake(r)
            File(dir, "${p.id}.lut").writeBytes(lut.atlas().let { t -> ByteArray(t.size * 4) { (t[it / 4] ushr (it % 4 * 8)).toByte() } })
            val frames = (listOf(1_300L, 2_050L, 3_300L, 6_700L, 11_900L) + (0 until 72).map { 3_010L + it * 1000 / 18 }).joinToString(",") { ms ->
                val u = FilmUniforms(); u.update(r, FrameDynamics().also { d -> d.update(ms * 1_000_000, r.effects) })
                "{" + u.entries().joinToString(",") { (k, v) -> "${q(k)}:[${v.joinToString(",")}]" } + "}"
            }
            "{\"id\":${q(p.id)},\"frames\":[$frames]}"
        }
        File(dir, "lab.json").writeText("""{"vertex":${q(Shaders.VERTEX)},"source":${q(Shaders.SOURCE_2D)},"highlights":${q(Shaders.HIGHLIGHTS)},"blur":${q(Shaders.BLUR)},"finish":${q(Shaders.FINISH)},"lut":${LutBaker.SIZE},"looks":[$looks]}""")
    }
}
