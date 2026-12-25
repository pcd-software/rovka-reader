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

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.android.billingclient.api.ProductDetails;

import org.coolreader.CoolReader;
import org.coolreader.R;

/**
 * Rovka Reader: voluntary support screen - pick an amount, pay with Google Play, thank you.
 * Optional: nothing is unlocked by it.
 */
public class SupportDialog extends BaseDialog implements SupportBilling.Listener {

	private static final int[] TIER_NAMES = { R.string.support_tier1_name, R.string.support_tier2_name, R.string.support_tier3_name };
	private static final int[] TIER_SUBS = { R.string.support_tier1_sub, R.string.support_tier2_sub, R.string.support_tier3_sub };
	private static final int[] TIER_ICONS = { R.drawable.rovka_ic_coffee, R.drawable.rovka_ic_cake, R.drawable.rovka_ic_meal };

	private final CoolReader mActivity;
	private final RovkaUi ui;
	private final SupportBilling mBilling;
	private final FrameLayout mHost;
	private ProductDetails[] mProducts;
	private int mPicked = 1;
	private boolean mBusy;

	// choose screen views
	private final View[] mTierRows = new View[3];
	private final TextView[] mTierPrices = new TextView[3];
	private TextView mStatus;
	private TextView mBuyButton;

	public SupportDialog(CoolReader activity) {
		super(activity, null, false, true, activity.isNightMode(), false);
		mActivity = activity;
		ui = RovkaUi.of(activity);
		mHost = new FrameLayout(activity);
		mHost.setBackgroundColor(ui.bg);
		showChoose();
		setView(mHost);
		mBilling = new SupportBilling(activity, this);
		mBilling.connect();
	}

	@Override
	protected void onClose() {
		mBilling.end();
		super.onClose();
	}

	// ===================== choose =====================

	private void showChoose() {
		mHost.removeAllViews();
		LinearLayout root = box(mActivity, true);
		mHost.addView(root, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

		root.addView(header(mActivity, ui, R.drawable.rovka_ic_close, R.string.details_back,
				mActivity.getString(R.string.support_title), v -> dismiss()));

		ScrollView scroll = new ScrollView(mActivity);
		LinearLayout body = box(mActivity, true);
		body.setPadding(ui.dp(24), ui.dp(16), ui.dp(24), ui.dp(16));
		scroll.addView(body);
		root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

		TextView headline = text(mActivity, mActivity.getString(R.string.support_headline), 26, ui.ink, false);
		headline.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD));
		body.addView(headline);
		TextView intro = text(mActivity, mActivity.getString(R.string.support_body), 15, ui.muted, false);
		intro.setLineSpacing(0, 1.2f);
		intro.setPadding(0, ui.dp(10), 0, ui.dp(20));
		body.addView(intro);

		for (int i = 0; i < 3; i++) {
			final int index = i;
			LinearLayout row = box(mActivity, false);
			row.setGravity(Gravity.CENTER_VERTICAL);
			row.setMinimumHeight(ui.dp(68));
			row.setPadding(ui.dp(16), ui.dp(10), ui.dp(16), ui.dp(10));
			row.setClickable(true);
			row.setFocusable(true);
			row.setOnClickListener(v -> pick(index));

			row.addView(iconCircle(mActivity, ui, TIER_ICONS[i], 40, 20));
			LinearLayout titles = box(mActivity, true);
			titles.setPadding(ui.dp(14), 0, ui.dp(8), 0);
			titles.addView(text(mActivity, mActivity.getString(TIER_NAMES[i]), 16, ui.ink, true));
			titles.addView(text(mActivity, mActivity.getString(TIER_SUBS[i]), 13, ui.muted, false));
			row.addView(titles, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
			TextView price = text(mActivity, "", 16, ui.ink, true);
			row.addView(price);

			LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
			lp.bottomMargin = ui.dp(10);
			body.addView(row, lp);
			mTierRows[i] = row;
			mTierPrices[i] = price;
		}

		mStatus = text(mActivity, mActivity.getString(R.string.support_loading), 13, ui.muted, false);
		mStatus.setGravity(Gravity.CENTER_HORIZONTAL);
		mStatus.setPadding(0, ui.dp(8), 0, 0);
		body.addView(mStatus);

		TextView note = text(mActivity, mActivity.getString(R.string.support_note), 13, ui.muted, false);
		note.setGravity(Gravity.CENTER_HORIZONTAL);
		note.setLineSpacing(0, 1.15f);
		note.setPadding(ui.dp(24), ui.dp(8), ui.dp(24), ui.dp(12));
		root.addView(note);

		mBuyButton = pillButton(mActivity, ui, mActivity.getString(R.string.support_title), true);
		mBuyButton.setOnClickListener(v -> buy());
		LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(54));
		blp.leftMargin = blp.rightMargin = ui.dp(20);
		blp.bottomMargin = ui.dp(24);
		root.addView(mBuyButton, blp);

		updateChoose();
	}

	private void pick(int index) {
		mPicked = index;
		updateChoose();
	}

	private void updateChoose() {
		boolean loaded = mProducts != null;
		for (int i = 0; i < 3; i++) {
			if (mTierRows[i] == null)
				continue;
			ProductDetails pd = loaded ? mProducts[i] : null;
			boolean enabled = !loaded || pd != null;
			mTierRows[i].setEnabled(enabled);
			mTierRows[i].setAlpha(enabled ? 1f : 0.45f);
			mTierRows[i].setBackground(tierBackground(i == mPicked));
			mTierRows[i].setContentDescription(mActivity.getString(TIER_NAMES[i]) + " " + SupportBilling.priceOf(pd));
			mTierPrices[i].setText(SupportBilling.priceOf(pd));
		}
		ProductDetails chosen = loaded ? mProducts[mPicked] : null;
		String price = SupportBilling.priceOf(chosen);
		mBuyButton.setText(price.length() > 0
				? mActivity.getString(R.string.support_button, price)
				: mActivity.getString(R.string.support_title));
		boolean canBuy = chosen != null && !mBusy;
		mBuyButton.setEnabled(canBuy);
		mBuyButton.setAlpha(canBuy ? 1f : 0.5f);
	}

	private Drawable tierBackground(boolean selected) {
		GradientDrawable d = ui.rounded(ui.surface, 18);
		d.setStroke(ui.dp(2), selected ? ui.accent : Color.TRANSPARENT);
		return new RippleDrawable(ColorStateList.valueOf(ui.ripple), d, ui.rounded(Color.WHITE, 18));
	}

	private void buy() {
		if (mProducts == null || mProducts[mPicked] == null || mBusy)
			return;
		mBusy = true;
		updateChoose();
		mBilling.buy(mProducts[mPicked]);
	}

	private void setStatus(int resId) {
		if (mStatus != null) {
			mStatus.setText(resId);
			mStatus.setVisibility(View.VISIBLE);
		}
	}

	// ===================== SupportBilling.Listener =====================

	@Override
	public void onProducts(ProductDetails[] products) {
		mProducts = products;
		if (products[mPicked] == null) {
			for (int i = 0; i < products.length; i++)
				if (products[i] != null) { mPicked = i; break; }
		}
		if (mStatus != null)
			mStatus.setVisibility(View.GONE);
		updateChoose();
	}

	@Override
	public void onUnavailable() {
		mProducts = new ProductDetails[3];
		setStatus(R.string.support_unavailable);
		updateChoose();
	}

	@Override
	public void onPurchased() {
		mBusy = false;
		showThanks();
	}

	@Override
	public void onPending() {
		mBusy = false;
		setStatus(R.string.support_pending);
		updateChoose();
	}

	@Override
	public void onCancelled() {
		mBusy = false;
		updateChoose();
	}

	@Override
	public void onError() {
		mBusy = false;
		setStatus(R.string.support_error);
		updateChoose();
	}

	// ===================== thanks =====================

	private void showThanks() {
		mHost.removeAllViews();
		for (int i = 0; i < 3; i++) { mTierRows[i] = null; mTierPrices[i] = null; }
		mStatus = null;

		LinearLayout root = box(mActivity, true);
		root.setGravity(Gravity.CENTER_HORIZONTAL);
		root.setPadding(ui.dp(28), 0, ui.dp(28), ui.dp(24));
		mHost.addView(root, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

		root.addView(new View(mActivity), new LinearLayout.LayoutParams(1, 0, 1f));
		root.addView(iconCircle(mActivity, ui, R.drawable.rovka_ic_heart, 96, 44));
		TextView title = text(mActivity, mActivity.getString(R.string.support_thanks_title), 30, ui.ink, false);
		title.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD));
		title.setGravity(Gravity.CENTER_HORIZONTAL);
		title.setPadding(0, ui.dp(24), 0, 0);
		root.addView(title);
		TextView msg = text(mActivity, mActivity.getString(R.string.support_thanks_body), 15, ui.muted, false);
		msg.setGravity(Gravity.CENTER_HORIZONTAL);
		msg.setLineSpacing(0, 1.2f);
		msg.setPadding(0, ui.dp(10), 0, ui.dp(20));
		root.addView(msg);
		root.addView(supporterBadge(mActivity, ui));
		root.addView(new View(mActivity), new LinearLayout.LayoutParams(1, 0, 1f));

		TextView back = pillButton(mActivity, ui, mActivity.getString(R.string.support_back_reading), true);
		back.setOnClickListener(v -> dismiss());
		root.addView(back, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(54)));
		TextView again = text(mActivity, mActivity.getString(R.string.support_again), 15, ui.muted, false);
		again.setGravity(Gravity.CENTER);
		again.setClickable(true);
		again.setFocusable(true);
		again.setBackground(ui.clickable(Color.TRANSPARENT, 24));
		again.setOnClickListener(v -> {
			showChoose();
			if (mProducts != null)
				onProducts(mProducts);
		});
		LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(48));
		alp.topMargin = ui.dp(8);
		root.addView(again, alp);
	}

	// ===================== shared view helpers (also used by AboutDialog) =====================

	static TextView text(Context c, String s, int sp, int color, boolean medium) {
		TextView t = new TextView(c);
		t.setText(s);
		t.setTextSize(sp);
		t.setTextColor(color);
		if (medium)
			t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
		return t;
	}

	static LinearLayout box(Context c, boolean vertical) {
		LinearLayout l = new LinearLayout(c);
		l.setOrientation(vertical ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
		return l;
	}

	static TextView pillButton(Context c, RovkaUi ui, String label, boolean primary) {
		TextView b = text(c, label, 16, primary ? ui.onAccent : ui.ink, true);
		b.setGravity(Gravity.CENTER);
		b.setClickable(true);
		b.setFocusable(true);
		b.setPadding(ui.dp(20), 0, ui.dp(20), 0);
		b.setBackground(primary ? ui.clickable(ui.accent, 27) : ui.outlined(27));
		return b;
	}

	static LinearLayout header(Context c, RovkaUi ui, int icon, int iconDesc, String title, View.OnClickListener onIcon) {
		LinearLayout h = box(c, false);
		h.setGravity(Gravity.CENTER_VERTICAL);
		h.setPadding(ui.dp(4), ui.dp(8), ui.dp(16), ui.dp(4));
		ImageButton b = new ImageButton(c);
		b.setImageResource(icon);
		b.setColorFilter(ui.ink);
		b.setBackground(ui.clickable(Color.TRANSPARENT, 24));
		b.setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12));
		b.setScaleType(ImageView.ScaleType.FIT_CENTER);
		b.setContentDescription(c.getString(iconDesc));
		b.setOnClickListener(onIcon);
		h.addView(b, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
		TextView t = text(c, title, 18, ui.ink, true);
		t.setPadding(ui.dp(4), 0, 0, 0);
		h.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		return h;
	}

	static FrameLayout iconCircle(Context c, RovkaUi ui, int icon, int sizeDp, int iconDp) {
		FrameLayout f = new FrameLayout(c);
		GradientDrawable bg = new GradientDrawable();
		bg.setShape(GradientDrawable.OVAL);
		bg.setColor(ui.accentSoft);
		f.setBackground(bg);
		ImageView iv = new ImageView(c);
		iv.setImageResource(icon);
		iv.setColorFilter(ui.accent);
		f.addView(iv, new FrameLayout.LayoutParams(ui.dp(iconDp), ui.dp(iconDp), Gravity.CENTER));
		f.setLayoutParams(new LinearLayout.LayoutParams(ui.dp(sizeDp), ui.dp(sizeDp)));
		return f;
	}

	static LinearLayout supporterBadge(Context c, RovkaUi ui) {
		LinearLayout badge = box(c, false);
		badge.setGravity(Gravity.CENTER_VERTICAL);
		badge.setPadding(ui.dp(14), 0, ui.dp(14), 0);
		badge.setBackground(ui.rounded(ui.surface, 18));
		ImageView star = new ImageView(c);
		star.setImageResource(R.drawable.rovka_ic_star);
		star.setColorFilter(ui.accent);
		badge.addView(star, new LinearLayout.LayoutParams(ui.dp(16), ui.dp(16)));
		TextView t = text(c, c.getString(R.string.support_badge), 14, ui.ink, true);
		t.setPadding(ui.dp(8), 0, 0, 0);
		badge.addView(t);
		badge.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(36)));
		return badge;
	}
}
