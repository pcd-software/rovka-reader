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
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.coolreader.CoolReader;
import org.coolreader.R;
import org.coolreader.db.CRDBService;

import static org.coolreader.crengine.SupportDialog.box;
import static org.coolreader.crengine.SupportDialog.text;

/**
 * Rovka Reader: the Library tab - the books added to the app, grouped like an online catalog
 * (all books, recent, reading states, authors, series, rating), with "Add book" on top.
 * No folders: the books live in the app's own folder (see LibraryImport).
 */
public class LibraryHome extends LinearLayout {

	private final CoolReader mActivity;
	private final RovkaUi ui;
	private final LinearLayout mContent;
	private TextView mAllCount, mFavoritesCount, mReadingCount, mToReadCount, mFinishedCount;

	public LibraryHome(CoolReader activity) {
		super(activity);
		mActivity = activity;
		ui = RovkaUi.of(activity);
		setOrientation(VERTICAL);
		setBackgroundColor(ui.bg);

		ScrollView scroll = new ScrollView(activity);
		scroll.setFillViewport(true);
		mContent = box(activity, true);
		mContent.setPadding(0, 0, 0, ui.dp(24));
		scroll.addView(mContent);
		addView(scroll, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));
		addView(activity.createBottomNav(RovkaBottomNav.LIBRARY),
				new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
		final int top = ui.dp(8);
		androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(scroll, (v, insets) -> {
			int t = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.statusBars()).top;
			v.setPadding(0, top + t, 0, 0);
			return insets;
		});
		scroll.setPadding(0, top, 0, 0);
		scroll.setClipToPadding(false);
		build(-1);
		refreshCounts();
	}

	/** total < 0: not known yet (the full layout until the database answers). */
	private void build(int total) {
		BaseActivity a = mActivity;
		mContent.removeAllViews();
		mAllCount = mFavoritesCount = mReadingCount = mToReadCount = mFinishedCount = null;

		TextView title = text(a, a.getString(R.string.nav_library), 22, ui.ink, true);
		title.setPadding(ui.dp(20), ui.dp(12), ui.dp(20), ui.dp(8));
		mContent.addView(title);

		if (total == 0) {
			buildEmpty();
			return;
		}

		// search
		LinearLayout search = box(a, false);
		search.setGravity(Gravity.CENTER_VERTICAL);
		search.setPadding(ui.dp(16), 0, ui.dp(16), 0);
		search.setBackground(ui.clickable(ui.surface, 24));
		search.setClickable(true);
		search.setFocusable(true);
		search.addView(icon(R.drawable.rovka_rm_search, ui.muted, 0), iconParams(18, 10));
		search.addView(text(a, a.getString(R.string.lib_search_hint), 15, ui.muted, false));
		search.setOnClickListener(v -> LibrarySearchScreen.show(mActivity));
		mContent.addView(search, margins(new LayoutParams(LayoutParams.MATCH_PARENT, ui.dp(48)), 20, 8, 20, 0));

		// add book
		mContent.addView(addButton(), margins(new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT), 20, 12, 20, 0));

		// my books
		LinearLayout mine = group(a.getString(R.string.lib_group_mine));
		mFavoritesCount = row(mine, R.drawable.rovka_ic_heart, a.getString(R.string.lib_favorites), FileInfo.FAVORITES_TAG, true);
		mAllCount = row(mine, R.drawable.rovka_lib_books, a.getString(R.string.lib_all_books), FileInfo.TITLE_TAG, false);
		row(mine, R.drawable.rovka_as_recent, a.getString(R.string.dir_recent_books), FileInfo.RECENT_DIR_TAG, false);
		mReadingCount = row(mine, R.drawable.rovka_lib_open, a.getString(R.string.folder_name_books_by_state_reading), FileInfo.STATE_READING_TAG, false);
		mToReadCount = row(mine, R.drawable.rovka_lib_later, a.getString(R.string.folder_name_books_by_state_to_read), FileInfo.STATE_TO_READ_TAG, false);
		mFinishedCount = row(mine, R.drawable.rovka_rm_check, a.getString(R.string.folder_name_books_by_state_finished), FileInfo.STATE_FINISHED_TAG, false);

		// browse
		LinearLayout browse = group(a.getString(R.string.lib_group_browse));
		row(browse, R.drawable.rovka_lib_person, a.getString(R.string.folder_name_books_by_author), FileInfo.AUTHORS_TAG, true);
		row(browse, R.drawable.rovka_lib_stack, a.getString(R.string.folder_name_books_by_series), FileInfo.SERIES_TAG, false);
		row(browse, R.drawable.rovka_as_star, a.getString(R.string.folder_name_books_by_rating), FileInfo.RATING_TAG, false);
		if (total > 0)
			mAllCount.setText(String.valueOf(total));
	}

	private void buildEmpty() {
		BaseActivity a = mActivity;
		LinearLayout box = box(a, true);
		box.setGravity(Gravity.CENTER_HORIZONTAL);
		box.setPadding(ui.dp(36), ui.dp(72), ui.dp(36), 0);

		ImageView ic = icon(R.drawable.rovka_lib_books, ui.accent, 24);
		ic.setBackground(ui.rounded(ui.accentSoft, 44));
		box.addView(ic, new LayoutParams(ui.dp(88), ui.dp(88)));

		TextView t = text(a, a.getString(R.string.lib_empty_title), 20, ui.ink, true);
		t.setGravity(Gravity.CENTER);
		box.addView(t, margins(new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT), 0, 16, 0, 0));
		TextView s = text(a, a.getString(R.string.lib_empty_text), 15, ui.muted, false);
		s.setGravity(Gravity.CENTER);
		s.setLineSpacing(0, 1.2f);
		box.addView(s, margins(new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT), 0, 10, 0, 0));

		TextView add = SupportDialog.pillButton(a, ui, a.getString(R.string.lib_add_book), true);
		add.setCompoundDrawablesRelativeWithIntrinsicBounds(tinted(R.drawable.rovka_rm_plus, ui.onAccent), null, null, null);
		add.setCompoundDrawablePadding(ui.dp(10));
		add.setOnClickListener(v -> LibraryImport.pick(mActivity));
		box.addView(add, margins(new LayoutParams(LayoutParams.WRAP_CONTENT, ui.dp(52)), 0, 24, 0, 0));

		TextView cat = text(a, a.getString(R.string.lib_empty_catalogs), 15, ui.accent, true);
		cat.setGravity(Gravity.CENTER);
		cat.setPadding(ui.dp(20), 0, ui.dp(20), 0);
		cat.setBackground(ui.clickable(Color.TRANSPARENT, 24));
		cat.setClickable(true);
		cat.setOnClickListener(v -> mActivity.showOnlineCatalogs());
		box.addView(cat, margins(new LayoutParams(LayoutParams.WRAP_CONTENT, ui.dp(48)), 0, 6, 0, 0));

		TextView hint = text(a, a.getString(R.string.lib_empty_hint), 13, ui.muted, false);
		hint.setGravity(Gravity.CENTER);
		hint.setLineSpacing(0, 1.2f);
		box.addView(hint, margins(new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT), 0, 10, 0, 0));
		mContent.addView(box);
	}

	private View addButton() {
		BaseActivity a = mActivity;
		LinearLayout b = box(a, false);
		b.setGravity(Gravity.CENTER_VERTICAL);
		b.setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(14));
		b.setBackground(ui.clickable(ui.accent, 18));
		b.setClickable(true);
		b.setFocusable(true);
		ImageView ic = icon(R.drawable.rovka_rm_plus, ui.onAccent, 9);
		ic.setBackground(ui.rounded((ui.onAccent & 0x00FFFFFF) | 0x2E000000, 20));
		b.addView(ic, iconParams(40, 14));
		LinearLayout texts = box(a, true);
		texts.addView(text(a, a.getString(R.string.lib_add_book), 16, ui.onAccent, true));
		TextView sub = text(a, a.getString(R.string.lib_add_book_sub), 13, ui.onAccent, false);
		sub.setAlpha(0.85f);
		texts.addView(sub);
		b.addView(texts, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
		b.setOnClickListener(v -> LibraryImport.pick(mActivity));
		return b;
	}

	private LinearLayout group(String title) {
		BaseActivity a = mActivity;
		TextView h = text(a, title.toUpperCase(), 13, ui.muted, true);
		h.setLetterSpacing(0.03f);
		h.setPadding(ui.dp(24), ui.dp(22), ui.dp(24), ui.dp(8));
		mContent.addView(h);
		LinearLayout card = box(a, true);
		card.setBackground(ui.rounded(ui.surface, 18));
		card.setClipToOutline(true);
		mContent.addView(card, margins(new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT), 20, 0, 20, 0));
		return card;
	}

	/** One row of a group; returns its count label (empty until counted). */
	private TextView row(LinearLayout card, int iconRes, String name, final String tag, boolean first) {
		BaseActivity a = mActivity;
		if (!first) {
			View line = new View(a);
			line.setBackgroundColor(ui.line);
			card.addView(line, new LayoutParams(LayoutParams.MATCH_PARENT, Math.max(1, ui.dp(1) / 2 + 1)));
		}
		LinearLayout r = box(a, false);
		r.setGravity(Gravity.CENTER_VERTICAL);
		r.setPadding(ui.dp(14), ui.dp(8), ui.dp(14), ui.dp(8));
		r.setMinimumHeight(ui.dp(56));
		r.setBackground(ui.clickable(Color.TRANSPARENT, 0));
		r.setClickable(true);
		r.setFocusable(true);
		ImageView ic = icon(iconRes, ui.accent, 9);
		ic.setBackground(ui.rounded(ui.accentSoft, 18));
		r.addView(ic, iconParams(36, 14));
		TextView n = text(a, name, 15, ui.ink, true);
		n.setSingleLine(true);
		n.setEllipsize(TextUtils.TruncateAt.END);
		r.addView(n, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
		TextView count = text(a, "", 13, ui.muted, false);
		count.setPadding(ui.dp(8), 0, ui.dp(4), 0);
		r.addView(count);
		r.addView(icon(R.drawable.rovka_rm_chev_right, ui.muted, 0), new LayoutParams(ui.dp(18), ui.dp(18)));
		r.setOnClickListener(v -> open(tag));
		card.addView(r, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
		return count;
	}

	private void open(String tag) {
		Scanner scanner = Services.getScanner();
		if (scanner == null)
			return;
		if (FileInfo.RECENT_DIR_TAG.equals(tag)) {
			mActivity.showRecentBooks();
			return;
		}
		FileInfo dir = scanner.pathToFileInfo(tag);
		if (dir != null)
			mActivity.showDirectory(dir);
	}

	/** Counts from the database: all books (or the empty screen), and the reading states. */
	public void refreshCounts() {
		CRDBService.LocalBinder db = mActivity.getDB();
		if (db == null)
			return;
		FileInfo tmp = new FileInfo();
		tmp.isDirectory = true;
		db.loadTitleList(tmp, parent -> {
			int total = parent != null ? parent.fileCount() : 0;
			boolean wasEmpty = mAllCount == null;
			if ((total == 0) != wasEmpty)
				build(total);	// switch between the empty screen and the list
			if (mAllCount != null)
				mAllCount.setText(total > 0 ? String.valueOf(total) : "");
		});
		db.loadFavoriteBooks(list -> {
			if (mFavoritesCount != null)
				mFavoritesCount.setText(list != null && list.size() > 0 ? String.valueOf(list.size()) : "");
		});
		countState(db, FileInfo.STATE_READING, () -> mReadingCount);
		countState(db, FileInfo.STATE_TO_READ, () -> mToReadCount);
		countState(db, FileInfo.STATE_FINISHED, () -> mFinishedCount);
	}

	private interface Label {
		TextView get();
	}

	private void countState(CRDBService.LocalBinder db, int state, Label label) {
		db.loadBooksByState(state, list -> {
			TextView t = label.get();
			if (t != null)
				t.setText(list != null && list.size() > 0 ? String.valueOf(list.size()) : "");
		});
	}

	/** A tinted line icon scaled into its view; paddingDp leaves room around it (in a circle). */
	private ImageView icon(int res, int color, int paddingDp) {
		ImageView ic = new ImageView(mActivity);
		ic.setImageDrawable(tinted(res, color));
		ic.setScaleType(ImageView.ScaleType.FIT_CENTER);
		ic.setPadding(ui.dp(paddingDp), ui.dp(paddingDp), ui.dp(paddingDp), ui.dp(paddingDp));
		ic.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
		return ic;
	}

	private android.graphics.drawable.Drawable tinted(int res, int color) {
		android.graphics.drawable.Drawable d = androidx.core.content.ContextCompat.getDrawable(mActivity, res);
		if (d == null)
			return null;
		d = d.mutate();
		d.setTint(color);
		return d;
	}

	private LayoutParams iconParams(int sizeDp, int rightMarginDp) {
		LayoutParams lp = new LayoutParams(ui.dp(sizeDp), ui.dp(sizeDp));
		lp.setMarginEnd(ui.dp(rightMarginDp));
		return lp;
	}

	private LayoutParams margins(LayoutParams lp, int l, int t, int r, int b) {
		lp.setMargins(ui.dp(l), ui.dp(t), ui.dp(r), ui.dp(b));
		return lp;
	}
}
