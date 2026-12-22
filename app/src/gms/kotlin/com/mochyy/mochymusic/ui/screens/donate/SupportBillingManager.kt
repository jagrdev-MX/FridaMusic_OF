package com.mochyy.mochymusic.ui.screens.donate

import android.app.Activity
import android.content.Context
import android.util.Base64
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.ConsumeParams
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.mochyy.mochymusic.BuildConfig
import com.mochyy.mochymusic.R
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONObject

internal class SupportBillingManager(context: Context) : SupportBilling, PurchasesUpdatedListener {
    override val available = BuildConfig.FRIDA_DISTRIBUTION != "github"
    private data class Selection(val details: ProductDetails, val offerToken: String?, val price: String)

    private val app = context.applicationContext
    private val journal = app.getSharedPreferences("frida_support_consumed_tokens", Context.MODE_PRIVATE)
    private val mutableState = MutableStateFlow(SupportBillingState())
    override val state = mutableState.asStateFlow()
    private val selections = mutableMapOf<String, Selection>()
    private val consuming = mutableSetOf<String>()
    private var connecting = false
    private var activeProduct: String? = null
    private var generation = 0
    private val enabled = available
    private val configured = BuildConfig.FRIDA_PLAY_BILLING_PUBLIC_KEY.isNotBlank()
    private val client by lazy {
        BillingClient.newBuilder(app)
            .setListener(this)
            .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
            .enableAutoServiceReconnection()
            .build()
    }

    override fun start() {
        if (!enabled) return
        if (client.isReady) {
            queryProducts()
            queryPurchases()
        } else connect()
    }

    override fun onResume() {
        if (!enabled) return
        if (client.isReady) queryPurchases() else connect()
    }

    override fun refresh() {
        mutableState.update { it.copy(loading = true, message = null) }
        start()
    }

    private fun connect() {
        if (connecting || client.isReady) return
        connecting = true
        client.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                connecting = false
                if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                    queryProducts()
                    queryPurchases()
                } else unavailable(app.getString(R.string.frida_support_service_error))
            }

            override fun onBillingServiceDisconnected() {
                connecting = false
                unavailable(app.getString(R.string.frida_support_disconnect))
            }
        })
    }

    private fun unavailable(message: String) {
        mutableState.update { it.copy(loading = false, canPurchase = false, message = message) }
    }

    private fun queryProducts() {
        if (!client.isReady) return
        val current = ++generation
        val products = supportProductIds.map {
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(it).setProductType(BillingClient.ProductType.INAPP).build()
        }
        client.queryProductDetailsAsync(
            QueryProductDetailsParams.newBuilder().setProductList(products).build(),
        ) { result, response ->
            if (current != generation) return@queryProductDetailsAsync
            if (result.responseCode != BillingClient.BillingResponseCode.OK) {
                unavailable(app.getString(R.string.frida_support_catalog_error))
                return@queryProductDetailsAsync
            }
            selections.clear()
            response.productDetailsList.forEach { detail ->
                if (detail.productId !in supportProductIds) return@forEach
                // Multiple eligible offers require an explicit business choice; never show one price and launch another.
                val offer = detail.oneTimePurchaseOfferDetails
                    ?: detail.oneTimePurchaseOfferDetailsList.orEmpty().singleOrNull()
                if (offer != null) selections[detail.productId] =
                    Selection(detail, offer.offerToken, offer.formattedPrice)
            }
            mutableState.update {
                it.copy(
                    loading = false,
                    offers = supportProductIds.mapNotNull { id ->
                        selections[id]?.let { selection -> SupportOffer(id, selection.price) }
                    },
                    canPurchase = configured,
                    message = when {
                        !configured -> app.getString(R.string.frida_support_verify_setup)
                        selections.size < supportProductIds.size -> app.getString(R.string.frida_support_partial)
                        else -> null
                    },
                )
            }
        }
    }

    override fun buy(activity: Activity, id: String) {
        if (!enabled || !configured || id !in supportProductIds || activeProduct != null) return
        if (activity.isFinishing || activity.isDestroyed ||
            (activity as? LifecycleOwner)?.lifecycle?.currentState?.isAtLeast(Lifecycle.State.RESUMED) == false
        ) return
        if (!client.isReady) {
            unavailable(app.getString(R.string.frida_support_disconnect))
            connect()
            return
        }
        activeProduct = id
        mutableState.update { it.copy(purchase = SupportPurchaseStatus.Processing(id)) }
        // Refresh ProductDetails immediately before launching to avoid stale offers.
        val product = QueryProductDetailsParams.Product.newBuilder()
            .setProductId(id).setProductType(BillingClient.ProductType.INAPP).build()
        client.queryProductDetailsAsync(
            QueryProductDetailsParams.newBuilder().setProductList(listOf(product)).build(),
        ) { result, response ->
            if (activeProduct != id) return@queryProductDetailsAsync
            val detail = response.productDetailsList.singleOrNull { it.productId == id }
            val offer = detail?.oneTimePurchaseOfferDetails
                ?: detail?.oneTimePurchaseOfferDetailsList.orEmpty().singleOrNull()
            if (result.responseCode != BillingClient.BillingResponseCode.OK || detail == null || offer == null ||
                activity.isFinishing || activity.isDestroyed ||
                (activity as? LifecycleOwner)?.lifecycle?.currentState?.isAtLeast(Lifecycle.State.RESUMED) == false
            ) {
                activeProduct = null
                purchaseMessage(app.getString(R.string.frida_support_offer_error))
                return@queryProductDetailsAsync
            }
            val params = BillingFlowParams.newBuilder().setProductDetailsParamsList(
                listOf(BillingFlowParams.ProductDetailsParams.newBuilder()
                    .setProductDetails(detail)
                    .apply { offer.offerToken?.takeIf(String::isNotBlank)?.let(::setOfferToken) }
                    .build()),
            ).build()
            val launched = client.launchBillingFlow(activity, params)
            if (launched.responseCode != BillingClient.BillingResponseCode.OK) handleResult(launched)
        }
    }

    override fun onPurchasesUpdated(result: BillingResult, purchases: List<Purchase>?) {
        if (result.responseCode == BillingClient.BillingResponseCode.OK) {
            if (purchases.isNullOrEmpty()) {
                activeProduct = null
                purchaseMessage(app.getString(R.string.frida_support_empty_purchase))
            } else purchases.forEach(::process)
        } else handleResult(result)
    }

    private fun handleResult(result: BillingResult) {
        activeProduct = null
        when (result.responseCode) {
            BillingClient.BillingResponseCode.USER_CANCELED -> mutableState.update {
                it.copy(purchase = SupportPurchaseStatus.Idle)
            }
            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> {
                purchaseMessage(app.getString(R.string.frida_support_owned))
                queryPurchases()
            }
            else -> {
                purchaseMessage(app.getString(R.string.frida_support_purchase_error))
                if (!client.isReady) connect()
            }
        }
    }

    private fun queryPurchases() {
        if (!client.isReady) return
        client.queryPurchasesAsync(
            QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build(),
        ) { result, purchases ->
            if (result.responseCode == BillingClient.BillingResponseCode.OK) purchases.forEach(::process)
            else if (!client.isReady) connect()
        }
    }

    private fun process(purchase: Purchase) {
        val id = purchase.products.singleOrNull()?.takeIf { it in supportProductIds } ?: return
        when (purchase.purchaseState) {
            Purchase.PurchaseState.PENDING -> {
                activeProduct = null
                mutableState.update { it.copy(purchase = SupportPurchaseStatus.Pending(id)) }
            }
            Purchase.PurchaseState.PURCHASED -> {
                val token = purchase.purchaseToken
                if (journal.contains(token) || !consuming.add(token)) return
                if (!verify(purchase, id)) {
                    consuming.remove(token)
                    activeProduct = null
                    purchaseMessage(app.getString(R.string.frida_support_verify_error))
                    return
                }
                // A durable verification marker allows a crash before consumption to be retried.
                if (!journal.edit().putBoolean("verified:$token", true).commit()) {
                    consuming.remove(token)
                    activeProduct = null
                    purchaseMessage(app.getString(R.string.frida_support_verify_error))
                    return
                }
                mutableState.update { it.copy(purchase = SupportPurchaseStatus.Processing(id)) }
                client.consumeAsync(ConsumeParams.newBuilder().setPurchaseToken(token).build()) { result, returnedToken ->
                    consuming.remove(token)
                    activeProduct = null
                    if (result.responseCode == BillingClient.BillingResponseCode.OK && returnedToken == token) {
                        // Disk journal suppresses duplicate callbacks across Activity/process recreation.
                        if (journal.edit().putBoolean(token, true).remove("verified:$token").commit()) {
                            mutableState.update { it.copy(purchase = SupportPurchaseStatus.Complete(id)) }
                        } else purchaseMessage(app.getString(R.string.frida_support_consume_error))
                    } else purchaseMessage(app.getString(R.string.frida_support_consume_error))
                }
            }
        }
    }

    private fun verify(purchase: Purchase, id: String): Boolean = runCatching {
        if (!configured || purchase.purchaseToken.isBlank()) return@runCatching false
        val payload = JSONObject(purchase.originalJson)
        if (payload.optString("packageName") != BuildConfig.APPLICATION_ID ||
            payload.optString("productId") != id ||
            payload.optString("purchaseToken") != purchase.purchaseToken ||
            payload.optInt("purchaseState", -1) != 0
        ) return@runCatching false
        val key = KeyFactory.getInstance("RSA").generatePublic(
            X509EncodedKeySpec(Base64.decode(BuildConfig.FRIDA_PLAY_BILLING_PUBLIC_KEY, Base64.DEFAULT)),
        )
        Signature.getInstance("SHA1withRSA").apply {
            initVerify(key)
            update(purchase.originalJson.toByteArray(Charsets.UTF_8))
        }.verify(Base64.decode(purchase.signature, Base64.DEFAULT))
    }.getOrDefault(false)

    private fun purchaseMessage(message: String) {
        mutableState.update { it.copy(purchase = SupportPurchaseStatus.Message(message)) }
    }
}
