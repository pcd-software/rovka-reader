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
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.coolreader.CoolReader;
import org.coolreader.R;
import org.coolreader.db.CRDBService;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Locale;

import static org.coolreader.crengine.SupportDialog.box;
import static org.coolreader.crengine.SupportDialog.text;

/**
 * Rovka Reader: search among the books of the library - one field, hits while typing, accents
 * do not matter ("gardonyi" finds Gárdonyi). Matches title, authors, series and file name.
 * Replaces the old BookSearchDialog (separate author / title / series / file fields).
 */
public class LibrarySearchScreen {

	private static final int MAX_HITS = 100;

	private final CoolReader mActivity;
	private final RovkaUi ui;
	private Dialog mDialog;
	private EditText mEdit;
	private View mClear;
	private TextView mHint, mCount;
	private LinearLayout mNone, mList;
	private final ArrayList<FileInfo> mBooks = new ArrayList<>();
	private final ArrayList<String> mKeys = new ArrayList<>();
	private boolean mLoaded;
	private final ArrayList<ImageView> mCovers = new ArrayList<>();
	private final CoverpageManager.CoverpageReadyListener mCoverListener = files -> {
		for (ImageView v : mCovers)
			v.invalidate();
	};

	public static void show(CoolReader activity) {
		new LibrarySearchScreen(activity).open();
	}

	private LibrarySearchScreen(CoolReader activity) {
		mActivity = activity;
		ui = RovkaUi.of(activity);
	}

	private void open() {
		Dialog d = new Dialog(mActivity);
		d.requestWindowFeature(Window.FEATURE_NO_TITLE);
		mDialog = d;

		LinearLayout root = box(mActivity, true);
		root.setBackgroundColor(ui.bg);

		// --- top bar: back + field ---
		LinearLayout bar = box(mActivity, false);
		bar.setGravity(Gravity.CENTER_VERTICAL);
		bar.setPadding(ui.dp(6), ui.dp(10), ui.dp(12), ui.dp(6));
		ImageButton back = iconButton(R.drawable.rovka_rm_back_arrow, R.string.search_back);
		back.setOnClickListener(v -> d.dismiss());
		bar.addView(back, new LinearLayout.LayoutParams(ui.dp(44), ui.dp(44)));

		LinearLayout field = box(mActivity, false);
		field.setGravity(Gravity.CENTER_VERTICAL);
		field.setPadding(ui.dp(14), 0, ui.dp(4), 0);
		android.graphics.drawable.GradientDrawable fb = ui.rounded(ui.surface, 24);
		fb.setStroke(ui.dp(2), ui.accent);
		field.setBackground(fb);
		ImageView glass = new ImageView(mActivity);
		glass.setImageResource(R.drawable.rovka_rm_search);
		glass.setColorFilter(ui.muted);
		LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(ui.dp(18), ui.dp(18));
		glp.rightMargin = ui.dp(8);
		field.addView(glass, glp);

		mEdit = new EditText(mActivity);
		mEdit.setBackground(null);
		mEdit.setSingleLine(true);
		mEdit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
		mEdit.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
		mEdit.setTextSize(16);
		mEdit.setTextColor(ui.ink);
		mEdit.setHintTextColor(ui.muted);
		mEdit.setHint(R.string.lsearch_hint);
		mEdit.setPadding(0, 0, 0, 0);
		mEdit.setContentDescription(mActivity.getString(R.string.lib_search_hint));
		mEdit.setOnEditorActionListener((v, actionId, event) -> {
			hideKeyboard();
			return true;
		});
		mEdit.addTextChangedListener(new TextWatcher() {
			@Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
			@Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
			@Override public void afterTextChanged(Editable s) {
				update();
			}
		});
		field.addView(mEdit, new LinearLayout.LayoutParams(0, ui.dp(44), 1f));
		ImageButton clear = iconButton(R.drawable.rovka_rm_close, R.string.lsearch_clear);
		clear.setOnClickListener(v -> mEdit.setText(""));
		mClear = clear;
		field.addView(clear, new LinearLayout.LayoutParams(ui.dp(40), ui.dp(40)));
		bar.addView(field, new LinearLayout.LayoutParams(0, ui.dp(48), 1f));
		root.addView(bar);

		// --- body ---
		ScrollView scroll = new ScrollView(mActivity);
		LinearLayout body = box(mActivity, true);
		body.setPadding(0, 0, 0, ui.dp(24));

		mHint = text(mActivity, mActivity.getString(R.string.lsearch_intro), 15, ui.muted, false);
		mHint.setGravity(Gravity.CENTER);
		mHint.setLineSpacing(0, 1.2f);
		mHint.setPadding(ui.dp(36), ui.dp(40), ui.dp(36), 0);
		body.addView(mHint);

		mNone = box(mActivity, true);
		mNone.setGravity(Gravity.CENTER_HORIZONTAL);
		mNone.setPadding(ui.dp(36), ui.dp(40), ui.dp(36), 0);
		body.addView(mNone);

		mCount = text(mActivity, "", 13, ui.muted, true);
		mCount.setLetterSpacing(0.03f);
		mCount.setPadding(ui.dp(24), ui.dp(10), ui.dp(24), ui.dp(6));
		body.addView(mCount);

		mList = box(mActivity, true);
		mList.setPadding(ui.dp(16), 0, ui.dp(16), 0);
		body.addView(mList);

		scroll.addView(body);
		scroll.setOnTouchListener((v, e) -> {
			hideKeyboard();
			return false;
		});
		root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

		d.setContentView(root);
		Window w = d.getWindow();
		if (w != null) {
			w.setBackgroundDrawable(new ColorDrawable(ui.bg));
			w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
			w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
					| WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
			if (android.os.Build.VERSION.SDK_INT >= 30) {
				// edge to edge: keep the field below the status bar and the list above the keyboard
				w.setDecorFitsSystemWindows(false);
				root.setOnApplyWindowInsetsListener((v, insets) -> {
					android.graphics.Insets top = insets.getInsets(android.view.WindowInsets.Type.statusBars());
					android.graphics.Insets bottom = insets.getInsets(android.view.WindowInsets.Type.ime() | android.view.WindowInsets.Type.navigationBars());
					v.setPadding(0, top.top, 0, bottom.bottom);
					return insets;
				});
			}
		}
		Services.getCoverpageManager().addCoverpageReadyListener(mCoverListener);
		d.setOnDismissListener(x -> Services.getCoverpageManager().removeCoverpageReadyListener(mCoverListener));
		d.show();
		mEdit.requestFocus();
		update();
		load();
	}

	/** All books of the library from the database, once. */
	private void load() {
		CRDBService.LocalBinder db = mActivity.getDB();
		if (db == null) {
			mLoaded = true;
			return;
		}
		FileInfo tmp = new FileInfo();
		tmp.isDirectory = true;
		db.loadTitleList(tmp, parent -> {
			mBooks.clear();
			mKeys.clear();
			if (parent != null) {
				for (int i = 0; i < parent.fileCount(); i++) {
					FileInfo f = parent.getFile(i);
					mBooks.add(f);
					mKeys.add(fold(join(f.title, f.authors, f.series, f.filename)));
				}
			}
			mLoaded = true;
			update();
		});
	}

	private static String join(String... parts) {
		StringBuilder sb = new StringBuilder();
		for (String p : parts)
			if (p != null)
				sb.append(p.replace('|', ' ')).append(' ');
		return sb.toString();
	}

	/** Lower case, without accents: "Gárdonyi" -> "gardonyi". */
	static String fold(String s) {
		if (s == null)
			return "";
		String n = Normalizer.normalize(s, Normalizer.Form.NFD);
		StringBuilder sb = new StringBuilder(n.length());
		for (int i = 0; i < n.length(); i++) {
			char c = n.charAt(i);
			if (Character.getType(c) != Character.NON_SPACING_MARK)
				sb.append(c);
		}
		return sb.toString().toLowerCase(Locale.ROOT);
	}

	private void update() {
		String q = mEdit.getText().toString().trim();
		mClear.setVisibility(q.isEmpty() ? View.INVISIBLE : View.VISIBLE);
		mList.removeAllViews();
		mCovers.clear();
		mNone.removeAllViews();
		if (q.length() < 2 || !mLoaded) {
			mHint.setVisibility(View.VISIBLE);
			mNone.setVisibility(View.GONE);
			mCount.setVisibility(View.GONE);
			return;
		}
		mHint.setVisibility(View.GONE);
		// every word must match somewhere: "jokai arany" finds Jókai's "Az arany ember"
		String[] words = fold(q).split("\\s+");
		ArrayList<FileInfo> hits = new ArrayList<>();
		for (int i = 0; i < mBooks.size() && hits.size() < MAX_HITS; i++) {
			String key = mKeys.get(i);
			boolean all = true;
			for (String wd : words)
				if (!wd.isEmpty() && !key.contains(wd)) {
					all = false;
					break;
				}
			if (all)
				hits.add(mBooks.get(i));
		}
		if (hits.isEmpty()) {
			mCount.setVisibility(View.GONE);
			mNone.setVisibility(View.VISIBLE);
			TextView t = text(mActivity, mActivity.getString(R.string.lsearch_none_title), 17, ui.ink, true);
			t.setGravity(Gravity.CENTER);
			mNone.addView(t);
			TextView s = text(mActivity, mActivity.getString(R.string.lsearch_none_text, q), 15, ui.muted, false);
			s.setGravity(Gravity.CENTER);
			s.setLineSpacing(0, 1.2f);
			s.setPadding(0, ui.dp(6), 0, 0);
			mNone.addView(s);
			TextView cat = text(mActivity, mActivity.getString(R.string.lsearch_in_catalogs), 15, ui.accent, true);
			cat.setGravity(Gravity.CENTER);
			cat.setPadding(ui.dp(20), 0, ui.dp(20), 0);
			cat.setBackground(ui.clickable(Color.TRANSPARENT, 24));
			cat.setClickable(true);
			cat.setOnClickListener(v -> {
				mDialog.dismiss();
				mActivity.showOnlineCatalogs();
			});
			LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(48));
			clp.topMargin = ui.dp(10);
			mNone.addView(cat, clp);
			return;
		}
		mNone.setVisibility(View.GONE);
		mCount.setVisibility(View.VISIBLE);
		mCount.setText(mActivity.getResources().getQuantityString(R.plurals.lsearch_count, hits.size(), hits.size()).toUpperCase());
		for (FileInfo f : hits)
			mList.addView(row(f));
	}

	private View row(final FileInfo f) {
		LinearLayout r = box(mActivity, false);
		r.setGravity(Gravity.CENTER_VERTICAL);
		r.setPadding(ui.dp(8), ui.dp(8), ui.dp(8), ui.dp(8));
		r.setBackground(ui.clickable(ui.surface, 14));
		r.setClickable(true);
		r.setFocusable(true);

		ImageView cover = new ImageView(mActivity);
		cover.setScaleType(ImageView.ScaleType.FIT_CENTER);
		int cw = ui.dp(52), ch = ui.dp(78);
		try {
			cover.setImageDrawable(Services.getCoverpageManager().getCoverpageDrawableFor(mActivity.getDB(), f, cw, ch));
		} catch (Exception ignored) {
		}
		mCovers.add(cover);
		LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(cw, ch);
		cp.setMarginEnd(ui.dp(14));
		r.addView(cover, cp);

		LinearLayout texts = box(mActivity, true);
		TextView title = text(mActivity, f.getTitleOrFileName(), 15, ui.ink, true);
		title.setMaxLines(2);
		title.setEllipsize(TextUtils.TruncateAt.END);
		texts.addView(title);
		String authors = f.authors != null ? Utils.formatAuthors(f.authors) : null;
		String series = f.series != null && f.series.length() > 0 ? Utils.formatSeries(f.series, f.seriesNumber) : null;
		String sub = authors != null && authors.length() > 0 ? (series != null ? authors + " · " + series : authors) : series;
		if (sub != null && sub.length() > 0) {
			TextView a = text(mActivity, sub, 13, ui.muted, false);
			a.setSingleLine(true);
			a.setEllipsize(TextUtils.TruncateAt.END);
			a.setPadding(0, ui.dp(2), 0, 0);
			texts.addView(a);
		}
		String state = state(f);
		if (state.length() > 0) {
			TextView s = text(mActivity, state, 12, ui.accent, true);
			s.setPadding(0, ui.dp(2), 0, 0);
			texts.addView(s);
		}
		r.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

		r.setOnClickListener(v -> {
			mDialog.dismiss();
			mActivity.loadDocument(f, true);
		});
		r.setOnLongClickListener(v -> {
			new BookDetailsDialog(mActivity, BookDetailsDialog.forLocal(mActivity, f, false)).show();
			return true;
		});
		LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
		lp.bottomMargin = ui.dp(8);
		r.setLayoutParams(lp);
		return r;
	}

	/** "18% · nov. 22.", "Finished" or "To read" - like the library list. */
	private String state(FileInfo f) {
		if (f.getReadingState() == FileInfo.STATE_FINISHED)
			return mActivity.getString(R.string.be_state_finished);
		Bookmark pos = Services.getHistory() != null ? Services.getHistory().getLastPos(f) : null;
		if (pos != null && pos.getPercent() > 0)
			return (pos.getPercent() / 100) + "%" + (pos.getTimeStamp() > 0 ? " · " + Utils.formatDate(mActivity, pos.getTimeStamp()) : "");
		if (f.getReadingState() == FileInfo.STATE_TO_READ)
			return mActivity.getString(R.string.be_state_toread);
		return "";
	}

	private ImageButton iconButton(int res, int desc) {
		ImageButton b = new ImageButton(mActivity);
		b.setImageResource(res);
		b.setColorFilter(ui.ink);
		b.setBackground(ui.clickable(Color.TRANSPARENT, 22));
		b.setContentDescription(mActivity.getString(desc));
		b.setScaleType(ImageView.ScaleType.CENTER);
		return b;
	}

	private void hideKeyboard() {
		InputMethodManager imm = (InputMethodManager) mActivity.getSystemService(android.content.Context.INPUT_METHOD_SERVICE);
		if (imm != null && mEdit != null)
			imm.hideSoftInputFromWindow(mEdit.getWindowToken(), 0);
	}
}
