package com.iroluma.app

import android.app.Activity
import android.content.Context
import com.iroluma.core.data.PurchaseManager
import com.iroluma.core.data.PurchaseState
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Pas de boutique hors de Google Play : Premium s'y ouvre par QR Code ou parrainage. La bibliothèque d'achats de Google
 * n'est donc pas embarquée ; elle envoie d'elle-même des statistiques d'usage à Google.
 */
@Suppress("UNUSED_PARAMETER")
fun createStore(app: Context, activity: () -> Activity?): PurchaseManager = object : PurchaseManager {
    override val state = MutableStateFlow(PurchaseState())
    override val store = false
    override fun refresh() = Unit
    override fun purchase(offerId: String) = Unit
    override fun restore() = Unit
}
