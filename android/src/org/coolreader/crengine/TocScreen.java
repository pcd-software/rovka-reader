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
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.BaseAdapter;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;

import org.coolreader.R;

import java.util.ArrayList;

import static org.coolreader.crengine.SupportDialog.box;
import static org.coolreader.crengine.SupportDialog.text;

/**
 * Rovka Reader: the table of contents as a full screen - where I am in the book, the current chapter
 * marked ("You are here"), parts opened and closed with their own arrow (a tap on a row always jumps).
 * A book without a table of contents gets a short message and "Go to page".
 */
public class TocScreen {

	private final BaseActivity mActivity;
	private final ReaderView mReader;
	private final TOCItem mToc;
	private final int mPage, mPageCount;
	private final boolean mDark;
	private final RovkaUi ui;
	private final int soft, chip;
	private Dialog mDialog;
	private ListView mList;
	private final ArrayList<TOCItem> mRows = new ArrayList<>();
	private TOCItem mCurrent;

	public static void show(BaseActivity activity, ReaderView reader, TOCItem toc, PositionProperties pos) {
		new TocScreen(activity, reader, toc, pos).open();
	}

	private TocScreen(BaseActivity activity, ReaderView reader, TOCItem toc, PositionProperties pos) {
		mActivity = activity;
		mReader = reader;
		mToc = toc;
		mPage = pos != null ? pos.pageNumber : 0;
		mPageCount = pos != null ? pos.pageCount : 0;
		mDark = reader.isNightMode();
		ui = RovkaUi.of(activity, mDark);
		soft = mDark ? 0xFF2F4A45 : 0xFFE3F0ED;
		chip = mDark ? 0xFF3A3632 : 0xFFF1EDE6;
	}

	private void open() {
		Dialog d = new Dialog(mActivity);
		d.requestWindowFeature(Window.FEATURE_NO_TITLE);
		mDialog = d;

		LinearLayout root = box(mActivity, true);
		root.setBackgroundColor(ui.surface);

		// header
		LinearLayout head = box(mActivity, false);
		head.setGravity(Gravity.CENTER_VERTICAL);
		head.setPadding(ui.dp(6), ui.dp(10), ui.dp(12), ui.dp(8));
		ImageButton back = new ImageButton(mActivity);
		back.setImageResource(R.drawable.rovka_rm_back_arrow);
		back.setColorFilter(ui.ink);
		back.setBackground(ui.clickable(Color.TRANSPARENT, 22));
		back.setScaleType(ImageView.ScaleType.FIT_CENTER);
		back.setPadding(ui.dp(11), ui.dp(11), ui.dp(11), ui.dp(11));
		back.setContentDescription(mActivity.getString(R.string.search_back));
		back.setOnClickListener(v -> d.dismiss());
		head.addView(back, new LinearLayout.LayoutParams(ui.dp(44), ui.dp(44)));
		LinearLayout titles = box(mActivity, true);
		titles.setPadding(ui.dp(4), 0, 0, 0);
		titles.addView(text(mActivity, mActivity.getString(R.string.rmenu_toc), 20, ui.ink, true));
		TextView sub = text(mActivity, bookLine(), 12, ui.muted, false);
		sub.setSingleLine(true);
		sub.setEllipsize(TextUtils.TruncateAt.END);
		titles.addView(sub);
		head.addView(titles, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		root.addView(head);

		boolean hasToc = mToc != null && mToc.getChildCount() > 0;
		if (hasToc) {
			// progress
			LinearLayout prog = box(mActivity, false);
			prog.setGravity(Gravity.CENTER_VERTICAL);
			prog.setPadding(ui.dp(16), ui.dp(2), ui.dp(16), ui.dp(10));
			ProgressBar bar = new ProgressBar(mActivity, null, android.R.attr.progressBarStyleHorizontal);
			bar.setMax(1000);
			bar.setProgress(mPageCount > 1 ? Math.round(mPage * 1000f / (mPageCount - 1)) : 1000);
			bar.setProgressTintList(android.content.res.ColorStateList.valueOf(ui.accent));
			bar.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(ui.line));
			LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, ui.dp(4), 1f);
			blp.rightMargin = ui.dp(10);
			prog.addView(bar, blp);
			int percent = mPageCount > 1 ? Math.round(mPage * 100f / (mPageCount - 1)) : 100;
			prog.addView(text(mActivity, mActivity.getString(R.string.toc_progress, percent, mPage + 1), 12, ui.muted, false));
			root.addView(prog);

			View sep = new View(mActivity);
			sep.setBackgroundColor(ui.line);
			root.addView(sep, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, ui.dp(1))));

			mCurrent = findCurrent(mToc, null);
			// open the parts on the way to the current chapter, close the others
			collapseAll(mToc);
			for (TOCItem p = mCurrent != null ? mCurrent.getParent() : null; p != null; p = p.getParent())
				p.setExpanded(true);
			mList = new ListView(mActivity);
			mList.setDivider(null);
			mList.setSelector(new ColorDrawable(Color.TRANSPARENT));
			mList.setVerticalScrollBarEnabled(true);
			mList.setClipToPadding(false);
			mList.setPadding(ui.dp(8), ui.dp(6), ui.dp(8), ui.dp(24));
			rebuildRows();
			mList.setAdapter(mAdapter);
			root.addView(mList, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
			mList.post(() -> {
				int at = mCurrent != null ? mRows.indexOf(mCurrent) : -1;
				if (at > 0)
					mList.setSelectionFromTop(at, mList.getHeight() / 3);
			});
		} else {
			root.addView(emptyView(), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
		}

		d.setContentView(root);
		Window w = d.getWindow();
		if (w != null) {
			w.setBackgroundDrawable(new ColorDrawable(ui.surface));
			w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
		}
		d.show();
	}

	private String bookLine() {
		BookInfo bi = mReader.getBookInfo();
		FileInfo fi = bi != null ? bi.getFileInfo() : null;
		if (fi == null)
			return "";
		String t = !Utils.empty(fi.title) ? fi.title : fi.getFileNameToDisplay();
		String a = Utils.formatAuthors(fi.authors, fi.language);
		return Utils.empty(a) ? t : a + " · " + t;
	}

	/** The last (deepest) item that starts at or before the current page. */
	private TOCItem findCurrent(TOCItem item, TOCItem best) {
		for (int i = 0; i < item.getChildCount(); i++) {
			TOCItem c = item.getChild(i);
			if (c.getPage() <= mPage)
				best = c;
			else
				break;
			best = findCurrent(c, best);
		}
		return best;
	}

	private static void collapseAll(TOCItem item) {
		for (int i = 0; i < item.getChildCount(); i++) {
			TOCItem c = item.getChild(i);
			c.setExpanded(false);
			collapseAll(c);
		}
	}

	private void rebuildRows() {
		mRows.clear();
		addRows(mToc);
	}

	private void addRows(TOCItem item) {
		for (int i = 0; i < item.getChildCount(); i++) {
			TOCItem c = item.getChild(i);
			mRows.add(c);
			if (c.getChildCount() > 0 && c.getExpanded())
				addRows(c);
		}
	}

	private boolean isAncestorOfCurrent(TOCItem item) {
		for (TOCItem p = mCurrent != null ? mCurrent.getParent() : null; p != null; p = p.getParent())
			if (p == item)
				return true;
		return false;
	}

	private void toggle(TOCItem item) {
		item.setExpanded(!item.getExpanded());
		rebuildRows();
		mAdapter.notifyDataSetChanged();
	}

	private void jump(TOCItem item) {
		mDialog.dismiss();
		mReader.goToPage(item.getPage() + 1);
	}

	// ===== rows =====

	private static class Holder {
		LinearLayout row, main;
		View bar;
		TextView name, here, page;
		ImageButton arrow;
	}

	private final BaseAdapter mAdapter = new BaseAdapter() {
		@Override public int getCount() { return mRows.size(); }
		@Override public Object getItem(int position) { return mRows.get(position); }
		@Override public long getItemId(int position) { return position; }

		@Override
		public View getView(int position, View convertView, ViewGroup parent) {
			Holder h = convertView != null ? (Holder) convertView.getTag() : null;
			if (h == null)
				h = makeRow();
			bind(h, mRows.get(position));
			return h.row;
		}
	};

	private Holder makeRow() {
		Holder h = new Holder();
		h.row = box(mActivity, false);
		h.row.setTag(h);
		h.row.setLayoutParams(new ListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
		h.row.setPadding(0, ui.dp(1), 0, ui.dp(1));

		h.main = box(mActivity, false);
		h.main.setGravity(Gravity.CENTER_VERTICAL);
		h.main.setMinimumHeight(ui.dp(48));
		h.main.setClickable(true);
		h.main.setFocusable(true);
		h.bar = new View(mActivity);
		LinearLayout.LayoutParams barlp = new LinearLayout.LayoutParams(ui.dp(3), ViewGroup.LayoutParams.MATCH_PARENT);
		barlp.topMargin = ui.dp(10);
		barlp.bottomMargin = ui.dp(10);
		barlp.rightMargin = ui.dp(12);
		h.main.addView(h.bar, barlp);
		LinearLayout texts = box(mActivity, true);
		texts.setPadding(0, ui.dp(10), 0, ui.dp(10));
		h.name = text(mActivity, "", 15, ui.ink, false);
		h.name.setLineSpacing(0, 1.1f);
		texts.addView(h.name);
		h.here = text(mActivity, mActivity.getString(R.string.toc_here), 12, ui.accent, true);
		h.here.setPadding(0, ui.dp(2), 0, 0);
		texts.addView(h.here);
		h.main.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		h.page = text(mActivity, "", 13, ui.muted, false);
		h.page.setFontFeatureSettings("tnum");
		h.page.setPadding(ui.dp(12), 0, ui.dp(6), 0);
		h.main.addView(h.page);
		h.row.addView(h.main, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

		h.arrow = new ImageButton(mActivity);
		h.arrow.setImageResource(R.drawable.rovka_rm_chev_down);
		h.arrow.setColorFilter(ui.muted);
		h.arrow.setBackground(ui.clickable(Color.TRANSPARENT, 14));
		h.arrow.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
		h.arrow.setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12));
		h.row.addView(h.arrow, new LinearLayout.LayoutParams(ui.dp(44), ViewGroup.LayoutParams.MATCH_PARENT));
		return h;
	}

	private void bind(Holder h, TOCItem item) {
		boolean cur = item == mCurrent;
		boolean kids = item.getChildCount() > 0;
		boolean open = kids && item.getExpanded();
		boolean marked = cur || (kids && !open && isAncestorOfCurrent(item));
		int level = Math.max(1, item.getLevel());

		h.row.setBackground(cur ? ui.rounded(soft, 14) : null);
		h.main.setBackground(ui.clickable(Color.TRANSPARENT, 14));
		h.main.setPadding(ui.dp(6 + (level - 1) * 18), 0, 0, 0);
		h.bar.setBackgroundColor(marked ? ui.accent : Color.TRANSPARENT);
		String name = item.getName() != null ? item.getName().replaceAll("\\s+", " ").trim() : "";
		h.name.setText(name);
		h.name.setTextSize(level == 1 ? 15 : 14);
		h.name.setTypeface(null, (level == 1 && kids) || cur ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
		h.here.setVisibility(cur ? View.VISIBLE : View.GONE);
		h.page.setText(String.valueOf(item.getPage() + 1));
		h.main.setContentDescription(name + ", " + (item.getPage() + 1) + (cur ? ", " + mActivity.getString(R.string.toc_here) : ""));
		h.main.setOnClickListener(v -> jump(item));

		if (kids) {
			h.arrow.setVisibility(View.VISIBLE);
			h.arrow.setRotation(open ? 180 : 0);
			h.arrow.setContentDescription(mActivity.getString(open ? R.string.toc_collapse : R.string.toc_expand));
			h.arrow.setOnClickListener(v -> toggle(item));
		} else {
			h.arrow.setVisibility(View.GONE);
			h.arrow.setOnClickListener(null);
		}
	}

	private View emptyView() {
		LinearLayout box = box(mActivity, true);
		box.setGravity(Gravity.CENTER);
		box.setPadding(ui.dp(40), 0, ui.dp(40), ui.dp(80));
		LinearLayout circle = box(mActivity, false);
		circle.setGravity(Gravity.CENTER);
		android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
		bg.setShape(android.graphics.drawable.GradientDrawable.OVAL);
		bg.setColor(chip);
		circle.setBackground(bg);
		ImageView icon = new ImageView(mActivity);
		icon.setImageResource(R.drawable.rovka_rm_toc);
		icon.setColorFilter(ui.muted);
		circle.addView(icon, new LinearLayout.LayoutParams(ui.dp(28), ui.dp(28)));
		box.addView(circle, new LinearLayout.LayoutParams(ui.dp(64), ui.dp(64)));
		TextView t = text(mActivity, mActivity.getString(R.string.toc_empty_title), 17, ui.ink, true);
		t.setGravity(Gravity.CENTER);
		t.setPadding(0, ui.dp(14), 0, ui.dp(8));
		box.addView(t);
		TextView m = text(mActivity, mActivity.getString(R.string.toc_empty_text), 14, ui.muted, false);
		m.setGravity(Gravity.CENTER);
		m.setLineSpacing(0, 1.2f);
		box.addView(m);
		TextView go = text(mActivity, mActivity.getString(R.string.rmenu_go_page), 14, ui.onAccent, true);
		go.setGravity(Gravity.CENTER);
		go.setPadding(ui.dp(20), 0, ui.dp(20), 0);
		go.setBackground(ui.clickable(ui.accent, 22));
		go.setClickable(true);
		go.setFocusable(true);
		go.setOnClickListener(v -> {
			mDialog.dismiss();
			mReader.onAction(ReaderAction.GO_PAGE);
		});
		LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(44));
		glp.topMargin = ui.dp(20);
		box.addView(go, glp);
		return box;
	}
}
