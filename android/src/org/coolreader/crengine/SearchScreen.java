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
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.KeyEvent;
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

import org.coolreader.R;

import java.util.ArrayList;

import static org.coolreader.crengine.SupportDialog.box;
import static org.coolreader.crengine.SupportDialog.text;

/**
 * Rovka Reader: search in the book - a full screen with the search field, a case switch,
 * the "Search" button and the earlier searches of this book. It searches forward from the current
 * page; when found it closes and the {@link SearchNavBar} steps between the hits.
 */
public class SearchScreen {

	private static final String PREFS = "rovka_search";
	private static final String KEY_CASE = "case_sensitive";
	private static final int MAX_RECENT = 10;

	private final BaseActivity mActivity;
	private final ReaderView mReader;
	private final RovkaUi ui;
	private final boolean mDark;
	private Dialog mDialog;
	private EditText mEdit;
	private View mClear, mSearchBlock;
	private TextView mCaseChip, mNoHits;
	private LinearLayout mRecentBox;
	private View mRecentTitle;
	private boolean mCase;
	private boolean mBusy;
	private boolean mFound;

	public static void show(BaseActivity activity, ReaderView reader, String initialText) {
		new SearchScreen(activity, reader).open(initialText);
	}

	private SearchScreen(BaseActivity activity, ReaderView reader) {
		mActivity = activity;
		mReader = reader;
		mDark = reader.isNightMode();
		ui = RovkaUi.of(activity, mDark);
		mCase = prefs(activity).getBoolean(KEY_CASE, false);
	}

	private static SharedPreferences prefs(Context ctx) {
		return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
	}

	private void open(String initialText) {
		Dialog d = new Dialog(mActivity);
		d.requestWindowFeature(Window.FEATURE_NO_TITLE);
		mDialog = d;

		LinearLayout root = box(mActivity, true);
		root.setBackgroundColor(ui.surface);

		// --- top bar: back + field ---
		LinearLayout bar = box(mActivity, false);
		bar.setGravity(Gravity.CENTER_VERTICAL);
		bar.setPadding(ui.dp(6), ui.dp(10), ui.dp(12), ui.dp(6));
		ImageButton back = iconButton(R.drawable.rovka_rm_back_arrow, R.string.search_back, ui.ink);
		back.setOnClickListener(v -> d.dismiss());
		bar.addView(back, new LinearLayout.LayoutParams(ui.dp(44), ui.dp(44)));

		LinearLayout field = box(mActivity, false);
		field.setGravity(Gravity.CENTER_VERTICAL);
		field.setPadding(ui.dp(14), 0, ui.dp(4), 0);
		field.setBackground(ui.rounded(chip(), 23));
		ImageView glass = new ImageView(mActivity);
		glass.setImageResource(R.drawable.rovka_rm_search);
		glass.setColorFilter(ui.muted);
		LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(ui.dp(18), ui.dp(18));
		glp.rightMargin = ui.dp(8);
		field.addView(glass, glp);

		mEdit = new EditText(mActivity);
		mEdit.setBackground(null);
		mEdit.setSingleLine(true);
		mEdit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_AUTO_CORRECT);
		mEdit.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
		mEdit.setTextSize(16);
		mEdit.setTextColor(ui.ink);
		mEdit.setHintTextColor(ui.muted);
		mEdit.setHint(R.string.search_hint);
		mEdit.setPadding(0, 0, 0, 0);
		mEdit.setContentDescription(mActivity.getString(R.string.search_hint));
		if (initialText != null) {
			mEdit.setText(initialText);
			mEdit.setSelection(initialText.length());
		}
		mEdit.setOnEditorActionListener((v, actionId, event) -> {
			boolean enter = event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER && event.getAction() == KeyEvent.ACTION_DOWN;
			if (actionId == EditorInfo.IME_ACTION_SEARCH || enter) {
				search();
				return true;
			}
			return false;
		});
		mEdit.addTextChangedListener(new TextWatcher() {
			@Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
			@Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
			@Override public void afterTextChanged(Editable s) {
				mNoHits.setVisibility(View.GONE);
				updateState();
			}
		});
		field.addView(mEdit, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

		ImageButton clear = iconButton(R.drawable.rovka_rm_close, R.string.search_clear, ui.muted);
		clear.setPadding(ui.dp(8), ui.dp(8), ui.dp(8), ui.dp(8));
		clear.setOnClickListener(v -> mEdit.setText(""));
		mClear = clear;
		field.addView(clear, new LinearLayout.LayoutParams(ui.dp(36), ui.dp(36)));
		bar.addView(field, new LinearLayout.LayoutParams(0, ui.dp(46), 1f));
		root.addView(bar);

		// --- case switch + hint ---
		LinearLayout opts = box(mActivity, false);
		opts.setGravity(Gravity.CENTER_VERTICAL);
		opts.setPadding(ui.dp(16), ui.dp(4), ui.dp(16), ui.dp(10));
		mCaseChip = text(mActivity, "Aa  " + mActivity.getString(R.string.search_case), 13, ui.ink, true);
		mCaseChip.setGravity(Gravity.CENTER);
		mCaseChip.setPadding(ui.dp(14), 0, ui.dp(14), 0);
		mCaseChip.setClickable(true);
		mCaseChip.setFocusable(true);
		mCaseChip.setOnClickListener(v -> {
			mCase = !mCase;
			prefs(mActivity).edit().putBoolean(KEY_CASE, mCase).apply();
			mNoHits.setVisibility(View.GONE);
			updateCaseChip();
		});
		opts.addView(mCaseChip, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(34)));
		TextView accents = text(mActivity, mActivity.getString(R.string.search_accents_hint), 12, ui.muted, false);
		accents.setPadding(ui.dp(10), 0, 0, 0);
		opts.addView(accents);
		root.addView(opts);
		updateCaseChip();

		View sep = new View(mActivity);
		sep.setBackgroundColor(ui.line);
		root.addView(sep, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, ui.dp(1))));

		// --- content ---
		ScrollView scroll = new ScrollView(mActivity);
		LinearLayout content = box(mActivity, true);
		content.setPadding(ui.dp(16), ui.dp(16), ui.dp(16), ui.dp(24));

		LinearLayout block = box(mActivity, true);
		TextView go = text(mActivity, mActivity.getString(R.string.search_go), 15, ui.onAccent, true);
		go.setGravity(Gravity.CENTER);
		go.setBackground(ui.clickable(ui.accent, 24));
		go.setClickable(true);
		go.setFocusable(true);
		go.setOnClickListener(v -> search());
		block.addView(go, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(48)));
		TextView how = text(mActivity, mActivity.getString(R.string.search_how), 13, ui.muted, false);
		how.setGravity(Gravity.CENTER);
		how.setPadding(ui.dp(8), ui.dp(12), ui.dp(8), ui.dp(4));
		block.addView(how);
		mSearchBlock = block;
		content.addView(block);

		mNoHits = text(mActivity, "", 14, ui.ink, false);
		mNoHits.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(12));
		mNoHits.setBackground(ui.rounded(chip(), 14));
		mNoHits.setVisibility(View.GONE);
		LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
		nlp.topMargin = ui.dp(12);
		content.addView(mNoHits, nlp);

		TextView recentTitle = text(mActivity, mActivity.getString(R.string.search_recent), 13, ui.muted, true);
		recentTitle.setPadding(0, ui.dp(20), 0, ui.dp(10));
		recentTitle.setVisibility(View.GONE);
		mRecentTitle = recentTitle;
		content.addView(recentTitle);
		mRecentBox = box(mActivity, true);
		content.addView(mRecentBox);

		scroll.addView(content);
		root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

		d.setContentView(root);
		// leaving without a hit: no highlight of an earlier search stays on the page
		d.setOnDismissListener(x -> {
			if (!mFound)
				mReader.clearSelection();
		});
		Window w = d.getWindow();
		if (w != null) {
			w.setBackgroundDrawable(new ColorDrawable(ui.surface));
			w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
			w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
					| WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
		}
		d.show();
		mEdit.requestFocus();
		updateState();
		loadRecent();
	}

	private int chip() {
		return mDark ? 0xFF3A3632 : 0xFFF1EDE6;
	}

	private ImageButton iconButton(int res, int desc, int color) {
		ImageButton b = new ImageButton(mActivity);
		b.setImageResource(res);
		b.setColorFilter(color);
		b.setBackground(ui.clickable(Color.TRANSPARENT, 22));
		b.setScaleType(ImageView.ScaleType.FIT_CENTER);
		b.setPadding(ui.dp(11), ui.dp(11), ui.dp(11), ui.dp(11));
		b.setContentDescription(mActivity.getString(desc));
		return b;
	}

	/** The case chip: filled with the accent color when on, outlined when off. */
	private void updateCaseChip() {
		android.graphics.drawable.GradientDrawable bg = ui.rounded(mCase ? ui.accent : Color.TRANSPARENT, 17);
		bg.setStroke(Math.max(1, ui.dp(1)), mCase ? ui.accent : ui.line);
		mCaseChip.setBackground(bg);
		mCaseChip.setTextColor(mCase ? ui.onAccent : ui.ink);
		mCaseChip.setSelected(mCase);
	}

	private void updateState() {
		boolean has = pattern().length() > 0;
		mClear.setVisibility(has ? View.VISIBLE : View.INVISIBLE);
		mSearchBlock.setVisibility(has ? View.VISIBLE : View.GONE);
	}

	private String pattern() {
		return mEdit.getText().toString().trim();
	}

	private void loadRecent() {
		BookInfo bi = mReader.getBookInfo();
		if (bi == null || bi.getFileInfo() == null || bi.getFileInfo().id == null)
			return;
		mActivity.getDB().loadSearchHistory(bi, searches -> {
			if (mDialog == null || !mDialog.isShowing() || searches == null)
				return;
			showRecent(searches);
		});
	}

	private void showRecent(ArrayList<String> searches) {
		mRecentBox.removeAllViews();
		ArrayList<String> seen = new ArrayList<>();
		LinearLayout row = null;
		int rowWidth = 0;
		int max = mActivity.getResources().getDisplayMetrics().widthPixels - ui.dp(32);
		for (String s : searches) {
			if (s == null)
				continue;
			s = s.trim();
			if (s.length() == 0 || seen.contains(s.toLowerCase()))
				continue;
			seen.add(s.toLowerCase());
			if (seen.size() > MAX_RECENT)
				break;
			final String q = s;
			TextView c = text(mActivity, s, 14, ui.ink, false);
			c.setSingleLine(true);
			c.setEllipsize(android.text.TextUtils.TruncateAt.END);
			c.setMaxWidth(max);
			c.setGravity(Gravity.CENTER);
			c.setPadding(ui.dp(14), 0, ui.dp(14), 0);
			android.graphics.drawable.GradientDrawable bg = ui.rounded(Color.TRANSPARENT, 18);
			bg.setStroke(Math.max(1, ui.dp(1)), ui.line);
			c.setBackground(bg);
			c.setForeground(ui.clickable(Color.TRANSPARENT, 18));
			c.setClickable(true);
			c.setFocusable(true);
			c.setOnClickListener(v -> {
				mEdit.setText(q);
				mEdit.setSelection(q.length());
				search();
			});
			c.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
			int w = Math.min(max, c.getMeasuredWidth()) + ui.dp(8);
			if (row == null || rowWidth + w > max) {
				row = box(mActivity, false);
				LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
				rlp.bottomMargin = ui.dp(8);
				mRecentBox.addView(row, rlp);
				rowWidth = 0;
			}
			LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(36));
			clp.rightMargin = ui.dp(8);
			row.addView(c, clp);
			rowWidth += w;
		}
		mRecentTitle.setVisibility(seen.isEmpty() ? View.GONE : View.VISIBLE);
	}

	private void search() {
		final String p = pattern();
		if (p.length() == 0 || mBusy)
			return;
		BookInfo bi = mReader.getBookInfo();
		if (bi == null)
			return;
		mBusy = true;
		mNoHits.setVisibility(View.GONE);
		mActivity.getDB().saveSearchHistory(bi, p);
		mReader.findText(p, false, !mCase, found -> {
			mBusy = false;
			if (mDialog == null || !mDialog.isShowing())
				return;
			if (found) {
				mFound = true;
				hideKeyboard();
				mDialog.dismiss();
			} else {
				mNoHits.setText(mActivity.getString(R.string.search_no_hits, p));
				mNoHits.setVisibility(View.VISIBLE);
			}
		});
	}

	private void hideKeyboard() {
		InputMethodManager imm = (InputMethodManager) mActivity.getSystemService(Context.INPUT_METHOD_SERVICE);
		if (imm != null)
			imm.hideSoftInputFromWindow(mEdit.getWindowToken(), 0);
	}
}
