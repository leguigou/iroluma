package com.iroluma.engine.gl

import android.opengl.GLES30.*
import com.iroluma.core.render.LightShaders
import com.iroluma.core.render.Shaders

/** Image de travail sur le GPU. */
internal class Buffer(width: Int, height: Int) {
    val w = width.coerceAtLeast(2); val h = height.coerceAtLeast(2)
    val tex = FilmRenderer.texture(GL_TEXTURE_2D, GL_CLAMP_TO_EDGE)
    private val fbo = IntArray(1)
    val id get() = fbo[0]
    init {
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, w, h, 0, GL_RGBA, GL_UNSIGNED_BYTE, null)
        glGenFramebuffers(1, fbo, 0); glBindFramebuffer(GL_FRAMEBUFFER, fbo[0])
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, tex, 0)
        check(glCheckFramebufferStatus(GL_FRAMEBUFFER) == GL_FRAMEBUFFER_COMPLETE) { "Tampon GL incomplet $w×$h" }
    }
    fun bind() { glBindFramebuffer(GL_FRAMEBUFFER, fbo[0]); glViewport(0, 0, w, h) }
    fun delete() { glDeleteFramebuffers(1, fbo, 0); glDeleteTextures(1, intArrayOf(tex), 0) }
}

/** Programme GLSL et ses réglages. */
internal class Program(vertex: String, fragment: String) {
    private val id = glCreateProgram()
    private val locations = HashMap<String, Int>()
    init {
        val v = shader(GL_VERTEX_SHADER, vertex); val f = shader(GL_FRAGMENT_SHADER, fragment)
        glAttachShader(id, v); glAttachShader(id, f); glLinkProgram(id); glDeleteShader(v); glDeleteShader(f)
        val ok = IntArray(1); glGetProgramiv(id, GL_LINK_STATUS, ok, 0)
        check(ok[0] == GL_TRUE) { "Édition de liens GLSL : ${glGetProgramInfoLog(id)}" }
    }
    operator fun get(name: String): Int = locations[name] ?: glGetUniformLocation(id, name).also { locations[name] = it }
    fun use(tex: FloatArray, orient: FloatArray) { glUseProgram(id); glUniformMatrix4fv(this["uTex"], 1, false, tex, 0); glUniform4fv(this["uOrient"], 1, orient, 0) }
    fun delete() = glDeleteProgram(id)

    private fun shader(type: Int, src: String): Int {
        val s = glCreateShader(type); glShaderSource(s, src); glCompileShader(s)
        val ok = IntArray(1); glGetShaderiv(s, GL_COMPILE_STATUS, ok, 0)
        check(ok[0] == GL_TRUE) { "Compilation GLSL : ${glGetShaderInfoLog(s)}" }
        return s
    }
}

/** Un programme en deux versions : la courante, et la complète, compilée au premier objectif qui travaille la peau ou les lumières. */
internal class Variants(private val full: String) {
    private val everyday = Program(Shaders.VERTEX, LightShaders.everyday(full)); private var complete: Program? = null
    fun pick(optics: Boolean) = if (!optics) everyday else complete ?: Program(Shaders.VERTEX, full).also { complete = it }
    fun delete() { everyday.delete(); complete?.delete(); complete = null }
}
