package com.iroluma.app

import com.iroluma.ui.state.CacheKind
import java.io.File

/** Inventaire et nettoyage du dossier temporaire. Les photos, vidéos, recettes et réglages n'y sont jamais. */
class CacheFiles(private val dir: File) {
    fun kind(f: File) = when {
        f.name == "updates" -> CacheKind.UPDATES
        f.name.startsWith("develop-") -> CacheKind.EXPORTS
        f.name == "share" -> CacheKind.SHARED
        else -> CacheKind.OTHER
    }

    private fun size(f: File): Long = f.walkBottomUp().filter { it.isFile }.sumOf { it.length() }

    fun sizes(): Map<CacheKind, Long> = CacheKind.entries.associateWith { k -> dir.listFiles().orEmpty().filter { kind(it) == k }.sumOf(::size) }

    /** À l'ouverture : développements laissés par une fermeture, partages de la veille. */
    fun sweep(opened: Long) = dir.listFiles().orEmpty().forEach { f ->
        when (kind(f)) {
            CacheKind.EXPORTS -> if (f.lastModified() < opened - 1000) f.delete()
            CacheKind.SHARED -> f.listFiles { s -> opened - s.lastModified() > 86_400_000 }?.forEach { it.delete() }
            else -> Unit
        }
    }

    /** @param keep natures de fichiers en cours d'utilisation */
    fun clear(keep: Set<CacheKind>, now: Long = System.currentTimeMillis()): Long {
        val before = sizes().values.sum()
        dir.listFiles().orEmpty().forEach { f ->
            val k = kind(f)
            // Une photo en cours de développement écrit ici : ses fichiers tout récents sont laissés.
            if (k !in keep && !(k == CacheKind.OTHER && now - f.lastModified() < 60_000)) f.deleteRecursively()
        }
        return before - sizes().values.sum()
    }
}
