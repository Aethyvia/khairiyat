package app.khairiyat.billing

import android.app.Activity
import android.content.Context
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.ConsumeParams
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * "Support Khairiyat": one-time gifts through Google Play. Each is consumable, so people can
 * give again. Nothing is unlocked: the app stays the same for everyone.
 *
 * The product ids must exist in Play Console (Monetize → Products → In-app products).
 */
class Support(context: Context) {
    sealed interface State {
        data object Loading : State
        /** Not installed from Play, or the products aren't set up yet. */
        data object Unavailable : State
        data class Ready(val options: List<ProductDetails>) : State
    }

    private val _state = MutableStateFlow<State>(State.Loading)
    val state: StateFlow<State> = _state.asStateFlow()

    private val _thanks = MutableStateFlow(false)
    /** True after a gift went through, until the screen shows its thanks. */
    val thanks: StateFlow<Boolean> = _thanks.asStateFlow()

    private val client = BillingClient.newBuilder(context.applicationContext)
        .setListener { result, purchases -> if (result.responseCode == BillingClient.BillingResponseCode.OK) purchases?.forEach(::finish) }
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .enableAutoServiceReconnection()
        .build()

    /** Connects and loads the options. Safe to call each time the screen opens. */
    fun load() {
        if (client.isReady) return query()
        client.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                if (result.responseCode != BillingClient.BillingResponseCode.OK) { _state.value = State.Unavailable; return }
                query()
                // A gift paid while the app was closed: finish it now.
                client.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build()) { r, list ->
                    if (r.responseCode == BillingClient.BillingResponseCode.OK) list.forEach(::finish)
                }
            }
            override fun onBillingServiceDisconnected() {}
        })
    }

    private fun query() {
        val products = IDS.map {
            QueryProductDetailsParams.Product.newBuilder().setProductId(it).setProductType(BillingClient.ProductType.INAPP).build()
        }
        client.queryProductDetailsAsync(QueryProductDetailsParams.newBuilder().setProductList(products).build()) { r, result ->
            val list = result.productDetailsList.sortedBy { it.oneTimePurchaseOfferDetails?.priceAmountMicros ?: 0 }
            _state.value = if (r.responseCode == BillingClient.BillingResponseCode.OK && list.isNotEmpty()) State.Ready(list) else State.Unavailable
        }
    }

    fun give(activity: Activity, option: ProductDetails) {
        val params = BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(option).build()
        client.launchBillingFlow(activity, BillingFlowParams.newBuilder().setProductDetailsParamsList(listOf(params)).build())
    }

    fun thanked() { _thanks.value = false }

    private fun finish(p: Purchase) {
        if (p.purchaseState != Purchase.PurchaseState.PURCHASED) return // pending: Play tells us again when paid
        client.consumeAsync(ConsumeParams.newBuilder().setPurchaseToken(p.purchaseToken).build()) { r, _ ->
            if (r.responseCode == BillingClient.BillingResponseCode.OK) _thanks.value = true
        }
    }

    companion object {
        /** Small, medium, large. Prices are set in Play Console. */
        val IDS = listOf("support_small", "support_medium", "support_large")
    }
}
