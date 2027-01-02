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
    private val _favorites = MutableStateFlow(false)
    /** La planche ne montre que les favoris. */
    val favorites: StateFlow<Boolean> = _favorites
    fun showFavorites(on: Boolean) { _favorites.value = on }
    /** Place dans la planche, retrouvée au retour d'une prise. */
    var row = 0; var rowOffset = 0

    fun openGallery() {
        _favorites.value = false; row = 0; rowOffset = 0
        app.click(); app.reveal.dismiss(); app.open(Screen.Gallery); scope.launch { app.platform.media.prune() }
    }
    /** Prises que l'on parcourt du doigt autour de [id] : celles de la planche, favoris seuls s'ils y sont seuls affichés. */
    fun order(id: String): List<String> {
        val all = app.library.value; val kept = all.filter { it.favorite }.takeIf { f -> _favorites.value && f.any { it.id == id } }
        return (kept ?: all).map { it.id }
    }
    /** Une autre prise vient à l'écran. Si celle d'avant n'existe plus, qui l'a retirée décide de la suite. */
    fun turnTo(id: String) = app.restack { st ->
        val last = st.last(); if (last is Screen.Player && app.library.value.any { it.id == last.id }) st.dropLast(1) + Screen.Player(id) else st
    }
    fun closePlayer() = app.restack { st -> st.filterNot { it is Screen.Player } }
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
    /** Depuis la planche, la prise [next] prend la place de celle qui part : on trie sans revenir à chaque fois. */
    fun deleteMedia(id: String, next: String? = null) {
        scope.launch {
            if (!app.platform.media.delete(id)) return@launch app.say(Notice.DELETE_FAILED)
            if (app.reveal.fresh.value?.entry?.id == id) app.reveal.dismiss()
            app.restack { st -> if (next != null && Screen.Gallery in st) st.map { if (it == Screen.Player(id)) Screen.Player(next) else it } else st.filterNot { it == Screen.Player(id) } }
        }
    }
}
