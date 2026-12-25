/*
 * Rovka Reader
 * Copyright (C) 2026 pcd
 *
 * This program is free software: you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation, either version 2
 * of the License, or (at your option) any later version.
 */

package org.coolreader.crengine;

import android.os.Handler;
import android.os.Looper;

import com.android.billingclient.api.AcknowledgePurchaseParams;
import com.android.billingclient.api.BillingClient;
import com.android.billingclient.api.BillingClientStateListener;
import com.android.billingclient.api.BillingFlowParams;
import com.android.billingclient.api.BillingResult;
import com.android.billingclient.api.ConsumeParams;
import com.android.billingclient.api.PendingPurchasesParams;
import com.android.billingclient.api.ProductDetails;
import com.android.billingclient.api.Purchase;
import com.android.billingclient.api.PurchasesUpdatedListener;
import com.android.billingclient.api.QueryProductDetailsParams;
import com.android.billingclient.api.QueryPurchasesParams;

import org.coolreader.CoolReader;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Rovka Reader: voluntary support through Google Play one-time products; nothing gets unlocked.
 * A purchase is only acknowledged (kept on the Google account), so the "Supporter" badge comes
 * back after a reinstall or on a new phone (Play Billing 8+ cannot list consumed purchases).
 * The kept purchase of a product is consumed just before the same product is bought again,
 * so somebody can support more than once.
 * All the Play Billing code is in this class (an F-Droid build can replace it with a stub).
 */
public class SupportBilling implements PurchasesUpdatedListener {

	/** Product ids, as they must be created in Play Console (Monetize, One-time products). */
	public static final String[] PRODUCT_IDS = { "rovka_support_1", "rovka_support_3", "rovka_support_5" };

	public interface Listener {
		/** Products in PRODUCT_IDS order; an entry is null when Play did not return it. */
		void onProducts(ProductDetails[] products);
		/** No Google Play, no connection, or the products are not set up. */
		void onUnavailable();
		void onPurchased();
		void onPending();
		void onCancelled();
		void onError();
	}

	private static final Logger log = L.create("support");

	private final CoolReader mActivity;
	private final Handler mGui = new Handler(Looper.getMainLooper());
	private Listener mListener;
	private BillingClient mClient;
	private boolean mEnded;
	/** the product being bought (for "already owned") */
	private String mBuyingId;
	/** restore: called (GUI thread) when the badge came back from Play */
	private Runnable mOnRestored;

	public SupportBilling(CoolReader activity, Listener listener) {
		mActivity = activity;
		mListener = listener;
	}

	/** Connects to Play, then loads the products and finishes earlier (pending) purchases. */
	public void connect() {
		connect(true);
	}

	private void connect(final boolean loadProducts) {
		try {
			mClient = BillingClient.newBuilder(mActivity)
					.setListener(this)
					.enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
					.enableAutoServiceReconnection()
					.build();
			mClient.startConnection(new BillingClientStateListener() {
				@Override
				public void onBillingSetupFinished(BillingResult result) {
					if (mEnded)
						return;
					if (result.getResponseCode() != BillingClient.BillingResponseCode.OK) {
						log.w("billing setup: " + result.getResponseCode() + " " + result.getDebugMessage());
						gui(() -> { if (mListener != null) mListener.onUnavailable(); });
						if (!loadProducts)
							end();
						return;
					}
					log.i("support: Google Play billing connected");
					syncOwned(!loadProducts);
					if (loadProducts)
						queryProducts();
				}

				@Override
				public void onBillingServiceDisconnected() {
					// enableAutoServiceReconnection() reconnects on the next call
				}
			});
		} catch (Exception e) {
			log.e("billing connect", e);
			gui(() -> { if (mListener != null) mListener.onUnavailable(); });
		}
	}

	private void queryProducts() {
		List<QueryProductDetailsParams.Product> list = new ArrayList<>();
		for (String id : PRODUCT_IDS)
			list.add(QueryProductDetailsParams.Product.newBuilder()
					.setProductId(id)
					.setProductType(BillingClient.ProductType.INAPP)
					.build());
		QueryProductDetailsParams params = QueryProductDetailsParams.newBuilder().setProductList(list).build();
		mClient.queryProductDetailsAsync(params, (result, details) -> {
			final ProductDetails[] out = new ProductDetails[PRODUCT_IDS.length];
			boolean any = false;
			if (result.getResponseCode() == BillingClient.BillingResponseCode.OK && details != null) {
				StringBuilder ids = new StringBuilder();
				for (ProductDetails pd : details.getProductDetailsList())
					ids.append(' ').append(pd.getProductId()).append(pd.getOneTimePurchaseOfferDetails() != null ? "" : "(no price)");
				log.i("support: Play returned " + details.getProductDetailsList().size() + " of " + PRODUCT_IDS.length
						+ " products:" + ids);
				for (com.android.billingclient.api.UnfetchedProduct u : details.getUnfetchedProductList())
					log.w("support: not fetched " + u.getProductId() + " status=" + u.getStatusCode());
				for (ProductDetails pd : details.getProductDetailsList()) {
					for (int i = 0; i < PRODUCT_IDS.length; i++) {
						if (PRODUCT_IDS[i].equals(pd.getProductId())) {
							out[i] = pd;
							any = true;
						}
					}
				}
			} else {
				log.w("product details: " + result.getResponseCode() + " " + result.getDebugMessage());
			}
			final boolean found = any;
			gui(() -> {
				if (mListener == null)
					return;
				if (found)
					mListener.onProducts(out);
				else
					mListener.onUnavailable();
			});
		});
	}

	/** Formatted price of a product in the user's currency, or "" when unknown. */
	public static String priceOf(ProductDetails pd) {
		if (pd == null)
			return "";
		ProductDetails.OneTimePurchaseOfferDetails offer = pd.getOneTimePurchaseOfferDetails();
		return offer != null ? offer.getFormattedPrice() : "";
	}

	/** Opens the Google Play purchase sheet (the kept earlier purchase of the same product is consumed first). */
	public void buy(final ProductDetails pd) {
		if (mClient == null || pd == null) {
			if (mListener != null) mListener.onError();
			return;
		}
		mBuyingId = pd.getProductId();
		mClient.queryPurchasesAsync(
				QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build(),
				(result, purchases) -> {
					Purchase old = null;
					if (result.getResponseCode() == BillingClient.BillingResponseCode.OK && purchases != null)
						for (Purchase p : purchases)
							if (p.getPurchaseState() == Purchase.PurchaseState.PURCHASED && p.getProducts().contains(pd.getProductId()))
								old = p;
					if (old == null) {
						gui(() -> launch(pd));
						return;
					}
					log.i("support: the earlier " + pd.getProductId() + " is consumed before buying it again");
					mClient.consumeAsync(ConsumeParams.newBuilder().setPurchaseToken(old.getPurchaseToken()).build(),
							(r, token) -> {
								if (r.getResponseCode() != BillingClient.BillingResponseCode.OK)
									log.w("consume before buy: " + r.getResponseCode() + " " + r.getDebugMessage());
								gui(() -> launch(pd));
							});
				});
	}

	private void launch(ProductDetails pd) {
		if (mEnded || mClient == null)
			return;
		BillingFlowParams params = BillingFlowParams.newBuilder()
				.setProductDetailsParamsList(Collections.singletonList(
						BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(pd).build()))
				.build();
		BillingResult r = mClient.launchBillingFlow(mActivity, params);
		if (r.getResponseCode() != BillingClient.BillingResponseCode.OK) {
			log.w("launch billing flow: " + r.getResponseCode() + " " + r.getDebugMessage());
			if (mListener != null) mListener.onError();
		}
	}

	@Override
	public void onPurchasesUpdated(BillingResult result, List<Purchase> purchases) {
		int code = result.getResponseCode();
		if (code == BillingClient.BillingResponseCode.OK && purchases != null) {
			for (Purchase p : purchases)
				handlePurchase(p);
		} else if (code == BillingClient.BillingResponseCode.USER_CANCELED) {
			gui(() -> { if (mListener != null) mListener.onCancelled(); });
		} else if (code == BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED) {
			// the kept purchase could not be consumed before: consume it, then it can be bought again
			consumeOwned(mBuyingId);
			gui(() -> { if (mListener != null) mListener.onError(); });
		} else {
			log.w("purchase: " + code + " " + result.getDebugMessage());
			gui(() -> { if (mListener != null) mListener.onError(); });
		}
	}

	/**
	 * The supports kept on the Google account: any of them -> the badge (it comes back after a
	 * reinstall); the not yet acknowledged ones (e.g. paid later in a shop) are acknowledged.
	 */
	private void syncOwned(final boolean endWhenDone) {
		mClient.queryPurchasesAsync(
				QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build(),
				(result, purchases) -> {
					if (result.getResponseCode() != BillingClient.BillingResponseCode.OK) {
						log.w("query purchases: " + result.getResponseCode() + " " + result.getDebugMessage());
						if (endWhenDone)
							end();
						return;
					}
					boolean pending = false;
					final List<Purchase> owned = new ArrayList<>();
					final List<Purchase> toAck = new ArrayList<>();
					if (purchases != null) {
						for (Purchase p : purchases) {
							if (p.getPurchaseState() == Purchase.PurchaseState.PENDING) {
								pending = true;
							} else if (p.getPurchaseState() == Purchase.PurchaseState.PURCHASED) {
								owned.add(p);
								if (!p.isAcknowledged())
									toAck.add(p);
							}
						}
					}
					final boolean stillPending = pending;
					final boolean any = !owned.isEmpty();
					log.i("support: " + owned.size() + " kept purchase(s), " + toAck.size() + " to acknowledge, pending=" + pending);
					gui(() -> {
						mActivity.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).edit().putBoolean(RESTORE_CHECKED, true).apply();
						if (!stillPending)
							mActivity.setSetting(Settings.PROP_APP_SUPPORT_PENDING, "0", false);
						if (any && !isSupporter(mActivity)) {
							log.i("support: the supporter badge is restored from Google Play");
							mActivity.setSetting(Settings.PROP_APP_SUPPORTER, "1", false);
							if (mOnRestored != null)
								mOnRestored.run();
						}
					});
					if (toAck.isEmpty()) {
						if (endWhenDone)
							end();
						return;
					}
					final AtomicInteger left = new AtomicInteger(toAck.size());
					for (Purchase p : toAck)
						acknowledge(p, false, () -> {
							if (left.decrementAndGet() == 0 && endWhenDone)
								end();
						});
				});
	}

	/** "Already owned" while buying: the kept purchase of that product is consumed (the next try works). */
	private void consumeOwned(final String productId) {
		if (productId == null)
			return;
		mClient.queryPurchasesAsync(
				QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build(),
				(result, purchases) -> {
					if (result.getResponseCode() != BillingClient.BillingResponseCode.OK || purchases == null)
						return;
					for (Purchase p : purchases)
						if (p.getPurchaseState() == Purchase.PurchaseState.PURCHASED && p.getProducts().contains(productId))
							mClient.consumeAsync(ConsumeParams.newBuilder().setPurchaseToken(p.getPurchaseToken()).build(),
									(r, token) -> log.i("support: consumed the kept " + productId + ": " + r.getResponseCode()));
				});
	}

	private static boolean isSupporter(CoolReader a) {
		try {
			return a.settings().getBool(Settings.PROP_APP_SUPPORTER, false);
		} catch (Exception e) {
			return false;
		}
	}

	private void handlePurchase(final Purchase p) {
		int state = p.getPurchaseState();
		if (state == Purchase.PurchaseState.PENDING) {
			gui(() -> {
				mActivity.setSetting(Settings.PROP_APP_SUPPORT_PENDING, "1", false);
				if (mListener != null) mListener.onPending();
			});
		} else if (state == Purchase.PurchaseState.PURCHASED) {
			acknowledge(p, true, null);
		}
	}

	/** Acknowledges a purchase (kept on the account; without it Google refunds it after three days). */
	private void acknowledge(final Purchase p, final boolean notify, final Runnable done) {
		if (p.isAcknowledged()) {
			gui(() -> {
				mActivity.setSetting(Settings.PROP_APP_SUPPORTER, "1", false);
				mActivity.setSetting(Settings.PROP_APP_SUPPORT_PENDING, "0", false);
				if (notify && mListener != null)
					mListener.onPurchased();
			});
			if (done != null)
				done.run();
			return;
		}
		AcknowledgePurchaseParams params = AcknowledgePurchaseParams.newBuilder().setPurchaseToken(p.getPurchaseToken()).build();
		mClient.acknowledgePurchase(params, result -> {
			final boolean ok = result.getResponseCode() == BillingClient.BillingResponseCode.OK;
			if (!ok)
				log.w("acknowledge: " + result.getResponseCode() + " " + result.getDebugMessage());
			gui(() -> {
				if (ok) {
					mActivity.setSetting(Settings.PROP_APP_SUPPORTER, "1", false);
					mActivity.setSetting(Settings.PROP_APP_SUPPORT_PENDING, "0", false);
				}
				if (notify && mListener != null) {
					if (ok) mListener.onPurchased();
					else mListener.onError();
				}
			});
			if (done != null)
				done.run();
		});
	}

	/** Closes the connection; no more callbacks. */
	public void end() {
		mEnded = true;
		mListener = null;
		gui(() -> {
			try {
				if (mClient != null)
					mClient.endConnection();
			} catch (Exception e) {
				log.e("billing end", e);
			}
		});
	}

	private static final String PREFS = "rovka_support";
	private static final String RESTORE_CHECKED = "restore_checked";

	/**
	 * Called at start: when a support was pending (e.g. paid in a shop with cash) it is acknowledged
	 * when it went through (or Google refunds it after three days); and once after installing, a
	 * support kept on the Google account brings the "Supporter" badge back.
	 */
	public static void finishPendingIfNeeded(CoolReader activity) {
		boolean pending, checked;
		try {
			pending = activity.settings().getBool(Settings.PROP_APP_SUPPORT_PENDING, false);
			checked = activity.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).getBoolean(RESTORE_CHECKED, false);
		} catch (Exception e) {
			return;
		}
		if (pending || (!checked && !isSupporter(activity)))
			new SupportBilling(activity, null).connect(false);
	}

	/** The About screen of a non-supporter: asks Play, onRestored runs (GUI) when the badge came back. */
	public static void restore(CoolReader activity, Runnable onRestored) {
		if (isSupporter(activity))
			return;
		SupportBilling b = new SupportBilling(activity, null);
		b.mOnRestored = onRestored;
		b.connect(false);
	}

	private void gui(Runnable r) {
		mGui.post(r);
	}
}
