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
import android.text.TextUtils;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.coolreader.R;

import java.util.List;

import static org.coolreader.crengine.SupportDialog.box;
import static org.coolreader.crengine.SupportDialog.text;

/**
 * Rovka Reader: a menu of actions as a bottom sheet with line icons
 * (the home screen and library menus), in place of the old context menu.
 */
public final class ActionSheet {

	private ActionSheet() {
	}

	/** The line icon of an action in a menu (0: none, the row keeps the room). */
	static int iconFor(ReaderAction a) {
		if (a == ReaderAction.ABOUT) return R.drawable.rovka_as_info;
		if (a == ReaderAction.USER_MANUAL) return R.drawable.rovka_as_manual;
		if (a == ReaderAction.EXIT) return R.drawable.rovka_as_exit;
		if (a == ReaderAction.SAVE_LOGCAT) return R.drawable.rovka_rm_log;
		if (a == ReaderAction.OPTIONS) return R.drawable.rovka_rm_settings;
		if (a == ReaderAction.BACKUP) return R.drawable.rovka_st_backup;
		if (a == ReaderAction.CURRENT_BOOK) return R.drawable.rovka_as_book;
		if (a == ReaderAction.CURRENT_BOOK_DIRECTORY) return R.drawable.rovka_as_folder;
		if (a == ReaderAction.RECENT_BOOKS) return R.drawable.rovka_as_recent;
		if (a == ReaderAction.SCAN_DIRECTORY_RECURSIVE) return R.drawable.rovka_as_scan;
		if (a == ReaderAction.FILE_BROWSER_SORT_ORDER) return R.drawable.rovka_as_sort;
		return 0;
	}

	/** One row of an item sheet. */
	public static class Item {
		final int icon;
		final String label;
		final boolean danger;
		final Runnable run;
		boolean checked;

		public Item(int icon, String label, boolean danger, Runnable run) {
			this.icon = icon;
			this.label = label;
			this.danger = danger;
			this.run = run;
		}

		/** A choice of a picker: the current one gets a check mark. */
		public static Item choice(String label, boolean checked, Runnable run) {
			Item it = new Item(0, label, false, run);
			it.checked = checked;
			return it;
		}
	}

	private static boolean hasChoices(List<Item> items) {
		for (Item it : items)
			if (it.checked)
				return true;
		return false;
	}

	/** A sheet about one thing (a book, a folder, a catalog): its name on top, then the actions. */
	public static void showItems(BaseActivity activity, String title, String subtitle, List<Item> items) {
		if (items.isEmpty())
			return;
		RovkaUi ui = RovkaUi.of(activity);
		Dialog d = new Dialog(activity);
		d.requestWindowFeature(Window.FEATURE_NO_TITLE);
		LinearLayout sheet = box(activity, true);
		sheet.setPadding(ui.dp(8), ui.dp(10), ui.dp(8), ui.dp(16));
		sheet.addView(ReaderMenuSheet.handle(activity, ui), ReaderMenuSheet.handleParams(ui));
		if (subtitle != null) {
			TextView st = text(activity, subtitle, 12, ui.muted, false);
			st.setPadding(ui.dp(16), ui.dp(14), ui.dp(16), 0);
			sheet.addView(st);
		}
		if (title != null) {
			TextView t = text(activity, title, 16, ui.ink, true);
			t.setMaxLines(2);
			t.setEllipsize(TextUtils.TruncateAt.END);
			t.setPadding(ui.dp(16), subtitle != null ? ui.dp(2) : ui.dp(14), ui.dp(16), ui.dp(8));
			sheet.addView(t);
		}
		int danger = ui.isDark() ? RovkaDialog.DANGER_DARK : RovkaDialog.DANGER_LIGHT;
		for (Item it : items) {
			LinearLayout row = box(activity, false);
			row.setGravity(Gravity.CENTER_VERTICAL);
			row.setPadding(ui.dp(16), 0, ui.dp(16), 0);
			row.setBackground(ui.clickable(Color.TRANSPARENT, 14));
			row.setClickable(true);
			row.setFocusable(true);
			int color = it.danger ? danger : it.checked ? ui.accent : ui.ink;
			boolean picker = it.icon == 0 && it.run != null && hasChoices(items);
			if (!picker) {
				ImageView ic = new ImageView(activity);
				if (it.icon != 0) {
					ic.setImageResource(it.icon);
					ic.setColorFilter(color);
				}
				LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(ui.dp(22), ui.dp(22));
				ilp.rightMargin = ui.dp(18);
				row.addView(ic, ilp);
			}
			row.addView(text(activity, it.label, 15, color, it.checked), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
			if (it.checked) {
				ImageView ck = new ImageView(activity);
				ck.setImageResource(R.drawable.rovka_rm_check);
				ck.setColorFilter(ui.accent);
				row.addView(ck, new LinearLayout.LayoutParams(ui.dp(22), ui.dp(22)));
			}
			row.setOnClickListener(v -> {
				d.dismiss();
				it.run.run();
			});
			sheet.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(52)));
		}
		ScrollView scroll = new ScrollView(activity);
		scroll.setBackground(ReaderMenuSheet.topRounded(ui, ui.surface));
		scroll.addView(sheet);
		d.setContentView(scroll);
		d.setCanceledOnTouchOutside(true);
		ReaderMenuSheet.showBottom(activity, d, 0.32f);
	}

	public static void show(BaseActivity activity, String title, List<ReaderAction> actions, CRToolBar.OnActionHandler handler) {
		RovkaUi ui = RovkaUi.of(activity);
		Dialog d = new Dialog(activity);
		d.requestWindowFeature(Window.FEATURE_NO_TITLE);

		LinearLayout sheet = box(activity, true);
		sheet.setPadding(ui.dp(8), ui.dp(10), ui.dp(8), ui.dp(16));
		sheet.addView(ReaderMenuSheet.handle(activity, ui), ReaderMenuSheet.handleParams(ui));
		if (title != null) {
			TextView t = text(activity, title, 13, ui.muted, false);
			t.setSingleLine(true);
			t.setEllipsize(TextUtils.TruncateAt.END);
			t.setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(4));
			sheet.addView(t);
		} else {
			android.view.View gap = new android.view.View(activity);
			sheet.addView(gap, new LinearLayout.LayoutParams(1, ui.dp(8)));
		}
		for (ReaderAction a : actions) {
			LinearLayout row = box(activity, false);
			row.setGravity(Gravity.CENTER_VERTICAL);
			row.setPadding(ui.dp(16), 0, ui.dp(16), 0);
			row.setBackground(ui.clickable(Color.TRANSPARENT, 14));
			row.setClickable(true);
			row.setFocusable(true);
			ImageView ic = new ImageView(activity);
			int icon = iconFor(a);
			if (icon != 0) {
				ic.setImageResource(icon);
				ic.setColorFilter(a == ReaderAction.EXIT ? ui.muted : ui.ink);
			}
			LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(ui.dp(22), ui.dp(22));
			ilp.rightMargin = ui.dp(18);
			row.addView(ic, ilp);
			row.addView(text(activity, activity.getString(a.nameId), 15, ui.ink, false),
					new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
			row.setOnClickListener(v -> {
				d.dismiss();
				handler.onActionSelected(a);
			});
			sheet.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(52)));
		}
		ScrollView scroll = new ScrollView(activity);
		scroll.setBackground(ReaderMenuSheet.topRounded(ui, ui.surface));
		scroll.addView(sheet);
		d.setContentView(scroll);
		d.setCanceledOnTouchOutside(true);
		ReaderMenuSheet.showBottom(activity, d, 0.32f);
	}
}
