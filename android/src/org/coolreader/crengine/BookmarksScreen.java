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
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.format.DateUtils;
import android.text.style.BackgroundColorSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import org.coolreader.CoolReader;
import org.coolreader.R;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;

import static org.coolreader.crengine.SupportDialog.box;
import static org.coolreader.crengine.SupportDialog.text;

/**
 * Rovka Reader: bookmarks, highlights and notes of the open book as cards, in book order,
 * with filters, per card actions (go, note, share, delete with undo), export and "add here".
 */
public class BookmarksScreen {

	private static final int F_ALL = 0, F_POS = 1, F_HL = 2, F_NOTE = 3;

	private final CoolReader mActivity;
	private final ReaderView mReader;
	private final BookInfo mBook;
	private final boolean mDark;
	private final RovkaUi ui;
	private final int card, chip, noteBg, hlBg, hlInk, danger;
	private Dialog mDialog;
	private int mFilter = F_ALL;
	private final ArrayList<Bookmark> mAll = new ArrayList<>();
	private final ArrayList<Bookmark> mShown = new ArrayList<>();
	private LinearLayout mFilterRow;
	private ListView mList;
	private View mEmpty, mListBox;
	private TextView mSnack;
	private View mSnackBox;
	private Bookmark mLastDeleted;
	private final Handler mHandler = new Handler(Looper.getMainLooper());
	private final Runnable mHideSnack = () -> { if (mSnackBox != null) mSnackBox.setVisibility(View.GONE); mLastDeleted = null; };

	public static void show(CoolReader activity, ReaderView reader) {
		if (reader == null || reader.getBookInfo() == null)
			return;
		new BookmarksScreen(activity, reader).open();
	}

	private BookmarksScreen(CoolReader activity, ReaderView reader) {
		mActivity = activity;
		mReader = reader;
		mBook = reader.getBookInfo();
		mDark = reader.isNightMode();
		ui = RovkaUi.of(activity, mDark);
		card = mDark ? 0xFF332F2B : 0xFFF7F4EF;
		chip = mDark ? 0xFF3A3632 : 0xFFF1EDE6;
		noteBg = mDark ? 0xFF2A3B38 : 0xFFEAF3F1;
		hlBg = mDark ? 0xFF4D4120 : 0xFFFBE9B0;
		hlInk = mDark ? 0xFFF3D27A : 0xFF7A5A00;
		danger = mDark ? 0xFFF2A39A : 0xFFB3261E;
	}

	// ===================== kinds =====================

	private static int kind(Bookmark b) {
		if (b.getType() == Bookmark.TYPE_POSITION)
			return F_POS;
		return Utils.empty(b.getCommentText()) && b.getType() == Bookmark.TYPE_COMMENT ? F_HL : F_NOTE;
	}

	private int kindLabel(int k) {
		return k == F_POS ? R.string.bm_kind_bookmark : k == F_HL ? R.string.bm_kind_highlight : R.string.bm_kind_note;
	}

	private int kindIcon(int k) {
		return k == F_POS ? R.drawable.rovka_rm_bookmarks : k == F_HL ? R.drawable.rovka_ic_highlight : R.drawable.rovka_ic_note;
	}

	private int kindColor(int k) {
		return k == F_POS ? ui.ink : k == F_HL ? hlInk : ui.accent;
	}

	private int kindChip(int k) {
		return k == F_POS ? chip : k == F_HL ? hlBg : (mDark ? 0xFF2F4A45 : 0xFFDCEBE7);
	}

	// ===================== screen =====================

	private void open() {
		Dialog d = new Dialog(mActivity);
		d.requestWindowFeature(Window.FEATURE_NO_TITLE);
		mDialog = d;

		FrameLayout frame = new FrameLayout(mActivity);
		frame.setBackgroundColor(ui.surface);
		LinearLayout root = box(mActivity, true);
		frame.addView(root, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

		// header
		LinearLayout head = box(mActivity, false);
		head.setGravity(Gravity.CENTER_VERTICAL);
		head.setPadding(ui.dp(6), ui.dp(10), ui.dp(6), ui.dp(8));
		head.addView(iconButton(R.drawable.rovka_rm_back_arrow, R.string.search_back, ui.ink, v -> d.dismiss()),
				new LinearLayout.LayoutParams(ui.dp(44), ui.dp(44)));
		LinearLayout titles = box(mActivity, true);
		titles.setPadding(ui.dp(4), 0, 0, 0);
		titles.addView(text(mActivity, mActivity.getString(R.string.rmenu_bookmarks).replace("­", ""), 20, ui.ink, true));
		TextView sub = text(mActivity, bookLine(), 12, ui.muted, false);
		sub.setSingleLine(true);
		sub.setEllipsize(TextUtils.TruncateAt.END);
		titles.addView(sub);
		head.addView(titles, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		head.addView(iconButton(R.drawable.rovka_rm_more, R.string.bm_export_title, ui.ink, v -> showExportSheet()),
				new LinearLayout.LayoutParams(ui.dp(44), ui.dp(44)));
		root.addView(head);

		// list part: filters + cards
		LinearLayout listBox = box(mActivity, true);
		HorizontalScrollView hs = new HorizontalScrollView(mActivity);
		hs.setHorizontalScrollBarEnabled(false);
		mFilterRow = box(mActivity, false);
		mFilterRow.setPadding(ui.dp(16), ui.dp(2), ui.dp(16), ui.dp(12));
		hs.addView(mFilterRow);
		listBox.addView(hs);
		View sep = new View(mActivity);
		sep.setBackgroundColor(ui.line);
		listBox.addView(sep, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, ui.dp(1))));
		mList = new ListView(mActivity);
		mList.setDivider(null);
		mList.setSelector(new ColorDrawable(Color.TRANSPARENT));
		mList.setClipToPadding(false);
		mList.setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(96));
		mList.setAdapter(mAdapter);
		listBox.addView(mList, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
		mListBox = listBox;
		root.addView(listBox, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

		mEmpty = emptyView();
		root.addView(mEmpty, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

		// add here
		LinearLayout fab = box(mActivity, false);
		fab.setGravity(Gravity.CENTER_VERTICAL);
		fab.setPadding(ui.dp(18), 0, ui.dp(22), 0);
		fab.setBackground(ui.clickable(ui.accent, 28));
		fab.setElevation(ui.dp(6));
		fab.setClickable(true);
		fab.setFocusable(true);
		ImageView plus = new ImageView(mActivity);
		plus.setImageResource(R.drawable.rovka_rm_plus);
		plus.setColorFilter(ui.onAccent);
		LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(ui.dp(22), ui.dp(22));
		plp.rightMargin = ui.dp(8);
		fab.addView(plus, plp);
		fab.addView(text(mActivity, mActivity.getString(R.string.bm_add_here), 15, ui.onAccent, true));
		fab.setOnClickListener(v -> {
			d.dismiss();
			mReader.addBookmark(0);
		});
		FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(56), Gravity.BOTTOM | Gravity.END);
		flp.rightMargin = ui.dp(18);
		flp.bottomMargin = ui.dp(24);
		frame.addView(fab, flp);

		// undo bar
		LinearLayout snack = box(mActivity, false);
		snack.setGravity(Gravity.CENTER_VERTICAL);
		snack.setPadding(ui.dp(16), 0, ui.dp(8), 0);
		snack.setBackground(ui.rounded(mDark ? 0xFFF2EEE7 : 0xFF2F2B27, 12));
		snack.setElevation(ui.dp(8));
		mSnack = text(mActivity, mActivity.getString(R.string.bm_deleted), 14, mDark ? 0xFF1C1B19 : 0xFFF2EEE7, false);
		snack.addView(mSnack, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		TextView undo = text(mActivity, mActivity.getString(R.string.bm_undo), 14, mDark ? 0xFF1F6B63 : 0xFF8FD3C8, true);
		undo.setGravity(Gravity.CENTER);
		undo.setPadding(ui.dp(12), 0, ui.dp(12), 0);
		undo.setBackground(ui.clickable(Color.TRANSPARENT, 18));
		undo.setClickable(true);
		undo.setOnClickListener(v -> undoDelete());
		snack.addView(undo, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(36)));
		snack.setVisibility(View.GONE);
		mSnackBox = snack;
		FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(48), Gravity.BOTTOM);
		slp.leftMargin = ui.dp(16);
		slp.rightMargin = ui.dp(16);
		slp.bottomMargin = ui.dp(96);
		frame.addView(snack, slp);

		d.setContentView(frame);
		d.setOnDismissListener(x -> mHandler.removeCallbacks(mHideSnack));
		Window w = d.getWindow();
		if (w != null) {
			w.setBackgroundDrawable(new ColorDrawable(ui.surface));
			w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
		}
		reload();
		d.show();
	}

	private String bookLine() {
		FileInfo fi = mBook.getFileInfo();
		if (fi == null)
			return "";
		String t = !Utils.empty(fi.title) ? fi.title : fi.getFileNameToDisplay();
		String a = Utils.formatAuthors(fi.authors, fi.language);
		return Utils.empty(a) ? t : a + " · " + t;
	}

	private void reload() {
		mAll.clear();
		mBook.sortBookmarks();
		for (Bookmark b : mBook.getAllBookmarks())
			if (b.getType() == Bookmark.TYPE_POSITION || b.getType() == Bookmark.TYPE_COMMENT || b.getType() == Bookmark.TYPE_CORRECTION)
				mAll.add(b);
		mShown.clear();
		for (Bookmark b : mAll)
			if (mFilter == F_ALL || kind(b) == mFilter)
				mShown.add(b);
		if (mFilter != F_ALL && mShown.isEmpty() && !mAll.isEmpty()) {
			mFilter = F_ALL;
			reload();
			return;
		}
		buildFilters();
		mAdapter.notifyDataSetChanged();
		boolean any = !mAll.isEmpty();
		mListBox.setVisibility(any ? View.VISIBLE : View.GONE);
		mEmpty.setVisibility(any ? View.GONE : View.VISIBLE);
	}

	private void buildFilters() {
		mFilterRow.removeAllViews();
		int[] labels = { R.string.bm_filter_all, R.string.bm_filter_bookmarks, R.string.bm_filter_highlights, R.string.bm_filter_notes };
		for (int f = F_ALL; f <= F_NOTE; f++) {
			int n = 0;
			for (Bookmark b : mAll)
				if (f == F_ALL || kind(b) == f)
					n++;
			if (f != F_ALL && n == 0)
				continue;
			final int ff = f;
			boolean on = mFilter == f;
			TextView c = text(mActivity, mActivity.getString(labels[f]) + " " + n, 13, on ? ui.onAccent : ui.ink, true);
			c.setGravity(Gravity.CENTER);
			c.setPadding(ui.dp(14), 0, ui.dp(14), 0);
			GradientDrawable bg = ui.rounded(on ? ui.accent : Color.TRANSPARENT, 17);
			bg.setStroke(Math.max(1, ui.dp(1)), on ? ui.accent : ui.line);
			c.setBackground(bg);
			c.setClickable(true);
			c.setFocusable(true);
			c.setSelected(on);
			c.setOnClickListener(v -> {
				mFilter = ff;
				reload();
			});
			LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(34));
			lp.rightMargin = ui.dp(8);
			mFilterRow.addView(c, lp);
		}
	}

	// ===================== cards =====================

	private static class Holder {
		LinearLayout card, main;
		LinearLayout iconCircle;
		ImageView icon;
		TextView kind, chapter, quote, note, meta;
		View noteBox;
		ImageButton more;
	}

	private final BaseAdapter mAdapter = new BaseAdapter() {
		@Override public int getCount() { return mShown.size(); }
		@Override public Object getItem(int position) { return mShown.get(position); }
		@Override public long getItemId(int position) { return position; }

		@Override
		public View getView(int position, View convertView, ViewGroup parent) {
			Holder h = convertView != null ? (Holder) convertView.getTag() : null;
			if (h == null)
				h = makeCard();
			bind(h, mShown.get(position));
			return (View) h.card.getParent();
		}
	};

	private Holder makeCard() {
		Holder h = new Holder();
		FrameLayout outer = new FrameLayout(mActivity);
		outer.setLayoutParams(new ListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
		outer.setPadding(0, 0, 0, ui.dp(10));
		outer.setTag(h);
		h.card = box(mActivity, false);
		h.card.setBackground(ui.rounded(card, 16));
		outer.addView(h.card, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

		h.main = box(mActivity, true);
		h.main.setPadding(ui.dp(14), ui.dp(12), ui.dp(4), ui.dp(14));
		h.main.setBackground(ui.clickable(Color.TRANSPARENT, 16));
		h.main.setClickable(true);
		h.main.setFocusable(true);

		LinearLayout top = box(mActivity, false);
		top.setGravity(Gravity.CENTER_VERTICAL);
		h.iconCircle = box(mActivity, false);
		h.iconCircle.setGravity(Gravity.CENTER);
		h.icon = new ImageView(mActivity);
		h.iconCircle.addView(h.icon, new LinearLayout.LayoutParams(ui.dp(13), ui.dp(13)));
		LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ui.dp(22), ui.dp(22));
		clp.rightMargin = ui.dp(8);
		top.addView(h.iconCircle, clp);
		h.kind = text(mActivity, "", 12, ui.ink, true);
		h.kind.setSingleLine(true);
		top.addView(h.kind);
		h.chapter = text(mActivity, "", 12, ui.muted, false);
		h.chapter.setSingleLine(true);
		h.chapter.setEllipsize(TextUtils.TruncateAt.END);
		top.addView(h.chapter, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		h.main.addView(top);

		h.quote = text(mActivity, "", 15, ui.ink, false);
		h.quote.setTypeface(Typeface.SERIF);
		h.quote.setLineSpacing(0, 1.2f);
		h.quote.setMaxLines(6);
		h.quote.setEllipsize(TextUtils.TruncateAt.END);
		h.quote.setPadding(0, ui.dp(6), 0, 0);
		h.main.addView(h.quote);

		LinearLayout nb = box(mActivity, false);
		nb.setPadding(ui.dp(10), ui.dp(8), ui.dp(10), ui.dp(8));
		nb.setBackground(ui.rounded(noteBg, 10));
		ImageView ni = new ImageView(mActivity);
		ni.setImageResource(R.drawable.rovka_ic_note);
		ni.setColorFilter(ui.accent);
		LinearLayout.LayoutParams nilp = new LinearLayout.LayoutParams(ui.dp(15), ui.dp(15));
		nilp.rightMargin = ui.dp(8);
		nilp.topMargin = ui.dp(2);
		nb.addView(ni, nilp);
		h.note = text(mActivity, "", 14, ui.ink, false);
		h.note.setLineSpacing(0, 1.15f);
		nb.addView(h.note, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		h.noteBox = nb;
		LinearLayout.LayoutParams nblp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
		nblp.topMargin = ui.dp(8);
		nblp.rightMargin = ui.dp(8);
		h.main.addView(nb, nblp);

		h.meta = text(mActivity, "", 12, ui.muted, false);
		h.meta.setPadding(0, ui.dp(8), 0, 0);
		h.main.addView(h.meta);
		h.card.addView(h.main, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

		h.more = iconButton(R.drawable.rovka_rm_more, R.string.bm_more, ui.muted, null);
		LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(ui.dp(44), ui.dp(44));
		mlp.topMargin = ui.dp(4);
		mlp.rightMargin = ui.dp(2);
		h.card.addView(h.more, mlp);
		return h;
	}

	private void bind(Holder h, Bookmark b) {
		int k = kind(b);
		GradientDrawable circle = new GradientDrawable();
		circle.setShape(GradientDrawable.OVAL);
		circle.setColor(kindChip(k));
		h.iconCircle.setBackground(circle);
		h.icon.setImageResource(kindIcon(k));
		h.icon.setColorFilter(kindColor(k));
		h.kind.setText(kindLabel(k));
		h.kind.setTextColor(kindColor(k));
		String ch = clean(b.getTitleText());
		h.chapter.setText(Utils.empty(ch) ? "" : "  ·  " + ch);
		String q = clean(b.getPosText());
		if (Utils.empty(q)) {
			h.quote.setVisibility(View.GONE);
		} else {
			h.quote.setVisibility(View.VISIBLE);
			if (k == F_POS) {
				h.quote.setText(q);
			} else {
				SpannableString ss = new SpannableString(q);
				ss.setSpan(new BackgroundColorSpan(hlBg), 0, q.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
				h.quote.setText(ss);
			}
		}
		String note = b.getCommentText();
		boolean hasNote = k == F_NOTE && !Utils.empty(note);
		h.noteBox.setVisibility(hasNote ? View.VISIBLE : View.GONE);
		h.note.setText(hasNote ? note.trim() : "");
		h.meta.setText(meta(b));
		h.main.setContentDescription(mActivity.getString(kindLabel(k)) + ", " + (Utils.empty(ch) ? "" : ch + ", ") + meta(b));
		h.main.setOnClickListener(v -> go(b));
		h.main.setOnLongClickListener(v -> {
			showCardSheet(b);
			return true;
		});
		h.more.setOnClickListener(v -> showCardSheet(b));
	}

	private static String clean(String s) {
		return s == null ? null : s.replaceAll("\\s+", " ").trim();
	}

	private String meta(Bookmark b) {
		int p = b.getPercent();
		String percent = (p / 100) + "%";
		long ts = b.getTimeStamp();
		if (ts <= 0)
			return percent;
		String when;
		if (DateUtils.isToday(ts))
			when = mActivity.getString(R.string.bm_today, DateUtils.formatDateTime(mActivity, ts, DateUtils.FORMAT_SHOW_TIME));
		else if (DateUtils.isToday(ts + DateUtils.DAY_IN_MILLIS))
			when = mActivity.getString(R.string.bm_yesterday);
		else
			when = DateUtils.formatDateTime(mActivity, ts, DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_ABBREV_MONTH);
		return percent + " · " + when;
	}

	// ===================== actions =====================

	private void go(Bookmark b) {
		mDialog.dismiss();
		mReader.goToBookmark(b);
	}

	private interface Action {
		void run();
	}

	private void showCardSheet(Bookmark b) {
		int k = kind(b);
		String ch = clean(b.getTitleText());
		String title = mActivity.getString(kindLabel(k)) + (Utils.empty(ch) ? "" : " · " + ch);
		ArrayList<Object[]> acts = new ArrayList<>();
		acts.add(new Object[] { R.drawable.rovka_rm_arrow_right, R.string.bm_go, ui.ink, (Action) () -> go(b) });
		if (k != F_POS)
			acts.add(new Object[] { R.drawable.rovka_ic_note, k == F_NOTE ? R.string.bm_edit_note : R.string.bm_add_note, ui.ink, (Action) () -> editNote(b) });
		acts.add(new Object[] { R.drawable.rovka_rm_share, R.string.rmenu_share, ui.ink, (Action) () -> shareOne(b) });
		acts.add(new Object[] { R.drawable.rovka_rm_delete, R.string.bm_delete, danger, (Action) () -> delete(b) });
		showSheet(title, acts);
	}

	private void showExportSheet() {
		if (mAll.isEmpty()) {
			mActivity.showToast(R.string.bm_empty_title);
			return;
		}
		ArrayList<Object[]> acts = new ArrayList<>();
		acts.add(new Object[] { R.drawable.rovka_rm_share, R.string.bm_share_all, ui.ink, (Action) () -> mActivity.sendBookFragment(mBook, exportText()) });
		acts.add(new Object[] { R.drawable.rovka_ic_save, R.string.bm_save_txt, ui.ink, (Action) this::saveTxt });
		showSheet(mActivity.getString(R.string.bm_export_title), acts);
	}

	private void showSheet(String title, ArrayList<Object[]> acts) {
		Dialog s = new Dialog(mActivity);
		s.requestWindowFeature(Window.FEATURE_NO_TITLE);
		LinearLayout sheet = box(mActivity, true);
		sheet.setPadding(ui.dp(8), ui.dp(10), ui.dp(8), ui.dp(20));
		sheet.setBackground(ReaderMenuSheet.topRounded(ui, ui.surface));
		sheet.addView(ReaderMenuSheet.handle(mActivity, ui), ReaderMenuSheet.handleParams(ui));
		TextView t = text(mActivity, title, 13, ui.muted, false);
		t.setSingleLine(true);
		t.setEllipsize(TextUtils.TruncateAt.END);
		t.setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(10));
		sheet.addView(t);
		for (Object[] a : acts) {
			int color = (Integer) a[2];
			LinearLayout row = box(mActivity, false);
			row.setGravity(Gravity.CENTER_VERTICAL);
			row.setPadding(ui.dp(16), 0, ui.dp(16), 0);
			row.setBackground(ui.clickable(Color.TRANSPARENT, 14));
			row.setClickable(true);
			row.setFocusable(true);
			ImageView ic = new ImageView(mActivity);
			ic.setImageResource((Integer) a[0]);
			ic.setColorFilter(color);
			LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(ui.dp(22), ui.dp(22));
			ilp.rightMargin = ui.dp(16);
			row.addView(ic, ilp);
			row.addView(text(mActivity, mActivity.getString((Integer) a[1]), 15, color, false));
			final Action act = (Action) a[3];
			row.setOnClickListener(v -> {
				s.dismiss();
				act.run();
			});
			sheet.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(52)));
		}
		s.setContentView(sheet);
		s.setCanceledOnTouchOutside(true);
		ReaderMenuSheet.showBottom(mActivity, s, 0.32f);
	}

	private void editNote(Bookmark b) {
		ReaderSheets.showNote(mActivity, mReader, b, false, () -> {
			if (mDialog != null && mDialog.isShowing())
				reload();
		});
	}

	private void delete(Bookmark b) {
		if (mReader.removeBookmark(b) == null)
			return;
		mLastDeleted = b;
		reload();
		mSnackBox.setVisibility(View.VISIBLE);
		mHandler.removeCallbacks(mHideSnack);
		mHandler.postDelayed(mHideSnack, 5000);
	}

	private void undoDelete() {
		Bookmark b = mLastDeleted;
		mHandler.removeCallbacks(mHideSnack);
		mSnackBox.setVisibility(View.GONE);
		mLastDeleted = null;
		if (b == null)
			return;
		b.setId(null);	// deleted from the database: saved again as a new row
		mReader.addBookmark(b);
		reload();
	}

	private String quoteBlock(Bookmark b) {
		StringBuilder sb = new StringBuilder();
		String q = clean(b.getPosText());
		if (!Utils.empty(q))
			sb.append(kind(b) == F_POS ? q : "„" + q + "”");
		String note = b.getCommentText();
		if (kind(b) == F_NOTE && !Utils.empty(note)) {
			if (sb.length() > 0)
				sb.append('\n');
			sb.append(mActivity.getString(R.string.bm_kind_note)).append(": ").append(note.trim());
		}
		return sb.toString();
	}

	private void shareOne(Bookmark b) {
		FileInfo fi = mBook.getFileInfo();
		String a = fi != null ? Utils.formatAuthors(fi.authors, fi.language) : null;
		String t = fi != null ? fi.title : null;
		StringBuilder sb = new StringBuilder(quoteBlock(b));
		String src = Utils.empty(a) ? (t == null ? "" : t) : (Utils.empty(t) ? a : t + ", " + a);
		if (!Utils.empty(src))
			sb.append("\n— ").append(src);
		mActivity.sendBookFragment(mBook, sb.toString());
	}

	private String exportText() {
		StringBuilder sb = new StringBuilder();
		sb.append(bookLine().replace(" · ", ": ")).append('\n');
		sb.append(mActivity.getString(R.string.bm_export_heading)).append("\n\n");
		for (Bookmark b : mAll) {
			String ch = clean(b.getTitleText());
			sb.append("— ").append(mActivity.getString(kindLabel(kind(b))));
			if (!Utils.empty(ch))
				sb.append(" · ").append(ch);
			sb.append(" · ").append(b.getPercent() / 100).append("%\n");
			String q = quoteBlock(b);
			if (!Utils.empty(q))
				sb.append(q).append('\n');
			sb.append('\n');
		}
		return sb.toString();
	}

	private void saveTxt() {
		FileInfo fi = mBook.getFileInfo();
		String base = fi != null && !Utils.empty(fi.title) ? fi.title : "konyvjelzok";
		String name = base.replaceAll("[\\\\/:*?\"<>|]", "_") + " - " + mActivity.getString(R.string.bm_file_suffix) + ".txt";
		final String text = exportText();
		mActivity.pickTextTarget(name, uri -> writeText(uri, text));
	}

	private void writeText(Uri uri, String text) {
		try (OutputStream os = mActivity.getContentResolver().openOutputStream(uri)) {
			if (os == null)
				throw new java.io.IOException("no stream");
			os.write(text.getBytes(StandardCharsets.UTF_8));
			mActivity.showToast(R.string.bm_saved);
		} catch (Exception e) {
			mActivity.showToast(R.string.bm_save_failed);
		}
	}

	// ===================== helpers =====================

	private ImageButton iconButton(int res, int desc, int color, View.OnClickListener l) {
		ImageButton b = new ImageButton(mActivity);
		b.setImageResource(res);
		b.setColorFilter(color);
		b.setBackground(ui.clickable(Color.TRANSPARENT, 22));
		b.setScaleType(ImageView.ScaleType.FIT_CENTER);
		b.setPadding(ui.dp(11), ui.dp(11), ui.dp(11), ui.dp(11));
		b.setContentDescription(mActivity.getString(desc));
		if (l != null)
			b.setOnClickListener(l);
		return b;
	}

	private View emptyView() {
		LinearLayout box = box(mActivity, true);
		box.setGravity(Gravity.CENTER);
		box.setPadding(ui.dp(36), 0, ui.dp(36), ui.dp(120));
		LinearLayout circle = box(mActivity, false);
		circle.setGravity(Gravity.CENTER);
		GradientDrawable bg = new GradientDrawable();
		bg.setShape(GradientDrawable.OVAL);
		bg.setColor(chip);
		circle.setBackground(bg);
		ImageView icon = new ImageView(mActivity);
		icon.setImageResource(R.drawable.rovka_rm_bookmarks);
		icon.setColorFilter(ui.muted);
		circle.addView(icon, new LinearLayout.LayoutParams(ui.dp(28), ui.dp(28)));
		box.addView(circle, new LinearLayout.LayoutParams(ui.dp(64), ui.dp(64)));
		TextView t = text(mActivity, mActivity.getString(R.string.bm_empty_title), 17, ui.ink, true);
		t.setGravity(Gravity.CENTER);
		t.setPadding(0, ui.dp(14), 0, ui.dp(8));
		box.addView(t);
		TextView m = text(mActivity, mActivity.getString(R.string.bm_empty_text), 14, ui.muted, false);
		m.setGravity(Gravity.CENTER);
		m.setLineSpacing(0, 1.2f);
		box.addView(m);
		return box;
	}
}
