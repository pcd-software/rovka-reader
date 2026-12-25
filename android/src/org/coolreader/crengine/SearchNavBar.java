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

import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;

import org.coolreader.R;

import static org.coolreader.crengine.SupportDialog.box;
import static org.coolreader.crengine.SupportDialog.text;

/**
 * Rovka Reader: a floating pill at the bottom of the page after a search -
 * previous hit, the searched text (tap: change the search), next hit, close.
 * Replaces the old green arrows and red X.
 */
public class SearchNavBar {

	private static SearchNavBar sCurrent;

	private final BaseActivity mActivity;
	private final ReaderView mReader;
	private final String mPattern;
	private final boolean mCaseInsensitive;
	private PopupWindow mWindow;
	private boolean mReopening;

	public static void show(BaseActivity activity, ReaderView reader, String pattern, boolean caseInsensitive) {
		if (sCurrent != null)
			sCurrent.dismissQuietly();
		sCurrent = new SearchNavBar(activity, reader, pattern, caseInsensitive);
	}

	private SearchNavBar(BaseActivity activity, ReaderView reader, String pattern, boolean caseInsensitive) {
		mActivity = activity;
		mReader = reader;
		mPattern = pattern;
		mCaseInsensitive = caseInsensitive;
		RovkaUi ui = RovkaUi.of(activity, reader.isNightMode());
		int chip = reader.isNightMode() ? 0xFF3A3632 : 0xFFF1EDE6;

		LinearLayout pill = box(activity, false);
		pill.setGravity(Gravity.CENTER_VERTICAL);
		pill.setPadding(ui.dp(6), ui.dp(4), ui.dp(6), ui.dp(4));
		pill.setBackground(ui.rounded(ui.surface, 26));
		pill.setElevation(ui.dp(6));

		pill.addView(arrow(ui, R.drawable.rovka_rm_chev_left, R.string.search_prev_hit, ui.ink, v -> mReader.findNext(mPattern, true, mCaseInsensitive)),
				new LinearLayout.LayoutParams(ui.dp(44), ui.dp(44)));

		LinearLayout query = box(activity, false);
		query.setGravity(Gravity.CENTER_VERTICAL);
		query.setPadding(ui.dp(12), 0, ui.dp(14), 0);
		query.setBackground(ui.clickable(chip, 20));
		query.setClickable(true);
		query.setFocusable(true);
		query.setContentDescription(activity.getString(R.string.search_change));
		ImageView glass = new ImageView(activity);
		glass.setImageResource(R.drawable.rovka_rm_search);
		glass.setColorFilter(ui.muted);
		LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(ui.dp(16), ui.dp(16));
		glp.rightMargin = ui.dp(8);
		query.addView(glass, glp);
		TextView q = text(activity, pattern, 14, ui.ink, true);
		q.setSingleLine(true);
		q.setEllipsize(TextUtils.TruncateAt.END);
		q.setMaxWidth(activity.getResources().getDisplayMetrics().widthPixels / 2 - ui.dp(40));
		query.addView(q);
		query.setOnClickListener(v -> {
			mReopening = true;
			mWindow.dismiss();
			SearchScreen.show(mActivity, mReader, mPattern);
		});
		pill.addView(query, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(40)));

		pill.addView(arrow(ui, R.drawable.rovka_rm_chev_right, R.string.search_next_hit, ui.ink, v -> mReader.findNext(mPattern, false, mCaseInsensitive)),
				new LinearLayout.LayoutParams(ui.dp(44), ui.dp(44)));
		View div = new View(activity);
		div.setBackgroundColor(ui.line);
		LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(Math.max(1, ui.dp(1)), ui.dp(24));
		dlp.leftMargin = ui.dp(2);
		dlp.rightMargin = ui.dp(2);
		pill.addView(div, dlp);
		pill.addView(arrow(ui, R.drawable.rovka_rm_close, R.string.search_close, ui.muted, v -> mWindow.dismiss()),
				new LinearLayout.LayoutParams(ui.dp(44), ui.dp(44)));

		// room for the shadow around the pill
		LinearLayout frame = box(activity, false);
		frame.setPadding(ui.dp(10), ui.dp(10), ui.dp(10), ui.dp(10));
		frame.addView(pill);

		frame.setFocusable(true);
		frame.setFocusableInTouchMode(true);
		frame.setOnKeyListener((v, keyCode, event) -> {
			boolean up = event.getAction() == KeyEvent.ACTION_UP;
			switch (keyCode) {
				case KeyEvent.KEYCODE_BACK:
					if (up)
						mWindow.dismiss();
					return true;
				case KeyEvent.KEYCODE_DPAD_LEFT:
				case KeyEvent.KEYCODE_DPAD_UP:
					if (up)
						mReader.findNext(mPattern, true, mCaseInsensitive);
					return true;
				case KeyEvent.KEYCODE_DPAD_RIGHT:
				case KeyEvent.KEYCODE_DPAD_DOWN:
					if (up)
						mReader.findNext(mPattern, false, mCaseInsensitive);
					return true;
			}
			return false;
		});

		mWindow = new PopupWindow(frame, ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, true);
		mWindow.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
		mWindow.setOutsideTouchable(true);
		mWindow.setTouchInterceptor((v, event) -> {
			if (event.getAction() == MotionEvent.ACTION_OUTSIDE) {
				mWindow.dismiss();
				return true;
			}
			return false;
		});
		mWindow.setOnDismissListener(() -> {
			if (sCurrent == this)
				sCurrent = null;
			if (!mReopening)
				mReader.clearSelection();
		});
		View anchor = reader.getSurface();
		mWindow.showAtLocation(anchor, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL, 0, ui.dp(18));
		frame.requestFocus();
	}

	private ImageButton arrow(RovkaUi ui, int res, int desc, int color, View.OnClickListener l) {
		ImageButton b = new ImageButton(mActivity);
		b.setImageResource(res);
		b.setColorFilter(color);
		b.setBackground(ui.clickable(Color.TRANSPARENT, 22));
		b.setScaleType(ImageView.ScaleType.FIT_CENTER);
		b.setPadding(ui.dp(11), ui.dp(11), ui.dp(11), ui.dp(11));
		b.setContentDescription(mActivity.getString(desc));
		b.setOnClickListener(l);
		return b;
	}

	private void dismissQuietly() {
		mReopening = true;
		if (mWindow.isShowing())
			mWindow.dismiss();
	}
}
