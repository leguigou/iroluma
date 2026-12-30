package com.iroluma.app

import android.app.Activity
import android.content.Context
import com.iroluma.core.data.PurchaseManager
import com.iroluma.core.data.PurchaseState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.*

/**
 * Développement uniquement : ce fichier n'existe pas dans les sources de la version release.
 * Premium est déverrouillé par défaut pour tester ; l'interrupteur se trouve en bas des paramètres.
 */
fun createPurchaseManager(app: Context, scope: CoroutineScope, activity: () -> Activity?): PurchaseManager = object : PurchaseManager {
    private val play = PlayPurchaseManager(app, activity)
    private val prefs = app.getSharedPreferences("development", Context.MODE_PRIVATE)
    private val unlocked = MutableStateFlow(prefs.getBoolean("premium", true))
    override val state: StateFlow<PurchaseState> = combine(play.state, unlocked) { s, u -> s.copy(premium = s.premium || u) }
        .stateIn(scope, SharingStarted.Eagerly, PurchaseState(premium = unlocked.value))
    override val canToggle = true
    override fun toggleForDevelopment() { unlocked.update { !it }; prefs.edit().putBoolean("premium", unlocked.value).apply() }
    override fun refresh() = play.refresh()
    override fun purchase(offerId: String) = play.purchase(offerId)
    override fun restore() = play.restore()
}
