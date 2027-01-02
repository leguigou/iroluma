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
        assertEquals(39, c.profiles.size); assertEquals(8, c.themes.size)
        assertEquals(c.profiles.size, c.profiles.map { it.id }.toSet().size)
        // Offre gratuite annoncée : cinq pellicules, deux boîtiers.
        assertEquals(16, c.profiles.count { !it.premium }); assertEquals(setOf("stereo-3d", "kaleido", "slit-scan"), c.profiles.filter { it.frame != null && it.premium }.map { it.id }.toSet()); assertEquals(listOf(Entitlements.FREE_THEME, "classic-silver"), c.themes.filter { !it.premium }.map { it.id })
        assertEquals(8, c.themes.size); assertEquals(Entitlements.FREE_THEME, AppSettings().themeId); assertEquals(Entitlements.FREE_THEME, c.theme(null).id)
        val langs = setOf("fr", "en", "es", "it", "de", "ja")
        (c.profiles.map { it.description } + c.themes.flatMap { listOf(it.description, it.inspiration) }).forEach { assertEquals(langs, it.values.keys) }
    }

    /** Gravures et textes lisibles sur chaque boîtier (WCAG : 4,5 pour le texte, 3 pour les repères). */
    @Test fun everyBodyIsReadable() = runTest {
        fun lum(hex: String): Double = listOf(1, 3, 5).map { hex.substring(it, it + 2).toInt(16) / 255.0 }
            .map { if (it <= .03928) it / 12.92 else Math.pow((it + .055) / 1.055, 2.4) }.let { (r, g, b) -> .2126 * r + .7152 * g + .0722 * b }
        fun contrast(a: String, b: String): Double { val x = lum(a); val y = lum(b); return (maxOf(x, y) + .05) / (minOf(x, y) + .05) }
        content().themes.forEach { t ->
            fun check(what: String, a: String, b: String, min: Double) = contrast(a, b).let { assertTrue(it >= min, "${t.id} : $what ${(it * 10).toInt() / 10.0} < $min") }
            check("gravure", t.engraving, t.metal.base, 4.5); check("gravure atténuée", t.engravingMuted, t.metal.base, 3.0); check("icône", t.icon, t.metal.base, 4.5)
            check("touche haut", t.button.ink, t.button.top, 4.5); check("touche bas", t.button.ink, t.button.bottom, 4.5)
            check("texte", t.panel.text, t.panel.cell, 7.0); check("texte atténué", t.panel.textMuted, t.panel.cell, 4.5); check("actif", t.panel.active, t.panel.cell, 4.5)
        }
    }

    @Test fun lensesAreValidAndStayInFrame() = runTest {
        val c = content()
        assertEquals(17, c.lenses.size); assertEquals(LensChoice.DEFAULT, c.lenses.first().id); assertEquals(LensLook(), c.lenses.first().look)
        assertEquals(3, c.lenses.count { !it.premium }); assertEquals(17, c.lenses.map { it.look }.toSet().size)
        c.lenses.forEach { assertEquals(setOf("fr", "en", "es", "it", "de", "ja"), it.description.values.keys) }
        // Force nulle : l'image de la pellicule, inchangée. Force pleine : aucun effet ne sort de ses bornes.
        val film = c.profile("epoca-1930")
        c.lenses.forEach { l ->
            assertEquals(LookResolver.resolve(film, LookAdjustments()).effects, LookResolver.resolve(film, LookAdjustments(), lens = c.optics(LensChoice(l.id, 0f))).effects)
            val e = LookResolver.resolve(film, LookAdjustments(vignette = 1f, diffusion = 1f), lens = l.look).effects
            assertTrue(listOf(e.vignette, e.diffusion, e.bloom, e.halation, e.aberration).all { it in 0f..1f }, l.id)
        }
        val json = File(root, "files/lenses/swirl.json").readText()
        assertFailsWith<ContentException> { Content.parseLens(json.replace(Regex("\"swirl\": [0-9.]+"), "\"swirl\": 4")) }
        val star = File(root, "files/lenses/star-6.json").readText()
        assertEquals(6, Content.parseLens(star).look.points); assertEquals(4, Content.parseLens(star.replace("\"star\":", "\"points\": 4, \"star\":")).look.points)
        assertFailsWith<ContentException> { Content.parseLens(star.replace("\"star\":", "\"points\": 5, \"star\":")) }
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
        val s = AppSettings(profileId = "night-800", themeId = "midnight", capture = CaptureConfig(resolution = VideoResolution.UHD4K),
            adjustments = LookAdjustments(lutId = "x", halation = .9f, grain = .2f))
        val e = Entitlements.enforce(s, c, false)
        assertFalse(c.profile(e.profileId).premium); assertEquals("heritage", e.themeId); assertEquals(VideoResolution.FHD1080, e.capture.resolution)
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
        val c = content(); val base = c.profile("soleil-200")
        val all = c.profiles.map { it.id to LookResolver.resolve(it, LookAdjustments()) } +
            (c.lenses + c.trials).map { "lens-" + it.id to LookResolver.resolve(base, LookAdjustments(), lens = it.look, watermark = true) } +
            // La date sur chaque pellicule, puis sur les bandes derrière chaque objectif : rien ne doit être coupé.
            c.profiles.map { "date-" + it.id to LookResolver.resolve(it, LookAdjustments(), overlay = Overlay(date = true, time = true).on(it), watermark = true) } +
            c.profiles.filter { it.dated }.flatMap { f -> c.lenses.map { "date-${f.id}-${it.id}" to LookResolver.resolve(f, LookAdjustments(), lens = it.look, overlay = Overlay().on(f), watermark = true) } } +
            // Les bordures de l'éditeur, sur film et sur bande.
            listOf("soleil-200", "vhs-1995").flatMap { f -> (BorderKind.entries - BorderKind.NONE).mapIndexed { i, k -> "border-$f-$k" to LookResolver.resolve(c.profile(f), LookAdjustments(),
                overlay = Overlay(date = true, time = true, counter = true, opacity = .8f, spot = Spot(.5f, .8f).takeIf { i > 1 }, direction = Direction.HORIZONTAL, border = FilmBorder(k, .5f, BorderColor.entries[i])).on(c.profile(f)), watermark = true) } }
        // Le viseur des captures du site : l'image avec ce que l'application y inscrit (tools/site_shots.sh).
        val shown = listOf("soleil-200", "night-800", "sakura-100", "jade-400", "vhs-1995").map { "site-$it" to LookResolver.resolve(c.profile(it), LookAdjustments(), overlay = Overlay(indicators = Indicators.VIDEO).on(c.profile(it)), watermark = true) }
        val looks = (all + shown).joinToString(",") { (id, r) ->
            val lut = LutBaker.bake(r)
            File(dir, "$id.lut").writeBytes(lut.atlas().let { t -> ByteArray(t.size * 4) { (t[it / 4] ushr (it % 4 * 8)).toByte() } })
            val frames = (listOf(1_300L, 2_050L, 3_300L, 6_700L, 11_900L) + (0 until 72).map { 3_010L + it * 1000 / 18 }).joinToString(",") { ms ->
                val u = FilmUniforms(); u.update(r, FrameDynamics().also { d -> d.update(ms * 1_000_000, r.effects) })
                "{" + u.entries().joinToString(",") { (k, v) -> "${q(k)}:[${v.joinToString(",")}]" } + "}"
            }
            val osd = if (r.profile.dated || id.startsWith("date-") || id.startsWith("site-") || r.overlay.border.visible) r.overlay.border.draw(1000f, 1000f * 4 / 3) + Osd.draw(r.overlay, OsdState(OsdClock(1988, 5, 1, 17, 13, 0), 72.takeIf { id == "site-vhs-1995" }, 80), 1000f, 1000f * 4 / 3, true, id.startsWith("site-"), r.watermark) else emptyList()
            val writing = osd.joinToString(",") { "{\"d\":${q(it.data)},\"c\":${it.color.toUInt()},\"s\":${it.stroke},\"h\":${it.halo.toUInt()},\"hw\":${it.haloWidth},\"n\":${if (it.soft) Osd.SOFT else 1},\"x\":${it.x},\"y\":${it.y},\"a\":${it.angle}}" }
            "{\"id\":${q(id)},\"rays\":[${(0 until r.optics.points).joinToString(",") { k -> "[${LightShaders.rayX(k, r.optics.points)},${LightShaders.rayY(k, r.optics.points)}]" }}],\"mark\":${r.watermark},\"edge\":[${r.overlay.border.insets(1000f, 1000f * 4 / 3).run { "$right,$bottom" }}],\"taped\":${r.effects.analog.dropouts > 0f && r.effects.fisheye <= 0f},\"osd\":[$writing],\"frames\":[$frames]}"
        }
        File(dir, "lab.json").writeText("""{"vertex":${q(Shaders.VERTEX)},"source":${q(Shaders.SOURCE_2D)},"highlights":${q(Shaders.HIGHLIGHTS)},"blur":${q(Shaders.BLUR)},"finish":${q(Shaders.FINISH)},"lens":${q(LensShader.LENS)},"stamp":${q(Shaders.STAMP)},"shrink":${q(LightShaders.SHRINK)},"soft":${q(LightShaders.SOFT)},"pick":${q(LightShaders.PICK)},"ray":${q(LightShaders.RAY)},"logo":[${q(Logo.LETTERS)},${q(Logo.SUN)}],"lut":${LutBaker.SIZE},"looks":[$looks]}""")
    }
}
