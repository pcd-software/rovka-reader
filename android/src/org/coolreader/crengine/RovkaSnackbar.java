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
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;

import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import org.coolreader.R;

/** Rovka Reader: a short message at the bottom with an optional action (e.g. "Read: ... · Undo"). */
public class RovkaSnackbar {

	private static PopupWindow sCurrent;

	public static void show(BaseActivity a, String text, String actionLabel, Runnable action) {
		try {
			if (a == null || a.isFinishing())
				return;
			View anchor = a.getWindow().getDecorView();
			if (anchor.getWindowToken() == null)
				return;
			dismiss();
			RovkaUi ui = RovkaUi.of(a);
			LinearLayout bar = new LinearLayout(a);
			bar.setGravity(Gravity.CENTER_VERTICAL);
			bar.setMinimumHeight(ui.dp(52));
			bar.setPadding(ui.dp(16), ui.dp(6), ui.dp(8), ui.dp(6));
			bar.setBackground(ui.rounded(0xFF2A2623, 14));
			bar.setElevation(ui.dp(8));
			ImageView check = new ImageView(a);
			check.setImageResource(R.drawable.rovka_ic_check);
			check.setColorFilter(0xFF8DD3C9);
			bar.addView(check, new LinearLayout.LayoutParams(ui.dp(18), ui.dp(18)));
			TextView t = new TextView(a);
			t.setText(text);
			t.setTextSize(14);
			t.setTextColor(0xFFF0EBE4);
			t.setMaxLines(2);
			t.setPadding(ui.dp(10), 0, ui.dp(8), 0);
			bar.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
			final PopupWindow w = new PopupWindow(a);
			if (actionLabel != null && action != null) {
				TextView act = new TextView(a);
				act.setText(actionLabel);
				act.setTextSize(14);
				act.setTextColor(0xFF8DD3C9);
				act.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
				act.setGravity(Gravity.CENTER);
				act.setPadding(ui.dp(12), 0, ui.dp(12), 0);
				act.setBackground(ui.clickable(Color.TRANSPARENT, 20));
				act.setOnClickListener(v -> {
					w.dismiss();
					action.run();
				});
				bar.addView(act, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(40)));
			}
			int navBottom = 0;
			WindowInsetsCompat insets = ViewCompat.getRootWindowInsets(anchor);
			if (insets != null)
				navBottom = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom;
			FrameLayout holder = new FrameLayout(a);
			holder.setPadding(ui.dp(16), 0, ui.dp(16), ui.dp(24) + navBottom);
			holder.addView(bar);
			w.setContentView(holder);
			w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
			w.setWidth(ViewGroup.LayoutParams.MATCH_PARENT);
			w.setHeight(ViewGroup.LayoutParams.WRAP_CONTENT);
			w.setFocusable(false);
			w.setOutsideTouchable(false);
			w.setAnimationStyle(android.R.style.Animation_Toast);
			w.showAtLocation(anchor, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL, 0, 0);
			sCurrent = w;
			new Handler(Looper.getMainLooper()).postDelayed(() -> {
				if (sCurrent == w)
					dismiss();
			}, 6000);
		} catch (Exception e) {
			L.e("snackbar", e);
		}
	}

	public static void dismiss() {
		if (sCurrent != null) {
			try {
				sCurrent.dismiss();
			} catch (Exception ignored) {
			}
			sCurrent = null;
		}
	}
}
