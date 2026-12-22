package com.monirul.noor;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import com.android.billingclient.api.AcknowledgePurchaseParams;
import com.android.billingclient.api.BillingClient;
import com.android.billingclient.api.BillingClientStateListener;
import com.android.billingclient.api.BillingFlowParams;
import com.android.billingclient.api.BillingResult;
import com.android.billingclient.api.PendingPurchasesParams;
import com.android.billingclient.api.ProductDetails;
import com.android.billingclient.api.Purchase;
import com.android.billingclient.api.PurchasesUpdatedListener;
import com.android.billingclient.api.QueryProductDetailsParams;
import com.android.billingclient.api.QueryPurchasesParams;
import java.util.Collections;
import java.util.List;
import org.json.JSONObject;

/**
 * Ibadah 360 Premium through Google Play Billing.
 * Play Console: Monetize → Subscriptions → product id "premium" with one auto-renewing yearly base plan.
 * The price is set in Play Console; the app shows whatever Play reports, in the buyer's own currency.
 * Whether the person has Premium is kept on the phone so it also works offline; it is re-checked with Play every time the app opens.
 */
final class Billing implements PurchasesUpdatedListener {
  static final String PRODUCT = "premium";
  private final MainActivity a;
  private final BillingClient client;
  private ProductDetails details;
  private String lastErr = "";

  Billing(MainActivity a) {
    this.a = a;
    client = BillingClient.newBuilder(a)
        .setListener(this)
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .enableAutoServiceReconnection()
        .build();
    connect();
  }

  private static SharedPreferences p(Context c) { return c.getSharedPreferences("billing", Context.MODE_PRIVATE); }
  static boolean active(Context c) { return p(c).getBoolean("active", false); }

  private void connect() {
    if (client.isReady()) { refresh(); return; }
    client.startConnection(new BillingClientStateListener() {
      @Override public void onBillingSetupFinished(BillingResult r) {
        if (r.getResponseCode() == BillingClient.BillingResponseCode.OK) refresh();
        else { lastErr = "setup:" + r.getResponseCode(); tell(null); }
      }
      @Override public void onBillingServiceDisconnected() { /* auto reconnection is on; next call reconnects */ }
    });
  }

  /** ask Play what the person owns and what Premium costs, then tell the page */
  void refresh() {
    if (!client.isReady()) { connect(); return; }
    client.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.SUBS).build(),
        (r, list) -> { if (r.getResponseCode() == BillingClient.BillingResponseCode.OK) handle(list, true, false); });
    QueryProductDetailsParams q = QueryProductDetailsParams.newBuilder().setProductList(Collections.singletonList(
        QueryProductDetailsParams.Product.newBuilder().setProductId(PRODUCT).setProductType(BillingClient.ProductType.SUBS).build())).build();
    client.queryProductDetailsAsync(q, (r, res) -> {
      List<ProductDetails> l = res == null ? null : res.getProductDetailsList();
      if (r.getResponseCode() == BillingClient.BillingResponseCode.OK && l != null && !l.isEmpty()) details = l.get(0);
      else lastErr = "product:" + r.getResponseCode() + (l == null || l.isEmpty() ? ":none" : "");
      tell(null);
    });
  }

  private String price() {
    try {
      List<ProductDetails.SubscriptionOfferDetails> offers = details.getSubscriptionOfferDetails();
      List<ProductDetails.PricingPhase> ph = offers.get(0).getPricingPhases().getPricingPhaseList();
      return ph.get(ph.size() - 1).getFormattedPrice();
    } catch (Exception e) { return ""; }
  }

  /** opens Google Play's own payment sheet */
  void buy() {
    a.runOnUiThread(() -> {
      if (details == null) { lastErr = lastErr.isEmpty() ? "notready" : lastErr; tell("unavailable"); refresh(); return; }
      List<ProductDetails.SubscriptionOfferDetails> offers = details.getSubscriptionOfferDetails();
      if (offers == null || offers.isEmpty()) { tell("unavailable"); return; }
      BillingFlowParams f = BillingFlowParams.newBuilder().setProductDetailsParamsList(Collections.singletonList(
          BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(details).setOfferToken(offers.get(0).getOfferToken()).build())).build();
      BillingResult r = client.launchBillingFlow(a, f);
      if (r.getResponseCode() != BillingClient.BillingResponseCode.OK) { lastErr = "launch:" + r.getResponseCode(); tell("error"); }
    });
  }

  @Override public void onPurchasesUpdated(BillingResult r, List<Purchase> list) {
    int c = r.getResponseCode();
    if (c == BillingClient.BillingResponseCode.OK && list != null) handle(list, false, true);
    else if (c == BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED) refresh();
    else if (c == BillingClient.BillingResponseCode.USER_CANCELED) tell("cancel");
    else { lastErr = "buy:" + c; tell("error"); }
  }

  /** @param full the list is everything the person owns (so no Premium in it means Premium has ended) */
  private void handle(List<Purchase> list, boolean full, boolean fresh) {
    boolean on = false, pending = false;
    if (list != null) for (Purchase pu : list) {
      if (!pu.getProducts().contains(PRODUCT)) continue;
      if (pu.getPurchaseState() == Purchase.PurchaseState.PURCHASED) {
        on = true;
        if (!pu.isAcknowledged())   // Play refunds a purchase that is not acknowledged within 3 days
          client.acknowledgePurchase(AcknowledgePurchaseParams.newBuilder().setPurchaseToken(pu.getPurchaseToken()).build(), x -> {});
      } else if (pu.getPurchaseState() == Purchase.PurchaseState.PENDING) pending = true;
    }
    if (on || full) p(a).edit().putBoolean("active", on).apply();
    tell(on && fresh ? "bought" : pending ? "pending" : null);
  }

  String state() {
    JSONObject o = new JSONObject();
    try {
      o.put("active", active(a));
      o.put("ready", details != null);
      o.put("price", details == null ? "" : price());
      o.put("err", lastErr);
    } catch (Exception e) { /* */ }
    return o.toString();
  }

  /** hands the result to the page: window.nativePro({active, ready, price, err, ev}) */
  private void tell(String ev) {
    String js;
    try { JSONObject o = new JSONObject(state()); if (ev != null) o.put("ev", ev); js = o.toString(); }
    catch (Exception e) { return; }
    a.runOnUiThread(() -> a.js("window.nativePro&&window.nativePro(" + js + ")"));
  }

  void end() { try { client.endConnection(); } catch (Exception e) { /* */ } }
}
