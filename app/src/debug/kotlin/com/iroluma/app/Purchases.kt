package com.iroluma.app

import android.app.Activity
import android.content.Context
import com.iroluma.core.data.PurchaseManager
import com.iroluma.core.data.PurchaseState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.*

/** Nouveau nom : un ancien « déverrouillé » enregistré quand c'était l'état d'origine n'est pas repris. */
private const val KEY = "premium_dev"

/**
 * Développement uniquement : ce fichier n'existe pas dans les sources de la version release.
 * C'est aussi la version distribuée par le site : Premium y est verrouillé par défaut. L'interrupteur, caché, apparaît en bas
 * des paramètres après sept touches sur le numéro de version.
 */
fun createPurchaseManager(app: Context, scope: CoroutineScope, activity: () -> Activity?): PurchaseManager = object : PurchaseManager {
    private val play = createStore(app, activity)
    private val prefs = app.getSharedPreferences("development", Context.MODE_PRIVATE)
    private val unlocked = MutableStateFlow(prefs.getBoolean(KEY, false))
    override val state: StateFlow<PurchaseState> = combine(play.state, unlocked) { s, u -> s.copy(premium = s.premium || u) }
        .stateIn(scope, SharingStarted.Eagerly, PurchaseState(premium = unlocked.value))
    override val store = play.store
    override val canToggle = true
    override fun toggleForDevelopment() { unlocked.update { !it }; prefs.edit().putBoolean(KEY, unlocked.value).apply() }
    override fun refresh() = play.refresh()
    override fun purchase(offerId: String) = play.purchase(offerId)
    override fun restore() = play.restore()
}
