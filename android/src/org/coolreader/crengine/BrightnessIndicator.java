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
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.View;
import android.widget.PopupWindow;

import org.coolreader.R;

/**
 * Rovka Reader: a slim brightness bar on the screen edge while the finger slides there; it stays one
 * second after the finger is lifted, then fades away.
 */
public class BrightnessIndicator {

	private static final long LINGER_MS = 1000;
	private static final long FADE_MS = 250;

	private final Context mContext;
	private PopupWindow mPopup;
	private Bar mBar;
	private final Runnable mHide = this::fadeOut;

	public BrightnessIndicator(Context c) {
		mContext = c;
	}

	/** Shows (or updates) the bar. left: on the left edge, else on the right. percent: 0..100. */
	public void show(View anchor, boolean left, int percent) {
		if (anchor == null || anchor.getWindowToken() == null)
			return;
		anchor.removeCallbacks(mHide);
		float d = mContext.getResources().getDisplayMetrics().density;
		if (mPopup == null) {
			mBar = new Bar(mContext, d);
			mPopup = new PopupWindow(mBar, (int) (44 * d), (int) (Math.min(420 * d, anchor.getHeight() * 0.55f)), false);
			mPopup.setTouchable(false);
			mPopup.setClippingEnabled(true);
		}
		mBar.setPercent(percent);
		mBar.animate().cancel();
		mBar.setAlpha(1f);
		if (!mPopup.isShowing()) {
			int[] loc = new int[2];
			anchor.getLocationInWindow(loc);
			int x = left ? loc[0] + (int) (14 * d) : loc[0] + anchor.getWidth() - (int) (58 * d);
			int y = loc[1] + (anchor.getHeight() - mPopup.getHeight()) / 2;
			try {
				mPopup.showAtLocation(anchor, Gravity.NO_GRAVITY, x, y);
			} catch (Exception ignored) {
				// the window went away meanwhile
			}
		}
		mAnchor = anchor;
	}

	private View mAnchor;

	/** The finger is lifted: the bar stays a second, then fades. */
	public void hideLater() {
		if (mAnchor != null) {
			mAnchor.removeCallbacks(mHide);
			mAnchor.postDelayed(mHide, LINGER_MS);
		}
	}

	private void fadeOut() {
		if (mBar == null || mPopup == null || !mPopup.isShowing())
			return;
		mBar.animate().alpha(0f).setDuration(FADE_MS).withEndAction(this::dismiss).start();
	}

	public void dismiss() {
		if (mAnchor != null)
			mAnchor.removeCallbacks(mHide);
		if (mPopup != null && mPopup.isShowing()) {
			try {
				mPopup.dismiss();
			} catch (Exception ignored) {
			}
		}
	}

	/** The bar itself: a dark pill, sun icon, fill, percent. */
	private static class Bar extends View {
		private final float d;
		private final Paint mBg = new Paint(Paint.ANTI_ALIAS_FLAG);
		private final Paint mTrack = new Paint(Paint.ANTI_ALIAS_FLAG);
		private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
		private final Paint mText = new Paint(Paint.ANTI_ALIAS_FLAG);
		private final Drawable mSun;
		private final RectF r = new RectF();
		private int mPercent;

		Bar(Context c, float density) {
			super(c);
			d = density;
			mBg.setColor(0xB81C1B19);
			mTrack.setColor(0x40FFFFFF);
			mFill.setColor(Color.WHITE);
			mText.setColor(Color.WHITE);
			mText.setTextSize(12 * d);
			mText.setFakeBoldText(true);
			mText.setTextAlign(Paint.Align.CENTER);
			mSun = c.getResources().getDrawable(R.drawable.rovka_ic_sun, null).mutate();
			mSun.setTint(Color.WHITE);
			setContentDescription(c.getString(R.string.tapzones_brightness));
		}

		void setPercent(int p) {
			mPercent = Math.max(0, Math.min(100, p));
			invalidate();
		}

		@Override
		protected void onDraw(Canvas canvas) {
			float w = getWidth(), h = getHeight();
			r.set(0, 0, w, h);
			canvas.drawRoundRect(r, w / 2, w / 2, mBg);
			int icon = (int) (20 * d);
			int left = (int) ((w - icon) / 2), top = (int) (12 * d);
			mSun.setBounds(left, top, left + icon, top + icon);
			mSun.draw(canvas);
			float trackTop = top + icon + 10 * d;
			float textH = 12 * d;
			float trackBottom = h - 12 * d - textH - 10 * d;
			float tw = 8 * d, tl = (w - tw) / 2;
			r.set(tl, trackTop, tl + tw, trackBottom);
			canvas.drawRoundRect(r, tw / 2, tw / 2, mTrack);
			float fillTop = trackBottom - (trackBottom - trackTop) * mPercent / 100f;
			r.set(tl, fillTop, tl + tw, trackBottom);
			canvas.drawRoundRect(r, tw / 2, tw / 2, mFill);
			canvas.drawText(mPercent + "%", w / 2, h - 12 * d, mText);
		}
	}
}
