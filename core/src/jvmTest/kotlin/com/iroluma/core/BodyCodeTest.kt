package com.iroluma.core

import com.iroluma.core.data.BodyCode
import com.iroluma.core.model.BodyTheme
import kotlinx.serialization.json.*
import kotlin.test.*

class BodyCodeTest {
    private val samples = Json.parseToJsonElement(javaClass.getResource("/boitiers.json")!!.readText()).jsonArray.map { it.jsonObject }

    /** Le site montre exactement le boîtier que l'application installera. */
    @Test fun siteAndAppAgree() {
        val json = Json { encodeDefaults = true; explicitNulls = true }
        assertEquals(68, samples.size)
        samples.forEach { s ->
            val code = s.getValue("code").jsonPrimitive.content
            val b = assertNotNull(BodyCode.decode(code), code); assertEquals(code, b.code)
            val app = json.encodeToJsonElement(BodyTheme.serializer(), b.theme).jsonObject
            fun same(path: String, a: JsonElement?, e: JsonElement): Unit = when (e) {
                is JsonObject -> e.forEach { (k, v) -> same("$path.$k", a?.jsonObject?.get(k), v) }
                is JsonPrimitive -> if (e.isString || e == JsonNull || e.booleanOrNull != null) assertEquals(e, a, "$code $path") else assertEquals(e.double, a!!.jsonPrimitive.double, 1e-6, "$code $path")
                else -> fail(path)
            }
            same("", app, s.getValue("theme"))
        }
    }

    /** Mêmes exigences que pour les boîtiers fournis, quelles que soient les couleurs choisies. */
    @Test fun anyColoursStayReadable() = samples.forEach { s ->
        val t = BodyCode.decode(s.getValue("code").jsonPrimitive.content)!!.theme
        fun lum(h: String) = listOf(1, 3, 5).map { h.substring(it, it + 2).toInt(16) / 255.0 }.map { if (it <= .03928) it / 12.92 else Math.pow((it + .055) / 1.055, 2.4) }.let { (r, g, b) -> .2126 * r + .7152 * g + .0722 * b }
        fun check(what: String, a: String, b: String, min: Double) { val x = lum(a); val y = lum(b); val c = (maxOf(x, y) + .05) / (minOf(x, y) + .05); assertTrue(c >= min, "$what $c < $min pour ${s.getValue("code")}") }
        check("gravure", t.engraving, t.metal.base, 4.5); check("gravure atténuée", t.engravingMuted, t.metal.base, 3.0)
        check("touche haut", t.button.ink, t.button.top, 4.5); check("touche bas", t.button.ink, t.button.bottom, 4.5)
        check("texte", t.panel.text, t.panel.cell, 7.0); check("texte atténué", t.panel.textMuted, t.panel.cell, 4.5); check("actif", t.panel.active, t.panel.cell, 4.5)
    }

    @Test fun bothWritingsAreTheSameBody() {
        val old = BodyCode.decode("v=1&n=L%27%C3%A9t%C3%A9&m=c3c9d1&t=2&c=152342&g=3&s=e3cfa4&l=e07a1f&a=d8480c&b=c3c9d1&k=17&h=120")!!
        assertTrue(old.code.startsWith("2")); val new = BodyCode.parse(old.link)!!
        assertEquals(old, new); assertEquals(old.id, new.id); assertTrue(old.link.length < 80, old.link)
        listOf("2", "2.", "2AAAA.x", "2" + "*".repeat(28) + ".x", old.code.dropLast(20)).forEach { assertNull(BodyCode.decode(it), it) }
    }

    @Test fun foreignOrDamagedCodesAreHarmless() {
        val ok = "v=1&n=Azur&m=cfcdca&c=204a70"
        listOf("https://iroluma.deloffre.fr/b/#$ok", "https://iroluma.deloffre.fr/atelier/#$ok", "iroluma://body?$ok").forEach { assertEquals("Azur", BodyCode.parse(it)?.name, it) }
        listOf("", "https://example.com/b/#$ok", "https://iroluma.deloffre.fr/r/#$ok", "iroluma://body?v=0&m=cfcdca&c=204a70", "iroluma://body?v=1&m=rouge&c=204a70", "iroluma://body?$ok&x=" + "a".repeat(700)).forEach { assertNull(BodyCode.parse(it), it) }
        val odd = BodyCode.decode("v=9&n=%00%E2%80%AEa&m=CFCDCA&c=204a70&t=99&g=-4&k=9999&h=0&l=zz&neuf=1")!!
        assertEquals("a", odd.name); assertEquals(.5f, odd.theme.button.corner); assertEquals(40, odd.theme.shutter.knurls); assertEquals("#C80A0E", odd.theme.shutter.lacquer)
        // Le même boîtier garde le même identifiant : filmé deux fois, il n'est installé qu'une fois.
        assertEquals(BodyCode.decode(ok)!!.id, BodyCode.decode(BodyCode.decode(ok)!!.code)!!.id)
    }
}
