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
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import org.coolreader.R;

import static org.coolreader.crengine.SupportDialog.box;
import static org.coolreader.crengine.SupportDialog.text;

/**
 * Rovka Reader: color picker bottom sheet - live preview, recommended reading colors,
 * hue / saturation / brightness sliders and a hex code field. Replaces ColorPickerDialog.
 */
public final class ColorSheet {

	public interface OnPick {
		void onColor(int rgb);
	}

	/** h, s (0-100), v (0-100) of the recommended colors (same as the design). */
	private static final int[][] BACKGROUNDS = {
			{ 0, 0, 100 }, { 39, 8, 98 }, { 39, 15, 95 }, { 36, 22, 91 }, { 0, 0, 90 }, { 100, 8, 92 },
			{ 30, 15, 16 }, { 220, 30, 14 }, { 0, 0, 0 }, { 0, 0, 20 }, { 25, 35, 22 }, { 215, 40, 20 } };
	private static final int[][] TEXTS = {
			{ 0, 0, 0 }, { 30, 10, 11 }, { 30, 8, 25 }, { 28, 45, 28 }, { 215, 50, 30 }, { 150, 45, 25 },
			{ 0, 0, 100 }, { 35, 6, 94 }, { 0, 0, 78 }, { 35, 20, 85 }, { 210, 15, 88 }, { 38, 60, 85 } };

	private final BaseActivity a;
	private final RovkaUi ui;
	private final boolean background;
	private final int other;	// the color of the other part of the preview (text or page)
	private int color;
	private final float[] hsv = new float[3];
	private boolean updating;

	private TextView preview;
	private final ImageView[] presetViews = new ImageView[12];
	private final int[] presetColors = new int[12];
	private SeekBar hue, sat, val;
	private GradientDrawable satTrack, valTrack;
	private View swatch;
	private EditText hex;

	/**
	 * background: picking a page color (the preview shows the text color on it); otherwise a
	 * text color (shown on the page color). other: that other color, rgb.
	 */
	public static void show(BaseActivity a, String title, int rgb, boolean background, int other, OnPick pick) {
		new ColorSheet(a, rgb, background, other).build(title, pick);
	}

	private ColorSheet(BaseActivity a, int rgb, boolean background, int other) {
		this.a = a;
		this.ui = RovkaUi.of(a);
		this.background = background;
		this.other = 0xFF000000 | other;
		this.color = 0xFF000000 | rgb;
		Color.colorToHSV(color, hsv);
	}

	private void build(String title, OnPick pick) {
		Dialog d = new Dialog(a);
		d.requestWindowFeature(Window.FEATURE_NO_TITLE);

		LinearLayout s = box(a, true);
		s.setPadding(ui.dp(20), ui.dp(10), ui.dp(20), ui.dp(22));
		s.addView(ReaderMenuSheet.handle(a, ui), ReaderMenuSheet.handleParams(ui));
		TextView t = text(a, title, 18, ui.ink, true);
		t.setPadding(0, ui.dp(14), 0, ui.dp(12));
		s.addView(t);

		// preview
		preview = text(a, a.getString(R.string.cp_sample), 17, Color.BLACK, false);
		preview.setTypeface(Typeface.SERIF);
		preview.setLineSpacing(0, 1.25f);
		preview.setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(14));
		s.addView(preview, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

		// recommended
		s.addView(heading(R.string.cp_recommended, 18));
		int[][] list = background ? BACKGROUNDS : TEXTS;
		for (int row = 0; row < 2; row++) {
			LinearLayout r = box(a, false);
			for (int i = 0; i < 6; i++) {
				final int idx = row * 6 + i;
				int[] p = list[idx];
				presetColors[idx] = Color.HSVToColor(new float[] { p[0], p[1] / 100f, p[2] / 100f });
				ImageView dot = new ImageView(a);
				dot.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
				dot.setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12));
				dot.setClickable(true);
				dot.setFocusable(true);
				dot.setOnClickListener(v -> setColor(presetColors[idx], true));
				presetViews[idx] = dot;
				FrameLayout cell = new FrameLayout(a);
				cell.addView(dot, new FrameLayout.LayoutParams(ui.dp(44), ui.dp(44), Gravity.CENTER));
				r.addView(cell, new LinearLayout.LayoutParams(0, ui.dp(52), 1f));
			}
			s.addView(r, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
		}

		// custom
		s.addView(heading(R.string.cp_custom, 16));
		GradientDrawable hueTrack = track(new int[] { 0xFFFF0000, 0xFFFFFF00, 0xFF00FF00, 0xFF00FFFF, 0xFF0000FF, 0xFFFF00FF, 0xFFFF0000 });
		hue = slider(s, R.string.cp_hue, 360, hueTrack);
		satTrack = track(new int[] { Color.GRAY, Color.RED });
		sat = slider(s, R.string.cp_saturation, 100, satTrack);
		valTrack = track(new int[] { Color.BLACK, Color.WHITE });
		val = slider(s, R.string.cp_brightness, 100, valTrack);
		SeekBar.OnSeekBarChangeListener l = new SeekBar.OnSeekBarChangeListener() {
			@Override
			public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
				if (!fromUser || updating)
					return;
				hsv[0] = hue.getProgress() % 360;
				hsv[1] = sat.getProgress() / 100f;
				hsv[2] = val.getProgress() / 100f;
				setColor(Color.HSVToColor(hsv), false);
			}

			@Override
			public void onStartTrackingTouch(SeekBar sb) {
			}

			@Override
			public void onStopTrackingTouch(SeekBar sb) {
			}
		};
		hue.setOnSeekBarChangeListener(l);
		sat.setOnSeekBarChangeListener(l);
		val.setOnSeekBarChangeListener(l);

		// code
		LinearLayout codeRow = box(a, false);
		codeRow.setGravity(Gravity.CENTER_VERTICAL);
		swatch = new View(a);
		codeRow.addView(swatch, new LinearLayout.LayoutParams(ui.dp(44), ui.dp(44)));
		LinearLayout field = box(a, false);
		field.setGravity(Gravity.CENTER_VERTICAL);
		field.setPadding(ui.dp(14), 0, ui.dp(14), 0);
		field.setBackground(ui.outlined(12));
		field.addView(text(a, a.getString(R.string.cp_code), 15, ui.muted, false));
		hex = new EditText(a);
		hex.setBackground(null);
		hex.setSingleLine(true);
		hex.setTextSize(16);
		hex.setTextColor(ui.ink);
		hex.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
		hex.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
		hex.setFilters(new InputFilter[] { new InputFilter.LengthFilter(7) });
		hex.setPadding(ui.dp(8), 0, 0, 0);
		hex.setContentDescription(a.getString(R.string.cp_code));
		hex.addTextChangedListener(new TextWatcher() {
			@Override
			public void beforeTextChanged(CharSequence cs, int st, int c, int af) {
			}

			@Override
			public void onTextChanged(CharSequence cs, int st, int b, int c) {
			}

			@Override
			public void afterTextChanged(Editable e) {
				if (updating)
					return;
				String v = e.toString().trim();
				if (v.startsWith("#"))
					v = v.substring(1);
				if (v.length() != 6)
					return;
				try {
					int rgb = Integer.parseInt(v, 16);
					setColor(0xFF000000 | rgb, true, false);
				} catch (NumberFormatException ignored) {
				}
			}
		});
		field.addView(hex, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
		LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(0, ui.dp(44), 1f);
		flp.setMarginStart(ui.dp(12));
		codeRow.addView(field, flp);
		LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
		clp.topMargin = ui.dp(14);
		s.addView(codeRow, clp);

		// buttons
		LinearLayout btns = box(a, false);
		TextView cancel = RovkaDialog.secondaryButton(a, ui, a.getString(R.string.rd_cancel));
		TextView done = RovkaDialog.primaryButton(a, ui, a.getString(R.string.cp_done), ui.accent);
		btns.addView(cancel, new LinearLayout.LayoutParams(0, ui.dp(48), 1f));
		LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(0, ui.dp(48), 1f);
		dlp.setMarginStart(ui.dp(10));
		btns.addView(done, dlp);
		LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
		blp.topMargin = ui.dp(18);
		s.addView(btns, blp);
		cancel.setOnClickListener(v -> d.dismiss());
		done.setOnClickListener(v -> {
			d.dismiss();
			pick.onColor(color & 0xFFFFFF);
		});

		setColor(color, true);

		ScrollView scroll = new ScrollView(a);
		scroll.setBackground(ReaderMenuSheet.topRounded(ui, ui.surface));
		scroll.addView(s);
		d.setContentView(scroll);
		d.setCanceledOnTouchOutside(true);
		Window w = d.getWindow();
		if (w != null && android.os.Build.VERSION.SDK_INT >= 30) {
			// edge to edge: the sheet keeps the code field above the keyboard and the navigation bar itself
			w.setDecorFitsSystemWindows(false);
			final int base = s.getPaddingBottom();
			scroll.setOnApplyWindowInsetsListener((v, insets) -> {
				android.graphics.Insets in = insets.getInsets(android.view.WindowInsets.Type.ime() | android.view.WindowInsets.Type.navigationBars());
				s.setPadding(s.getPaddingLeft(), s.getPaddingTop(), s.getPaddingRight(), base + in.bottom);
				return insets;
			});
		}
		// a focusable window (for the code field), but the keyboard only when the field is tapped
		ReaderMenuSheet.showBottom(a, d, 0.28f, true);
		if (w != null)
			w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
		scroll.requestFocus();
	}

	private void setColor(int c, boolean moveSliders) {
		setColor(c, moveSliders, true);
	}

	/** Shows a new color everywhere; the sliders move unless the user is dragging one. */
	private void setColor(int c, boolean moveSliders, boolean writeCode) {
		color = 0xFF000000 | c;
		updating = true;
		if (moveSliders) {
			Color.colorToHSV(color, hsv);
			hue.setProgress(Math.round(hsv[0]));
			sat.setProgress(Math.round(hsv[1] * 100));
			val.setProgress(Math.round(hsv[2] * 100));
		}
		satTrack.setColors(new int[] { Color.HSVToColor(new float[] { hsv[0], 0f, hsv[2] }), Color.HSVToColor(new float[] { hsv[0], 1f, hsv[2] }) });
		valTrack.setColors(new int[] { Color.BLACK, Color.HSVToColor(new float[] { hsv[0], hsv[1], 1f }) });
		if (writeCode) {
			hex.setText(String.format("#%06X", color & 0xFFFFFF));
			hex.setSelection(hex.getText().length());
		}
		updating = false;

		GradientDrawable pv = ui.rounded(background ? color : other, 16);
		pv.setStroke(Math.max(1, ui.dp(1)), ui.line);
		preview.setBackground(pv);
		preview.setTextColor(background ? other : color);

		GradientDrawable sw = ui.rounded(color, 12);
		sw.setStroke(Math.max(1, ui.dp(1)), ui.line);
		swatch.setBackground(sw);

		for (int i = 0; i < presetViews.length; i++) {
			boolean on = (presetColors[i] & 0xFFFFFF) == (color & 0xFFFFFF);
			GradientDrawable g = new GradientDrawable();
			g.setShape(GradientDrawable.OVAL);
			g.setColor(presetColors[i]);
			g.setStroke(on ? ui.dp(3) : Math.max(1, ui.dp(1)), on ? ui.accent : ui.line);
			presetViews[i].setBackground(g);
			if (on) {
				presetViews[i].setImageResource(R.drawable.rovka_rm_check);
				presetViews[i].setColorFilter(lightness(presetColors[i]) > 0.6f ? 0xFF1C1B19 : Color.WHITE);
			} else {
				presetViews[i].setImageDrawable(null);
			}
			presetViews[i].setContentDescription("#" + String.format("%06X", presetColors[i] & 0xFFFFFF));
			presetViews[i].setSelected(on);
		}
	}

	private static float lightness(int c) {
		return (0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)) / 255f;
	}

	private TextView heading(int res, int topDp) {
		TextView h = text(a, a.getString(res).toUpperCase(), 13, ui.muted, true);
		h.setLetterSpacing(0.03f);
		h.setPadding(ui.dp(2), ui.dp(topDp), 0, ui.dp(6));
		return h;
	}

	private GradientDrawable track(int[] colors) {
		GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, colors);
		g.setCornerRadius(ui.dp(7));
		g.setSize(ui.dp(100), ui.dp(14));
		return g;
	}

	private SeekBar slider(LinearLayout parent, int label, int max, GradientDrawable trackDrawable) {
		TextView l = text(a, a.getString(label), 13, ui.muted, false);
		l.setPadding(ui.dp(2), ui.dp(6), 0, 0);
		parent.addView(l);
		SeekBar sb = new SeekBar(a);
		sb.setMax(max);
		sb.setProgressDrawable(trackDrawable);
		sb.setSplitTrack(false);
		sb.setContentDescription(a.getString(label));
		GradientDrawable thumb = new GradientDrawable();
		thumb.setShape(GradientDrawable.OVAL);
		thumb.setColor(Color.WHITE);
		thumb.setStroke(ui.dp(3), 0xFF1C1B19);
		thumb.setSize(ui.dp(26), ui.dp(26));
		sb.setThumb(thumb);
		// no theme tint: it painted the color bars and the knob one flat color
		sb.setProgressTintList(null);
		sb.setProgressBackgroundTintList(null);
		sb.setSecondaryProgressTintList(null);
		sb.setThumbTintList(null);
		sb.setProgressTintMode(null);
		sb.setThumbTintMode(null);
		sb.setPadding(ui.dp(13), ui.dp(6), ui.dp(13), ui.dp(6));
		sb.setMinimumHeight(ui.dp(14));
		parent.addView(sb, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(40)));
		return sb;
	}
}
