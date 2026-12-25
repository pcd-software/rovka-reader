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
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.coolreader.CoolReader;
import org.coolreader.R;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.coolreader.crengine.SupportDialog.box;
import static org.coolreader.crengine.SupportDialog.text;

/**
 * Rovka Reader: a see-through layer over the page that shows what a tap does where - drawn from the
 * tap zones as they are set (not a fixed picture). Comes by itself on the first 3 book openings unless
 * turned off; can always be opened from the reader menu.
 */
public class TapZoneHelp {

	private static final String PREFS = "rovka_tapzones";
	private static final int AUTO_TIMES = 3;

	private static SharedPreferences prefs(Context c) {
		return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
	}

	/** After a book is opened: shows the layer if it has not come up 3 times yet and is not turned off. */
	public static void maybeShowAfterOpen(CoolReader a, ReaderView rv) {
		SharedPreferences p = prefs(a);
		if (p.getBoolean("off", false) || p.getInt("shown", 0) >= AUTO_TIMES)
			return;
		BackgroundThread.instance().postGUI(() -> {
			if (a.isFinishing() || !rv.isBookLoaded())
				return;
			p.edit().putInt("shown", p.getInt("shown", 0) + 1).apply();
			new TapZoneHelp(a, rv, false).open();
		}, 500);
	}

	/** From the reader menu. */
	public static void show(CoolReader a, ReaderView rv) {
		new TapZoneHelp(a, rv, true).open();
	}

	private final CoolReader mActivity;
	private final ReaderView mReader;
	private final boolean mManual;
	private final boolean mDark;

	private TapZoneHelp(CoolReader a, ReaderView rv, boolean manual) {
		mActivity = a;
		mReader = rv;
		mManual = manual;
		mDark = a.isNightMode();
	}

	// ===================== what each zone does =====================

	private static class Zone {
		ReaderAction tap;
		ReaderAction secondary;
		int group;
		boolean showLabel;
	}

	private String actionLabel(ReaderAction a) {
		if (a == ReaderAction.READER_MENU)
			return mActivity.getString(R.string.tapzones_menu);
		try {
			return mActivity.getString(a.nameId);
		} catch (Exception e) {
			return a.id;
		}
	}

	private static String lowerFirst(String s) {
		if (s == null || s.length() == 0)
			return s;
		return Character.toLowerCase(s.charAt(0)) + s.substring(1);
	}

	private int groupColor(ReaderAction a, int index) {
		int alpha = mDark ? 0x66 : 0x33;
		int base;
		if (a == ReaderAction.PAGE_DOWN)
			base = 0x1F6B63;
		else if (a == ReaderAction.PAGE_UP)
			base = 0x2F5A8A;
		else if (a == ReaderAction.READER_MENU)
			base = 0xC98A5E;
		else {
			int[] others = { 0x7A5C99, 0x8A7A3A, 0x4F7F4F, 0x996060 };
			base = others[index % others.length];
		}
		if (mDark && (a == ReaderAction.PAGE_DOWN || a == ReaderAction.PAGE_UP))
			base = a == ReaderAction.PAGE_DOWN ? 0x3E9A8F : 0x5B86B8;
		return (alpha << 24) | base;
	}

	private static int chipColor(ReaderAction a) {
		if (a == ReaderAction.PAGE_DOWN)
			return 0xFF1F6B63;
		if (a == ReaderAction.PAGE_UP)
			return 0xFF2F5A8A;
		if (a == ReaderAction.READER_MENU)
			return 0xFFB0703F;
		return 0xFF6B6259;
	}

	private Zone[] readZones() {
		Zone[] zones = new Zone[9];
		Map<String, List<Integer>> groups = new LinkedHashMap<>();
		int secondaryType = mReader.getSecondaryTapActionType();
		for (int i = 0; i < 9; i++) {
			Zone z = new Zone();
			z.tap = mReader.findTapZoneAction(i + 1, ReaderView.TAP_ACTION_TYPE_SHORT);
			z.secondary = mReader.findTapZoneAction(i + 1, secondaryType);
			zones[i] = z;
			String key = z.tap != null ? z.tap.id : "NONE";
			List<Integer> list = groups.get(key);
			if (list == null) {
				list = new ArrayList<>();
				groups.put(key, list);
			}
			list.add(i);
		}
		int g = 0;
		for (List<Integer> cells : groups.values()) {
			// the name goes into one cell of the group: the middle row if it has one there
			int labelCell = cells.get(0);
			for (int c : cells) {
				if (c / 3 == 1) {
					labelCell = c;
					break;
				}
			}
			for (int c : cells) {
				zones[c].group = g;
				zones[c].showLabel = c == labelCell && zones[c].tap != null && zones[c].tap != ReaderAction.NONE;
			}
			g++;
		}
		return zones;
	}

	// ===================== the layer =====================

	private void open() {
		RovkaUi ui = RovkaUi.of(mActivity);
		Dialog d = new Dialog(mActivity, android.R.style.Theme_Translucent_NoTitleBar_Fullscreen);
		d.requestWindowFeature(Window.FEATURE_NO_TITLE);

		FrameLayout root = new FrameLayout(mActivity);
		// the page behind is covered almost fully (and blurred where the system can), so the labels read well
		boolean blur = canBlurBehind();
		int veilAlpha = blur ? 0xB3 : 0xEB;
		root.setBackgroundColor((veilAlpha << 24) | ((mDark ? 0xFF1E1C1A : 0xFFF4F1EC) & 0xFFFFFF));
		root.setOnClickListener(v -> d.dismiss());

		// the grid, laid over the page area
		LinearLayout grid = box(mActivity, true);
		Zone[] zones = readZones();
		int labelInk = mDark ? Color.WHITE : 0xFF1C1B19;
		int subInk = mDark ? 0xFFE6E0D6 : 0xFF3A3631;
		int secondaryType = mReader.getSecondaryTapActionType();
		String secondaryPrefix = mActivity.getString(secondaryType == ReaderView.TAP_ACTION_TYPE_DOUBLE
				? R.string.tapzones_double : R.string.tapzones_long);
		int flickSide = mActivity.settings().getInt(Settings.PROP_APP_FLICK_BACKLIGHT_CONTROL, 1);
		if (DeviceInfo.EINK_SCREEN && !DeviceInfo.EINK_HAVE_FRONTLIGHT)
			flickSide = 0;
		int stripRoom = ui.dp(42);
		for (int row = 0; row < 3; row++) {
			LinearLayout r = box(mActivity, false);
			for (int col = 0; col < 3; col++) {
				Zone z = zones[row * 3 + col];
				LinearLayout cell = box(mActivity, true);
				cell.setGravity(Gravity.CENTER);
				cell.setPadding(ui.dp(8) + (col == 0 && flickSide == 1 ? stripRoom : 0), ui.dp(8),
						ui.dp(8) + (col == 2 && flickSide == 2 ? stripRoom : 0), ui.dp(8));
				cell.setBackgroundColor(z.tap == null || z.tap == ReaderAction.NONE ? Color.TRANSPARENT : groupColor(z.tap, z.group));
				if (z.showLabel) {
					FrameLayout chip = new FrameLayout(mActivity);
					GradientDrawable circle = new GradientDrawable();
					circle.setShape(GradientDrawable.OVAL);
					circle.setColor(chipColor(z.tap));
					chip.setBackground(circle);
					ImageView iv = new ImageView(mActivity);
					iv.setImageResource(z.tap == ReaderAction.PAGE_UP ? R.drawable.rovka_ic_back
							: z.tap == ReaderAction.PAGE_DOWN ? R.drawable.rovka_ic_forward
							: z.tap == ReaderAction.READER_MENU ? R.drawable.rovka_ic_more : R.drawable.rovka_ic_circle);
					iv.setColorFilter(Color.WHITE);
					chip.addView(iv, new FrameLayout.LayoutParams(ui.dp(22), ui.dp(22), Gravity.CENTER));
					LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ui.dp(44), ui.dp(44));
					clp.bottomMargin = ui.dp(6);
					cell.addView(chip, clp);
					TextView label = text(mActivity, actionLabel(z.tap), 15, labelInk, true);
					label.setGravity(Gravity.CENTER);
					wrapWords(label);
					cell.addView(label);
				}
				if (z.secondary != null && z.secondary != ReaderAction.NONE) {
					TextView sub = text(mActivity, secondaryPrefix + " " + lowerFirst(actionLabel(z.secondary)), 12, subInk, false);
					sub.setGravity(Gravity.CENTER);
					wrapWords(sub);
					sub.setPadding(0, ui.dp(4), 0, 0);
					cell.addView(sub);
				}
				r.addView(cell, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
			}
			grid.addView(r, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
		}
		root.addView(grid, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

		// brightness strip on the edge where sliding changes the brightness
		int flick = mActivity.settings().getInt(Settings.PROP_APP_FLICK_BACKLIGHT_CONTROL, 1);
		boolean flickAllowed = !DeviceInfo.EINK_SCREEN || DeviceInfo.EINK_HAVE_FRONTLIGHT;
		View strip = null;
		if (flickAllowed && (flick == 1 || flick == 2)) {
			LinearLayout s = box(mActivity, true);
			s.setGravity(Gravity.CENTER_HORIZONTAL);
			s.setPadding(0, ui.dp(10), 0, ui.dp(10));
			s.setBackground(ui.rounded(mDark ? 0x2EFFFFFF : 0xB3FFFFFF, 15));
			ImageView sun = new ImageView(mActivity);
			sun.setImageResource(R.drawable.rovka_ic_sun);
			sun.setColorFilter(labelInk);
			s.addView(sun, new LinearLayout.LayoutParams(ui.dp(18), ui.dp(18)));
			VerticalText vt = new VerticalText(mActivity, mActivity.getString(R.string.tapzones_brightness), ui.dp(12), labelInk);
			LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(ui.dp(30), 0, 1f);
			vlp.topMargin = ui.dp(6);
			s.addView(vt, vlp);
			strip = s;
			FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(ui.dp(30), ui.dp(300),
					(flick == 1 ? Gravity.LEFT : Gravity.RIGHT) | Gravity.CENTER_VERTICAL);
			slp.leftMargin = ui.dp(6);
			slp.rightMargin = ui.dp(6);
			slp.bottomMargin = ui.dp(80);
			root.addView(s, slp);
		}

		// the card with the buttons
		LinearLayout card = box(mActivity, true);
		card.setPadding(ui.dp(16), ui.dp(16), ui.dp(16), ui.dp(16));
		card.setBackground(ui.rounded(mDark ? 0xFF2A2724 : Color.WHITE, 22));
		card.setClickable(true);	// a tap on the card does not close the layer
		card.addView(text(mActivity, mActivity.getString(R.string.tapzones_title), 17, mDark ? 0xFFF2EEE7 : 0xFF1C1B19, true));
		TextView info = text(mActivity, mActivity.getString(R.string.tapzones_info), 13, mDark ? 0xFFBDB6AB : 0xFF5F5A53, false);
		info.setPadding(0, ui.dp(4), 0, 0);
		info.setLineSpacing(0, 1.12f);
		card.addView(info);
		LinearLayout buttons = box(mActivity, false);
		buttons.setBaselineAligned(false);	// the two buttons have different text sizes: align their boxes, not their text
		LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
		blp.topMargin = ui.dp(12);
		card.addView(buttons, blp);
		final SharedPreferences p = prefs(mActivity);
		final boolean off = p.getBoolean("off", false);
		TextView second = button(ui, mActivity.getString(mManual && off ? R.string.tapzones_turn_on : R.string.tapzones_never), false);
		second.setOnClickListener(v -> {
			if (mManual && off)
				p.edit().putBoolean("off", false).putInt("shown", 0).apply();
			else
				p.edit().putBoolean("off", true).apply();
			d.dismiss();
		});
		LinearLayout.LayoutParams b1 = new LinearLayout.LayoutParams(0, ui.dp(46), 1f);
		b1.rightMargin = ui.dp(10);
		buttons.addView(second, b1);
		TextView ok = button(ui, mActivity.getString(R.string.tapzones_ok), true);
		ok.setOnClickListener(v -> d.dismiss());
		buttons.addView(ok, new LinearLayout.LayoutParams(0, ui.dp(46), 1f));
		FrameLayout.LayoutParams cardLp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
				ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
		cardLp.leftMargin = cardLp.rightMargin = ui.dp(16);
		cardLp.bottomMargin = ui.dp(20);
		root.addView(card, cardLp);

		d.setContentView(root);
		Window w = d.getWindow();
		if (w != null) {
			w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
			w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
			w.addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS);
			if (blur && android.os.Build.VERSION.SDK_INT >= 31) {
				w.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
				WindowManager.LayoutParams lp = w.getAttributes();
				lp.setBlurBehindRadius(ui.dp(18));
				w.setAttributes(lp);
			}
		}
		d.show();

		// line the grid up with the page (the tap zones are thirds of the page area)
		final View fStrip = strip;
		root.post(() -> {
			View page = mReader.getSurface();
			if (page == null || page.getWidth() == 0)
				return;
			int[] pageLoc = new int[2], rootLoc = new int[2];
			page.getLocationOnScreen(pageLoc);
			root.getLocationOnScreen(rootLoc);
			FrameLayout.LayoutParams glp = new FrameLayout.LayoutParams(page.getWidth(), page.getHeight());
			glp.leftMargin = pageLoc[0] - rootLoc[0];
			glp.topMargin = pageLoc[1] - rootLoc[1];
			grid.setLayoutParams(glp);
			if (fStrip != null) {
				FrameLayout.LayoutParams slp = (FrameLayout.LayoutParams) fStrip.getLayoutParams();
				slp.gravity = (flick == 1 ? Gravity.LEFT : Gravity.RIGHT) | Gravity.TOP;
				slp.topMargin = glp.topMargin + Math.max(0, page.getHeight() / 2 - ui.dp(150) - ui.dp(40));
				slp.bottomMargin = 0;
				slp.leftMargin = glp.leftMargin + ui.dp(6);
				fStrip.setLayoutParams(slp);
			}
		});
	}

	/** In a narrow cell a long word is hyphenated instead of being cut at any letter. */
	private static void wrapWords(TextView t) {
		if (android.os.Build.VERSION.SDK_INT >= 23) {
			t.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_HIGH_QUALITY);
			t.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_FULL);
		}
	}

	/** Android 12+ can blur what is behind a window, if the device has it turned on. */
	private boolean canBlurBehind() {
		if (android.os.Build.VERSION.SDK_INT < 31)
			return false;
		try {
			WindowManager wm = (WindowManager) mActivity.getSystemService(Context.WINDOW_SERVICE);
			return wm != null && wm.isCrossWindowBlurEnabled();
		} catch (Exception e) {
			return false;
		}
	}

	private TextView button(RovkaUi ui, String label, boolean primary) {
		TextView b = text(mActivity, label, 14, primary ? Color.WHITE : (mDark ? 0xFFF2EEE7 : 0xFF1C1B19), true);
		b.setGravity(Gravity.CENTER);
		b.setClickable(true);
		b.setFocusable(true);
		if (primary) {
			b.setBackground(ui.clickable(ui.accent, 23));
		} else {
			GradientDrawable bg = ui.rounded(Color.TRANSPARENT, 23);
			bg.setStroke(ui.dp(1) + 1, mDark ? 0xFF4A453F : 0xFFD6D0C6);
			b.setBackground(bg);
		}
		b.setPadding(ui.dp(8), 0, ui.dp(8), 0);
		b.setMaxLines(1);
		if (android.os.Build.VERSION.SDK_INT >= 26)
			b.setAutoSizeTextTypeUniformWithConfiguration(10, 14, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
		return b;
	}

	/** A short label written bottom to top. */
	private static class VerticalText extends View {
		private final String mText;
		private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

		VerticalText(Context c, String text, int sizePx, int color) {
			super(c);
			mText = text;
			mPaint.setTextSize(sizePx);
			mPaint.setColor(color);
			mPaint.setFakeBoldText(true);
			mPaint.setTextAlign(Paint.Align.CENTER);
		}

		@Override
		protected void onDraw(Canvas canvas) {
			canvas.save();
			canvas.translate(getWidth() / 2f, getHeight() / 2f);
			canvas.rotate(-90);
			Paint.FontMetrics fm = mPaint.getFontMetrics();
			canvas.drawText(mText, 0, -(fm.ascent + fm.descent) / 2f, mPaint);
			canvas.restore();
		}
	}
}
