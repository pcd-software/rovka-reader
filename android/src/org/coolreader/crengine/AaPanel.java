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
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.coolreader.CoolReader;
import org.coolreader.R;

import static org.coolreader.crengine.SupportDialog.box;
import static org.coolreader.crengine.SupportDialog.text;

/**
 * Rovka Reader: the quick "Aa" panel of the reader menu - font size, line spacing, page color.
 * The page stays visible (no dimming) so the change can be seen right away; everything else is in Settings.
 */
public class AaPanel implements Settings {

	private static final int[] SPACINGS = { 90, 100, 120 };
	private static final int[] SPACING_LABELS = { R.string.aa_tight, R.string.aa_normal, R.string.aa_wide };

	/** Page colors: background, text (0xRRGGBB), night mode. */
	private static final int[][] PAGES = {
			{ 0xFFFFFF, 0x222222, 0 },
			{ 0xF1E6D2, 0x4A3B2C, 0 },
			{ 0x1E1C1A, 0xE2D4B8, 1 },
			{ 0x000000, 0xBDBDBD, 1 } };
	private static final int[] PAGE_LABELS = { R.string.aa_light, R.string.aa_sepia, R.string.aa_dark, R.string.aa_black };

	private final CoolReader mActivity;
	private final ReaderView mReader;
	private Dialog mDialog;
	private RovkaUi ui;

	AaPanel(CoolReader activity, ReaderView reader) {
		mActivity = activity;
		mReader = reader;
	}

	void open() {
		Dialog d = new Dialog(mActivity);
		d.requestWindowFeature(Window.FEATURE_NO_TITLE);
		mDialog = d;
		d.setContentView(build());
		d.setCanceledOnTouchOutside(true);
		ReaderMenuSheet.showBottom(mActivity, d, 0f);
	}

	private Properties settings() {
		return mActivity.settings();
	}

	private void rebuild() {
		if (mDialog != null && mDialog.isShowing())
			mDialog.setContentView(build());
	}

	private View build() {
		Properties s = settings();
		ui = RovkaUi.of(mActivity, s.getBool(PROP_NIGHT_MODE, false));

		LinearLayout sheet = box(mActivity, true);
		sheet.setPadding(ui.dp(20), ui.dp(10), ui.dp(20), ui.dp(20));
		sheet.setBackground(ReaderMenuSheet.topRounded(ui, ui.surface));
		sheet.addView(ReaderMenuSheet.handle(mActivity, ui), ReaderMenuSheet.handleParams(ui));

		TextView title = text(mActivity, mActivity.getString(R.string.rmenu_appearance), 18, ui.ink, true);
		title.setPadding(0, ui.dp(10), 0, ui.dp(6));
		sheet.addView(title);

		// font face
		String face = s.getProperty(PROP_FONT_FACE, "");
		LinearLayout faceRow = box(mActivity, false);
		faceRow.setGravity(Gravity.CENTER_VERTICAL);
		faceRow.setPadding(0, ui.dp(6), 0, ui.dp(4));
		faceRow.addView(sideLabel(R.string.aa_font_face));
		LinearLayout faceBtn = box(mActivity, false);
		faceBtn.setGravity(Gravity.CENTER_VERTICAL);
		faceBtn.setPadding(ui.dp(16), 0, ui.dp(12), 0);
		faceBtn.setBackground(ui.outlined(22));
		faceBtn.setForeground(ui.clickable(Color.TRANSPARENT, 22));
		faceBtn.setClickable(true);
		faceBtn.setFocusable(true);
		faceBtn.setContentDescription(mActivity.getString(R.string.aa_font_face) + ": " + face);
		TextView faceName = text(mActivity, face.length() > 0 ? face : "—", 16, ui.ink, false);
		faceName.setSingleLine(true);
		faceName.setEllipsize(android.text.TextUtils.TruncateAt.END);
		faceName.setTypeface(typefaceFor(face));
		faceBtn.addView(faceName, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		android.widget.ImageView chev = new android.widget.ImageView(mActivity);
		chev.setImageResource(R.drawable.rovka_rm_chev_down);
		chev.setColorFilter(ui.muted);
		faceBtn.addView(chev, new LinearLayout.LayoutParams(ui.dp(18), ui.dp(18)));
		faceBtn.setOnClickListener(v -> pickFont());
		faceRow.addView(faceBtn, new LinearLayout.LayoutParams(0, ui.dp(44), 1f));
		sheet.addView(faceRow);

		// font size
		int size = s.getInt(PROP_FONT_SIZE, 22);
		LinearLayout sizeRow = box(mActivity, false);
		sizeRow.setGravity(Gravity.CENTER_VERTICAL);
		sizeRow.setPadding(0, ui.dp(6), 0, ui.dp(4));
		sizeRow.addView(sideLabel(R.string.aa_font_size));
		TextView minus = sizeButton("A−", 14, R.string.aa_smaller, v -> changeSize(-1));
		TextView value = text(mActivity, String.valueOf(size), 15, ui.ink, true);
		value.setGravity(Gravity.CENTER);
		TextView plus = sizeButton("A+", 18, R.string.aa_larger, v -> changeSize(1));
		sizeRow.addView(minus, new LinearLayout.LayoutParams(ui.dp(60), ui.dp(44)));
		sizeRow.addView(value, new LinearLayout.LayoutParams(0, ui.dp(44), 1f));
		sizeRow.addView(plus, new LinearLayout.LayoutParams(ui.dp(60), ui.dp(44)));
		sheet.addView(sizeRow);

		// line spacing
		int spacing = s.getInt(PROP_INTERLINE_SPACE, 100);
		int spIdx = -1;
		for (int i = 0; i < SPACINGS.length; i++)
			if (SPACINGS[i] == spacing)
				spIdx = i;
		sheet.addView(segRow(R.string.aa_line_spacing, SPACING_LABELS, spIdx, i -> {
			mActivity.setSetting(PROP_INTERLINE_SPACE, String.valueOf(SPACINGS[i]), true);
			rebuild();
		}));

		// margins
		int[][] margins = marginPresets(mActivity);
		int left = s.getInt(PROP_PAGE_MARGIN_LEFT, -1);
		int mIdx = -1;
		for (int i = 0; i < margins.length; i++)
			if (margins[i][0] == left && s.getInt(PROP_PAGE_MARGIN_RIGHT, -1) == left)
				mIdx = i;
		sheet.addView(segRow(R.string.aa_margins, MARGIN_LABELS, mIdx, i -> {
			Properties p = new Properties(settings());
			p.setInt(PROP_PAGE_MARGIN_LEFT, margins[i][0]);
			p.setInt(PROP_PAGE_MARGIN_RIGHT, margins[i][0]);
			p.setInt(PROP_PAGE_MARGIN_TOP, margins[i][1]);
			p.setInt(PROP_PAGE_MARGIN_BOTTOM, margins[i][1]);
			mActivity.setSettings(p, 60000, true);
			rebuild();
		}));

		// paging or scrolling
		int viewMode = s.getInt(PROP_PAGE_VIEW_MODE, 1);
		sheet.addView(segRow(R.string.aa_paging, new int[] { R.string.aa_mode_pages, R.string.aa_mode_scroll }, viewMode == 1 ? 0 : 1, i -> {
			mActivity.setSetting(PROP_PAGE_VIEW_MODE, i == 0 ? "1" : "0", true);
			rebuild();
		}));

		// page color
		sheet.addView(label(R.string.aa_background));
		LinearLayout swatches = box(mActivity, false);
		int current = currentPage(s);
		for (int i = 0; i < PAGES.length; i++) {
			final int idx = i;
			LinearLayout c = box(mActivity, true);
			c.setGravity(Gravity.CENTER_HORIZONTAL);
			c.setPadding(0, ui.dp(4), 0, ui.dp(4));
			c.setBackground(ui.clickable(Color.TRANSPARENT, 14));
			c.setClickable(true);
			c.setFocusable(true);
			c.setContentDescription(mActivity.getString(PAGE_LABELS[i]));
			c.setSelected(i == current);
			TextView sw = text(mActivity, "Aa", 15, 0xFF000000 | PAGES[i][1], false);
			sw.setTypeface(Typeface.create(Typeface.SERIF, Typeface.NORMAL));
			sw.setGravity(Gravity.CENTER);
			GradientDrawable circle = new GradientDrawable();
			circle.setShape(GradientDrawable.OVAL);
			circle.setColor(0xFF000000 | PAGES[i][0]);
			if (i == current)
				circle.setStroke(ui.dp(3), ui.accent);
			else
				circle.setStroke(Math.max(1, ui.dp(1)), ui.line);
			sw.setBackground(circle);
			c.addView(sw, new LinearLayout.LayoutParams(ui.dp(46), ui.dp(46)));
			TextView l = text(mActivity, mActivity.getString(PAGE_LABELS[i]), 12, i == current ? ui.ink : ui.muted, i == current);
			l.setPadding(0, ui.dp(4), 0, 0);
			c.addView(l);
			c.setOnClickListener(x -> applyPage(idx));
			swatches.addView(c, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		}
		sheet.addView(swatches);

		// follow the phone's dark mode
		boolean follow = s.getInt(PROP_APP_THEME_MODE, 0) == 0;
		LinearLayout fr = box(mActivity, false);
		fr.setGravity(Gravity.CENTER_VERTICAL);
		fr.setPadding(0, ui.dp(10), 0, ui.dp(2));
		fr.setClickable(true);
		fr.setFocusable(true);
		fr.setBackground(ui.clickable(Color.TRANSPARENT, 14));
		LinearLayout ft = box(mActivity, true);
		ft.addView(text(mActivity, mActivity.getString(R.string.aa_follow_system), 14, ui.ink, true));
		TextView fs = text(mActivity, mActivity.getString(R.string.aa_follow_system_note), 12, ui.muted, false);
		ft.addView(fs);
		fr.addView(ft, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		android.widget.Switch sw = new android.widget.Switch(mActivity);
		sw.setChecked(follow);
		sw.setClickable(false);
		sw.setFocusable(false);
		sw.setThumbTintList(new android.content.res.ColorStateList(new int[][] { { android.R.attr.state_checked }, {} }, new int[] { ui.accent, 0xFFF5F5F5 }));
		sw.setTrackTintList(new android.content.res.ColorStateList(new int[][] { { android.R.attr.state_checked }, {} }, new int[] { (ui.accent & 0x00FFFFFF) | 0x80000000, ui.line }));
		fr.addView(sw);
		fr.setContentDescription(mActivity.getString(R.string.aa_follow_system));
		fr.setOnClickListener(v -> setFollowSystem(!follow));
		sheet.addView(fr);

		// everything else
		String more = mActivity.getString(R.string.aa_more_all);
		String link = mActivity.getString(R.string.aa_more_link);
		SpannableStringBuilder sb = new SpannableStringBuilder(more).append(": ");
		int at = sb.length();
		sb.append(link);
		sb.setSpan(new ForegroundColorSpan(ui.accent), at, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
		TextView foot = text(mActivity, "", 13, ui.muted, false);
		foot.setText(sb);
		foot.setGravity(Gravity.CENTER);
		foot.setPadding(ui.dp(8), ui.dp(10), ui.dp(8), ui.dp(10));
		foot.setBackground(ui.clickable(Color.TRANSPARENT, 14));
		foot.setOnClickListener(v -> {
			mDialog.dismiss();
			mReader.onAction(ReaderAction.OPTIONS);
		});
		LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
		flp.topMargin = ui.dp(10);
		sheet.addView(foot, flp);
		android.widget.ScrollView scroll = new android.widget.ScrollView(mActivity);
		scroll.setBackground(ReaderMenuSheet.topRounded(ui, ui.surface));
		sheet.setBackground(null);
		scroll.addView(sheet);
		return scroll;
	}

	private static final int[] MARGIN_LABELS = { R.string.aa_margin_narrow, R.string.aa_margin_medium, R.string.aa_margin_wide };

	/** {left/right, top/bottom} in pixels for narrow / medium / wide, from the screen density like the defaults. */
	static int[][] marginPresets(android.content.Context ctx) {
		int dpi = ctx.getResources().getDisplayMetrics().densityDpi;
		return new int[][] {
				{ snapMargin(dpi / 32), snapMargin(dpi / 48) },
				{ snapMargin(dpi / 16), snapMargin(dpi / 32) },
				{ snapMargin(dpi / 8), snapMargin(dpi / 20) } };
	}

	/** The nearest value of the margin list in the settings (so the settings show it). */
	private static int snapMargin(int px) {
		int[] values = { 0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 15, 20, 25, 30, 40, 50, 60, 80, 100, 130, 150, 200, 300 };
		int best = values[0];
		for (int v : values)
			if (Math.abs(v - px) < Math.abs(best - px))
				best = v;
		return best;
	}

	private interface IntPick {
		void pick(int index);
	}

	private TextView sideLabel(int res) {
		TextView l = text(mActivity, mActivity.getString(res), 13, ui.muted, true);
		l.setLayoutParams(new LinearLayout.LayoutParams(ui.dp(84), ViewGroup.LayoutParams.WRAP_CONTENT));
		return l;
	}

	/** Label on the left, a segmented choice on the right. */
	private LinearLayout segRow(int labelRes, int[] labels, int selected, IntPick onPick) {
		LinearLayout r = box(mActivity, false);
		r.setGravity(Gravity.CENTER_VERTICAL);
		r.setPadding(0, ui.dp(6), 0, ui.dp(4));
		r.addView(sideLabel(labelRes));
		LinearLayout seg = box(mActivity, false);
		seg.setPadding(ui.dp(3), ui.dp(3), ui.dp(3), ui.dp(3));
		seg.setBackground(ui.rounded(ui.bg, 22));
		for (int i = 0; i < labels.length; i++) {
			final int idx = i;
			boolean on = i == selected;
			TextView b = text(mActivity, mActivity.getString(labels[i]), 13, on ? ui.onAccent : ui.ink, true);
			b.setGravity(Gravity.CENTER);
			b.setSingleLine(true);
			b.setBackground(ui.clickable(on ? ui.accent : Color.TRANSPARENT, 19));
			b.setClickable(true);
			b.setFocusable(true);
			b.setSelected(on);
			b.setOnClickListener(x -> {
				if (!on)
					onPick.pick(idx);
			});
			seg.addView(b, new LinearLayout.LayoutParams(0, ui.dp(38), 1f));
		}
		r.addView(seg, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		return r;
	}

	private static Typeface typefaceFor(String face) {
		if (face == null || face.length() == 0)
			return Typeface.DEFAULT;
		Typeface tf = Typeface.create(face, Typeface.NORMAL);
		return tf != null ? tf : Typeface.DEFAULT;
	}

	private void pickFont() {
		BackgroundThread.instance().postBackground(() -> {
			final String[] faces = Engine.getFontFaceList();
			BackgroundThread.instance().executeGUI(() -> showFontSheet(faces));
		});
	}

	private void showFontSheet(String[] faces) {
		if (faces == null || faces.length == 0 || mDialog == null || !mDialog.isShowing())
			return;
		String cur = settings().getProperty(PROP_FONT_FACE, "");
		Dialog fd = new Dialog(mActivity);
		fd.requestWindowFeature(Window.FEATURE_NO_TITLE);
		LinearLayout box = box(mActivity, true);
		box.setPadding(ui.dp(8), ui.dp(10), ui.dp(8), ui.dp(12));
		box.setBackground(ReaderMenuSheet.topRounded(ui, ui.surface));
		box.addView(ReaderMenuSheet.handle(mActivity, ui), ReaderMenuSheet.handleParams(ui));
		TextView t = text(mActivity, mActivity.getString(R.string.aa_font_face), 17, ui.ink, true);
		t.setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(8));
		box.addView(t);
		android.widget.ListView list = new android.widget.ListView(mActivity);
		list.setDivider(null);
		list.setSelector(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
		final int soft = settings().getBool(PROP_NIGHT_MODE, false) ? 0xFF2F4A45 : 0xFFE3F0ED;
		list.setAdapter(new android.widget.BaseAdapter() {
			@Override public int getCount() { return faces.length; }
			@Override public Object getItem(int i) { return faces[i]; }
			@Override public long getItemId(int i) { return i; }
			@Override
			public View getView(int i, View convertView, ViewGroup parent) {
				TextView v = convertView instanceof TextView ? (TextView) convertView : text(mActivity, "", 18, ui.ink, false);
				String f = faces[i];
				boolean on = f.equals(cur);
				v.setText(f);
				v.setTypeface(typefaceFor(f));
				v.setGravity(Gravity.CENTER_VERTICAL);
				v.setPadding(ui.dp(16), 0, ui.dp(16), 0);
				v.setMinHeight(ui.dp(54));
				v.setBackground(ui.clickable(on ? soft : Color.TRANSPARENT, 14));
				v.setSelected(on);
				return v;
			}
		});
		list.setOnItemClickListener((parent, view, i, id) -> {
			fd.dismiss();
			if (!faces[i].equals(cur)) {
				mActivity.setSetting(PROP_FONT_FACE, faces[i], true);
				rebuild();
			}
		});
		int maxH = mActivity.getResources().getDisplayMetrics().heightPixels * 6 / 10;
		box.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.min(maxH, faces.length * ui.dp(54) + ui.dp(8))));
		fd.setContentView(box);
		fd.setCanceledOnTouchOutside(true);
		ReaderMenuSheet.showBottom(mActivity, fd, 0.32f);
		for (int i = 0; i < faces.length; i++)
			if (faces[i].equals(cur)) {
				final int at = i;
				list.post(() -> list.setSelectionFromTop(at, ui.dp(54)));
				break;
			}
	}

	private void setFollowSystem(boolean follow) {
		Properties p = new Properties(settings());
		if (follow) {
			p.setInt(PROP_APP_THEME_MODE, 0);
			boolean systemNight = (mActivity.getResources().getConfiguration().uiMode
					& android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES;
			ReaderColors.applyThemeMode(p, systemNight);
		} else {
			p.setInt(PROP_APP_THEME_MODE, p.getBool(PROP_NIGHT_MODE, false) ? 2 : 1);
		}
		mActivity.setSettings(p, 60000, true);
		rebuild();
	}

	private LinearLayout row(int labelRes) {
		LinearLayout r = box(mActivity, false);
		r.setGravity(Gravity.CENTER_VERTICAL);
		r.setPadding(0, ui.dp(6), 0, ui.dp(4));
		TextView l = text(mActivity, mActivity.getString(labelRes), 14, ui.muted, true);
		r.addView(l, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		return r;
	}

	private TextView label(int res) {
		TextView l = text(mActivity, mActivity.getString(res), 14, ui.muted, true);
		l.setPadding(0, ui.dp(14), 0, ui.dp(8));
		return l;
	}

	private TextView sizeButton(String s, int sp, int desc, View.OnClickListener l) {
		TextView b = text(mActivity, s, sp, ui.ink, true);
		b.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD));
		b.setGravity(Gravity.CENTER);
		b.setBackground(ui.outlined(22));
		b.setClickable(true);
		b.setFocusable(true);
		b.setContentDescription(mActivity.getString(desc));
		b.setOnClickListener(l);
		return b;
	}

	private void changeSize(int dir) {
		int size = settings().getInt(PROP_FONT_SIZE, 22);
		int min = mActivity.getMinFontSize(), max = mActivity.getMaxFontSize();
		// Rovka Reader: the font size is in device pixels, its range depends on the screen (up to a few
		// hundred on a sharp phone) - a fixed table ending at 90 made "larger" do nothing and "smaller"
		// jump to 90. Now it steps by 1 within min..max, like the font size in the settings.
		int next = Math.max(min, Math.min(max, size + dir));
		if (next != size) {
			mActivity.setSetting(PROP_FONT_SIZE, String.valueOf(next), true);
			rebuild();
		}
	}

	private static int currentPage(Properties s) {
		boolean night = s.getBool(PROP_NIGHT_MODE, false);
		String img = s.getProperty(PROP_PAGE_BACKGROUND_IMAGE, "(NONE)");
		if (img != null && img.length() > 0 && !"(NONE)".equals(img))
			return -1;
		int bg = s.getColor(PROP_BACKGROUND_COLOR, night ? 0x000000 : 0xFFFFFF) & 0xFFFFFF;
		for (int i = 0; i < PAGES.length; i++)
			if (PAGES[i][0] == bg && (PAGES[i][2] == 1) == night)
				return i;
		return -1;
	}

	private void applyPage(int i) {
		Properties s = new Properties(settings());
		boolean night = PAGES[i][2] == 1;
		if (s.getBool(PROP_NIGHT_MODE, false) != night)
			ReaderColors.toggleDayNightMode(s);
		s.setInt(PROP_APP_THEME_MODE, night ? 2 : 1);	// a manual choice overrides "follow system"
		s.setProperty(PROP_PAGE_BACKGROUND_IMAGE, "(NONE)");
		s.setColor(PROP_BACKGROUND_COLOR, PAGES[i][0]);
		s.setColor(PROP_FONT_COLOR, PAGES[i][1]);
		s.setColor(PROP_STATUS_FONT_COLOR, PAGES[i][1]);
		ReaderColors.saveColor(s, night);	// remembered for the day / night switch
		mActivity.setSettings(s, 60000, true);
		rebuild();
	}
}
