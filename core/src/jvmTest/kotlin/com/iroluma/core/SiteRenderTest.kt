package com.iroluma.core

import com.iroluma.core.data.IrolumaJson
import com.iroluma.core.look.*
import com.iroluma.core.render.*
import kotlinx.serialization.json.*
import java.io.File
import java.util.Base64
import kotlin.test.*

/** L'aperçu de l'administration des pellicules : mêmes shaders, mêmes calculs que l'application. */
class SiteRenderTest {
    /** Après un changement de shader : `./gradlew :core:jvmTest --tests '*SiteRenderTest*' -PwriteSite`. */
    @Test fun theSiteHasTheShadersOfTheApp() {
        val text = buildJsonObject {
            put("vertex", Shaders.VERTEX); put("source", Shaders.SOURCE_2D); put("highlights", Shaders.HIGHLIGHTS); put("blur", Shaders.BLUR); put("lens", LensShader.LENS); put("finish", Shaders.FINISH)
            put("grain", Base64.getEncoder().encodeToString(GrainTexture.generate()))
        }.toString() + "\n"
        val file = File(System.getProperty("iroluma.root"), "site/assets/moteur.json")
        if (System.getProperty("iroluma.writeSite") != null) file.writeText(text)
        assertTrue(file.isFile && file.readText() == text, "moteur.json n'est plus à jour : ./gradlew :core:jvmTest --tests '*SiteRenderTest*' -PwriteSite")
    }

    /** `rendu.json` : résultats de site/assets/rendu.js, écrits par tools/gen_look_samples.js. */
    @Test fun theSiteComputesWhatTheAppComputes() {
        val samples = Json.parseToJsonElement(javaClass.getResource("/rendu.json")!!.readText()).jsonArray.map { it.jsonObject }; assertTrue(samples.size > 60)
        samples.forEachIndexed { n, s ->
            val look = IrolumaJson.decodeFromJsonElement(FilmLook.serializer(), s.getValue("look"))
            val film = FilmProfile(schema = 1, id = "essai", name = "Essai", speed = "", description = com.iroluma.core.model.LocalizedText(mapOf("en" to "x")), cartridge = Cartridge("#000000", "#FFFFFF"), look = look)
            val r = LookResolver.resolve(film, LookAdjustments()); val atlas = LutBaker.bake(r).atlas()
            s.getValue("lut").jsonArray.forEachIndexed { i, v ->
                val a = v.jsonPrimitive.long; val b = atlas[i * 211].toUInt().toLong()
                for (c in 0..2) { val x = (a shr c * 10 and 1023).toInt(); val y = (b shr c * 10 and 1023).toInt(); assertTrue(kotlin.math.abs(x - y) <= 1, "pellicule $n, couleur ${i * 211}.$c : $x au lieu de $y") }
            }
            for (f in s.getValue("frames").jsonArray.map { it.jsonObject }) {
                val ms = f.getValue("ms").jsonPrimitive.long; val u = FilmUniforms().apply { update(r, FrameDynamics().also { it.update(ms * 1_000_000, r.effects) }) }; val site = f.getValue("u").jsonObject
                for ((k, v) in u.entries()) { val got = site.getValue(k).jsonArray.map { it.jsonPrimitive.float }; assertEquals(v.size, got.size, k)
                    v.forEachIndexed { i, x -> assertEquals(x, got[i], 2e-4f * maxOf(1f, kotlin.math.abs(x)), "pellicule $n à $ms ms, $k[$i]") } }
            }
        }
    }
}
