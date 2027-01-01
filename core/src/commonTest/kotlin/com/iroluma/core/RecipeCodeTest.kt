package com.iroluma.core

import com.iroluma.core.data.LutText
import com.iroluma.core.data.RecipeCode
import com.iroluma.core.data.RecipeFile
import com.iroluma.core.look.*
import kotlin.math.abs
import kotlin.test.*

class RecipeCodeTest {
    private val tokyo = Recipe("1", "Tokyo Rain", "night-800", LookAdjustments(grain = .32f, halation = .45f, temperature = 3800, saturation = .88f, contrast = .08f, vignette = .24f), LensChoice("soft-mist"))

    @Test fun linkCarriesEverySetting() {
        val link = RecipeCode.link(tokyo)
        assertEquals("https://iroluma.deloffre.fr/r/#v=1&n=Tokyo%20Rain&f=night-800&l=soft-mist&g=32&h=45&vg=24&ct=8&st=-12&k=3800", link)
        val r = assertNotNull(RecipeCode.parse(link))
        assertEquals("Tokyo Rain", r.name); assertEquals("night-800", r.filmId); assertEquals(LensChoice("soft-mist"), r.lens)
        same(tokyo.adjustments, r.adjustments); assertFalse(r.usesLut)
    }

    @Test fun everyValueSurvives() {
        val a = LookAdjustments(.65f, .1f, .2f, .3f, .4f, 1.5f, -.5f, -.33f, 1.4f, .5f, 9000)
        same(a, RecipeCode.parse(RecipeCode.link(tokyo.copy(adjustments = a, lens = LensChoice("swirl", .4f))))!!.also { assertEquals(.4f, it.lens!!.intensity) }.adjustments)
    }

    @Test fun namesInEveryLanguage() = listOf("東京の雨", "Été & soleil = 100 %", "Straße #1", "a+b?c").forEach { n ->
        assertEquals(n, RecipeCode.parse(RecipeCode.link(tokyo.copy(name = n)))!!.name)
    }

    @Test fun appSchemeIsRead() {
        val q = RecipeCode.encode(tokyo)
        assertEquals("Tokyo Rain", RecipeCode.parse("iroluma://recipe?$q")!!.name); assertEquals("Tokyo Rain", RecipeCode.parse("iroluma://recipe#$q")!!.name)
    }

    @Test fun foreignOrBrokenTextIsRefused() = listOf(
        "", "bonjour", "https://example.com/r/#v=1&f=night-800", "https://iroluma.deloffre.fr/", "https://iroluma.deloffre.fr/r/#", "https://iroluma.deloffre.fr/r/#v=1&n=x",
        "https://iroluma.deloffre.fr/r/#v=1&f=../secret", "{", "{\"format\":\"autre\",\"recipe\":\"v=1&f=night-800\"}", "iroluma://recipe?v=1&f=x&n=" + "a".repeat(3000),
    ).forEach { assertNull(RecipeCode.parse(it), it.take(60)) }

    @Test fun excessiveValuesAreBounded() {
        val r = RecipeCode.parse(RecipeCode.LINK + "v=9&f=night-800&n=%ZZ%4&g=9999&ct=-500&k=1&im=900&zz=1&lf=abc&l=swirl&st=NaN")!!
        assertEquals(1f, r.adjustments.grain); assertEquals(-1f, r.adjustments.contrast); assertEquals(2500, r.adjustments.temperature); assertEquals(2f, r.adjustments.imperfections)
        assertEquals(1f, r.lens!!.intensity); assertEquals(1f, r.adjustments.saturation)
        assertTrue(RecipeCode.cleanName("x\n\u202Ey" + "z".repeat(90)).length <= RecipeCode.NAME_MAX)
    }

    @Test fun fileCarriesTheLut() {
        val cube = "LUT_3D_SIZE 2\n" + "0 0 0\n1 0 0\n0 1 0\n1 1 0\n0 0 1\n1 0 1\n0 1 1\n1 1 1\n"
        val withLut = tokyo.copy(adjustments = tokyo.adjustments.copy(lutId = "lut1"))
        val r = RecipeCode.parse(RecipeFile.write(withLut, LutText("Ma LUT", cube)))!!
        assertTrue(r.usesLut); assertEquals(LutText("Ma LUT", cube), r.lut); assertNull(r.adjustments.lutId)
        // LUT abîmée : les réglages passent, pas la LUT.
        assertNull(RecipeCode.parse(RecipeFile.write(withLut, LutText("x", "n'importe quoi")))!!.lut)
    }

    @Test fun temperatureTurnsColdAndWarmWithoutChangingBrightness() {
        val film = FilmProfile(id = "x", name = "X", description = com.iroluma.core.model.LocalizedText(mapOf("en" to "x")), cartridge = Cartridge("#000000", "#FFFFFF"))
        fun grey(k: Int?) = floatArrayOf(.5f, .5f, .5f).also { LutBaker.apply(LookResolver.resolve(film, LookAdjustments(temperature = k)), it) }
        val cold = grey(3800); val warm = grey(8000); val none = grey(5500)
        assertTrue(cold[2] > cold[0] + .1f, "3800 K doit tirer vers le bleu : ${cold.toList()}"); assertTrue(warm[0] > warm[2] + .08f)
        for (i in 0..2) assertTrue(abs(none[i] - .5f) < .004f)
        for (k in 2500..10000 step 500) grey(k).let { assertTrue(abs(it[1] - .5f) < .06f, "$k K : ${it.toList()}") }
        assertFalse(LookResolver.resolve(film, LookAdjustments(temperature = 3800)).isNeutral)
    }

    private fun same(a: LookAdjustments, b: LookAdjustments) {
        fun f(x: LookAdjustments) = listOf(x.intensity, x.grain, x.halation, x.diffusion, x.vignette, x.imperfections, x.exposure, x.contrast, x.saturation, x.sharpness, x.temperature?.toFloat())
        f(a).zip(f(b)).forEach { (x, y) -> assertEquals(x ?: -9f, y ?: -9f, .0051f) }
    }
}
