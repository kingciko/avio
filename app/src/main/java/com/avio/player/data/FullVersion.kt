package com.avio.player.data

import android.app.Activity
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.android.billingclient.api.acknowledgePurchase
import com.android.billingclient.api.queryProductDetails
import com.android.billingclient.api.queryPurchasesAsync
import com.avio.player.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Store edition: 7 days free, then the full version as a one-time Google Play purchase.
 *
 * The trial start is kept in its own small preferences file that Android backs up with the
 * user's Google account (see res/xml backup rules), so reinstalling does not restart it.
 * A confirmed purchase is cached, so the app also opens offline.
 */
object FullVersion {
    const val TRIAL_DAYS = 7
    private const val DAY = 24L * 3600_000
    /** Only this file is backed up (backup rules); it holds nothing secret. */
    private const val PREFS = "rlim_trial"

    val enabled: Boolean get() = BuildConfig.PLAY_BILLING
    private val productId: String get() = BuildConfig.FULL_VERSION_PRODUCT

    var purchased by mutableStateOf(false)
        private set
    var trialStart by mutableStateOf(0L)
        private set
    /** Localised price from Google Play ("2,99 €"), null until known. */
    var price by mutableStateOf<String?>(null)
        private set
    var busy by mutableStateOf(false)
        private set
    /** Last problem to show (no Play Store, purchase failed …). */
    var message by mutableStateOf<String?>(null)

    private var client: BillingClient? = null
    private var details: ProductDetails? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    fun daysLeft(now: Long = System.currentTimeMillis()): Int {
        if (trialStart <= 0) return TRIAL_DAYS
        val left = trialStart + TRIAL_DAYS * DAY - now
        return if (left <= 0) 0 else ((left + DAY - 1) / DAY).toInt()
    }

    val inTrial: Boolean get() = !purchased && daysLeft() > 0
    /** The app is locked: trial over and not bought. */
    val locked: Boolean get() = enabled && !purchased && daysLeft() <= 0

    fun load(context: Context) {
        if (!enabled) { purchased = true; return }
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val installed = runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).firstInstallTime
        }.getOrDefault(System.currentTimeMillis())
        // The earliest known start wins (backed-up value, else the install time).
        var start = p.getLong("trial_start", 0L)
        if (start <= 0L || start > System.currentTimeMillis()) start = installed
        start = minOf(start, installed)
        p.edit().putLong("trial_start", start).apply()
        trialStart = start
        purchased = p.getBoolean("purchased", false)
        connect(context.applicationContext)
    }

    private fun connect(context: Context) {
        if (client?.isReady == true) { scope.launch { refresh(context) }; return }
        val c = BillingClient.newBuilder(context)
            .setListener { result, purchases -> onPurchases(context, result, purchases) }
            .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
            .build()
        client = c
        c.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                if (result.responseCode == BillingClient.BillingResponseCode.OK) scope.launch { refresh(context) }
                else AppLog.w("Billing", "Google Play nicht verfügbar: ${result.responseCode} ${result.debugMessage}")
            }
            override fun onBillingServiceDisconnected() { /* reconnects on the next action */ }
        })
    }

    /** Price and existing purchases (also restores a purchase on a new device). */
    suspend fun refresh(context: Context) {
        val c = client ?: return
        if (!c.isReady) return
        runCatching {
            val product = QueryProductDetailsParams.Product.newBuilder()
                .setProductId(productId).setProductType(BillingClient.ProductType.INAPP).build()
            val result = c.queryProductDetails(QueryProductDetailsParams.newBuilder().setProductList(listOf(product)).build())
            details = result.productDetailsList?.firstOrNull()
            price = details?.oneTimePurchaseOfferDetails?.formattedPrice
        }.onFailure { AppLog.w("Billing", "Preis nicht abrufbar", it) }
        runCatching {
            val owned = c.queryPurchasesAsync(
                QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build()
            )
            handle(context, owned.purchasesList)
        }.onFailure { AppLog.w("Billing", "Käufe nicht abrufbar", it) }
    }

    /** Opens the Google Play purchase sheet. */
    fun buy(activity: Activity) {
        message = null
        val c = client
        val d = details
        if (c == null || !c.isReady || d == null) {
            message = "Google Play ist gerade nicht erreichbar. Bitte später noch einmal versuchen."
            connect(activity.applicationContext)
            return
        }
        busy = true
        val params = BillingFlowParams.newBuilder().setProductDetailsParamsList(
            listOf(BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(d).build())
        ).build()
        val result = c.launchBillingFlow(activity, params)
        if (result.responseCode != BillingClient.BillingResponseCode.OK) {
            busy = false
            message = "Kauf konnte nicht gestartet werden (${result.responseCode})."
        }
    }

    /** "Kauf wiederherstellen": asks Google Play again for this account's purchases. */
    fun restore(context: Context) {
        message = null
        if (client?.isReady != true) { connect(context.applicationContext); return }
        scope.launch {
            busy = true
            refresh(context)
            busy = false
            if (!purchased) message = "Für dieses Google-Konto wurde kein Kauf gefunden."
        }
    }

    private fun onPurchases(context: Context, result: BillingResult, purchases: List<Purchase>?) {
        busy = false
        when (result.responseCode) {
            BillingClient.BillingResponseCode.OK -> scope.launch { handle(context, purchases.orEmpty()) }
            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> scope.launch { refresh(context) }
            BillingClient.BillingResponseCode.USER_CANCELED -> Unit
            else -> message = "Kauf fehlgeschlagen (${result.responseCode})."
        }
    }

    private suspend fun handle(context: Context, purchases: List<Purchase>) {
        val mine = purchases.filter { productId in it.products }
        val done = mine.firstOrNull { it.purchaseState == Purchase.PurchaseState.PURCHASED }
        if (done != null) {
            if (!done.isAcknowledged) {
                // Unacknowledged purchases are refunded by Google after three days.
                runCatching {
                    client?.acknowledgePurchase(AcknowledgePurchaseParams.newBuilder().setPurchaseToken(done.purchaseToken).build())
                }.onFailure { AppLog.w("Billing", "Bestätigung fehlgeschlagen", it) }
            }
            setPurchased(context, true)
        } else if (mine.any { it.purchaseState == Purchase.PurchaseState.PENDING }) {
            message = "Zahlung wird noch bearbeitet. Die Vollversion wird freigeschaltet, sobald Google Play sie bestätigt."
        } else if (client?.isReady == true && purchases.isEmpty()) {
            // Refunded or never bought on this account.
            setPurchased(context, false)
        }
    }

    private fun setPurchased(context: Context, value: Boolean) {
        purchased = value
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("purchased", value).apply()
        if (value) AppLog.i("Billing", "Vollversion aktiv")
    }
}
