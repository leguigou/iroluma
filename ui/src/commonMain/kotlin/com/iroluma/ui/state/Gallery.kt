package com.iroluma.ui.state

import com.iroluma.core.camera.*
import com.iroluma.core.data.*
import com.iroluma.core.look.*
import com.iroluma.core.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

/** Planche : ouvrir, importer, ranger, effacer. */
class Gallery internal constructor(private val app: AppModel, private val scope: CoroutineScope) {

    /** Efface les originaux dont la version développée est rangée. */
    fun deleteSpareOriginals() {
        scope.launch {
            var refused = false
            for (e in app.platform.media.library.first().spareOriginals) if (!(if (e.original != null) app.platform.media.deleteOriginal(e.id) else app.platform.media.delete(e.id))) refused = true
            app.say(if (refused) Notice.DELETE_FAILED else Notice.ORIGINALS_DELETED); readStorage()
        }
    }
    private val _storage = MutableStateFlow<StorageInfo?>(null)
    /** Mesuré à l'ouverture de l'écran, puis après chaque nettoyage. */
    val storage: StateFlow<StorageInfo?> = _storage
    fun readStorage() { scope.launch { _storage.value = app.platform.storage() } }
    fun clearCache() {
        scope.launch {
            app.platform.clearCache()
            val left = app.platform.storage(); _storage.value = left
            app.say(if (left.used > 0) Notice.CACHE_IN_USE else Notice.CACHE_CLEARED)
        }
    }

    // --- Galerie
    fun openGallery() { app.click(); app.reveal.dismiss(); app.open(Screen.Gallery); scope.launch { app.platform.media.prune() } }
    fun importVideo() {
        scope.launch {
            val v = app.platform.pickVideo() ?: return@launch
            if (v.durationMs <= 0 || v.width <= 0) return@launch app.say(Notice.IMPORT_ERROR)
            val entry = MediaEntry("i${app.platform.nowMs()}", v.uri, v.createdAt, v.durationMs, v.sizeBytes, v.width, v.height, MediaKind.IMPORTED)
            app.platform.media.add(entry)
            app.open(Screen.Develop(entry.id))
        }
    }

    fun toggleMediaFavorite(id: String) { scope.launch { app.platform.media.update(id) { it.copy(favorite = !it.favorite) } } }
    fun deleteMedia(id: String) {
        scope.launch { if (app.platform.media.delete(id)) { if (app.reveal.fresh.value?.entry?.id == id) app.reveal.dismiss(); app.restack { st -> st.filterNot { it is Screen.Player && it.id == id } } } else app.say(Notice.DELETE_FAILED) }
    }
}
