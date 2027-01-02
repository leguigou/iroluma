package com.iroluma.core.render

import com.iroluma.core.look.ResolvedLook

/**
 * Uniformes de la passe FINISH qui dépendent du look et du temps, calculés en un seul endroit pour
 * OpenGL ES, Metal et l'atelier WebGL. Tableaux réutilisés : aucune allocation par image.
 */
class FilmUniforms {
    val seconds = FloatArray(1)
    val seed = FloatArray(1)
    val weave = FloatArray(4)
    val glow = FloatArray(4)
    val optics = FloatArray(4)
    val grainA = FloatArray(4)
    val grainB = FloatArray(2)
    val leak = FloatArray(4)
    val analogA = FloatArray(4)
    val analogB = FloatArray(4)
    val tape = FloatArray(4)
    var dust = FloatArray(FrameDynamics.MAX_DUST * 4); private set
    val wear = FloatArray(4)
    val lens = FloatArray(4)
    val lensB = FloatArray(4)
    val skin = FloatArray(1)
    val blur = FloatArray(4)
    val air = FloatArray(4)
    /** Pour la passe LENS. */
    val mirrors = FloatArray(1)
    var hair = FloatArray(FrameDynamics.MAX_HAIR * 4); private set
    var scratch = FloatArray(FrameDynamics.MAX_SCRATCH * 4); private set

    fun update(look: ResolvedLook, d: FrameDynamics) {
        val e = look.effects
        seconds[0] = d.seconds; seed[0] = d.seed
        set(weave, d.weaveX, d.weaveY, d.weaveRot, d.weaveZoom)
        set(glow, e.halation, e.bloom, e.diffusion, d.flicker)
        set(optics, e.vignette, e.aberration, e.sharpness, d.leakIntensity)
        set(grainA, e.grain.amount, e.grain.size, e.grain.color, d.grainFlip)
        grainB[0] = d.grainX; grainB[1] = d.grainY
        set(leak, d.leakSide, d.leakPos, maxOf(d.leakWidth, 0.05f), d.leakHue)
        val a = e.analog
        set(analogA, a.amount, if (a.lines > 0) a.lines.toFloat() else 480f, a.chromaBleed, a.chromaShift)
        set(analogB, a.lineJitter, a.noise, a.headSwitch, a.scanlines)
        set(tape, d.slip, d.slipPos, d.drops, a.border)
        val o = look.optics
        set(lens, o.crop, o.distortion, o.edgeBlur, o.swirl); set(lensB, o.streak, o.contrast, o.mist, e.fisheye)
        mirrors[0] = e.mirrors; skin[0] = o.skin
        set(blur, o.bokeh, o.miniature, 0f, 0f); set(air, o.star, o.prism, o.night, 0f)
        set(wear, d.dirt, e.sparkle, e.dust, d.wearSeed)
        dust = d.dust; hair = d.hairs; scratch = d.scratches
    }

    fun entries(): List<Pair<String, FloatArray>> = listOf(
        "uSeconds" to seconds, "uSeed" to seed, "uWeave" to weave, "uGlow" to glow, "uOptics" to optics,
        "uGrainA" to grainA, "uGrainB" to grainB, "uLeak" to leak, "uAnalogA" to analogA, "uAnalogB" to analogB, "uTape" to tape,
        "uDust" to dust, "uScratch" to scratch, "uWear" to wear, "uHair" to hair, "uLens" to lens, "uLensB" to lensB, "uMirrors" to mirrors, "uSkin" to skin, "uBlur" to blur, "uAir" to air,
    )

    private fun set(t: FloatArray, a: Float, b: Float, c: Float, d: Float) { t[0] = a; t[1] = b; t[2] = c; t[3] = d }
}
