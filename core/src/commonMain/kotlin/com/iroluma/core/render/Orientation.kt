package com.iroluma.core.render

import kotlin.math.abs

/**
 * CameraX livre un aperçu droit mais peut laisser le tampon vidéo dans le sens du capteur, avec une
 * métadonnée de rotation. Les effets orientés (rayures, poussières, date, lignes VHS) doivent suivre
 * la scène : on déduit l'orientation du tampon en comparant les deux matrices de texture.
 *
 * Matrices 4×4 en colonnes (convention android.opengl.Matrix), agissant sur (u, v, 0, 1).
 */
object Orientation {
    /**
     * Matrice 2×2 {a, b, c, d} (x' = a·x + b·y, y' = c·x + d·y) menant du tampon centré à la scène centrée.
     * Le résultat est une rotation pure par quarts de tour (un éventuel miroir reste dans l'image, pas dans les effets).
     * @param flipped CameraX retournera ce tampon après nous (caméra avant, viseur et vidéo partagés) : la scène est
     * celle qu'on verra à la fin, pour que la date s'y lise à l'endroit.
     */
    fun bufferToScene(upright: FloatArray, buffer: FloatArray, out: FloatArray, flipped: Boolean = false) {
        turn(upright, buffer, out)
        if (flipped) { out[0] = -out[0]; out[1] = -out[1] }
    }

    private fun turn(upright: FloatArray, buffer: FloatArray, out: FloatArray) {
        // P⁻¹·V sur les parties linéaires.
        val pa = upright[0]; val pb = upright[4]; val pc = upright[1]; val pd = upright[5]
        val det = pa * pd - pb * pc
        if (abs(det) < 1e-9f) { identity(out); return }
        val va = buffer[0]; val vb = buffer[4]; val vc = buffer[1]; val vd = buffer[5]
        val a = (pd * va - pb * vc) / det; val b = (pd * vb - pb * vd) / det
        val c = (-pc * va + pa * vc) / det; val d = (-pc * vb + pa * vd) / det
        // Ramène à la permutation signée la plus proche (les recadrages changent l'échelle).
        if (abs(a) + abs(d) >= abs(b) + abs(c)) {
            val sy = if (d < 0) -1f else 1f
            out[0] = sy; out[1] = 0f; out[2] = 0f; out[3] = sy // det > 0 imposé par sx = sy
        } else {
            val sc = if (c < 0) -1f else 1f
            out[0] = 0f; out[1] = -sc; out[2] = sc; out[3] = 0f
        }
    }

    /**
     * Matrice de référence d'une sortie droite, quand CameraX livre un flux partagé encore dans le sens du capteur.
     * [degrees] est la rotation horaire à appliquer au tampon ; convention CameraX : retournement vertical puis rotation.
     */
    fun upright(degrees: Int, out: FloatArray) {
        val c = when (((degrees % 360) + 360) % 360) { 0 -> 1f; 180 -> -1f; else -> 0f }
        val s = when (((degrees % 360) + 360) % 360) { 90 -> 1f; 270 -> -1f; else -> 0f }
        out.fill(0f); out[0] = c; out[4] = -s; out[1] = -s; out[5] = -c; out[10] = 1f; out[15] = 1f
    }

    fun identity(out: FloatArray) { out[0] = 1f; out[1] = 0f; out[2] = 0f; out[3] = 1f }

    fun swapsAxes(m: FloatArray): Boolean = abs(m[1]) > abs(m[0])

    /** Matrice de texture vue depuis la scène droite : T · (scène → tampon). */
    fun sceneTextureMatrix(texture: FloatArray, bufferToScene: FloatArray, out: FloatArray) {
        // Inverse d'une rotation, même retournée = transposée ; recentrage sur (0,5 ; 0,5).
        val a = bufferToScene[0]; val b = bufferToScene[2]; val c = bufferToScene[1]; val d = bufferToScene[3]
        val ox = 0.5f - (a + b) * 0.5f; val oy = 0.5f - (c + d) * 0.5f
        for (r in 0..3) {
            val x = texture[r]; val y = texture[4 + r]
            out[r] = x * a + y * c
            out[4 + r] = x * b + y * d
            out[8 + r] = texture[8 + r]
            out[12 + r] = x * ox + y * oy + texture[12 + r]
        }
    }
}
