package app.plainscan.pro

import android.app.Activity
import android.content.Context
import androidx.core.content.edit
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClient.BillingResponseCode
import com.android.billingclient.api.BillingClient.ProductType
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.android.billingclient.api.acknowledgePurchase
import com.android.billingclient.api.queryProductDetails
import com.android.billingclient.api.queryPurchasesAsync
import kotlin.coroutines.resume
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * EscaneaYA Pro as a Google Play subscription: product [PRODUCT] with a weekly, a monthly
 * and a yearly base plan, each with a free trial for those who have never subscribed, set up in Play Console (docs/publicar-en-play.md). Google Play takes the payment
 * and talks to the network, not this app, which still has no internet permission: all it
 * learns is whether this phone's Google account has an active subscription.
 *
 * The last answer is remembered, so Pro keeps working offline; Google Play itself keeps the
 * subscription's state on the phone and drops it when it runs out.
 */
class PlayProStore(context: Context, private val scope: CoroutineScope) : ProStore {
  private val prefs = context.getSharedPreferences("pro", Context.MODE_PRIVATE)
  private val _state = MutableStateFlow(ProState(active = prefs.getBoolean(KEY_ACTIVE, false), renews = prefs.getBoolean(KEY_RENEWS, true)))
  override val state: StateFlow<ProState> = _state.asStateFlow()

  /** The product as last fetched: starting a purchase needs the original object. */
  @Volatile private var product: ProductDetails? = null
  @Volatile private var buying: CompletableDeferred<ProOutcome>? = null
  private val connecting = Mutex()

  private val onPurchases = PurchasesUpdatedListener { result, purchases ->
    scope.launch {
      val outcome =
        when (result.responseCode) {
          BillingResponseCode.OK -> apply(purchases.orEmpty(), complete = false)
          BillingResponseCode.USER_CANCELED -> ProOutcome.CANCELLED
          BillingResponseCode.ITEM_ALREADY_OWNED -> if (restore()) ProOutcome.ACTIVE else ProOutcome.FAILED
          else -> ProOutcome.FAILED
        }
      buying?.complete(outcome)
    }
  }

  private val client: BillingClient by lazy {
    BillingClient.newBuilder(context.applicationContext)
      .setListener(onPurchases)
      .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
      .enableAutoServiceReconnection()
      .build()
  }

  override fun refresh() {
    scope.launch { runCatching { restore() } }
  }

  override suspend fun restore(): Boolean {
    if (!connect()) return state.value.active
    val params = QueryPurchasesParams.newBuilder().setProductType(ProductType.SUBS).build()
    val found = client.queryPurchasesAsync(params)
    // Without a clear answer, whoever had Pro keeps it.
    if (found.billingResult.responseCode != BillingResponseCode.OK) return state.value.active
    apply(found.purchasesList, complete = true)
    return state.value.active
  }

  override fun loadPlans() {
    _state.update { if (it.plans is ProPlans.Ready) it else it.copy(plans = ProPlans.Loading) }
    scope.launch {
      val plans = runCatching { fetchPlans() }.getOrNull()
      _state.update { it.copy(plans = plans ?: it.plans as? ProPlans.Ready ?: ProPlans.Unavailable) }
    }
  }

  private suspend fun fetchPlans(): ProPlans.Ready? {
    if (!connect()) return null
    val wanted = QueryProductDetailsParams.Product.newBuilder().setProductId(PRODUCT).setProductType(ProductType.SUBS).build()
    val answer = client.queryProductDetails(QueryProductDetailsParams.newBuilder().setProductList(listOf(wanted)).build())
    if (answer.billingResult.responseCode != BillingResponseCode.OK) return null
    val details = answer.productDetailsList?.firstOrNull { it.productId == PRODUCT } ?: return null
    product = details
    val plans = details.subscriptionOfferDetails.orEmpty().mapNotNull(::plan)
    // Google Play only lists the offers this person can take, so a free trial is theirs to use.
    val best = plans.groupBy { it.period }.mapNotNull { (_, same) -> same.maxByOrNull { it.trialDays } }
    return ProPlans.Ready(best.sortedByDescending { it.period }).takeIf { best.isNotEmpty() }
  }

  private fun plan(offer: ProductDetails.SubscriptionOfferDetails): ProPlan? {
    val phases = offer.pricingPhases.pricingPhaseList
    // The last phase is the price it renews at; a free one before it is a trial.
    val regular = phases.lastOrNull() ?: return null
    val period =
      when (regular.billingPeriod) {
        "P1W",
        "P7D" -> ProPeriod.WEEK
        "P1M" -> ProPeriod.MONTH
        "P1Y",
        "P12M" -> ProPeriod.YEAR
        else -> return null
      }
    val trial = phases.first().takeIf { phases.size > 1 && it.priceAmountMicros == 0L }?.billingPeriod?.let(::periodDays) ?: 0
    // An introductory price that isn't free would need its own wording: leave it out.
    if (phases.size > 1 && trial == 0) return null
    return ProPlan(period, regular.formattedPrice, regular.priceAmountMicros, regular.priceCurrencyCode, trial, offer.offerToken)
  }

  override suspend fun buy(activity: Activity, plan: ProPlan): ProOutcome {
    val details = product ?: return ProOutcome.FAILED
    if (!connect()) return ProOutcome.FAILED
    val waiting = CompletableDeferred<ProOutcome>()
    buying = waiting
    val item = BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(details).setOfferToken(plan.token).build()
    val started =
      withContext(Dispatchers.Main) {
        client.launchBillingFlow(activity, BillingFlowParams.newBuilder().setProductDetailsParamsList(listOf(item)).build())
      }
    return when (started.responseCode) {
      BillingResponseCode.OK -> waiting.await()
      BillingResponseCode.ITEM_ALREADY_OWNED -> if (restore()) ProOutcome.ACTIVE else ProOutcome.FAILED
      BillingResponseCode.USER_CANCELED -> ProOutcome.CANCELLED
      else -> ProOutcome.FAILED
    }
  }

  /**
   * Takes in what Google Play says was bought. [complete] means the list is everything this
   * account has, so finding nothing in it turns Pro off.
   */
  private suspend fun apply(purchases: List<Purchase>, complete: Boolean): ProOutcome {
    val ours = purchases.filter { PRODUCT in it.products }
    val paid = ours.filter { it.purchaseState == Purchase.PurchaseState.PURCHASED && !it.isSuspended }
    val pending = ours.any { it.purchaseState == Purchase.PurchaseState.PENDING }
    if (paid.isNotEmpty() || complete) {
      val renews = paid.isEmpty() || paid.any { it.isAutoRenewing }
      prefs.edit {
        putBoolean(KEY_ACTIVE, paid.isNotEmpty())
        putBoolean(KEY_RENEWS, renews)
      }
      _state.update { it.copy(active = paid.isNotEmpty(), pending = pending && paid.isEmpty(), renews = renews) }
    } else if (pending) {
      _state.update { it.copy(pending = true) }
    }
    // Google Play refunds a subscription that isn't acknowledged within three days. If this
    // fails, the next refresh tries again.
    for (purchase in paid.filterNot { it.isAcknowledged }) {
      runCatching { client.acknowledgePurchase(AcknowledgePurchaseParams.newBuilder().setPurchaseToken(purchase.purchaseToken).build()) }
    }
    return when {
      paid.isNotEmpty() -> ProOutcome.ACTIVE
      pending -> ProOutcome.PENDING
      else -> ProOutcome.FAILED
    }
  }

  private suspend fun connect(): Boolean =
    connecting.withLock {
      if (client.isReady) return@withLock true
      suspendCancellableCoroutine { waiting ->
        client.startConnection(
          object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
              if (waiting.isActive) waiting.resume(result.responseCode == BillingResponseCode.OK)
            }

            override fun onBillingServiceDisconnected() {
              if (waiting.isActive) waiting.resume(false)
            }
          }
        )
      }
    }

  companion object {
    const val PRODUCT = "escaneaya_pro"
    private const val KEY_ACTIVE = "active"
    private const val KEY_RENEWS = "renews"

    /** Days in an ISO 8601 period such as "P7D", "P2W" or "P1M" (counted as 30 days a month). */
    internal fun periodDays(period: String): Int {
      val m = Regex("""P(?:(\d+)Y)?(?:(\d+)M)?(?:(\d+)W)?(?:(\d+)D)?""").matchEntire(period) ?: return 0
      val (y, mo, w, d) = m.destructured
      fun n(s: String) = s.toIntOrNull() ?: 0
      return n(y) * 365 + n(mo) * 30 + n(w) * 7 + n(d)
    }
  }
}
