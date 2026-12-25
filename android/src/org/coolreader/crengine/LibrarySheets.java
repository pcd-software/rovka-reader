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
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.method.PasswordTransformationMethod;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.coolreader.CoolReader;
import org.coolreader.R;

import static org.coolreader.crengine.SupportDialog.box;
import static org.coolreader.crengine.SupportDialog.text;

/**
 * Rovka Reader: the forms of the library as bottom sheets - add / edit a catalog, edit a book's data.
 * The fields scroll, the buttons stay above the keyboard.
 */
public final class LibrarySheets {

	private LibrarySheets() {
	}

	// ===================== form helpers =====================

	private static class Form {
		final CoolReader a;
		final RovkaUi ui;
		final LinearLayout outer, fields, buttons;
		Dialog d;

		Form(CoolReader a, String title, String subtitle) {
			this.a = a;
			ui = RovkaUi.of(a);
			outer = box(a, true);
			outer.setPadding(ui.dp(20), ui.dp(10), ui.dp(20), ui.dp(20));
			outer.addView(ReaderMenuSheet.handle(a, ui), ReaderMenuSheet.handleParams(ui));
			TextView t = text(a, title, 18, ui.ink, true);
			t.setPadding(0, ui.dp(14), 0, subtitle != null ? 0 : ui.dp(8));
			outer.addView(t);
			if (subtitle != null) {
				TextView st = text(a, subtitle, 13, ui.muted, false);
				st.setSingleLine(true);
				st.setEllipsize(TextUtils.TruncateAt.MIDDLE);
				st.setPadding(0, ui.dp(2), 0, ui.dp(8));
				outer.addView(st);
			}
			ScrollView scroll = new ScrollView(a);
			fields = box(a, true);
			scroll.addView(fields);
			// the fields scroll when the sheet would be taller than the screen; the buttons stay visible
			LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
			outer.addView(scroll, slp);
			buttons = box(a, false);
			buttons.setGravity(Gravity.CENTER_VERTICAL);
			buttons.setPadding(0, ui.dp(16), 0, 0);
			outer.addView(buttons);
		}

		TextView label(String s) {
			TextView l = text(a, s, 13, ui.muted, true);
			l.setPadding(ui.dp(2), ui.dp(12), 0, ui.dp(6));
			fields.addView(l);
			return l;
		}

		/** An on/off row: title, a note under it, the switch on the right; the whole row toggles. */
		android.widget.Switch switchRow(String title, String sub, boolean on) {
			LinearLayout row = box(a, false);
			row.setGravity(Gravity.CENTER_VERTICAL);
			row.setPadding(ui.dp(2), ui.dp(14), 0, ui.dp(4));
			LinearLayout tb = box(a, true);
			tb.addView(text(a, title, 15, ui.ink, false));
			if (sub != null) {
				TextView st = text(a, sub, 12, ui.muted, false);
				st.setPadding(0, ui.dp(2), 0, 0);
				tb.addView(st);
			}
			LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
			tlp.rightMargin = ui.dp(12);
			row.addView(tb, tlp);
			android.widget.Switch sw = new android.widget.Switch(a);
			sw.setChecked(on);
			sw.setThumbTintList(new android.content.res.ColorStateList(new int[][] { { android.R.attr.state_checked }, {} }, new int[] { ui.accent, 0xFFF5F5F5 }));
			sw.setTrackTintList(new android.content.res.ColorStateList(new int[][] { { android.R.attr.state_checked }, {} }, new int[] { (ui.accent & 0x00FFFFFF) | 0x80000000, ui.line }));
			sw.setContentDescription(title);
			row.addView(sw);
			row.setOnClickListener(v -> sw.toggle());
			fields.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
			return sw;
		}

		TextView note(String s) {
			TextView n = text(a, s, 12, ui.muted, false);
			n.setPadding(ui.dp(2), ui.dp(4), 0, 0);
			fields.addView(n);
			return n;
		}

		EditText field(String label, String value, String hint, int inputType) {
			label(label);
			EditText e = new EditText(a);
			e.setTextColor(ui.ink);
			e.setHintTextColor(ui.muted);
			e.setTextSize(16);
			e.setInputType(inputType);
			if ((inputType & InputType.TYPE_TEXT_FLAG_MULTI_LINE) == 0)
				e.setSingleLine(true);
			else {
				e.setSingleLine(false);
				e.setMinLines(2);
				e.setMaxLines(6);
				e.setGravity(Gravity.TOP | Gravity.START);
			}
			if (hint != null)
				e.setHint(hint);
			if (value != null)
				e.setText(value);
			e.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12));
			StateListDrawable bg = new StateListDrawable();
			GradientDrawable focused = ui.rounded(Color.TRANSPARENT, 14);
			focused.setStroke(ui.dp(2), ui.accent);
			GradientDrawable normal = ui.rounded(Color.TRANSPARENT, 14);
			normal.setStroke(Math.max(1, ui.dp(1)), ui.line);
			bg.addState(new int[] { android.R.attr.state_focused }, focused);
			bg.addState(new int[] {}, normal);
			e.setBackground(bg);
			e.setContentDescription(label);
			fields.addView(e, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
			return e;
		}

		TextView cancelSave(String saveLabel, Runnable onSave) {
			TextView cancel = RovkaDialog.secondaryButton(a, ui, a.getString(R.string.rd_cancel));
			cancel.setOnClickListener(v -> close());
			LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ui.dp(48), 1f);
			clp.rightMargin = ui.dp(10);
			buttons.addView(cancel, clp);
			TextView save = RovkaDialog.primaryButton(a, ui, saveLabel, ui.accent);
			save.setOnClickListener(v -> onSave.run());
			buttons.addView(save, new LinearLayout.LayoutParams(0, ui.dp(48), 1f));
			return save;
		}

		/** A text row with an icon under the fields (e.g. "Delete the book"). */
		void linkRow(int icon, String label, boolean danger, Runnable r) {
			int color = danger ? (ui.isDark() ? RovkaDialog.DANGER_DARK : RovkaDialog.DANGER_LIGHT) : ui.ink;
			LinearLayout row = box(a, false);
			row.setGravity(Gravity.CENTER_VERTICAL);
			row.setPadding(ui.dp(4), 0, ui.dp(4), 0);
			row.setMinimumHeight(ui.dp(48));
			row.setBackground(ui.clickable(Color.TRANSPARENT, 12));
			row.setClickable(true);
			row.setFocusable(true);
			ImageView ic = new ImageView(a);
			ic.setImageResource(icon);
			ic.setColorFilter(color);
			LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(ui.dp(20), ui.dp(20));
			ilp.rightMargin = ui.dp(14);
			row.addView(ic, ilp);
			row.addView(text(a, label, 15, color, false));
			row.setOnClickListener(v -> {
				close();
				r.run();
			});
			fields.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
		}

		void show(View focus) {
			d = ReaderSheets.sheetDialog(a, ui, outer, focus != null);
			if (focus != null) {
				ReaderMenuSheet.showBottom(a, d, 0.32f, true);
				focus.requestFocus();
			} else {
				ReaderMenuSheet.showBottom(a, d, 0.32f);
			}
		}

		void close() {
			View f = d != null ? d.getCurrentFocus() : null;
			if (f != null) {
				InputMethodManager imm = (InputMethodManager) a.getSystemService(Context.INPUT_METHOD_SERVICE);
				if (imm != null)
					imm.hideSoftInputFromWindow(f.getWindowToken(), 0);
			}
			if (d != null)
				d.dismiss();
		}
	}

	// ===================== catalog =====================

	/** Adds (item.id == null) or edits an online catalog. onUpdate runs after saving. */
	public static void editCatalog(CoolReader a, FileInfo item, Runnable onUpdate) {
		boolean isNew = item.id == null;
		Form f = new Form(a, a.getString(isNew ? R.string.dlg_catalog_add_title : R.string.cat_edit_title), null);
		String url = item.getOPDSUrl();
		if (url == null || url.length() == 0 || "http://".equals(url))
			url = "https://";
		EditText name = f.field(a.getString(R.string.cat_name), isNew && "New Catalog".equals(item.filename) ? "" : item.filename,
				a.getString(R.string.cat_name_hint), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
		EditText address = f.field(a.getString(R.string.cat_url), url, "https://…", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
		TextView urlNote = f.note("");
		EditText user = f.field(a.getString(R.string.cat_user), item.username, a.getString(R.string.cat_optional),
				InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
		EditText pass = f.field(a.getString(R.string.cat_password), item.password, a.getString(R.string.cat_optional),
				InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
		pass.setTransformationMethod(PasswordTransformationMethod.getInstance());
		f.note(a.getString(R.string.cat_login_note));
		final String oldUrl = item.getOPDSUrl();
		final android.widget.Switch showUrl = f.switchRow(a.getString(R.string.cat_show_url), a.getString(R.string.cat_show_url_note),
				isNew || !catalogUrlHidden(a, oldUrl));
		if (!isNew)
			f.linkRow(R.drawable.rovka_rm_delete, a.getString(R.string.mi_catalog_delete), true, () -> a.askDeleteCatalog(item));

		TextView save = f.cancelSave(a.getString(R.string.rd_save), () -> {
			String u = address.getText().toString().trim();
			if (!validUrl(u))
				return;
			Runnable doSave = () -> {
				String n = name.getText().toString().trim();
				if (n.length() == 0)
					n = hostOf(u);
				a.getDB().saveOPDSCatalog(item.id, u, n, user.getText().toString().trim(), pass.getText().toString());
				setCatalogUrlHidden(a, isNew ? null : oldUrl, u, !showUrl.isChecked());
				f.close();
				if (onUpdate != null)
					onUpdate.run();
			};
			if (onBlackList(u)) {
				if (OPDSConst.BLACK_LIST_MODE == OPDSConst.BLACK_LIST_MODE_FORCE) {
					a.showToast(R.string.black_list_enforced);
					return;
				}
				if (OPDSConst.BLACK_LIST_MODE == OPDSConst.BLACK_LIST_MODE_WARN) {
					a.askConfirmation(R.string.black_list_warning, doSave);
					return;
				}
			}
			doSave.run();
		});
		Runnable check = () -> {
			String u = address.getText().toString().trim();
			boolean ok = validUrl(u);
			boolean typed = u.length() > 0 && !"https://".equals(u) && !"http://".equals(u);
			urlNote.setText(ok || !typed ? "" : a.getString(R.string.cat_url_invalid));
			urlNote.setTextColor(f.ui.isDark() ? RovkaDialog.DANGER_DARK : RovkaDialog.DANGER_LIGHT);
			urlNote.setVisibility(urlNote.getText().length() > 0 ? View.VISIBLE : View.GONE);
			save.setEnabled(ok);
			save.setAlpha(ok ? 1f : 0.5f);
		};
		address.addTextChangedListener(new TextWatcher() {
			@Override public void beforeTextChanged(CharSequence c, int x, int y, int z) { }
			@Override public void onTextChanged(CharSequence c, int x, int y, int z) { }
			@Override public void afterTextChanged(Editable e) { check.run(); }
		});
		check.run();
		EditText focus = isNew ? address : name;
		focus.setSelection(focus.getText().length());
		f.show(focus);
	}

	// Rovka Reader: a catalog's address can be hidden on the home screen card (e.g. a private
	// server on screenshots). Kept by address in the app's preferences.
	private static final String CATALOG_PREFS = "rovka_catalogs";
	private static final String HIDDEN_URLS = "hide_url";

	public static boolean catalogUrlHidden(Context c, String url) {
		if (c == null || url == null)
			return false;
		return c.getSharedPreferences(CATALOG_PREFS, Context.MODE_PRIVATE).getStringSet(HIDDEN_URLS, java.util.Collections.emptySet()).contains(url);
	}

	static void setCatalogUrlHidden(Context c, String oldUrl, String url, boolean hidden) {
		android.content.SharedPreferences p = c.getSharedPreferences(CATALOG_PREFS, Context.MODE_PRIVATE);
		java.util.HashSet<String> set = new java.util.HashSet<>(p.getStringSet(HIDDEN_URLS, java.util.Collections.emptySet()));
		if (oldUrl != null)
			set.remove(oldUrl);
		set.remove(url);
		if (hidden)
			set.add(url);
		p.edit().putStringSet(HIDDEN_URLS, set).apply();
	}

	private static boolean validUrl(String u) {
		if (u == null)
			return false;
		String l = u.toLowerCase();
		return (l.startsWith("https://") && l.length() > 9 || l.startsWith("http://") && l.length() > 8) && l.indexOf('.') > 0 && !l.contains(" ");
	}

	private static String hostOf(String u) {
		try {
			String h = android.net.Uri.parse(u).getHost();
			return h != null ? h : u;
		} catch (Exception e) {
			return u;
		}
	}

	private static boolean onBlackList(String url) {
		for (String s : OPDSConst.BLACK_LIST)
			if (s.equals(url))
				return true;
		return false;
	}

	// ===================== book data =====================

	/** Edits a book's title, authors and series (reading state, rating, favorite: on the book details). */
	public static void editBook(CoolReader a, FileInfo parentDir, BookInfo book, boolean isRecent) {
		FileInfo file = book.getFileInfo();
		Form f = new Form(a, a.getString(R.string.be_title), file.getFileNameToDisplay());
		EditText title = f.field(a.getString(R.string.book_info_book_title), file.title, null,
				InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
		String authors = file.authors != null ? file.authors.replace("|", "\n") : "";
		EditText auth = f.field(a.getString(R.string.book_info_book_authors), authors, a.getString(R.string.be_authors_hint),
				InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
		EditText series = f.field(a.getString(R.string.book_info_book_series_name), file.series, null,
				InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
		EditText number = f.field(a.getString(R.string.be_series_number), file.seriesNumber > 0 ? String.valueOf(file.seriesNumber) : "", null,
				InputType.TYPE_CLASS_NUMBER);

		// Rovka Reader: reading state, rating and favorite are on the book details (one tap each)

		// other actions
		View sep = new View(a);
		sep.setBackgroundColor(f.ui.line);
		LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, f.ui.dp(1)));
		sl.topMargin = f.ui.dp(16);
		sl.bottomMargin = f.ui.dp(6);
		f.fields.addView(sep, sl);
		// Rovka Reader: no "Open folder" - the library has no folders
		if (isRecent)
			f.linkRow(R.drawable.rovka_rm_close, a.getString(R.string.mi_book_recent_remove), false, () -> a.askDeleteRecent(file));
		f.linkRow(R.drawable.rovka_rm_delete, a.getString(R.string.mi_book_file_remove), true, () -> a.askDeleteBook(file));

		f.cancelSave(a.getString(R.string.rd_save), () -> {
			boolean modified = false;
			modified = file.setTitle(title.getText().toString().trim()) || modified;
			StringBuilder sb = new StringBuilder();
			for (String line : auth.getText().toString().split("\n")) {
				String t = line.trim();
				if (t.length() == 0)
					continue;
				if (sb.length() > 0)
					sb.append('|');
				sb.append(t);
			}
			modified = file.setAuthors(sb.toString()) || modified;
			modified = file.setSeriesName(series.getText().toString().trim()) || modified;
			int num = 0;
			if (file.series != null && file.series.length() > 0) {
				try {
					num = Integer.parseInt(number.getText().toString().trim());
				} catch (NumberFormatException e) {
					// empty: no number
				}
			}
			modified = file.setSeriesNumber(num) || modified;
			f.close();
			if (modified) {
				a.getDB().saveBookInfo(book);
				a.getDB().flush();
				BookInfo bi = Services.getHistory().getBookInfo(file);
				if (bi != null)
					bi.getFileInfo().setFileProperties(file);
				if (parentDir != null) {
					parentDir.setFile(file);
					a.directoryUpdated(parentDir, file);
				}
			}
		});
		f.show(null);
	}
}
