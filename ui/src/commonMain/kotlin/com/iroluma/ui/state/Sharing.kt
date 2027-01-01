package com.iroluma.ui.state

import com.iroluma.core.camera.*
import com.iroluma.core.data.*
import com.iroluma.core.look.*
import com.iroluma.core.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

/** Publication vers un réseau installé sur le téléphone, avec une copie signée si besoin. */
class Sharing internal constructor(private val app: AppModel, private val scope: CoroutineScope) {

    // --- Publication
    private val _targets = MutableStateFlow<List<ShareTarget>>(emptyList())
    /** Réseaux proposés dans le panneau ouvert. Vide = panneau fermé. */
    val targets: StateFlow<List<ShareTarget>> = _targets
    /** Ouvre ou referme le panneau. Sans aucun réseau sur le téléphone, le partage habituel s'ouvre directement. */
    fun toggleShare(m: MediaEntry) {
        if (_targets.value.isNotEmpty()) return closeShare()
        // Relu à chaque ouverture : une application peut avoir été installée entre-temps.
        _targets.value = app.platform.shareTargets(m.photo)
        if (_targets.value.isEmpty()) app.platform.share(m.uri)
    }
    fun closeShare() { publishing?.cancel(); _targets.value = emptyList() }

    private val _preparing = MutableStateFlow<Float?>(null)
    /** Avancement de la copie signée, de 0 à 1. `null` = rien en cours. */
    val preparing: StateFlow<Float?> = _preparing
    private var publishing: Job? = null

    /** Envoie [m] vers un réseau. Une image déjà signée part telle quelle, sans perte ; sinon, une copie reçoit la signature si [sign]. */
    fun publish(m: MediaEntry, target: ShareTarget, sign: Boolean) {
        if (publishing?.isActive == true) return
        app.click()
        if (!sign || m.isSigned || !m.signable) return app.platform.publish(m.uri, target)
        publishing = scope.launch {
            _preparing.value = 0f
            try {
                // Un développement occupe déjà l'encodeur : chacun son tour.
                app.platform.exporter.state.first { it !is ExportState.Running }
                val look = LookResolver.resolve(app.content.profile(Content.ORIGINAL), LookAdjustments(), watermark = true)
                    .copy(markAt = m.room ?: Signature.room(Overlay(), m.width, m.height, m.photo))
                val copy = app.platform.signedCopy(m, look) { _preparing.value = it }
                if (copy != null) app.platform.publish(copy, target) else app.say(Notice.PUBLISH_FAILED)
            } finally { _preparing.value = null }
        }
    }
    fun cancelPublish() { publishing?.cancel() }
}
