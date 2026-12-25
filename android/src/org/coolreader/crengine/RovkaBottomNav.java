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

import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.coolreader.R;

/**
 * Rovka Reader: bottom navigation of the home screen and the browser -
 * Home, Library, Catalogs, Settings.
 */
public class RovkaBottomNav extends LinearLayout {

	public static final int HOME = 0;
	public static final int LIBRARY = 1;
	public static final int CATALOGS = 2;
	public static final int SETTINGS = 3;

	public interface Listener {
		void onTab(int tab);
	}

	private static final int[] ICONS = { R.drawable.rovka_ic_home, R.drawable.rovka_ic_books,
			R.drawable.rovka_ic_globe, R.drawable.rovka_ic_settings };
	private static final int[] LABELS = { R.string.nav_home, R.string.nav_library,
			R.string.nav_catalogs, R.string.nav_settings };

	private final RovkaUi ui;
	private final LinearLayout[] tabs = new LinearLayout[4];
	private final ImageView[] icons = new ImageView[4];
	private final TextView[] labels = new TextView[4];
	private int selected;

	public RovkaBottomNav(BaseActivity activity, int selectedTab, final Listener listener) {
		super(activity);
		ui = RovkaUi.of(activity);
		setOrientation(HORIZONTAL);
		setBackgroundColor(ui.nav);
		final int basePadding = ui.dp(8);
		setPadding(ui.dp(8), basePadding, ui.dp(8), basePadding);
		for (int i = 0; i < 4; i++) {
			final int tab = i;
			LinearLayout t = new LinearLayout(activity);
			t.setOrientation(VERTICAL);
			t.setGravity(Gravity.CENTER_HORIZONTAL);
			t.setClickable(true);
			t.setFocusable(true);
			t.setBackground(ui.clickable(android.graphics.Color.TRANSPARENT, 16));
			t.setPadding(0, ui.dp(2), 0, ui.dp(2));
			ImageView ic = new ImageView(activity);
			ic.setImageResource(ICONS[i]);
			ic.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
			ic.setPadding(0, ui.dp(5), 0, ui.dp(5));
			ic.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
			t.addView(ic, new LayoutParams(ui.dp(56), ui.dp(30)));
			TextView l = new TextView(activity);
			l.setText(LABELS[i]);
			l.setTextSize(12);
			l.setGravity(Gravity.CENTER);
			l.setSingleLine(true);
			// long labels ("Katalógusok") shrink instead of being cut with large system fonts
			androidx.core.widget.TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(l, 9, 12, 1,
					android.util.TypedValue.COMPLEX_UNIT_SP);
			LayoutParams llp = new LayoutParams(LayoutParams.MATCH_PARENT, ui.dp(18));
			llp.topMargin = ui.dp(4);
			t.addView(l, llp);
			t.setOnClickListener(v -> {
				if (listener != null)
					listener.onTab(tab);
			});
			addView(t, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
			tabs[i] = t;
			icons[i] = ic;
			labels[i] = l;
		}
		setSelectedTab(selectedTab);
		// keep the labels above the gesture / navigation bar on edge-to-edge screens
		androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(this, (v, insets) -> {
			int bottom = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars()).bottom;
			v.setPadding(v.getPaddingLeft(), basePadding, v.getPaddingRight(), basePadding + bottom);
			return insets;
		});
	}

	public void setSelectedTab(int tab) {
		selected = tab;
		for (int i = 0; i < 4; i++) {
			boolean sel = i == tab;
			icons[i].setColorFilter(sel ? ui.accent : ui.muted);
			icons[i].setBackground(sel ? ui.rounded(ui.accentSoft, 15) : null);
			labels[i].setTextColor(sel ? ui.ink : ui.muted);
			labels[i].setTypeface(android.graphics.Typeface.create(sel ? "sans-serif-medium" : "sans-serif",
					android.graphics.Typeface.NORMAL));
			tabs[i].setSelected(sel);
		}
	}

	public int getSelectedTab() {
		return selected;
	}
}
