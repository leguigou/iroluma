package com.iroluma.app

import android.app.Activity
import android.content.Context
import com.android.billingclient.api.*
import com.iroluma.core.data.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/**
 * Google Play Billing sans serveur. La validation locale repose sur Google Play Services ;
 * ses limites sont décrites dans DECISIONS.md.
 */
class PlayPurchaseManager(context: Context, private val activity: () -> Activity?) : PurchaseManager {
    private val _state = MutableStateFlow(PurchaseState())
    override val state: StateFlow<PurchaseState> = _state
    private val products = HashMap<String, ProductDetails>()

    private val client = BillingClient.newBuilder(context)
        .setListener { r, list -> if (r.responseCode == BillingClient.BillingResponseCode.OK) list?.let { handle(it, false) } }
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .enableAutoServiceReconnection().build()

    init { connect() }

    private fun connect() {
        _state.update { it.copy(loading = true) }
        client.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(r: BillingResult) {
                val ok = r.responseCode == BillingClient.BillingResponseCode.OK
                _state.update { it.copy(available = ok, loading = ok) }
                if (ok) { queryProducts(); queryPurchases() }
            }
            override fun onBillingServiceDisconnected() { _state.update { it.copy(available = false, loading = false) } }
        })
    }

    private fun queryProducts() {
        // Play exige une requête par type de produit.
        query(BillingClient.ProductType.SUBS, listOf(MONTHLY, YEARLY)); query(BillingClient.ProductType.INAPP, listOf(LIFETIME))
    }

    private fun query(type: String, ids: List<String>) {
        val params = QueryProductDetailsParams.newBuilder().setProductList(ids.map { QueryProductDetailsParams.Product.newBuilder().setProductId(it).setProductType(type).build() }).build()
        client.queryProductDetailsAsync(params) { _, result ->
            synchronized(products) { result.productDetailsList.forEach { products[it.productId] = it } }
            val offers = synchronized(products) { products.values.mapNotNull(::offer) }
            _state.update { it.copy(offers = offers, loading = false) }
        }
    }

    private fun offer(p: ProductDetails): Offer? {
        val price = p.oneTimePurchaseOfferDetails?.formattedPrice ?: p.subscriptionOfferDetails?.firstOrNull()?.pricingPhases?.pricingPhaseList?.lastOrNull()?.formattedPrice ?: return null
        return Offer(p.productId, period(p.productId), price)
    }
    private fun period(id: String) = when (id) { MONTHLY -> OfferPeriod.MONTHLY; YEARLY -> OfferPeriod.YEARLY; else -> OfferPeriod.LIFETIME }

    private fun queryPurchases() {
        val found = ArrayList<Purchase>(); var pending = 2; var failed = false
        for (type in listOf(BillingClient.ProductType.SUBS, BillingClient.ProductType.INAPP)) {
            client.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(type).build()) { r, list ->
                val done = synchronized(found) { found += list; failed = failed || r.responseCode != BillingClient.BillingResponseCode.OK; --pending == 0 }
                // Une erreur de la boutique ne retire jamais un droit déjà constaté.
                if (done) handle(found, complete = !failed)
            }
        }
    }

    private fun handle(list: List<Purchase>, complete: Boolean) {
        val owned = list.filter { it.purchaseState == Purchase.PurchaseState.PURCHASED && it.products.any { p -> p in ALL } }
        owned.filterNot { it.isAcknowledged }.forEach { client.acknowledgePurchase(AcknowledgePurchaseParams.newBuilder().setPurchaseToken(it.purchaseToken).build()) {} }
        val waiting = list.any { it.purchaseState == Purchase.PurchaseState.PENDING }
        // L'achat définitif l'emporte sur un abonnement encore ouvert.
        val best = listOf(LIFETIME, YEARLY, MONTHLY).firstNotNullOfOrNull { id -> owned.firstOrNull { id in it.products }?.let { id to it } }
        _state.update {
            if (best == null && !complete) it.copy(pending = waiting)
            else it.copy(premium = best != null, pending = waiting, plan = best?.first?.let(::period), renews = best?.second?.isAutoRenewing ?: true)
        }
    }

    override fun refresh() { if (client.isReady) { queryProducts(); queryPurchases() } else connect() }
    override fun restore() = refresh()

    override fun purchase(offerId: String) {
        val a = activity() ?: return
        val p = synchronized(products) { products[offerId] } ?: return
        val params = BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(p)
        p.subscriptionOfferDetails?.firstOrNull()?.let { params.setOfferToken(it.offerToken) }
        client.launchBillingFlow(a, BillingFlowParams.newBuilder().setProductDetailsParamsList(listOf(params.build())).build())
    }

    private companion object {
        const val MONTHLY = "iroluma_premium_monthly"
        const val YEARLY = "iroluma_premium_yearly"
        const val LIFETIME = "iroluma_premium_lifetime"
        val ALL = setOf(MONTHLY, YEARLY, LIFETIME)
    }
}
