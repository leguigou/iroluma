package com.iroluma.ui.state

import com.iroluma.core.camera.RecordingState
import com.iroluma.core.data.MediaEntry
import kotlinx.coroutines.flow.*

/** La prise qui vient de finir : une photo sort en grand, puis rejoint la miniature de la planche. Une vidéo la rejoint directement. */
class Reveal internal constructor(private val app: AppModel) {
    /** [open] : en grand, avec « Fermer » et « Partager ». Sinon, en route vers la miniature. [out] : déjà sortie du boîtier. */
    data class Fresh(val entry: MediaEntry, val open: Boolean, val out: Boolean = false)

    private val _fresh = MutableStateFlow<Fresh?>(null)
    val fresh: StateFlow<Fresh?> = _fresh

    /** Jamais par-dessus une prise, un tiroir ouvert ou la recherche d'un QR Code. */
    internal fun offer(m: MediaEntry) {
        if (app.screen.value != Screen.Camera) return
        val free = app.engine.value.recording !is RecordingState.Active && app.panel.value == Panel.NONE && !app.codes.scanning.value
        _fresh.value = Fresh(m, open = m.photo && free && app.settings.value?.reviewPhoto == true)
    }
    /** La photo a fini de sortir. */
    fun arrived() { app.tick(); _fresh.update { it?.copy(out = true) } }
    fun close() { app.click(); app.sharing.closeShare(); _fresh.update { it?.copy(open = false) } }
    /** Retour du téléphone : le panneau de partage d'abord, la photo ensuite. */
    fun back() { if (app.sharing.targets.value.isNotEmpty()) app.sharing.closeShare() else close() }
    fun share() { val m = _fresh.value?.takeIf { it.open } ?: return; app.click(); app.sharing.toggleShare(m.entry) }
    /** L'écran de lecture : agrandir, favori, informations, supprimer. La photo attend le retour. */
    fun look() { val m = _fresh.value?.takeIf { it.open } ?: return; app.tick(); app.sharing.closeShare(); app.open(Screen.Player(m.entry.id)) }
    /** La photo est dans la miniature. */
    fun stored() { _fresh.update { if (it?.open == false) null else it } }
    /** Sans attendre : on déclenche à nouveau, on ouvre la planche, ou la photo est supprimée. */
    internal fun dismiss() { if (_fresh.value?.open == true) app.sharing.closeShare(); _fresh.value = null }
}
