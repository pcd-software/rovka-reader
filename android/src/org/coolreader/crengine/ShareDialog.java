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
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.text.Html;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import org.coolreader.R;

import static org.coolreader.crengine.SupportDialog.box;
import static org.coolreader.crengine.SupportDialog.text;

/**
 * Rovka Reader: share what I am reading - title, author and, as chosen, where I am, a short description,
 * a "more about it" link (a Google search on moly.hu / Goodreads) and a line about the app.
 * The text goes to Android's own share sheet: e-mail, Messenger, WhatsApp, SMS...
 */
public class ShareDialog {

	private static final int DESCRIPTION_MAX = 500;
	private static final String PREFS = "rovka_share";

	/** The book to share. percent: 1/100 %, below 0 when not known (e.g. a catalog entry). */
	public static class Book {
		public String title;
		public String authors;		// for display, already formatted
		public String series;
		public String description;
		public int percent = -1;

		public Book(String title, String authors, String series, String description, int percent) {
			this.title = title;
			this.authors = authors;
			this.series = series;
			this.description = description;
			this.percent = percent;
		}

		/** A book opened in the reader (or on the device). */
		public static Book of(FileInfo fi, int percent) {
			String title = !Utils.empty(fi.title) ? fi.title : fi.getFileNameToDisplay();
			return new Book(title, Utils.formatAuthors(fi.authors, fi.language), Utils.formatSeries(fi.series, fi.seriesNumber),
					fi.description, percent);
		}
	}

	private final BaseActivity mActivity;
	private final RovkaUi ui;
	private final Book mBook;
	private final SharedPreferences mPrefs;
	private final boolean mPlayListed;
	private Dialog mDialog;
	private TextView mPreview;

	public static void show(BaseActivity activity, Book book) {
		if (book == null || Utils.empty(book.title))
			return;
		new ShareDialog(activity, book).open();
	}

	private ShareDialog(BaseActivity activity, Book book) {
		mActivity = activity;
		ui = RovkaUi.of(activity);
		mBook = book;
		mPrefs = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
		mPlayListed = activity.getResources().getBoolean(R.bool.rovka_play_listed);
	}

	// ===================== the message =====================

	private boolean opt(String key, boolean def) {
		return mPrefs.getBoolean(key, def);
	}

	/** Below 1% (just opened) the line is left out. */
	private boolean hasProgress() {
		return mBook.percent >= 100;
	}

	private int roundedPercent() {
		return Math.min(100, Math.round(mBook.percent / 100f));
	}

	private boolean hasDescription() {
		return shortDescription() != null;
	}

	/** The text that is sent. */
	String message() {
		StringBuilder sb = new StringBuilder();
		sb.append(mBook.title);
		if (!Utils.empty(mBook.authors))
			sb.append(" – ").append(mBook.authors);
		if (!Utils.empty(mBook.series))
			sb.append('\n').append(mActivity.getString(R.string.share_series, mBook.series));
		if (hasProgress() && opt("progress", true)) {
			sb.append('\n');
			if (mBook.percent >= ReadingStats.FINISH_PERCENT)
				sb.append(mActivity.getString(R.string.share_finished));
			else
				sb.append(mActivity.getString(R.string.share_progress, roundedPercent()));
		}
		String desc = shortDescription();
		if (desc != null && opt("description", false))
			sb.append("\n\n").append(desc);
		boolean link = opt("link", true);
		boolean rovka = mPlayListed && opt("rovka", true);
		if (link || rovka)
			sb.append('\n');
		if (link)
			sb.append('\n').append(mActivity.getString(R.string.share_more)).append('\n').append(moreUrl());
		if (rovka)
			sb.append('\n').append(mActivity.getString(R.string.share_rovka)).append('\n').append(playUrl());
		return sb.toString();
	}

	private String subject() {
		return mBook.title + (!Utils.empty(mBook.authors) ? " – " + mBook.authors : "");
	}

	/** The description as plain text, at most about 500 characters, cut at a word. */
	private String shortDescription() {
		String s = mBook.description;
		if (Utils.empty(s))
			return null;
		if (s.indexOf('<') >= 0 || s.indexOf('&') >= 0)
			s = Html.fromHtml(s, Html.FROM_HTML_MODE_COMPACT).toString();
		s = s.replaceAll("\\s+", " ").trim();
		if (s.length() == 0 || s.equalsIgnoreCase("null"))
			return null;
		if (s.length() > DESCRIPTION_MAX) {
			int cut = s.lastIndexOf(' ', DESCRIPTION_MAX);
			if (cut < DESCRIPTION_MAX / 2)
				cut = DESCRIPTION_MAX;
			s = s.substring(0, cut).replaceAll("[\\s,;:.–-]+$", "") + "…";
		}
		return s;
	}

	/**
	 * moly.hu (Hungarian) or Goodreads cannot be linked directly: a Google search limited to that site.
	 * Kept short and readable in a chat: the title and the first word of the first author (the family name
	 * of a Hungarian author), "+" between the words, only accented letters encoded.
	 */
	private String moreUrl() {
		StringBuilder q = new StringBuilder(mBook.title);
		if (!Utils.empty(mBook.authors)) {
			String first = mBook.authors.split(",")[0].trim();
			String[] words = first.split("\\s+");
			boolean hungarian = mActivity.getString(R.string.share_more_site).endsWith(".hu");
			String name = hungarian ? words[0] : words[words.length - 1];
			if (name.length() > 1 && !mBook.title.toLowerCase().contains(name.toLowerCase()))
				q.append(' ').append(name);
		}
		StringBuilder url = new StringBuilder("https://www.google.com/search?q=site:")
				.append(mActivity.getString(R.string.share_more_site));
		for (String w : q.toString().replaceAll("[\"“”„]", "").trim().split("\\s+")) {
			if (w.length() > 0)
				url.append('+').append(Uri.encode(w));
		}
		return url.toString();
	}

	private String playUrl() {
		return "https://play.google.com/store/apps/details?id=" + mActivity.getPackageName();
	}

	// ===================== the sheet =====================

	private void open() {
		Dialog d = new Dialog(mActivity);
		d.requestWindowFeature(Window.FEATURE_NO_TITLE);
		mDialog = d;

		LinearLayout sheet = box(mActivity, true);
		sheet.setPadding(ui.dp(20), ui.dp(10), ui.dp(20), ui.dp(24));
		android.graphics.drawable.GradientDrawable bg = ui.rounded(ui.surface, 0);
		float r = ui.dp(24);
		bg.setCornerRadii(new float[] { r, r, r, r, 0, 0, 0, 0 });
		sheet.setBackground(bg);

		View handle = new View(mActivity);
		handle.setBackground(ui.rounded(ui.line, 2));
		LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(ui.dp(36), ui.dp(4));
		hlp.gravity = Gravity.CENTER_HORIZONTAL;
		sheet.addView(handle, hlp);

		LinearLayout head = box(mActivity, false);
		head.setGravity(Gravity.CENTER_VERTICAL);
		head.setPadding(0, ui.dp(8), 0, ui.dp(6));
		TextView title = text(mActivity, mActivity.getString(R.string.share_title), 18, ui.ink, true);
		head.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		ImageButton close = new ImageButton(mActivity);
		close.setImageResource(R.drawable.rovka_ic_close);
		close.setColorFilter(ui.muted);
		close.setBackground(ui.clickable(Color.TRANSPARENT, 22));
		close.setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12));
		close.setScaleType(ImageView.ScaleType.FIT_CENTER);
		close.setContentDescription(mActivity.getString(R.string.share_close));
		close.setOnClickListener(v -> d.dismiss());
		head.addView(close, new LinearLayout.LayoutParams(ui.dp(44), ui.dp(44)));
		sheet.addView(head);

		// preview (scrolls if the description makes it long)
		LinearLayout previewBox = box(mActivity, true);
		previewBox.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(14));
		previewBox.setBackground(ui.rounded(ui.bg, 16));
		TextView label = text(mActivity, mActivity.getString(R.string.share_preview).toUpperCase(), 12, ui.muted, true);
		label.setLetterSpacing(0.03f);
		label.setPadding(0, 0, 0, ui.dp(6));
		previewBox.addView(label);
		mPreview = text(mActivity, "", 14, ui.ink, false);
		mPreview.setLineSpacing(0, 1.12f);
		mPreview.setTextIsSelectable(true);
		previewBox.addView(mPreview);
		ScrollView previewScroll = new ScrollView(mActivity);
		previewScroll.addView(previewBox);
		int maxPreview = (int) (mActivity.getResources().getDisplayMetrics().heightPixels * 0.32f);
		LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
		sheet.addView(new MaxHeightFrame(mActivity, previewScroll, maxPreview), plp);

		// choices
		LinearLayout options = box(mActivity, true);
		options.setPadding(0, ui.dp(6), 0, 0);
		if (hasProgress()) {
			String sub = mBook.percent >= ReadingStats.FINISH_PERCENT
					? mActivity.getString(R.string.share_opt_progress_done) : roundedPercent() + "%";
			addOption(options, "progress", true, R.string.share_opt_progress, sub);
		}
		if (hasDescription())
			addOption(options, "description", false, R.string.share_opt_description,
					mActivity.getString(R.string.share_opt_description_sub));
		addOption(options, "link", true, R.string.share_opt_link, mActivity.getString(R.string.share_opt_link_sub));
		if (mPlayListed)
			addOption(options, "rovka", true, R.string.share_opt_rovka, mActivity.getString(R.string.share_opt_rovka_sub));
		sheet.addView(options);

		LinearLayout go = box(mActivity, false);
		go.setGravity(Gravity.CENTER);
		go.setClickable(true);
		go.setFocusable(true);
		go.setBackground(ui.clickable(ui.accent, 26));
		ImageView gi = new ImageView(mActivity);
		gi.setImageResource(R.drawable.rovka_ic_share);
		gi.setColorFilter(ui.onAccent);
		LinearLayout.LayoutParams gilp = new LinearLayout.LayoutParams(ui.dp(20), ui.dp(20));
		gilp.rightMargin = ui.dp(10);
		go.addView(gi, gilp);
		go.addView(text(mActivity, mActivity.getString(R.string.share_go), 16, ui.onAccent, true));
		go.setOnClickListener(v -> {
			d.dismiss();
			send();
		});
		LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(52));
		glp.topMargin = ui.dp(12);
		sheet.addView(go, glp);
		TextView hint = text(mActivity, mActivity.getString(R.string.share_hint), 12, ui.muted, false);
		hint.setGravity(Gravity.CENTER);
		hint.setPadding(0, ui.dp(8), 0, 0);
		sheet.addView(hint);

		updatePreview();
		d.setContentView(sheet);
		d.setCanceledOnTouchOutside(true);
		Window w = d.getWindow();
		if (w != null) {
			w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
			w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
			w.setGravity(Gravity.BOTTOM);
			w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
			w.setDimAmount(0.4f);
		}
		d.show();
	}

	private void addOption(LinearLayout parent, String key, boolean def, int title, String sub) {
		if (parent.getChildCount() > 0) {
			View line = new View(mActivity);
			line.setBackgroundColor(ui.track);
			parent.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, ui.dp(1))));
		}
		LinearLayout row = box(mActivity, false);
		row.setGravity(Gravity.CENTER_VERTICAL);
		row.setPadding(ui.dp(2), ui.dp(8), 0, ui.dp(8));
		LinearLayout t = box(mActivity, true);
		t.addView(text(mActivity, mActivity.getString(title), 15, ui.ink, true));
		t.addView(text(mActivity, sub, 13, ui.muted, false));
		row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		Switch sw = new Switch(mActivity);
		sw.setChecked(opt(key, def));
		sw.setThumbTintList(ColorStateList.valueOf(Color.WHITE));
		sw.setTrackTintList(new ColorStateList(new int[][] { { android.R.attr.state_checked }, {} }, new int[] { ui.accent, ui.line }));
		sw.setContentDescription(mActivity.getString(title));
		sw.setOnCheckedChangeListener((b, on) -> {
			mPrefs.edit().putBoolean(key, on).apply();
			updatePreview();
		});
		row.addView(sw);
		row.setOnClickListener(v -> sw.toggle());
		parent.addView(row);
	}

	private void updatePreview() {
		if (mPreview != null)
			mPreview.setText(message());
	}

	private void send() {
		Intent intent = new Intent(Intent.ACTION_SEND);
		intent.setType("text/plain");
		intent.putExtra(Intent.EXTRA_SUBJECT, subject());
		intent.putExtra(Intent.EXTRA_TEXT, message());
		try {
			mActivity.startActivity(Intent.createChooser(intent, mActivity.getString(R.string.share_title)));
		} catch (Exception e) {
			mActivity.showToast(R.string.share_no_app);
		}
	}

	/** Holds its child at no more than the given height (the preview scrolls past it). */
	private static class MaxHeightFrame extends android.widget.FrameLayout {
		private final int mMax;

		MaxHeightFrame(Context c, View child, int max) {
			super(c);
			mMax = max;
			addView(child);
		}

		@Override
		protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
			super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(mMax, MeasureSpec.AT_MOST));
		}
	}
}
