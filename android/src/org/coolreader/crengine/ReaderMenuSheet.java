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
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.text.Layout;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.UnderlineSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import org.coolreader.CoolReader;
import org.coolreader.R;

import java.util.ArrayList;

import static org.coolreader.crengine.SupportDialog.box;
import static org.coolreader.crengine.SupportDialog.text;

/**
 * Rovka Reader: the reader menu as a bottom sheet - where I am in the book (chapter, slider, page),
 * ten actions with line icons, and "Back to the text" after a followed link.
 * "Appearance" opens a small panel for font size, line spacing and page color.
 */
public class ReaderMenuSheet implements Settings {

	private final CoolReader mActivity;
	private final ReaderView mReader;
	private final boolean mDark;
	private final RovkaUi ui;
	private final int chip, accentChip;
	private Dialog mDialog;

	private TextView mTopLine, mChapterLine, mPosition;
	private SeekBar mSeek;
	private TOCItem mToc;
	private int mPageCount;
	private boolean mTracking;

	public static void show(CoolReader activity) {
		ReaderView rv = activity.getReaderView();
		if (rv == null)
			return;
		new ReaderMenuSheet(activity, rv).open();
	}

	private ReaderMenuSheet(CoolReader activity, ReaderView reader) {
		mActivity = activity;
		mReader = reader;
		mDark = reader.isNightMode();
		ui = RovkaUi.of(activity, mDark);
		chip = mDark ? 0xFF3A3632 : 0xFFF1EDE6;
		accentChip = mDark ? 0xFF2F4A45 : 0xFFDCEBE7;
	}

	// ===================== the sheet =====================

	private void open() {
		Dialog d = new Dialog(mActivity);
		d.requestWindowFeature(Window.FEATURE_NO_TITLE);
		mDialog = d;

		LinearLayout root = box(mActivity, true);
		root.setGravity(Gravity.BOTTOM);
		root.setOnClickListener(v -> d.dismiss());

		if (mReader.hasLinkBack()) {
			LinearLayout pill = box(mActivity, false);
			pill.setGravity(Gravity.CENTER_VERTICAL);
			pill.setPadding(ui.dp(18), 0, ui.dp(20), 0);
			pill.setBackground(ui.clickable(ui.surface, 22));
			pill.setElevation(ui.dp(4));
			pill.setClickable(true);
			pill.setFocusable(true);
			ImageView bi = icon(R.drawable.rovka_rm_back, ui.accent);
			LinearLayout.LayoutParams bilp = new LinearLayout.LayoutParams(ui.dp(18), ui.dp(18));
			bilp.rightMargin = ui.dp(8);
			pill.addView(bi, bilp);
			pill.addView(text(mActivity, mActivity.getString(R.string.rmenu_back_to_text), 14, ui.ink, true));
			pill.setOnClickListener(v -> {
				d.dismiss();
				mReader.onCommand(ReaderCommand.DCMD_LINK_BACK, 0);
			});
			LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(44));
			plp.gravity = Gravity.CENTER_HORIZONTAL;
			plp.bottomMargin = ui.dp(16);
			root.addView(pill, plp);
		}

		LinearLayout sheet = box(mActivity, true);
		sheet.setClickable(true);	// taps on the sheet do not close it
		sheet.setPadding(ui.dp(16), ui.dp(10), ui.dp(16), ui.dp(18));
		sheet.setBackground(topRounded(ui.surface));
		sheet.addView(handle(), handleParams());

		// book / chapter
		LinearLayout head = box(mActivity, true);
		head.setPadding(ui.dp(4), ui.dp(12), ui.dp(4), 0);
		mTopLine = singleLine(text(mActivity, bookLine(), 12, ui.muted, false));
		head.addView(mTopLine);
		mChapterLine = singleLine(text(mActivity, "", 16, ui.ink, true));
		mChapterLine.setPadding(0, ui.dp(2), 0, 0);
		head.addView(mChapterLine);
		sheet.addView(head);
		showChapter(null);

		// slider with chapter steps
		LinearLayout seekRow = box(mActivity, false);
		seekRow.setGravity(Gravity.CENTER_VERTICAL);
		seekRow.setPadding(0, ui.dp(8), 0, 0);
		seekRow.addView(roundIcon(R.drawable.rovka_rm_prev_chapter, R.string.rmenu_prev_chapter, v -> moveChapter(-1)),
				new LinearLayout.LayoutParams(ui.dp(44), ui.dp(44)));
		mSeek = new SeekBar(mActivity);
		mSeek.setContentDescription(mActivity.getString(R.string.rmenu_seek));
		mSeek.setProgressTintList(ColorStateList.valueOf(ui.accent));
		mSeek.setThumbTintList(ColorStateList.valueOf(ui.accent));
		mSeek.setProgressBackgroundTintList(ColorStateList.valueOf(ui.line));
		mSeek.setEnabled(false);
		mSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
			@Override
			public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
				if (fromUser)
					showPosition(progress);
			}

			@Override
			public void onStartTrackingTouch(SeekBar sb) {
				mTracking = true;
			}

			@Override
			public void onStopTrackingTouch(SeekBar sb) {
				mTracking = false;
				mReader.goToPage(sb.getProgress() + 1);
			}
		});
		seekRow.addView(mSeek, new LinearLayout.LayoutParams(0, ui.dp(44), 1f));
		seekRow.addView(roundIcon(R.drawable.rovka_rm_next_chapter, R.string.rmenu_next_chapter, v -> moveChapter(1)),
				new LinearLayout.LayoutParams(ui.dp(44), ui.dp(44)));
		sheet.addView(seekRow);

		mPosition = text(mActivity, " ", 13, ui.muted, false);
		mPosition.setGravity(Gravity.CENTER);
		mPosition.setPadding(ui.dp(12), ui.dp(4), ui.dp(12), ui.dp(8));
		mPosition.setBackground(ui.clickable(Color.TRANSPARENT, 14));
		mPosition.setContentDescription(mActivity.getString(R.string.rmenu_go_page));
		mPosition.setOnClickListener(v -> act(ReaderAction.GO_PAGE));
		LinearLayout.LayoutParams poslp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
		poslp.gravity = Gravity.CENTER_HORIZONTAL;
		sheet.addView(mPosition, poslp);

		View sep = new View(mActivity);
		sep.setBackgroundColor(ui.track);
		LinearLayout.LayoutParams seplp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, ui.dp(1)));
		seplp.topMargin = ui.dp(4);
		seplp.bottomMargin = ui.dp(8);
		sheet.addView(sep, seplp);

		addGrid(sheet);

		root.addView(sheet, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
		d.setContentView(root);
		d.setCanceledOnTouchOutside(true);
		showBottom(mActivity, d, 0.25f);
		refresh();
	}

	private void addGrid(LinearLayout sheet) {
		ArrayList<Item> items = new ArrayList<>();
		items.add(new Item(R.drawable.rovka_rm_toc, R.string.rmenu_toc, () -> act(ReaderAction.TOC)));
		items.add(new Item(R.drawable.rovka_rm_bookmarks, R.string.rmenu_bookmarks, () -> act(ReaderAction.BOOKMARKS)));
		items.add(new Item(R.drawable.rovka_rm_search, R.string.rmenu_search, () -> act(ReaderAction.SEARCH)));
		items.add(new Item(R.drawable.rovka_rm_tts, R.string.rmenu_tts, () -> act(ReaderAction.TTS_PLAY)));
		Item aa = new Item(0, R.string.rmenu_appearance, () -> {
			mDialog.dismiss();
			new AaPanel(mActivity, mReader).open();
		});
		aa.accent = true;
		items.add(aa);
		items.add(new Item(mDark ? R.drawable.rovka_rm_day : R.drawable.rovka_rm_night,
				mDark ? R.string.rmenu_day : R.string.rmenu_night, () -> act(ReaderAction.TOGGLE_DAY_NIGHT)));
		items.add(new Item(R.drawable.rovka_rm_share, R.string.rmenu_share, () -> act(ReaderAction.SHARE_BOOK)));
		items.add(new Item(R.drawable.rovka_rm_tapzones, R.string.rmenu_tapzones, () -> act(ReaderAction.TAP_ZONE_HELP)));
		items.add(new Item(R.drawable.rovka_rm_settings, R.string.rmenu_settings, () -> act(ReaderAction.OPTIONS)));
		// the app's home screen (FILE_BROWSER_ROOT opens it)
		items.add(new Item(R.drawable.rovka_rm_home, R.string.rmenu_home, () -> act(ReaderAction.FILE_BROWSER_ROOT)));
		if (mActivity.isDeveloperMode())
			items.add(new Item(R.drawable.rovka_rm_log, R.string.rmenu_log, () -> act(ReaderAction.SAVE_LOGCAT)));

		final int cols = 5;
		LinearLayout row = null;
		for (int i = 0; i < items.size(); i++) {
			if (i % cols == 0) {
				row = box(mActivity, false);
				sheet.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
			}
			row.addView(cell(items.get(i)), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		}
		int rest = items.size() % cols;
		if (rest != 0)
			for (int i = rest; i < cols; i++)
				row.addView(new View(mActivity), new LinearLayout.LayoutParams(0, 1, 1f));
	}

	private static class Item {
		final int icon, label;
		final Runnable run;
		boolean accent;

		Item(int icon, int label, Runnable run) {
			this.icon = icon;
			this.label = label;
			this.run = run;
		}
	}

	private View cell(Item it) {
		LinearLayout c = box(mActivity, true);
		c.setGravity(Gravity.CENTER_HORIZONTAL);
		c.setPadding(ui.dp(2), ui.dp(8), ui.dp(2), ui.dp(6));
		c.setMinimumHeight(ui.dp(80));
		c.setBackground(ui.clickable(Color.TRANSPARENT, 14));
		c.setClickable(true);
		c.setFocusable(true);
		String label = mActivity.getString(it.label);
		c.setContentDescription(label.replace("­", ""));
		int color = it.accent ? ui.accent : ui.ink;

		LinearLayout circle = box(mActivity, false);
		circle.setGravity(Gravity.CENTER);
		GradientDrawable bg = new GradientDrawable();
		bg.setShape(GradientDrawable.OVAL);
		bg.setColor(it.accent ? accentChip : chip);
		circle.setBackground(bg);
		if (it.icon != 0) {
			circle.addView(icon(it.icon, color), new LinearLayout.LayoutParams(ui.dp(21), ui.dp(21)));
		} else {
			TextView aa = text(mActivity, "Aa", 18, color, false);
			aa.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD));
			aa.setIncludeFontPadding(false);
			circle.addView(aa);
		}
		c.addView(circle, new LinearLayout.LayoutParams(ui.dp(40), ui.dp(40)));

		TextView t = text(mActivity, label, 11, ui.ink, true);
		t.setGravity(Gravity.CENTER);
		t.setMaxLines(2);
		t.setEllipsize(TextUtils.TruncateAt.END);
		t.setLineSpacing(0, 0.95f);
		t.setPadding(0, ui.dp(6), 0, 0);
		if (Build.VERSION.SDK_INT >= 23) {
			t.setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_FULL);
			t.setBreakStrategy(Layout.BREAK_STRATEGY_BALANCED);
		}
		c.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
		c.setOnClickListener(v -> it.run.run());
		return c;
	}

	// ===================== position =====================

	private void refresh() {
		mReader.getMenuInfo((toc, pos) -> {
			if (mDialog == null || !mDialog.isShowing())
				return;
			mToc = toc;
			if (pos == null || pos.pageCount <= 0) {
				mSeek.setEnabled(false);
				mPosition.setText(" ");
				showChapter(null);
				return;
			}
			mPageCount = pos.pageCount;
			mSeek.setMax(Math.max(0, pos.pageCount - 1));
			mSeek.setEnabled(pos.pageCount > 1);
			if (!mTracking) {
				mSeek.setProgress(pos.pageNumber);
				showPosition(pos.pageNumber);
			}
		});
	}

	/** page: 0-based */
	private void showPosition(int page) {
		if (mPageCount <= 0)
			return;
		int shown = page + 1;
		int percent = mPageCount > 1 ? Math.round(page * 100f / (mPageCount - 1)) : 100;
		String pages = shown + " / " + mPageCount;
		String all = mActivity.getString(R.string.rmenu_position, shown, mPageCount, percent);
		SpannableString ss = new SpannableString(all);
		int at = all.indexOf(pages);
		if (at >= 0) {
			ss.setSpan(new UnderlineSpan(), at, at + pages.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
			ss.setSpan(new android.text.style.ForegroundColorSpan(ui.ink), at, at + pages.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
		}
		mPosition.setText(ss);
		TOCItem ch = null;
		if (mToc != null && mToc.getChildCount() > 0) {
			ch = mToc.getChapterAtPage(page);
			if (ch == mToc)
				ch = null;
		}
		showChapter(ch);
	}

	private void showChapter(TOCItem ch) {
		String name = ch != null ? ch.getName() : null;
		if (name != null)
			name = name.replaceAll("\\s+", " ").trim();
		FileInfo fi = book();
		if (!Utils.empty(name)) {
			mTopLine.setText(bookLine());
			mChapterLine.setText(name);
		} else {
			// no chapters: author above, title below
			String authors = fi != null ? Utils.formatAuthors(fi.authors, fi.language) : null;
			mTopLine.setText(!Utils.empty(authors) ? authors : "");
			mTopLine.setVisibility(Utils.empty(authors) ? View.GONE : View.VISIBLE);
			mChapterLine.setText(title(fi));
			return;
		}
		mTopLine.setVisibility(View.VISIBLE);
	}

	private void moveChapter(int dir) {
		mReader.onCommand(ReaderCommand.DCMD_MOVE_BY_CHAPTER, dir, this::refresh);
	}

	private FileInfo book() {
		BookInfo bi = mReader.getBookInfo();
		return bi != null ? bi.getFileInfo() : null;
	}

	private static String title(FileInfo fi) {
		if (fi == null)
			return "";
		return !Utils.empty(fi.title) ? fi.title : fi.getFileNameToDisplay();
	}

	/** "Author · Title" */
	private String bookLine() {
		FileInfo fi = book();
		if (fi == null)
			return "";
		String authors = Utils.formatAuthors(fi.authors, fi.language);
		String t = title(fi);
		return Utils.empty(authors) ? t : authors + " · " + t;
	}

	private void act(ReaderAction a) {
		mDialog.dismiss();
		mReader.onAction(a);
	}

	// ===================== small helpers (shared with the Aa panel) =====================

	private ImageView icon(int res, int color) {
		ImageView iv = new ImageView(mActivity);
		iv.setImageResource(res);
		iv.setColorFilter(color);
		iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
		return iv;
	}

	private ImageButton roundIcon(int res, int desc, View.OnClickListener l) {
		ImageButton b = new ImageButton(mActivity);
		b.setImageResource(res);
		b.setColorFilter(ui.ink);
		b.setBackground(ui.clickable(Color.TRANSPARENT, 22));
		b.setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12));
		b.setScaleType(ImageView.ScaleType.FIT_CENTER);
		b.setContentDescription(mActivity.getString(desc));
		b.setOnClickListener(l);
		return b;
	}

	private static TextView singleLine(TextView t) {
		t.setSingleLine(true);
		t.setEllipsize(TextUtils.TruncateAt.END);
		return t;
	}

	private View handle() {
		return handle(mActivity, ui);
	}

	static View handle(BaseActivity a, RovkaUi ui) {
		View h = new View(a);
		h.setBackground(ui.rounded(ui.line, 2));
		return h;
	}

	private LinearLayout.LayoutParams handleParams() {
		return handleParams(ui);
	}

	static LinearLayout.LayoutParams handleParams(RovkaUi ui) {
		LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ui.dp(36), ui.dp(4));
		lp.gravity = Gravity.CENTER_HORIZONTAL;
		return lp;
	}

	private GradientDrawable topRounded(int color) {
		return topRounded(ui, color);
	}

	static GradientDrawable topRounded(RovkaUi ui, int color) {
		GradientDrawable bg = ui.rounded(color, 0);
		float r = ui.dp(24);
		bg.setCornerRadii(new float[] { r, r, r, r, 0, 0, 0, 0 });
		return bg;
	}

	/**
	 * Shows a dialog as a full-width bottom sheet. In full screen reading the dialog would bring the
	 * system bars back: it is shown not focusable with the activity's system UI flags, then made focusable.
	 */
	@SuppressWarnings("deprecation")
	static void showBottom(BaseActivity a, Dialog d, float dim) {
		showBottom(a, d, dim, false);
	}

	/**
	 * keyboard: the sheet has a text field. Then it is shown as a normal (not full screen) window that
	 * resizes above the keyboard - in full screen mode Android does not move a window up for the keyboard,
	 * so the field would stay under it.
	 */
	static void showBottom(BaseActivity a, Dialog d, float dim, boolean keyboard) {
		Window w = d.getWindow();
		if (w == null) {
			d.show();
			return;
		}
		w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
		w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
		w.setGravity(Gravity.BOTTOM);
		if (dim > 0) {
			w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
			w.setDimAmount(dim);
		} else {
			w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
		}
		if (keyboard) {
			w.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
			w.addFlags(WindowManager.LayoutParams.FLAG_FORCE_NOT_FULLSCREEN);
			w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
			d.show();
			return;
		}
		boolean fullscreen = a.isFullscreen();
		if (fullscreen) {
			w.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
			w.getDecorView().setSystemUiVisibility(a.getWindow().getDecorView().getSystemUiVisibility());
		}
		d.show();
		if (fullscreen)
			w.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
	}
}
