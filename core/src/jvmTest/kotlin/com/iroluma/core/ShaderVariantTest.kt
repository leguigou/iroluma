package com.iroluma.core

import com.iroluma.core.render.LensShader
import com.iroluma.core.render.LightShaders
import com.iroluma.core.render.Shaders
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** La version courante du rendu se passe de la peau et des lumières ; la complète les a toutes. */
class ShaderVariantTest {
    private val heavy = Regex("\\b(smoothen|soften|prism|nocturne|optics|starlit|uSkin|uBlur|uAir|uRays|uSoft)\\b")

    /** Ce que garde le préprocesseur GLSL. */
    private fun kept(full: String, on: Int): String {
        var skip = false; var depth = 0; val out = StringBuilder()
        for (l in full.lines()) when {
            l == "#if OPTICS == 1" -> { depth++; skip = on == 0 }
            l == "#endif" -> { depth--; skip = false }
            else -> { assertFalse(l.contains("#if"), l); if (!skip) out.appendLine(l) }
        }
        assertEquals(0, depth); return out.toString()
    }

    @Test fun theEverydayVersionLeavesTheHeavyOpticsOut() {
        for (full in listOf(Shaders.FINISH, LensShader.LENS)) {
            assertEquals(1, Regex("#define OPTICS 1").findAll(full).count())
            val light = LightShaders.everyday(full); assertTrue(light.startsWith("#version 300 es\n#define OPTICS 0\n"))
            val left = kept(light, 0).lines().map { it.substringBefore("//") }.filter { heavy.containsMatchIn(it) && !it.startsWith("uniform") }
            assertEquals(emptyList(), left); assertTrue(heavy.containsMatchIn(kept(full, 1)))
        }
    }
}
