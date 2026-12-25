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

import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.text.TextUtils;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import static org.coolreader.crengine.SupportDialog.box;
import static org.coolreader.crengine.SupportDialog.text;

/**
 * Rovka Reader: the progress window while a book opens or the library is read, in the app's look
 * (card, title, what is happening, a thin bar with the percent) - in place of the old ProgressDialog.
 * Same calls as before: setMax, setProgress, setMessage, setTitle, show, dismiss.
 */
public class RovkaProgressDialog extends Dialog {

	private final RovkaUi ui;
	private final TextView mTitle, mMessage, mPercent;
	private final ProgressBar mBar;
	private int mMax = 100;

	public RovkaProgressDialog(BaseActivity a) {
		super(a);
		requestWindowFeature(Window.FEATURE_NO_TITLE);
		ui = RovkaUi.of(a);

		LinearLayout card = box(a, true);
		card.setPadding(ui.dp(22), ui.dp(22), ui.dp(22), ui.dp(20));
		card.setBackground(ui.rounded(ui.surface, 24));

		mTitle = text(a, "", 17, ui.ink, true);
		card.addView(mTitle);
		mMessage = text(a, "", 14, ui.muted, false);
		mMessage.setMaxLines(2);
		mMessage.setEllipsize(TextUtils.TruncateAt.MIDDLE);
		mMessage.setPadding(0, ui.dp(4), 0, 0);
		card.addView(mMessage);

		LinearLayout row = box(a, false);
		row.setGravity(android.view.Gravity.CENTER_VERTICAL);
		mBar = new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
		ui.styleProgress(mBar, 6);
		mBar.setMax(mMax);
		row.addView(mBar, new LinearLayout.LayoutParams(0, ui.dp(6), 1f));
		mPercent = text(a, "", 13, ui.muted, true);
		mPercent.setMinWidth(ui.dp(44));
		mPercent.setGravity(android.view.Gravity.END);
		row.addView(mPercent);
		LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
		rlp.topMargin = ui.dp(16);
		card.addView(row, rlp);

		setContentView(card);
		Window w = getWindow();
		if (w != null) {
			w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
			int width = Math.min(a.getResources().getDisplayMetrics().widthPixels - ui.dp(56), ui.dp(400));
			w.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
			w.setDimAmount(0.25f);
		}
	}

	@Override
	public void setTitle(CharSequence title) {
		mTitle.setText(title);
	}

	public void setMessage(CharSequence message) {
		mMessage.setText(message);
		mMessage.setVisibility(message == null || message.length() == 0 ? android.view.View.GONE : android.view.View.VISIBLE);
	}

	public void setMax(int max) {
		mMax = Math.max(1, max);
		mBar.setMax(mMax);
	}

	public void setProgress(int value) {
		mBar.setProgress(value);
		int pct = Math.max(0, Math.min(100, Math.round(value * 100f / mMax)));
		mPercent.setText(pct + "%");
	}
}
