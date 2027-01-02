package com.iroluma.ui.state

import com.iroluma.core.camera.*
import com.iroluma.core.data.*
import com.iroluma.core.look.*
import com.iroluma.core.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

/** Partage d'une prise par la liste des applications du téléphone, avec une copie signée si besoin. */
class Sharing internal constructor(private val app: AppModel, private val scope: CoroutineScope) {
    private val _preparing = MutableStateFlow<Float?>(null)
    /** Avancement de la copie signée, de 0 à 1. `null` = rien en cours. */
    val preparing: StateFlow<Float?> = _preparing
    private var copying: Job? = null

    /** Ouvre la liste pour [m]. Une image déjà signée part telle quelle, sans perte ; sinon une copie reçoit la signature, sauf si le réglage l'a coupée. */
    fun share(m: MediaEntry) {
        if (copying?.isActive == true) return
        val sign = app.settings.value?.watermark != false || !app.premium.value.premium
        if (!sign || m.isSigned || !m.signable) return app.platform.share(m.uri)
        copying = scope.launch {
            _preparing.value = 0f
            try {
                // Un développement occupe déjà l'encodeur : chacun son tour.
                app.platform.exporter.state.first { it !is ExportState.Running }
                val look = LookResolver.resolve(app.content.profile(Content.ORIGINAL), LookAdjustments(), watermark = true)
                    .copy(markAt = m.room ?: Signature.room(Overlay(), m.width, m.height, m.photo))
                val copy = app.platform.signedCopy(m, look) { _preparing.value = it }
                if (copy != null) app.platform.share(copy) else app.say(Notice.PUBLISH_FAILED)
            } finally { _preparing.value = null }
        }
    }
    /** Écran quitté ou copie annulée : rien ne s'ouvre ensuite de soi-même. */
    fun cancel() { copying?.cancel() }
}
