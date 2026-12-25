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
import android.graphics.drawable.ClipDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.widget.ProgressBar;

/**
 * Rovka Reader: colors and small drawable helpers of the new look (home screen, book details).
 * Light: warm paper; dark: warm graphite.
 */
public class RovkaUi {

	public final int bg, surface, ink, muted, track, line, accent, onAccent, accentSoft, ripple, nav;

	// Rovka Reader: app colors of the light theme (the dark theme has one look): paper, rose, sage, lavender
	public static final String[] PALETTES = { "paper", "rose", "sage", "lavender" };
	//                                    bg          muted       track       line        nav         accent
	private static final int[][] LIGHT = {
			{ 0xFFF4F1EC, 0xFF5F5A53, 0xFFE4DFD7, 0xFFD6D0C6, 0xFFFBF9F6, 0xFF1F6B63 },
			{ 0xFFF8DCE3, 0xFF6E4C56, 0xFFF0C6D1, 0xFFE6B1BF, 0xFFFDEEF2, 0xFFB4325A },
			{ 0xFFECEFE6, 0xFF5A6152, 0xFFDCE2D3, 0xFFCAD2BF, 0xFFF6F8F2, 0xFF4E6A3A },
			{ 0xFFEFEBF4, 0xFF5F5869, 0xFFE0DAEA, 0xFFD0C8DD, 0xFFF8F6FB, 0xFF6A4C8C } };
	private static volatile int sPalette = 0;

	/** The app color (Settings.PROP_APP_UI_PALETTE); false when it did not change. */
	public static boolean setPalette(String id) {
		int p = 0;
		for (int i = 0; i < PALETTES.length; i++)
			if (PALETTES[i].equals(id))
				p = i;
		if (p == sPalette)
			return false;
		sPalette = p;
		return true;
	}

	public static int paletteIndex() {
		return sPalette;
	}

	/** Background and accent of an app color, for the picker's swatches. */
	public static int paletteBg(int i) {
		return LIGHT[i][0];
	}

	public static int paletteAccent(int i) {
		return LIGHT[i][5];
	}
	private final float density;
	private final boolean mDark;

	private RovkaUi(Context ctx, boolean dark) {
		density = ctx.getResources().getDisplayMetrics().density;
		mDark = dark;
		if (dark) {
			bg = 0xFF24211E; surface = 0xFF302C28; ink = 0xFFF0EBE4; muted = 0xFFB8B0A6;
			track = 0xFF48433D; line = 0xFF524C45; accent = 0xFF8DD3C9; onAccent = 0xFF0F1F1D;
			accentSoft = 0x338DD3C9; ripple = 0x33FFFFFF; nav = 0xFF2A2623;
		} else {
			int[] p = LIGHT[sPalette];
			bg = p[0]; surface = 0xFFFFFFFF; ink = 0xFF1C1B19; muted = p[1];
			track = p[2]; line = p[3]; accent = p[5]; onAccent = 0xFFFFFFFF;
			accentSoft = 0x1F000000 | (p[5] & 0xFFFFFF); ripple = 0x22000000; nav = p[4];
		}
	}

	public static boolean isDarkTheme(BaseActivity activity) {
		InterfaceTheme t = activity.getCurrentTheme();
		String c = t != null ? t.getCode() : "";
		return "DARK".equals(c) || "BLACK".equals(c) || "GRAY1".equals(c) || "HICONTRAST2".equals(c);
	}

	public static RovkaUi of(BaseActivity activity) {
		return new RovkaUi(activity, isDarkTheme(activity));
	}

	/** Light or dark explicitly (e.g. following the reader's night mode). */
	public static RovkaUi of(Context ctx, boolean dark) {
		return new RovkaUi(ctx, dark);
	}

	public boolean isDark() {
		return mDark;
	}

	public int dp(int v) {
		return Math.round(v * density);
	}

	public GradientDrawable rounded(int color, int radiusDp) {
		GradientDrawable d = new GradientDrawable();
		d.setShape(GradientDrawable.RECTANGLE);
		d.setCornerRadius(dp(radiusDp));
		d.setColor(color);
		return d;
	}

	/** Rounded background with touch ripple. */
	public Drawable clickable(int color, int radiusDp) {
		return new RippleDrawable(ColorStateList.valueOf(ripple), rounded(color, radiusDp), rounded(Color.WHITE, radiusDp));
	}

	/** Transparent rounded button with a thin outline. */
	public Drawable outlined(int radiusDp) {
		GradientDrawable d = rounded(Color.TRANSPARENT, radiusDp);
		d.setStroke(dp(1) + dp(1) / 2, line);
		return new RippleDrawable(ColorStateList.valueOf(ripple), d, rounded(Color.WHITE, radiusDp));
	}

	public void styleProgress(ProgressBar pb, int heightDp) {
		int r = Math.max(1, heightDp / 2);
		Drawable progress = new ClipDrawable(rounded(accent, r), Gravity.START, ClipDrawable.HORIZONTAL);
		LayerDrawable ld = new LayerDrawable(new Drawable[] { rounded(track, r), progress });
		ld.setId(0, android.R.id.background);
		ld.setId(1, android.R.id.progress);
		pb.setProgressDrawable(ld);
		pb.setIndeterminate(false);
	}
}
