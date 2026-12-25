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
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

import org.coolreader.CoolReader;
import org.coolreader.Dictionaries;
import org.coolreader.R;

import java.util.List;

import static org.coolreader.crengine.SupportDialog.box;
import static org.coolreader.crengine.SupportDialog.text;

/**
 * Rovka Reader: the small sheets of the reader - go to a page or percent, write or edit a note,
 * choose a dictionary. They follow the reader's light / dark mode.
 */
public final class ReaderSheets {

	private ReaderSheets() {
	}

	private static RovkaUi ui(CoolReader a, ReaderView rv) {
		return RovkaUi.of(a, rv != null && rv.isNightMode());
	}

	static Dialog sheetDialog(CoolReader a, RovkaUi ui, LinearLayout content, boolean keyboard) {
		Dialog d = new Dialog(a);
		d.requestWindowFeature(Window.FEATURE_NO_TITLE);
		content.setBackground(ReaderMenuSheet.topRounded(ui, ui.surface));
		d.setContentView(content);
		d.setCanceledOnTouchOutside(true);
		Window w = d.getWindow();
		if (w != null && keyboard) {
			w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
			if (android.os.Build.VERSION.SDK_INT >= 30) {
				// Edge to edge (Android 15+ always): the window is not resized for the keyboard,
				// so the sheet itself moves its content above the keyboard and the navigation bar.
				w.setDecorFitsSystemWindows(false);
				final int base = content.getPaddingBottom();
				content.setOnApplyWindowInsetsListener((v, insets) -> {
					android.graphics.Insets in = insets.getInsets(android.view.WindowInsets.Type.ime() | android.view.WindowInsets.Type.navigationBars());
					v.setPadding(v.getPaddingLeft(), v.getPaddingTop(), v.getPaddingRight(), base + in.bottom);
					return insets;
				});
			}
		}
		return d;
	}

	private static LinearLayout sheetBox(CoolReader a, RovkaUi ui, String title) {
		LinearLayout s = box(a, true);
		s.setPadding(ui.dp(20), ui.dp(10), ui.dp(20), ui.dp(22));
		s.addView(ReaderMenuSheet.handle(a, ui), ReaderMenuSheet.handleParams(ui));
		TextView t = text(a, title, 18, ui.ink, true);
		t.setPadding(0, ui.dp(14), 0, ui.dp(4));
		s.addView(t);
		return s;
	}

	private static EditText field(CoolReader a, RovkaUi ui) {
		EditText e = new EditText(a);
		e.setTextColor(ui.ink);
		e.setHintTextColor(ui.muted);
		GradientDrawable bg = ui.rounded(Color.TRANSPARENT, 16);
		bg.setStroke(ui.dp(2), ui.accent);
		e.setBackground(bg);
		return e;
	}

	private static void hideKeyboard(Context ctx, View v) {
		InputMethodManager imm = (InputMethodManager) ctx.getSystemService(Context.INPUT_METHOD_SERVICE);
		if (imm != null)
			imm.hideSoftInputFromWindow(v.getWindowToken(), 0);
	}

	// ===================== go to a page / percent =====================

	public static void showGoTo(CoolReader a, ReaderView rv, boolean percentFirst) {
		rv.getMenuInfo((toc, pos) -> {
			if (pos == null || pos.pageCount <= 0)
				return;
			new GoTo(a, rv, toc, pos, percentFirst).open();
		});
	}

	private static class GoTo {
		final CoolReader a;
		final ReaderView rv;
		final TOCItem toc;
		final PositionProperties pos;
		final RovkaUi ui;
		boolean percent;
		Dialog d;
		EditText edit;
		TextView suffix, hint, go;
		LinearLayout seg;

		GoTo(CoolReader a, ReaderView rv, TOCItem toc, PositionProperties pos, boolean percent) {
			this.a = a;
			this.rv = rv;
			this.toc = toc;
			this.pos = pos;
			this.percent = percent;
			ui = ui(a, rv);
		}

		int curPercent() {
			return pos.pageCount > 1 ? Math.round(pos.pageNumber * 100f / (pos.pageCount - 1)) : 100;
		}

		String chapter(int page0) {
			if (toc == null || toc.getChildCount() == 0)
				return null;
			TOCItem ch = toc.getChapterAtPage(page0);
			if (ch == null || ch == toc || ch.getName() == null)
				return null;
			return ch.getName().replaceAll("\\s+", " ").trim();
		}

		void open() {
			LinearLayout s = sheetBox(a, ui, a.getString(R.string.go_title));
			String ch = chapter(pos.pageNumber);
			String now = a.getString(R.string.go_now, pos.pageNumber + 1, curPercent());
			if (ch != null)
				now = a.getString(R.string.go_now_chapter, pos.pageNumber + 1, ch, curPercent());
			TextView nowView = text(a, now, 13, ui.muted, false);
			nowView.setSingleLine(true);
			nowView.setEllipsize(android.text.TextUtils.TruncateAt.END);
			nowView.setPadding(0, 0, 0, ui.dp(14));
			s.addView(nowView);

			seg = box(a, false);
			seg.setPadding(ui.dp(3), ui.dp(3), ui.dp(3), ui.dp(3));
			seg.setBackground(ui.rounded(ui.bg, 22));
			s.addView(seg, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

			LinearLayout fieldRow = box(a, false);
			fieldRow.setGravity(Gravity.CENTER_VERTICAL);
			fieldRow.setPadding(ui.dp(16), 0, ui.dp(16), 0);
			GradientDrawable fb = ui.rounded(Color.TRANSPARENT, 16);
			fb.setStroke(ui.dp(2), ui.accent);
			fieldRow.setBackground(fb);
			edit = new EditText(a);
			edit.setBackground(null);
			edit.setSingleLine(true);
			edit.setInputType(InputType.TYPE_CLASS_NUMBER);
			edit.setImeOptions(EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
			edit.setTextSize(24);
			edit.setTypeface(Typeface.DEFAULT_BOLD);
			edit.setTextColor(ui.ink);
			edit.setPadding(0, 0, 0, 0);
			edit.setOnEditorActionListener((v, id, ev) -> {
				doGo();
				return true;
			});
			edit.addTextChangedListener(new TextWatcher() {
				@Override public void beforeTextChanged(CharSequence c, int x, int y, int z) { }
				@Override public void onTextChanged(CharSequence c, int x, int y, int z) { }
				@Override public void afterTextChanged(Editable e) { updateHint(); }
			});
			fieldRow.addView(edit, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
			suffix = text(a, "", 15, ui.muted, false);
			fieldRow.addView(suffix);
			LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(58));
			flp.topMargin = ui.dp(14);
			s.addView(fieldRow, flp);

			hint = text(a, "", 13, ui.muted, false);
			hint.setPadding(ui.dp(4), ui.dp(8), ui.dp(4), 0);
			hint.setMinHeight(ui.dp(26));
			s.addView(hint);

			LinearLayout buttons = box(a, false);
			buttons.setPadding(0, ui.dp(14), 0, 0);
			TextView cancel = RovkaDialog.secondaryButton(a, ui, a.getString(R.string.rd_cancel));
			cancel.setOnClickListener(v -> d.dismiss());
			LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ui.dp(48), 1f);
			clp.rightMargin = ui.dp(10);
			buttons.addView(cancel, clp);
			go = RovkaDialog.primaryButton(a, ui, a.getString(R.string.go_button), ui.accent);
			go.setOnClickListener(v -> doGo());
			buttons.addView(go, new LinearLayout.LayoutParams(0, ui.dp(48), 1f));
			s.addView(buttons);

			d = sheetDialog(a, ui, s, true);
			ReaderMenuSheet.showBottom(a, d, 0.28f, true);
			setMode(percent);
			edit.requestFocus();
		}

		void setMode(boolean pct) {
			percent = pct;
			seg.removeAllViews();
			int[] labels = { R.string.go_mode_page, R.string.go_mode_percent };
			for (int i = 0; i < 2; i++) {
				boolean on = (i == 1) == percent;
				final boolean p = i == 1;
				TextView b = text(a, a.getString(labels[i]), 13, on ? ui.onAccent : ui.ink, true);
				b.setGravity(Gravity.CENTER);
				b.setBackground(ui.clickable(on ? ui.accent : Color.TRANSPARENT, 19));
				b.setClickable(true);
				b.setFocusable(true);
				b.setSelected(on);
				b.setOnClickListener(v -> {
					if (p != percent)
						setMode(p);
				});
				seg.addView(b, new LinearLayout.LayoutParams(0, ui.dp(38), 1f));
			}
			String v = String.valueOf(percent ? curPercent() : pos.pageNumber + 1);
			edit.setText(v);
			edit.setSelection(0, v.length());
			edit.setContentDescription(a.getString(percent ? R.string.go_mode_percent : R.string.go_mode_page));
			suffix.setText(percent ? "%" : "/ " + pos.pageCount);
			updateHint();
		}

		int value() {
			try {
				return Integer.parseInt(edit.getText().toString().trim());
			} catch (NumberFormatException e) {
				return -1;
			}
		}

		boolean valid(int v) {
			return percent ? v >= 0 && v <= 100 : v >= 1 && v <= pos.pageCount;
		}

		void updateHint() {
			int v = value();
			boolean ok = valid(v);
			int danger = ui.isDark() ? RovkaDialog.DANGER_DARK : RovkaDialog.DANGER_LIGHT;
			String h;
			if (edit.getText().length() == 0)
				h = percent ? a.getString(R.string.go_range, 0, 100) : a.getString(R.string.go_range, 1, pos.pageCount);
			else if (!ok)
				h = percent ? a.getString(R.string.go_range, 0, 100) : a.getString(R.string.go_out_of_range, pos.pageCount);
			else if (percent)
				h = a.getString(R.string.go_about_page, Math.max(1, Math.round(v / 100f * pos.pageCount)));
			else {
				String ch = chapter(v - 1);
				h = ch != null ? ch : "";
			}
			hint.setText(h);
			hint.setTextColor(!ok && edit.getText().length() > 0 ? danger : ui.muted);
			go.setEnabled(ok);
			go.setAlpha(ok ? 1f : 0.5f);
		}

		void doGo() {
			int v = value();
			if (!valid(v))
				return;
			hideKeyboard(a, edit);
			d.dismiss();
			if (percent)
				rv.goToPercent(v);
			else
				rv.goToPage(v);
		}
	}

	// ===================== note =====================

	/**
	 * Writes or edits the note of a highlight / note. isNew: a new bookmark from a selection.
	 * done runs after saving or deleting (may be null).
	 */
	public static void showNote(CoolReader a, ReaderView rv, Bookmark bookmark, boolean isNew, Runnable done) {
		RovkaUi ui = ui(a, rv);
		LinearLayout s = sheetBox(a, ui, a.getString(R.string.note_title));
		String quote = bookmark.getPosText();
		if (quote != null && quote.trim().length() > 0) {
			TextView q = text(a, quote.replaceAll("\\s+", " ").trim(), 15, ui.ink, false);
			q.setTypeface(Typeface.SERIF);
			q.setLineSpacing(0, 1.2f);
			q.setMaxLines(3);
			q.setEllipsize(android.text.TextUtils.TruncateAt.END);
			q.setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(10));
			GradientDrawable qb = ui.rounded(ui.isDark() ? 0xFF4D4120 : 0xFFFBF3DA, 10);
			q.setBackground(qb);
			LinearLayout.LayoutParams qlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
			qlp.topMargin = ui.dp(8);
			qlp.bottomMargin = ui.dp(12);
			s.addView(q, qlp);
		}
		EditText edit = field(a, ui);
		edit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | InputType.TYPE_TEXT_FLAG_AUTO_CORRECT);
		edit.setSingleLine(false);
		edit.setMinLines(3);
		edit.setMaxLines(5);
		edit.setGravity(Gravity.TOP | Gravity.START);
		edit.setTextSize(15);
		edit.setHint(R.string.note_hint);
		edit.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12));
		String old = bookmark.getCommentText();
		if (old != null) {
			edit.setText(old);
			edit.setSelection(old.length());
		}
		s.addView(edit, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

		LinearLayout buttons = box(a, false);
		buttons.setGravity(Gravity.CENTER_VERTICAL);
		buttons.setPadding(0, ui.dp(16), 0, 0);
		final Dialog[] dh = new Dialog[1];
		if (!isNew) {
			ImageView del = new ImageView(a);
			del.setImageResource(R.drawable.rovka_rm_delete);
			int danger = ui.isDark() ? RovkaDialog.DANGER_DARK : RovkaDialog.DANGER_LIGHT;
			del.setColorFilter(danger);
			del.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
			del.setPadding(ui.dp(13), ui.dp(13), ui.dp(13), ui.dp(13));
			GradientDrawable db = ui.rounded(Color.TRANSPARENT, 24);
			db.setStroke(Math.max(1, ui.dp(1)), ui.line);
			del.setBackground(db);
			del.setForeground(ui.clickable(Color.TRANSPARENT, 24));
			del.setClickable(true);
			del.setContentDescription(a.getString(R.string.bm_delete));
			del.setOnClickListener(v -> RovkaDialog.confirm(a, a.getString(R.string.win_title_confirm_bookmark_delete), null,
					a.getString(R.string.bm_delete), a.getString(R.string.rd_cancel), true, () -> {
						hideKeyboard(a, edit);
						dh[0].dismiss();
						rv.removeBookmark(bookmark);
						if (done != null)
							done.run();
					}, null));
			LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48));
			dlp.rightMargin = ui.dp(10);
			buttons.addView(del, dlp);
		}
		TextView cancel = RovkaDialog.secondaryButton(a, ui, a.getString(R.string.rd_cancel));
		cancel.setOnClickListener(v -> {
			hideKeyboard(a, edit);
			dh[0].dismiss();
		});
		LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ui.dp(48), 1f);
		clp.rightMargin = ui.dp(10);
		buttons.addView(cancel, clp);
		TextView save = RovkaDialog.primaryButton(a, ui, a.getString(R.string.rd_save), ui.accent);
		save.setOnClickListener(v -> {
			String text = edit.getText().toString().trim();
			hideKeyboard(a, edit);
			dh[0].dismiss();
			if (isNew) {
				Bookmark b = new Bookmark(bookmark);
				b.setCommentText(text);
				rv.addBookmark(b);
			} else if (bookmark.setCommentText(text)) {
				bookmark.setTimeStamp(System.currentTimeMillis());
				rv.updateBookmark(bookmark);
			}
			if (done != null)
				done.run();
		});
		buttons.addView(save, new LinearLayout.LayoutParams(0, ui.dp(48), 1f));
		s.addView(buttons);

		dh[0] = sheetDialog(a, ui, s, true);
		ReaderMenuSheet.showBottom(a, dh[0], 0.28f, true);
		edit.requestFocus();
	}

	// ===================== footnote =====================

	/**
	 * Rovka Reader: a footnote of the book in a sheet; the book stays on its page.
	 * openOnNotesPage jumps to the note in the book (with "Back to reading").
	 */
	public static void showFootnote(CoolReader a, ReaderView rv, String label, String text, Runnable openOnNotesPage) {
		RovkaUi ui = ui(a, rv);
		String l = label != null ? label.replaceAll("[\\[\\]()]", "").trim() : "";
		String title = l.length() > 0 && l.length() <= 8 ? a.getString(R.string.fn_title_n, l) : a.getString(R.string.fn_title);
		LinearLayout s = sheetBox(a, ui, title);

		final int maxH = (int) (a.getResources().getDisplayMetrics().heightPixels * 0.45f);
		android.widget.ScrollView scroll = new android.widget.ScrollView(a) {
			@Override
			protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
				super.onMeasure(widthMeasureSpec, View.MeasureSpec.makeMeasureSpec(maxH, View.MeasureSpec.AT_MOST));
			}
		};
		TextView t = text(a, text, 17, ui.ink, false);
		t.setTypeface(Typeface.SERIF);
		t.setLineSpacing(0, 1.25f);
		t.setTextIsSelectable(true);
		t.setPadding(0, ui.dp(8), 0, ui.dp(4));
		scroll.addView(t);
		s.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

		LinearLayout buttons = box(a, false);
		buttons.setGravity(Gravity.CENTER_VERTICAL);
		buttons.setPadding(0, ui.dp(16), 0, 0);
		final Dialog[] dh = new Dialog[1];
		TextView open = text(a, a.getString(R.string.fn_open_page), 14, ui.accent, true);
		open.setGravity(Gravity.CENTER_VERTICAL);
		open.setPadding(ui.dp(4), 0, ui.dp(8), 0);
		open.setBackground(ui.clickable(Color.TRANSPARENT, 12));
		open.setClickable(true);
		open.setOnClickListener(v -> {
			dh[0].dismiss();
			if (openOnNotesPage != null)
				openOnNotesPage.run();
		});
		buttons.addView(open, new LinearLayout.LayoutParams(0, ui.dp(48), 1f));
		TextView close = RovkaDialog.primaryButton(a, ui, a.getString(R.string.fn_close), ui.accent);
		close.setPadding(ui.dp(24), 0, ui.dp(24), 0);
		close.setOnClickListener(v -> dh[0].dismiss());
		buttons.addView(close, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(48)));
		s.addView(buttons);

		dh[0] = sheetDialog(a, ui, s, false);
		ReaderMenuSheet.showBottom(a, dh[0], 0.28f);
	}

	// ===================== dictionary =====================

	public static void showDictionaries(CoolReader a, ReaderView rv, String word) {
		RovkaUi ui = ui(a, rv);
		List<Dictionaries.DictInfo> dicts = Dictionaries.getDictListExt(a, true);
		LinearLayout s = sheetBox(a, ui, a.getString(R.string.dict_title));
		s.setPadding(ui.dp(8), ui.dp(10), ui.dp(8), ui.dp(20));
		((TextView) s.getChildAt(1)).setPadding(ui.dp(12), ui.dp(14), ui.dp(12), ui.dp(2));
		String w = word == null ? "" : word.replaceAll("\\s+", " ").trim();
		if (w.length() > 60)
			w = w.substring(0, 60) + "…";
		TextView wv = text(a, "„" + w + "”", 14, ui.muted, false);
		wv.setPadding(ui.dp(12), 0, ui.dp(12), ui.dp(10));
		s.addView(wv);

		String def = a.settings().getProperty(Settings.PROP_APP_DICTIONARY, "");
		final Dialog[] dh = new Dialog[1];
		final boolean[] always = { false };
		if (dicts.isEmpty()) {
			TextView none = text(a, a.getString(R.string.dict_none), 14, ui.muted, false);
			none.setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12));
			s.addView(none);
		}
		for (Dictionaries.DictInfo d : dicts) {
			LinearLayout row = box(a, false);
			row.setGravity(Gravity.CENTER_VERTICAL);
			row.setPadding(ui.dp(12), ui.dp(6), ui.dp(12), ui.dp(6));
			row.setMinimumHeight(ui.dp(56));
			row.setBackground(ui.clickable(Color.TRANSPARENT, 14));
			row.setClickable(true);
			row.setFocusable(true);
			String name = d.name != null ? d.name : d.id;
			TextView letter = text(a, name.length() > 0 ? name.substring(0, 1).toUpperCase() : "?", 15, ui.accent, true);
			letter.setGravity(Gravity.CENTER);
			letter.setBackground(ui.rounded(ui.accentSoft, 10));
			LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(ui.dp(36), ui.dp(36));
			llp.rightMargin = ui.dp(14);
			row.addView(letter, llp);
			row.addView(text(a, name, 15, ui.ink, false), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
			if (d.id.equals(def))
				row.addView(text(a, a.getString(R.string.dict_default), 12, ui.accent, true));
			row.setOnClickListener(v -> {
				dh[0].dismiss();
				if (always[0])
					a.setSetting(Settings.PROP_APP_DICTIONARY, d.id, true);
				a.mDictionaries.setAdHocDict(d);
				a.findInDictionary(word);
				if (!rv.getSettings().getBool(Settings.PROP_APP_SELECTION_PERSIST, false))
					rv.clearSelection();
			});
			s.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
		}
		if (!dicts.isEmpty()) {
			View sep = new View(a);
			sep.setBackgroundColor(ui.line);
			LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, ui.dp(1)));
			slp.setMargins(ui.dp(12), ui.dp(8), ui.dp(12), 0);
			s.addView(sep, slp);
			LinearLayout ar = box(a, false);
			ar.setGravity(Gravity.CENTER_VERTICAL);
			ar.setPadding(ui.dp(12), ui.dp(8), ui.dp(12), 0);
			ar.addView(text(a, a.getString(R.string.dict_always), 14, ui.ink, false), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
			Switch sw = new Switch(a);
			sw.setThumbTintList(new android.content.res.ColorStateList(new int[][] { { android.R.attr.state_checked }, {} }, new int[] { ui.accent, 0xFFF5F5F5 }));
			sw.setTrackTintList(new android.content.res.ColorStateList(new int[][] { { android.R.attr.state_checked }, {} }, new int[] { (ui.accent & 0x00FFFFFF) | 0x80000000, ui.line }));
			sw.setContentDescription(a.getString(R.string.dict_always));
			sw.setOnCheckedChangeListener((b, checked) -> always[0] = checked);
			ar.addView(sw);
			s.addView(ar);
		}
		dh[0] = sheetDialog(a, ui, s, false);
		ReaderMenuSheet.showBottom(a, dh[0], 0.28f);
	}
}
