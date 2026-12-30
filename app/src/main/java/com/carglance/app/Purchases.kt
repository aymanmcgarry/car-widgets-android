package com.carglance.app

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClient.BillingResponseCode
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams

/** One way to pay for Plus, with the full price as Google Play shows it. */
data class Plan(val isYearly: Boolean, val price: String, val offer: String)

/** Plus, paid by the month or by the year. Google Play handles the money, the app only asks how the plan stands. */
class Purchases(context: Context, private val changed: (Boolean) -> Unit) {
    var plans by mutableStateOf(emptyList<Plan>()); internal set
    var isYearlyChosen by mutableStateOf(true)
    var couldNotLoad by mutableStateOf(false); private set
    var isBusy by mutableStateOf(false); private set
    var message by mutableStateOf<String?>(null)
    /** Null without a plan. False once it is canceled and only runs until the paid time is over. */
    var renews by mutableStateOf<Boolean?>(null); internal set
    /** The plan that is running now, to change it in Google Play. */
    val chosen get() = plans.firstOrNull { it.isYearly == isYearlyChosen } ?: plans.firstOrNull()

    private val main = Handler(Looper.getMainLooper())
    private var product: ProductDetails? = null
    private val client = BillingClient.newBuilder(context.applicationContext)
        .setListener { result, purchases -> main.post { bought(result, purchases.orEmpty()) } }
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .enableAutoServiceReconnection().build()

    private fun connected(work: (Boolean) -> Unit) {
        if (client.isReady) return work(true)
        client.startConnection(object : BillingClientStateListener {
            private var isDone = false
            override fun onBillingSetupFinished(result: BillingResult) { main.post { if (!isDone) { isDone = true; work(result.responseCode == BillingResponseCode.OK) } } }
            override fun onBillingServiceDisconnected() {}
        })
    }

    /** Asks how the plan stands. Without an answer nothing changes, so Plus never turns off because the phone is offline. */
    fun refresh(done: (Boolean) -> Unit = {}) = connected { isReady ->
        if (!isReady) return@connected done(false)
        client.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.SUBS).build()) { result, purchases ->
            main.post {
                val isAnswer = result.responseCode == BillingResponseCode.OK
                if (isAnswer) follow(purchases)
                done(isAnswer)
            }
        }
    }

    /** Google Play only lists plans that count: also during the extra days after a card failed, not after a refund or the end. */
    private fun follow(purchases: List<Purchase>) {
        val paid = purchases.filter { PLUS in it.products && it.purchaseState == Purchase.PurchaseState.PURCHASED }
        // Google gives the money back after three days if the app does not confirm.
        for (purchase in paid) if (!purchase.isAcknowledged) client.acknowledgePurchase(AcknowledgePurchaseParams.newBuilder().setPurchaseToken(purchase.purchaseToken).build()) {}
        renews = if (paid.isEmpty()) null else paid.any { it.isAutoRenewing }
        changed(paid.isNotEmpty())
    }

    fun load() {
        if (plans.isNotEmpty()) return
        couldNotLoad = false
        connected { isReady ->
            if (!isReady) { couldNotLoad = true; return@connected }
            val question = QueryProductDetailsParams.newBuilder().setProductList(listOf(QueryProductDetailsParams.Product.newBuilder().setProductId(PLUS).setProductType(BillingClient.ProductType.SUBS).build())).build()
            client.queryProductDetailsAsync(question) { _, answer -> main.post {
                product = answer.productDetailsList.firstOrNull()
                plans = product?.subscriptionOfferDetails.orEmpty().filter { it.offerId == null }.mapNotNull { offer ->
                    val price = offer.pricingPhases.pricingPhaseList.lastOrNull() ?: return@mapNotNull null
                    Plan(price.billingPeriod == "P1Y", price.formattedPrice, offer.offerToken)
                }.sortedBy { it.isYearly }
                couldNotLoad = plans.isEmpty()
            } }
        }
    }

    fun buy(activity: Activity) {
        val product = product ?: return; val plan = chosen ?: return
        // Two quick taps must not pay twice.
        if (isBusy) return
        isBusy = true
        val item = BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(product).setOfferToken(plan.offer).build()
        val result = client.launchBillingFlow(activity, BillingFlowParams.newBuilder().setProductDetailsParamsList(listOf(item)).build())
        if (result.responseCode != BillingResponseCode.OK) bought(result, emptyList())
    }

    private fun bought(result: BillingResult, purchases: List<Purchase>) {
        isBusy = false
        when (result.responseCode) {
            BillingResponseCode.OK ->
                if (purchases.any { it.purchaseState == Purchase.PurchaseState.PENDING }) message = t("This purchase is waiting for approval. Plus turns on by itself once it is approved.")
                else follow(purchases)
            BillingResponseCode.USER_CANCELED -> {}
            BillingResponseCode.ITEM_ALREADY_OWNED -> refresh()
            else -> message = t("The purchase did not go through. Please try again.")
        }
    }

    fun restore(hasPlus: () -> Boolean) {
        if (isBusy) return
        isBusy = true
        refresh { isAnswer ->
            isBusy = false
            message = if (!isAnswer) t("Google Play could not be reached. Please try again.") else if (hasPlus()) t("Plus is on.") else t("No active plan was found for this Google account.")
        }
    }

    fun close() = client.endConnection()

    companion object {
        const val PLUS = "plus"
        const val MANAGE = "https://play.google.com/store/account/subscriptions?sku=$PLUS&package=com.carglance.app"
    }
}
