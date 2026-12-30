package com.iroluma.core

import com.iroluma.core.data.OverlayCode
import com.iroluma.core.look.*
import kotlinx.serialization.json.*
import kotlin.test.*

class OverlayCodeTest {
    private val samples = Json.parseToJsonElement(javaClass.getResource("/incrustations.json")!!.readText()).jsonArray.map { it.jsonObject }
    private val number = Regex("-?[0-9]+(\\.[0-9]+)?(E-?[0-9]+)?")
    private fun digest(p: OsdPath): List<Double> {
        val v = number.findAll(p.data).map { it.value.toDouble() }.toList()
        fun Int.u() = toUInt().toDouble()
        return listOf(p.color.u(), p.stroke.toDouble(), p.halo.u(), p.haloWidth.toDouble(), if (p.soft) 1.0 else 0.0, p.x.toDouble(), p.y.toDouble(), p.angle.toDouble(), v.size.toDouble(), v.sum(), v.min(), v.max())
    }

    /** Ce que montre l'atelier du site est ce que l'application installe et dessine, trait par trait. */
    @Test fun theWorkshopDrawsWhatTheAppDraws() {
        assertTrue(samples.size > 100)
        for (s in samples) {
            val code = s.getValue("code").jsonPrimitive.content; val t = assertNotNull(OverlayCode.decode(code), code); assertEquals(code, t.code)
            val c = s.getValue("state").jsonObject; val k = c.getValue("clock").jsonObject; fun n(x: String) = k.getValue(x).jsonPrimitive.int
            val state = OsdState(OsdClock(n("year"), n("month"), n("day"), n("hour"), n("minute"), n("second")), c.getValue("elapsed").jsonPrimitive.intOrNull, c.getValue("battery").jsonPrimitive.intOrNull, c.getValue("charging").jsonPrimitive.boolean)
            val w = s.getValue("w").jsonPrimitive.float; val h = s.getValue("h").jsonPrimitive.float; val mark = s.getValue("mark").jsonPrimitive.boolean
            fun same(what: String, site: JsonElement, app: List<List<Double>>) {
                val l = site.jsonArray.map { p -> p.jsonArray.map { it.jsonPrimitive.double } }; assertEquals(l.size, app.size, "$what $code")
                // La somme d'un long tracé additionne les arrondis de chaque point.
                l.zip(app).forEachIndexed { i, (a, b) -> a.zip(b).forEachIndexed { j, (x, y) -> assertEquals(x, y, if (j == 9) maxOf(.05, a[8] * .002) else .02, "$what $i.$j $code") } }
            }
            same("bordure", s.getValue("border"), t.overlay.border.draw(w, h).map(::digest))
            same("tracé", s.getValue("paths"), Osd.draw(t.overlay, state, w, h, true, true, mark).map(::digest))
            val blocks = listOfNotNull(Osd.block(t.overlay, state, w, h, mark)) + t.overlay.captions.mapNotNull { Osd.block(t.overlay, it, w, h, mark) }
            same("place", s.getValue("blocks"), blocks.map { listOf(it.x, it.y, it.w, it.h).map(Float::toDouble) })
        }
    }

    @Test fun aTemplateSurvivesTheTrip() {
        val o = Overlay(DisplayStyle.CAMCORDER, date = true, time = true, order = DateOrder.DMY, direction = Direction.HORIZONTAL, color = DisplayColor.CUSTOM, indicators = Indicators.VIDEO, year = 1987, month = 8, day = 15,
            font = StampFont.VHS, spot = Spot(.5f, .25f), hue = 35, vivid = 60, opacity = .8f, counter = true, border = FilmBorder(BorderKind.SUPER8, .5f, BorderColor.AMBER), tape = false, captions = listOf(Caption("VACANCES 87", Spot(.5f, .1f), .5f), Caption("NICE", Spot(.2f, .8f), .3f)))
        val t = OverlayCode.encode(o, "Été 87"); assertEquals(o, t.overlay)
        val back = OverlayCode.parse(t.link)!!; assertEquals(t, back); assertEquals("Été 87", back.name); assertTrue(t.link.length < 130, t.link)
        assertEquals(Overlay(), OverlayCode.encode(Overlay(), "x").overlay)
        // Le même habillage sous un autre nom n'est pas un autre modèle.
        assertEquals(t.id, OverlayCode.encode(o, "Autre").id)
    }

    @Test fun foreignOrDamagedCodesAreHarmless() {
        val ok = OverlayCode.encode(Overlay(date = true, captions = listOf(Caption("OK"))), "Azur").code
        listOf("https://iroluma.deloffre.fr/o/#$ok", OverlayCode.WORKSHOP + "#$ok", "iroluma://overlay?$ok").forEach { assertEquals("Azur", OverlayCode.parse(it)?.name, it) }
        listOf("", "https://example.com/o/#$ok", "https://iroluma.deloffre.fr/b/#$ok", "https://iroluma.deloffre.fr/atelier/#$ok", "iroluma://overlay?", "iroluma://overlay?1", "iroluma://overlay?1AAAA.x", "iroluma://overlay?2$ok", "iroluma://overlay?$ok" + "a".repeat(700)).forEach { assertNull(OverlayCode.parse(it), it) }
        // N'importe quels octets donnent un réglage que l'éditeur sait montrer, et une image entière.
        val r = java.util.Random(5); val state = OsdState(OsdClock(2026, 12, 30, 23, 59, 59), 12, 50)
        repeat(3000) {
            val x = ByteArray(13 + r.nextInt(90)).also(r::nextBytes); val t = OverlayCode.decode("1" + java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(x) + ".%00%E2%80%AEa")!!
            assertEquals("a", t.name); val o = t.overlay; assertEquals(t, OverlayCode.decode(t.code)); assertTrue(o.captions.size <= 3 && o.opacity in .15f..1f)
            assertEquals(null, o.year.takeIf { y -> y != null && y !in 1930..2035 }); Osd.draw(o, state, 1000f, 1333f, true, true, true)
            for (c in o.captions) { val i = o.border.insets(1000f, 1333f); val b = Osd.block(o, c, 1000f, 1333f, true)!!; assertTrue(b.x >= i.left && b.y >= i.top && b.x + b.w <= 1000.1f - i.right && b.y + b.h <= 1333.1f - i.bottom, "${c.text} $o") }
        }
    }

    @Test fun freeTextKeepsWhatCanBeWritten() {
        assertEquals("L'ETE A NICE", Osd.writable("L’été à Nice")); assertEquals("COEUR", Osd.writable("Cœur")); assertEquals("STRASSE", Osd.writable("Straße")); assertEquals("", Osd.writable("桜")); assertEquals(24, Osd.writable("A".repeat(60)).length)
        val o = Overlay(captions = listOf(Caption("  "), Caption("PLAY >"))); assertTrue(o.baked); assertFalse(Overlay(captions = listOf(Caption(" "))).baked)
        assertEquals(1, Osd.draw(o.copy(style = DisplayStyle.CINE), OsdState(OsdClock(2026, 1, 1, 0, 0, 0), null, null), 1000f, 1333f, true, false, true).size)
        assertTrue(o.still.captions.size == 2)
    }
}
