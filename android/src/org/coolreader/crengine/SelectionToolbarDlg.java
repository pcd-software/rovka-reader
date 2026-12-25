/*
 * CoolReader for Android
 * Copyright (C) 2011 Vadim Lopatin <coolreader.org@gmail.com>
 * Rovka Reader changes Copyright (C) 2026 pcd
 *
 * This program is free software: you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation, either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 51 Franklin Street, Fifth Floor, Boston, MA  02110-1301, USA.
 */

package org.coolreader.crengine;

import android.app.Dialog;
import android.app.SearchManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.util.Log;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;

import org.coolreader.CoolReader;
import org.coolreader.R;

import java.util.List;

import static org.coolreader.crengine.SupportDialog.box;
import static org.coolreader.crengine.SupportDialog.text;

/**
 * Rovka Reader: the card that comes up next to selected text - highlight, note, copy, share, search,
 * more (the text tools of the phone: translate, Wikipedia, dictionaries...), and word by word
 * adjusting of both ends. It sits under the selection, or over it when there is no room below.
 */
public class SelectionToolbarDlg {
	PopupWindow mWindow;
	View mAnchor;
	CoolReader mCoolReader;
	ReaderView mReaderView;
	View mPanel;
	Selection selection;
	private final RovkaUi ui;

	static public void showDialog(CoolReader coolReader, ReaderView readerView, final Selection selection) {
		SelectionToolbarDlg dlg = new SelectionToolbarDlg(coolReader, readerView, selection);
		Log.d("cr3", "popup: " + dlg.mWindow.getWidth() + "x" + dlg.mWindow.getHeight());
	}

	private boolean pageModeSet = false;
	private boolean changedPageMode;

	private void setReaderMode() {
		if (pageModeSet)
			return;
		String oldViewSetting = mReaderView.getSetting(ReaderView.PROP_PAGE_VIEW_MODE);
		if ("1".equals(oldViewSetting)) {
			changedPageMode = true;
			mReaderView.setViewModeNonPermanent(ViewMode.SCROLL);
		}
		pageModeSet = true;
	}

	private void restoreReaderMode() {
		if (changedPageMode) {
			mReaderView.setViewModeNonPermanent(ViewMode.PAGES);
		}
	}

	private void changeSelectionBound(boolean start, int delta) {
		L.d("changeSelectionBound(" + (start ? "start" : "end") + ", " + delta + ")");
		setReaderMode();
		ReaderCommand cmd = start ? ReaderCommand.DCMD_SELECT_MOVE_LEFT_BOUND_BY_WORDS : ReaderCommand.DCMD_SELECT_MOVE_RIGHT_BOUND_BY_WORDS;
		mReaderView.moveSelection(cmd, delta, new ReaderView.MoveSelectionCallback() {
			@Override
			public void onNewSelection(Selection selection) {
				Log.d("cr3", "onNewSelection: " + selection.text);
				SelectionToolbarDlg.this.selection = selection;
			}

			@Override
			public void onFail() {
				Log.d("cr3", "fail()");
			}
		});
	}

	private void closeDialog(boolean clearSelection) {
		if (clearSelection)
			mReaderView.clearSelection();
		restoreReaderMode();
		mWindow.dismiss();
	}

	private boolean keepSelection() {
		return mReaderView.getSettings().getBool(ReaderView.PROP_APP_SELECTION_PERSIST, false);
	}

	public SelectionToolbarDlg(CoolReader coolReader, ReaderView readerView, Selection sel) {
		this.selection = sel;
		mCoolReader = coolReader;
		mReaderView = readerView;
		mAnchor = readerView.getSurface();
		ui = RovkaUi.of(coolReader);

		mPanel = buildCard();
		mWindow = new PopupWindow(mAnchor.getContext());
		mWindow.setTouchInterceptor((v, event) -> {
			if (event.getAction() == MotionEvent.ACTION_OUTSIDE) {
				closeDialog(true);
				return true;
			}
			return false;
		});
		mPanel.setFocusable(true);
		mPanel.setFocusableInTouchMode(true);
		mPanel.setOnKeyListener((v, keyCode, event) -> {
			if (keyCode == KeyEvent.KEYCODE_BACK) {
				if (event.getAction() == KeyEvent.ACTION_UP)
					closeDialog(true);
				return true;
			}
			return false;
		});
		mWindow.setOnDismissListener(() -> {
			restoreReaderMode();
			if (!mKeepOnDismiss)
				mReaderView.clearSelection();
		});
		mWindow.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
		mWindow.setElevation(ui.dp(8));
		mWindow.setFocusable(true);
		mWindow.setTouchable(true);
		mWindow.setOutsideTouchable(true);
		mWindow.setContentView(mPanel);

		// width: the page minus a margin, not wider than a comfortable card
		int surfaceW = mAnchor.getWidth(), surfaceH = mAnchor.getHeight();
		int cardW = Math.min(surfaceW - ui.dp(24), ui.dp(440));
		mPanel.measure(View.MeasureSpec.makeMeasureSpec(cardW, View.MeasureSpec.EXACTLY),
				View.MeasureSpec.makeMeasureSpec(surfaceH, View.MeasureSpec.AT_MOST));
		int cardH = mPanel.getMeasuredHeight();
		mWindow.setWidth(cardW);
		mWindow.setHeight(cardH);

		// under the selection if there is room, else over it, else at the bottom
		int top = Math.min(sel.startY, sel.endY), bottom = Math.max(sel.startY, sel.endY);
		int gap = ui.dp(30);
		int y;
		if (bottom + gap + cardH < surfaceH - ui.dp(12))
			y = bottom + gap;
		else if (top - gap - cardH > ui.dp(12))
			y = top - gap - cardH;
		else
			y = surfaceH - cardH - ui.dp(16);
		int[] location = new int[2];
		mAnchor.getLocationInWindow(location);
		int x = location[0] + (surfaceW - cardW) / 2;
		mWindow.showAtLocation(mAnchor, Gravity.TOP | Gravity.LEFT, x, location[1] + y);
	}

	private boolean mKeepOnDismiss;

	// ===================== the card =====================

	private View buildCard() {
		LinearLayout card = box(mCoolReader, true);
		card.setPadding(ui.dp(6), ui.dp(8), ui.dp(6), ui.dp(10));
		GradientDrawable cardBg = ui.rounded(ui.surface, 20);
		cardBg.setStroke(Math.max(1, ui.dp(1)), ui.line);
		card.setBackground(cardBg);

		LinearLayout row = box(mCoolReader, false);
		row.setBaselineAligned(false);
		row.addView(action(R.drawable.rovka_ic_highlight, R.string.sel_highlight, true, v -> highlight()), actionLp());
		row.addView(action(R.drawable.rovka_ic_note, R.string.sel_note, false, v -> {
			mReaderView.showNewBookmarkDialog(selection);
			closeDialog(true);
		}), actionLp());
		row.addView(action(R.drawable.rovka_ic_copy, R.string.sel_copy, false, v -> {
			mReaderView.copyToClipboard(selection.text);
			closeDialog(true);
		}), actionLp());
		row.addView(action(R.drawable.rovka_ic_share, R.string.sel_share, false, v -> {
			shareQuote();
			closeDialog(true);
		}), actionLp());
		View search = action(R.drawable.rovka_ic_search, R.string.sel_search, false, v -> {
			mReaderView.showSearchDialog(selection.text.trim());
			closeDialog(true);
		});
		search.setOnLongClickListener(v -> {
			webSearch(selection.text);
			closeDialog(true);
			return true;
		});
		row.addView(search, actionLp());
		row.addView(action(R.drawable.rovka_ic_more, R.string.sel_more, false, v -> {
			String text = selection.text;
			mKeepOnDismiss = keepSelection();
			closeDialog(!mKeepOnDismiss);
			showMore(text);
		}), actionLp());
		card.addView(row);

		View line = new View(mCoolReader);
		line.setBackgroundColor(ui.line);
		LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, ui.dp(1)));
		llp.setMargins(ui.dp(8), ui.dp(4), ui.dp(8), ui.dp(8));
		card.addView(line, llp);

		// Rovka Reader: footnotes next to the selection, and the notes page of the book
		boolean noteRows = false;
		if (selection.noteLinks != null) {
			for (int i = 0; i + 1 < selection.noteLinks.length && i < 6; i += 2) {
				final String href = selection.noteLinks[i];
				final String label = selection.noteLinks[i + 1];
				String l = label != null ? label.replaceAll("[\\[\\]()]", "").trim() : "";
				String title = l.length() > 0 && l.length() <= 8 ? mCoolReader.getString(R.string.fn_title_n, l) : mCoolReader.getString(R.string.fn_title);
				card.addView(noteRow(R.drawable.rovka_ic_footnote, title, mCoolReader.getString(R.string.fn_view), true, v -> {
					closeDialog(true);
					mReaderView.showFootnote(href, label);
				}), noteRowLp());
				noteRows = true;
			}
		}
		if (selection.notesStart != null) {
			final String pos = selection.notesStart;
			card.addView(noteRow(R.drawable.rovka_ic_notes, mCoolReader.getString(R.string.fn_notes), mCoolReader.getString(R.string.fn_notes_sub), false, v -> {
				closeDialog(true);
				mReaderView.goToNotes(pos);
			}), noteRowLp());
			noteRows = true;
		}
		if (noteRows) {
			View line2 = new View(mCoolReader);
			line2.setBackgroundColor(ui.line);
			LinearLayout.LayoutParams llp2 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, ui.dp(1)));
			llp2.setMargins(ui.dp(8), ui.dp(6), ui.dp(8), ui.dp(8));
			card.addView(line2, llp2);
		}

		LinearLayout bounds = box(mCoolReader, false);
		bounds.setGravity(Gravity.CENTER_VERTICAL);
		bounds.setPadding(ui.dp(8), 0, ui.dp(8), 0);
		bounds.addView(stepper(R.string.sel_start, true));
		View spacer = new View(mCoolReader);
		bounds.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));
		bounds.addView(stepper(R.string.sel_end, false));
		card.addView(bounds);

		TextView hint = text(mCoolReader, mCoolReader.getString(R.string.sel_hint), 11, ui.muted, false);
		hint.setGravity(Gravity.CENTER);
		hint.setPadding(0, ui.dp(8), 0, 0);
		card.addView(hint);
		return card;
	}

	private LinearLayout.LayoutParams noteRowLp() {
		LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(50));
		lp.bottomMargin = ui.dp(2);
		return lp;
	}

	/** Rovka Reader: "Note 25 · View" / "Notes · the book's notes page" row of the card. */
	private View noteRow(int icon, String title, String sub, boolean accent, View.OnClickListener onClick) {
		LinearLayout r = box(mCoolReader, false);
		r.setGravity(Gravity.CENTER_VERTICAL);
		r.setPadding(ui.dp(14), 0, ui.dp(14), 0);
		r.setBackground(ui.clickable(accent ? ui.accentSoft : Color.TRANSPARENT, 14));
		r.setClickable(true);
		r.setFocusable(true);
		ImageView iv = new ImageView(mCoolReader);
		iv.setImageResource(icon);
		iv.setColorFilter(accent ? ui.accent : ui.ink);
		r.addView(iv, new LinearLayout.LayoutParams(ui.dp(22), ui.dp(22)));
		android.text.SpannableStringBuilder sb = new android.text.SpannableStringBuilder(title);
		sb.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), 0, title.length(), 0);
		int subStart = sb.length();
		sb.append("  ·  ").append(sub);
		sb.setSpan(new android.text.style.ForegroundColorSpan(ui.muted), subStart, sb.length(), 0);
		TextView t = text(mCoolReader, "", 14, ui.ink, false);
		t.setText(sb);
		t.setMaxLines(1);
		t.setEllipsize(android.text.TextUtils.TruncateAt.END);
		t.setPadding(ui.dp(12), 0, ui.dp(8), 0);
		r.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		TextView chev = text(mCoolReader, "›", 18, accent ? ui.accent : ui.muted, false);
		r.addView(chev);
		r.setContentDescription(title + ", " + sub);
		r.setOnClickListener(onClick);
		return r;
	}

	private LinearLayout.LayoutParams actionLp() {
		return new LinearLayout.LayoutParams(0, ui.dp(64), 1f);
	}

	private View action(int icon, int label, boolean accent, View.OnClickListener onClick) {
		LinearLayout b = box(mCoolReader, true);
		b.setGravity(Gravity.CENTER);
		b.setClickable(true);
		b.setFocusable(true);
		b.setBackground(ui.clickable(Color.TRANSPARENT, 14));
		ImageView iv = new ImageView(mCoolReader);
		iv.setImageResource(icon);
		iv.setColorFilter(accent ? ui.accent : ui.ink);
		b.addView(iv, new LinearLayout.LayoutParams(ui.dp(22), ui.dp(22)));
		TextView t = text(mCoolReader, mCoolReader.getString(label), 11, ui.ink, true);
		t.setGravity(Gravity.CENTER);
		t.setMaxLines(1);
		t.setPadding(0, ui.dp(6), 0, 0);
		if (android.os.Build.VERSION.SDK_INT >= 26)
			t.setAutoSizeTextTypeUniformWithConfiguration(8, 11, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
		b.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
		b.setContentDescription(mCoolReader.getString(label));
		b.setOnClickListener(onClick);
		return b;
	}

	/** "start ‹ ›" or "end ‹ ›": moves that end of the selection by one word. */
	private View stepper(int label, boolean start) {
		LinearLayout s = box(mCoolReader, false);
		s.setGravity(Gravity.CENTER_VERTICAL);
		TextView t = text(mCoolReader, mCoolReader.getString(label), 12, ui.muted, false);
		t.setPadding(0, 0, ui.dp(6), 0);
		s.addView(t);
		s.addView(stepButton("‹", start ? R.string.sel_start_left : R.string.sel_end_left, v -> changeSelectionBound(start, -1)));
		View gap = new View(mCoolReader);
		s.addView(gap, new LinearLayout.LayoutParams(ui.dp(6), 1));
		s.addView(stepButton("›", start ? R.string.sel_start_right : R.string.sel_end_right, v -> changeSelectionBound(start, 1)));
		return s;
	}

	private View stepButton(String glyph, int description, View.OnClickListener onClick) {
		TextView b = text(mCoolReader, glyph, 17, ui.ink, false);
		b.setGravity(Gravity.CENTER);
		GradientDrawable bg = ui.rounded(Color.TRANSPARENT, 18);
		bg.setStroke(Math.max(1, ui.dp(1)), ui.line);
		b.setBackground(bg);
		b.setClickable(true);
		b.setFocusable(true);
		b.setContentDescription(mCoolReader.getString(description));
		b.setOnClickListener(onClick);
		b.setLayoutParams(new LinearLayout.LayoutParams(ui.dp(38), ui.dp(38)));
		return b;
	}

	// ===================== actions =====================

	/** Saves the highlight at once (no dialog); a short bar offers to undo it. */
	private void highlight() {
		final Bookmark bmk = mReaderView.addHighlight(selection);
		closeDialog(true);
		if (bmk != null)
			RovkaSnackbar.show(mCoolReader, mCoolReader.getString(R.string.sel_highlighted),
					mCoolReader.getString(R.string.sel_undo), () -> mReaderView.removeBookmark(bmk));
	}

	/** The quote with the book's title and author, to Android's share sheet. */
	private void shareQuote() {
		String quote = selection.text != null ? selection.text.trim() : "";
		if (quote.length() == 0)
			return;
		StringBuilder sb = new StringBuilder();
		sb.append('„').append(quote).append('”');
		FileInfo fi = mReaderView.getOpenedFileInfo();
		if (fi != null) {
			String title = !Utils.empty(fi.title) ? fi.title : fi.getFileNameToDisplay();
			String authors = Utils.formatAuthors(fi.authors, fi.language);
			sb.append("\n— ").append(title);
			if (!Utils.empty(authors))
				sb.append(", ").append(authors);
		}
		Intent intent = new Intent(Intent.ACTION_SEND);
		intent.setType("text/plain");
		intent.putExtra(Intent.EXTRA_TEXT, sb.toString());
		try {
			mCoolReader.startActivity(Intent.createChooser(intent, mCoolReader.getString(R.string.sel_share)));
		} catch (Exception e) {
			mCoolReader.showToast(R.string.share_no_app);
		}
	}

	private void webSearch(String text) {
		Intent intent = new Intent(Intent.ACTION_WEB_SEARCH);
		intent.putExtra(SearchManager.QUERY, text != null ? text.trim() : "");
		try {
			mCoolReader.startActivity(intent);
		} catch (Exception e) {
			mCoolReader.showToast(R.string.share_no_app);
		}
	}

	// ===================== more: the phone's text tools =====================

	private void showMore(final String text) {
		final String quote = text != null ? text.trim() : "";
		Dialog d = new Dialog(mCoolReader);
		d.requestWindowFeature(Window.FEATURE_NO_TITLE);

		LinearLayout sheet = box(mCoolReader, true);
		sheet.setPadding(ui.dp(20), ui.dp(10), ui.dp(20), ui.dp(24));
		GradientDrawable bg = ui.rounded(ui.surface, 0);
		float r = ui.dp(24);
		bg.setCornerRadii(new float[] { r, r, r, r, 0, 0, 0, 0 });
		sheet.setBackground(bg);
		View handle = new View(mCoolReader);
		handle.setBackground(ui.rounded(ui.line, 2));
		LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(ui.dp(36), ui.dp(4));
		hlp.gravity = Gravity.CENTER_HORIZONTAL;
		sheet.addView(handle, hlp);

		String shown = quote.length() > 40 ? quote.substring(0, 40) + "…" : quote;
		TextView title = text(mCoolReader, "„" + shown + "”", 18, ui.ink, true);
		title.setPadding(0, ui.dp(14), 0, 0);
		sheet.addView(title);
		TextView sub = text(mCoolReader, mCoolReader.getString(R.string.sel_more_title), 13, ui.muted, false);
		sub.setPadding(0, ui.dp(2), 0, ui.dp(10));
		sheet.addView(sub);

		LinearLayout list = box(mCoolReader, true);
		list.setBackground(ui.rounded(ui.bg, 16));
		PackageManager pm = mCoolReader.getPackageManager();
		Intent probe = new Intent(Intent.ACTION_PROCESS_TEXT).setType("text/plain");
		List<ResolveInfo> tools;
		try {
			tools = pm.queryIntentActivities(probe, 0);
		} catch (Exception e) {
			tools = java.util.Collections.emptyList();
		}
		int count = 0;
		for (ResolveInfo ri : tools) {
			if (ri.activityInfo == null || mCoolReader.getPackageName().equals(ri.activityInfo.packageName))
				continue;
			if (count++ > 0) {
				View sep = new View(mCoolReader);
				sep.setBackgroundColor(ui.line);
				list.addView(sep, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, ui.dp(1))));
			}
			LinearLayout item = box(mCoolReader, false);
			item.setGravity(Gravity.CENTER_VERTICAL);
			item.setPadding(ui.dp(14), ui.dp(10), ui.dp(14), ui.dp(10));
			item.setBackground(ui.clickable(Color.TRANSPARENT, 0));
			item.setClickable(true);
			ImageView icon = new ImageView(mCoolReader);
			try {
				Drawable dr = ri.loadIcon(pm);
				icon.setImageDrawable(dr);
			} catch (Exception ignored) {
			}
			item.addView(icon, new LinearLayout.LayoutParams(ui.dp(36), ui.dp(36)));
			LinearLayout names = box(mCoolReader, true);
			names.setPadding(ui.dp(14), 0, 0, 0);
			CharSequence label = ri.loadLabel(pm);
			names.addView(text(mCoolReader, label != null ? label.toString() : ri.activityInfo.packageName, 15, ui.ink, true));
			CharSequence appName = null;
			try {
				appName = pm.getApplicationLabel(ri.activityInfo.applicationInfo);
			} catch (Exception ignored) {
			}
			if (appName != null && label != null && !appName.toString().equals(label.toString()))
				names.addView(text(mCoolReader, appName.toString(), 12, ui.muted, false));
			item.addView(names, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
			final String pkg = ri.activityInfo.packageName, cls = ri.activityInfo.name;
			item.setOnClickListener(v -> {
				d.dismiss();
				Intent i = new Intent(Intent.ACTION_PROCESS_TEXT);
				i.setType("text/plain");
				i.setClassName(pkg, cls);
				i.putExtra(Intent.EXTRA_PROCESS_TEXT, quote);
				i.putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true);
				try {
					mCoolReader.startActivity(i);
				} catch (Exception e) {
					mCoolReader.showToast(R.string.share_no_app);
				}
			});
			list.addView(item);
		}
		if (count == 0) {
			TextView none = text(mCoolReader, mCoolReader.getString(R.string.sel_more_none), 13, ui.muted, false);
			none.setPadding(ui.dp(14), ui.dp(14), ui.dp(14), ui.dp(14));
			list.addView(none);
		}
		android.widget.ScrollView scroll = new android.widget.ScrollView(mCoolReader);
		scroll.addView(list);
		int maxList = (int) (mCoolReader.getResources().getDisplayMetrics().heightPixels * 0.45f);
		sheet.addView(new LimitedHeight(mCoolReader, scroll, maxList));

		LinearLayout buttons = box(mCoolReader, false);
		buttons.setBaselineAligned(false);
		LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
		blp.topMargin = ui.dp(14);
		sheet.addView(buttons, blp);
		TextView web = outlineButton(mCoolReader.getString(R.string.sel_more_web));
		web.setOnClickListener(v -> {
			d.dismiss();
			webSearch(quote);
		});
		LinearLayout.LayoutParams b1 = new LinearLayout.LayoutParams(0, ui.dp(46), 1f);
		b1.rightMargin = ui.dp(10);
		buttons.addView(web, b1);
		TextView dict = outlineButton(mCoolReader.getString(R.string.sel_more_dict));
		dict.setOnClickListener(v -> {
			d.dismiss();
			ReaderSheets.showDictionaries(mCoolReader, mReaderView, quote);
		});
		buttons.addView(dict, new LinearLayout.LayoutParams(0, ui.dp(46), 1f));
		TextView info = text(mCoolReader, mCoolReader.getString(R.string.sel_more_hint), 12, ui.muted, false);
		info.setGravity(Gravity.CENTER);
		info.setPadding(0, ui.dp(12), 0, 0);
		sheet.addView(info);

		d.setContentView(sheet);
		d.setCanceledOnTouchOutside(true);
		Window w = d.getWindow();
		if (w != null) {
			w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
			w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
			w.setGravity(Gravity.BOTTOM);
			w.addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND);
			w.setDimAmount(0.35f);
		}
		d.show();
	}

	private TextView outlineButton(String label) {
		TextView b = text(mCoolReader, label, 14, ui.ink, true);
		b.setGravity(Gravity.CENTER);
		b.setMaxLines(1);
		if (android.os.Build.VERSION.SDK_INT >= 26)
			b.setAutoSizeTextTypeUniformWithConfiguration(10, 14, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
		b.setPadding(ui.dp(8), 0, ui.dp(8), 0);
		GradientDrawable bg = ui.rounded(Color.TRANSPARENT, 23);
		bg.setStroke(Math.max(1, ui.dp(1)) + 1, ui.line);
		b.setBackground(bg);
		b.setClickable(true);
		b.setFocusable(true);
		return b;
	}

	/** Holds its child at no more than the given height. */
	private static class LimitedHeight extends android.widget.FrameLayout {
		private final int mMax;

		LimitedHeight(android.content.Context c, View child, int max) {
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
