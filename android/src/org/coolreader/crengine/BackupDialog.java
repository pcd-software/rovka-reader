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
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.format.DateUtils;
import android.text.format.Formatter;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import org.coolreader.CoolReader;
import org.coolreader.R;
import org.json.JSONArray;
import org.json.JSONObject;

import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import static org.coolreader.crengine.SupportDialog.box;
import static org.coolreader.crengine.SupportDialog.header;
import static org.coolreader.crengine.SupportDialog.iconCircle;
import static org.coolreader.crengine.SupportDialog.text;

/** Rovka Reader: backup and restore screens - backup, restore preview, result. */
public class BackupDialog extends BaseDialog {

	private static final int SCREEN_MAIN = 0, SCREEN_PREVIEW = 1, SCREEN_RESULT = 2;

	private final CoolReader mActivity;
	private final RovkaUi ui;
	private final FrameLayout mFrame;
	private int mScreen;
	private boolean mBusy;

	private BackupManager.Data mLocal;		// what this device has (counts on the main screen)
	private int mSaveGroups = BackupManager.G_ALL;
	private BackupManager.Data mBackup;		// the file being restored
	private int mRestoreGroups;

	public BackupDialog(CoolReader activity) {
		super(activity, null, false, true, activity.isNightMode(), false);
		mActivity = activity;
		ui = RovkaUi.of(activity);
		mFrame = new FrameLayout(activity);
		mFrame.setBackgroundColor(ui.bg);
		setView(mFrame);
		showMain();
	}

	// ===================== backup =====================

	private void showMain() {
		mScreen = SCREEN_MAIN;
		LinearLayout root = screen(mActivity.getString(R.string.backup_title), v -> dismiss());
		LinearLayout body = scrollBody(root);

		body.addView(lastBackupCard());
		body.addView(sectionTitle(mActivity.getString(R.string.backup_what)));

		LinearLayout card = card();
		if (mLocal == null) {
			LinearLayout row = box(mActivity, false);
			row.setGravity(Gravity.CENTER_VERTICAL);
			row.setPadding(ui.dp(16), ui.dp(16), ui.dp(16), ui.dp(16));
			ProgressBar pb = new ProgressBar(mActivity);
			row.addView(pb, new LinearLayout.LayoutParams(ui.dp(22), ui.dp(22)));
			TextView t = text(mActivity, mActivity.getString(R.string.backup_loading), 15, ui.muted, false);
			t.setPadding(ui.dp(12), 0, 0, 0);
			row.addView(t);
			card.addView(row);
			BackupManager.collect(mActivity, d -> {
				mLocal = d;
				if (mScreen == SCREEN_MAIN && !mBusy && isShowing())
					showMain();
			});
		} else {
			BackupManager.Data d = mLocal;
			String statsSub = mActivity.getString(R.string.backup_g_stats_sub, d.readingCount, d.dayCount)
					+ (d.goal > 0 ? mActivity.getString(R.string.backup_g_goal) : "");
			addGroup(card, true, BackupManager.G_STATS, R.drawable.rovka_ic_chart, R.string.backup_g_stats, statsSub);
			addGroup(card, true, BackupManager.G_BOOKS, R.drawable.rovka_ic_bookmark, R.string.backup_g_books,
					mActivity.getString(R.string.backup_g_books_sub, d.bookCount, d.bookmarkCount, d.highlightCount));
			addGroup(card, true, BackupManager.G_CATALOGS, R.drawable.rovka_ic_globe, R.string.backup_g_catalogs,
					mActivity.getString(R.string.backup_g_catalogs_sub, d.catalogCount));
			addGroup(card, true, BackupManager.G_SETTINGS, R.drawable.rovka_ic_tune, R.string.backup_g_settings,
					mActivity.getString(R.string.backup_g_settings_sub));
			addGroup(card, true, BackupManager.G_FAVORITES, R.drawable.rovka_ic_folder, R.string.backup_g_favorites,
					mActivity.getString(R.string.backup_g_favorites_sub, d.favoriteCount));
			if (d.supporter)
				addGroup(card, true, BackupManager.G_SUPPORTER, R.drawable.rovka_ic_heart, R.string.backup_g_supporter,
						mActivity.getString(R.string.backup_g_supporter_sub));
		}
		body.addView(card);
		body.addView(noteRow(R.drawable.rovka_ic_lock, mActivity.getString(R.string.backup_note), ui.muted));

		LinearLayout bottom = bottomBar(root);
		View save = actionButton(mActivity.getString(mBusy ? R.string.backup_saving : R.string.backup_save),
				R.drawable.rovka_ic_save, true);
		save.setOnClickListener(v -> saveNow());
		save.setEnabled(!mBusy && mLocal != null && saveGroups() != 0);
		save.setAlpha(save.isEnabled() || mBusy ? 1f : 0.5f);
		bottom.addView(save, buttonLp(0));
		View restore = actionButton(mActivity.getString(R.string.backup_restore), R.drawable.rovka_ic_share, false);
		restore.setOnClickListener(v -> pickRestore());
		restore.setEnabled(!mBusy);
		bottom.addView(restore, buttonLp(10));
		TextView where = text(mActivity, mActivity.getString(R.string.backup_where), 12, ui.muted, false);
		where.setGravity(Gravity.CENTER);
		LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
		wlp.topMargin = ui.dp(10);
		bottom.addView(where, wlp);
		show(root);
	}

	private int saveGroups() {
		if (mLocal == null)
			return 0;
		int present = mLocal.groups;
		return mSaveGroups & present;
	}

	private View lastBackupCard() {
		LinearLayout c = box(mActivity, false);
		c.setGravity(Gravity.CENTER_VERTICAL);
		c.setPadding(ui.dp(18), ui.dp(18), ui.dp(18), ui.dp(18));
		c.setBackground(ui.rounded(ui.accent, 18));
		FrameLayout icon = new FrameLayout(mActivity);
		GradientDrawable circle = new GradientDrawable();
		circle.setShape(GradientDrawable.OVAL);
		circle.setColor((ui.onAccent & 0x00FFFFFF) | 0x26000000);
		icon.setBackground(circle);
		ImageView iv = new ImageView(mActivity);
		long time = BackupManager.lastBackupTime(mActivity);
		iv.setImageResource(time > 0 ? R.drawable.rovka_ic_check : R.drawable.rovka_ic_clock);
		iv.setColorFilter(ui.onAccent);
		icon.addView(iv, new FrameLayout.LayoutParams(ui.dp(24), ui.dp(24), Gravity.CENTER));
		c.addView(icon, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
		LinearLayout texts = box(mActivity, true);
		texts.setPadding(ui.dp(14), 0, 0, 0);
		if (time > 0) {
			texts.addView(text(mActivity, mActivity.getString(R.string.backup_last), 13, ui.onAccent, false));
			TextView when = text(mActivity, formatWhen(time), 20, ui.onAccent, false);
			when.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD));
			texts.addView(when);
			String name = BackupManager.lastBackupName(mActivity);
			long size = BackupManager.lastBackupSize(mActivity);
			String sub = (name != null ? name : "") + (size > 0 ? " · " + Formatter.formatShortFileSize(mActivity, size) : "");
			if (sub.length() > 0)
				texts.addView(text(mActivity, sub, 13, ui.onAccent, false));
		} else {
			TextView none = text(mActivity, mActivity.getString(R.string.backup_none), 20, ui.onAccent, false);
			none.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD));
			texts.addView(none);
			texts.addView(text(mActivity, mActivity.getString(R.string.backup_none_hint), 13, ui.onAccent, false));
		}
		c.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		return c;
	}

	private String formatWhen(long time) {
		String hm = DateFormat.getTimeInstance(DateFormat.SHORT).format(new Date(time));
		if (DateUtils.isToday(time))
			return mActivity.getString(R.string.backup_today, hm);
		return DateUtils.formatDateTime(mActivity, time, DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_ABBREV_MONTH) + ", " + hm;
	}

	private void saveNow() {
		if (mBusy)
			return;
		String name = mActivity.getString(R.string.backup_file_prefix) + "-"
				+ new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(new Date()) + ".rovka";
		final int groups = saveGroups();
		mActivity.pickBackupTarget(name, uri -> {
			setBusy(true);
			// gather again: the numbers may have changed while the file was being chosen
			BackupManager.collect(mActivity, d -> {
				mLocal = d;
				BackupManager.write(mActivity, uri, d, groups, size -> {
					setBusy(false);
					mActivity.showToast(size >= 0 ? R.string.backup_saved : R.string.backup_failed);
				});
			});
		});
	}

	private void setBusy(boolean busy) {
		mBusy = busy;
		if (mScreen == SCREEN_MAIN && isShowing())
			showMain();
	}

	// ===================== restore: preview =====================

	private void pickRestore() {
		if (mBusy)
			return;
		mActivity.pickBackupSource(uri -> {
			mActivity.showToast(R.string.backup_reading);
			BackupManager.read(mActivity, uri, d -> {
				if (d == null) {
					mActivity.showToast(R.string.backup_bad_file);
					return;
				}
				mBackup = d;
				mRestoreGroups = d.groups;
				if (isShowing())
					showPreview();
			});
		});
	}

	private void showPreview() {
		mScreen = SCREEN_PREVIEW;
		BackupManager.Data d = mBackup;
		LinearLayout root = screen(mActivity.getString(R.string.restore_title), v -> showMain());
		LinearLayout body = scrollBody(root);

		// the file
		LinearLayout file = box(mActivity, false);
		file.setGravity(Gravity.CENTER_VERTICAL);
		file.setPadding(ui.dp(16), ui.dp(16), ui.dp(16), ui.dp(16));
		file.setBackground(ui.rounded(ui.surface, 18));
		FrameLayout fileIcon = new FrameLayout(mActivity);
		fileIcon.setBackground(ui.rounded(ui.accentSoft, 8));
		ImageView fiv = new ImageView(mActivity);
		fiv.setImageResource(R.drawable.rovka_ic_file);
		fiv.setColorFilter(ui.accent);
		fileIcon.addView(fiv, new FrameLayout.LayoutParams(ui.dp(22), ui.dp(22), Gravity.CENTER));
		file.addView(fileIcon, new LinearLayout.LayoutParams(ui.dp(44), ui.dp(52)));
		LinearLayout ft = box(mActivity, true);
		ft.setPadding(ui.dp(14), 0, 0, 0);
		ft.addView(text(mActivity, d.fileName != null ? d.fileName : "", 15, ui.ink, true));
		if (d.createdAt > 0)
			ft.addView(text(mActivity, mActivity.getString(R.string.restore_saved_on, formatWhen(d.createdAt),
					d.appVersion != null ? d.appVersion : ""), 13, ui.muted, false));
		if (!Utils.empty(d.device))
			ft.addView(text(mActivity, mActivity.getString(R.string.restore_device, d.device), 13, ui.muted, false));
		file.addView(ft, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		body.addView(file);

		body.addView(sectionTitle(mActivity.getString(R.string.restore_contents)));
		LinearLayout card = card();
		if ((d.groups & BackupManager.G_STATS) != 0)
			addGroup(card, false, BackupManager.G_STATS, R.drawable.rovka_ic_chart, R.string.backup_g_stats,
					mActivity.getString(R.string.backup_g_stats_sub, d.readingCount, d.dayCount)
							+ (d.goal > 0 ? mActivity.getString(R.string.restore_stats_goal, d.goal) : ""));
		if ((d.groups & BackupManager.G_BOOKS) != 0)
			addGroup(card, false, BackupManager.G_BOOKS, R.drawable.rovka_ic_bookmark, R.string.backup_g_books,
					mActivity.getString(R.string.restore_books_sub, d.bookCount, d.booksHere));
		if ((d.groups & BackupManager.G_CATALOGS) != 0)
			addGroup(card, false, BackupManager.G_CATALOGS, R.drawable.rovka_ic_globe, R.string.backup_g_catalogs,
					mActivity.getString(R.string.restore_catalogs_sub, d.catalogCount, d.catalogsNew));
		if ((d.groups & BackupManager.G_SETTINGS) != 0)
			addGroup(card, false, BackupManager.G_SETTINGS, R.drawable.rovka_ic_tune, R.string.backup_g_settings,
					mActivity.getString(R.string.backup_g_settings_restore));
		if ((d.groups & BackupManager.G_FAVORITES) != 0)
			addGroup(card, false, BackupManager.G_FAVORITES, R.drawable.rovka_ic_folder, R.string.backup_g_favorites,
					d.favoritesMissing > 0
							? mActivity.getString(R.string.restore_favorites_sub, d.favoriteCount, d.favoritesMissing)
							: mActivity.getString(R.string.backup_g_favorites_sub, d.favoriteCount));
		if ((d.groups & BackupManager.G_SUPPORTER) != 0)
			addGroup(card, false, BackupManager.G_SUPPORTER, R.drawable.rovka_ic_heart, R.string.backup_g_supporter,
					mActivity.getString(R.string.restore_supporter_sub));
		body.addView(card);
		body.addView(noteRow(R.drawable.rovka_ic_info, mActivity.getString(R.string.restore_note), ui.muted));

		LinearLayout bottom = bottomBar(root);
		View go = actionButton(mActivity.getString(mBusy ? R.string.restore_working : R.string.restore_go), 0, true);
		boolean enabled = !mBusy && (mRestoreGroups & d.groups) != 0;
		go.setEnabled(enabled);
		go.setAlpha(enabled || mBusy ? 1f : 0.5f);
		go.setOnClickListener(v -> {
			if (mBusy)
				return;
			mBusy = true;
			showPreview();
			BackupManager.restore(mActivity, mBackup, mRestoreGroups & mBackup.groups, res -> {
				mBusy = false;
				mLocal = null;	// counts changed
				if (isShowing())
					showResult(res);
			});
		});
		bottom.addView(go, buttonLp(0));
		show(root);
	}

	// ===================== restore: result =====================

	private void showResult(BackupManager.Result res) {
		mScreen = SCREEN_RESULT;
		LinearLayout root = box(mActivity, true);
		LinearLayout body = scrollBody(root);

		LinearLayout top = box(mActivity, true);
		top.setGravity(Gravity.CENTER_HORIZONTAL);
		top.setPadding(ui.dp(4), ui.dp(28), ui.dp(4), 0);
		FrameLayout done = new FrameLayout(mActivity);
		GradientDrawable circle = new GradientDrawable();
		circle.setShape(GradientDrawable.OVAL);
		circle.setColor(ui.accent);
		done.setBackground(circle);
		ImageView check = new ImageView(mActivity);
		check.setImageResource(R.drawable.rovka_ic_check);
		check.setColorFilter(ui.onAccent);
		done.addView(check, new FrameLayout.LayoutParams(ui.dp(30), ui.dp(30), Gravity.CENTER));
		top.addView(done, new LinearLayout.LayoutParams(ui.dp(64), ui.dp(64)));
		TextView title = text(mActivity, mActivity.getString(R.string.restore_done), 24, ui.ink, false);
		title.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD));
		title.setGravity(Gravity.CENTER);
		title.setPadding(0, ui.dp(12), 0, ui.dp(6));
		top.addView(title);
		TextView summary = text(mActivity, summary(res), 14, ui.muted, false);
		summary.setGravity(Gravity.CENTER);
		summary.setLineSpacing(0, 1.15f);
		top.addView(summary);
		body.addView(top);

		if (!res.pending.isEmpty()) {
			body.addView(sectionTitle(mActivity.getString(R.string.restore_waiting, res.pending.size())));
			LinearLayout card = card();
			card.addView(noteInCard(mActivity.getString(R.string.restore_waiting_note)));
			addPendingRows(card, res.pending, Math.min(3, res.pending.size()));
			body.addView(card);
		}

		if (!res.needLogin.isEmpty()) {
			body.addView(sectionTitle(mActivity.getString(R.string.restore_login, res.needLogin.size())));
			LinearLayout card = card();
			for (int i = 0; i < res.needLogin.size(); i++) {
				if (i > 0)
					card.addView(divider());
				card.addView(loginRow(res.needLogin.get(i)));
			}
			body.addView(card);
		}

		LinearLayout bottom = bottomBar(root);
		View ok = actionButton(mActivity.getString(R.string.restore_ok), 0, true);
		ok.setOnClickListener(v -> dismiss());
		bottom.addView(ok, buttonLp(0));
		show(root);
	}

	private String summary(BackupManager.Result res) {
		List<String> parts = new ArrayList<>();
		if (res.readingsAdded > 0)
			parts.add(mActivity.getString(R.string.restore_part_readings, res.readingsAdded));
		if (res.booksRestored > 0)
			parts.add(mActivity.getString(R.string.restore_part_books, res.booksRestored));
		if (res.catalogsAdded > 0)
			parts.add(mActivity.getString(R.string.restore_part_catalogs, res.catalogsAdded));
		if (res.favoritesAdded > 0)
			parts.add(mActivity.getString(R.string.restore_part_folders, res.favoritesAdded));
		if (res.settingsRestored)
			parts.add(mActivity.getString(R.string.restore_part_settings));
		if (parts.isEmpty())
			return mActivity.getString(res.pending.isEmpty() ? R.string.restore_nothing_new : R.string.restore_only_waiting);
		StringBuilder sb = new StringBuilder();
		for (int i = 0; i < parts.size(); i++) {
			if (i > 0)
				sb.append(i == parts.size() - 1 ? mActivity.getString(R.string.restore_and) : ", ");
			sb.append(parts.get(i));
		}
		sb.append('.');
		String s = sb.toString();
		return Character.toUpperCase(s.charAt(0)) + s.substring(1);
	}

	private void addPendingRows(LinearLayout card, List<JSONObject> pending, int count) {
		for (int i = 0; i < count; i++) {
			card.addView(divider());
			card.addView(pendingRow(pending.get(i)));
		}
		if (count < pending.size()) {
			card.addView(divider());
			TextView more = text(mActivity, mActivity.getString(R.string.restore_show_all, pending.size()), 14, ui.accent, true);
			more.setGravity(Gravity.CENTER);
			more.setClickable(true);
			more.setBackground(ui.clickable(Color.TRANSPARENT, 0));
			card.addView(more, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(46)));
			final int moreIndex = card.indexOfChild(more);
			more.setOnClickListener(v -> {
				card.removeViewAt(moreIndex);
				card.removeViewAt(moreIndex - 1);	// its divider
				for (int i = count; i < pending.size(); i++) {
					card.addView(divider());
					card.addView(pendingRow(pending.get(i)));
				}
			});
		}
	}

	private View pendingRow(JSONObject b) {
		LinearLayout row = box(mActivity, false);
		row.setGravity(Gravity.CENTER_VERTICAL);
		row.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(12));
		row.addView(iconCircle(mActivity, ui, R.drawable.rovka_ic_books, 36, 18));
		LinearLayout t = box(mActivity, true);
		t.setPadding(ui.dp(12), 0, 0, 0);
		String title = b.optString("title", "");
		if (title.length() == 0)
			title = b.optString("filename", "");
		TextView tv = text(mActivity, title, 15, ui.ink, true);
		tv.setMaxLines(2);
		t.addView(tv);
		t.addView(text(mActivity, pendingSub(b), 13, ui.muted, false));
		row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		return row;
	}

	private String pendingSub(JSONObject b) {
		List<String> parts = new ArrayList<>();
		String authors = b.optString("authors", "");
		if (authors.length() > 0)
			parts.add(authors.replace("|", ", "));
		int percent = -1, highlights = 0;
		JSONArray bms = b.optJSONArray("bookmarks");
		if (bms != null) {
			for (int i = 0; i < bms.length(); i++) {
				JSONObject j = bms.optJSONObject(i);
				if (j == null)
					continue;
				int type = j.optInt("type", 0);
				if (type == Bookmark.TYPE_LAST_POSITION)
					percent = j.optInt("percent", -1);
				else if (type == Bookmark.TYPE_COMMENT || type == Bookmark.TYPE_CORRECTION)
					highlights++;
			}
		}
		if (percent >= ReadingStats.FINISH_PERCENT)
			parts.add(mActivity.getString(R.string.restore_book_read));
		else if (percent >= 0)
			parts.add((percent / 100) + "%");
		if (highlights > 0)
			parts.add(mActivity.getString(R.string.restore_book_highlights, highlights));
		StringBuilder sb = new StringBuilder();
		for (String p : parts) {
			if (sb.length() > 0)
				sb.append(" · ");
			sb.append(p);
		}
		return sb.toString();
	}

	private View loginRow(FileInfo catalog) {
		LinearLayout row = box(mActivity, false);
		row.setGravity(Gravity.CENTER_VERTICAL);
		row.setPadding(ui.dp(16), ui.dp(12), ui.dp(12), ui.dp(12));
		row.addView(iconCircle(mActivity, ui, R.drawable.rovka_ic_lock, 36, 18));
		LinearLayout t = box(mActivity, true);
		t.setPadding(ui.dp(12), 0, ui.dp(8), 0);
		t.addView(text(mActivity, catalog.filename != null ? catalog.filename : BackupManager.catalogUrl(catalog), 15, ui.ink, true));
		TextView sub = text(mActivity, mActivity.getString(R.string.restore_login_sub), 13, ui.muted, false);
		t.addView(sub);
		row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		TextView btn = text(mActivity, mActivity.getString(R.string.restore_login_button), 14, ui.onAccent, true);
		btn.setGravity(Gravity.CENTER);
		btn.setPadding(ui.dp(14), 0, ui.dp(14), 0);
		btn.setBackground(ui.clickable(ui.accent, 20));
		btn.setClickable(true);
		btn.setOnClickListener(v -> LibrarySheets.editCatalog(mActivity, catalog, () -> {
			mActivity.refreshOPDSRootDirectory(false);
			// the edit dialog saved it: show it as done if a user name was given
			mActivity.getDB().loadOPDSCatalogs(list -> {
				for (FileInfo c : list) {
					if (catalog.id != null && catalog.id.equals(c.id) && !Utils.empty(c.username)) {
						sub.setText(R.string.restore_login_done);
						btn.setText(R.string.restore_ok);
						btn.setTextColor(ui.accent);
						btn.setBackground(ui.rounded(ui.accentSoft, 20));
						btn.setOnClickListener(null);
						btn.setClickable(false);
					}
				}
			});
		}));
		row.addView(btn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(40)));
		return row;
	}

	// ===================== building blocks =====================

	/** A full screen: header (back + title) and room for a scrolling body and a bottom bar. */
	private LinearLayout screen(String title, View.OnClickListener onBack) {
		LinearLayout root = box(mActivity, true);
		root.addView(header(mActivity, ui, R.drawable.rovka_ic_back, R.string.details_back, title, onBack));
		return root;
	}

	private LinearLayout scrollBody(LinearLayout root) {
		ScrollView scroll = new ScrollView(mActivity);
		scroll.setFillViewport(true);
		LinearLayout body = box(mActivity, true);
		body.setPadding(ui.dp(20), ui.dp(8), ui.dp(20), ui.dp(16));
		scroll.addView(body);
		root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
		return body;
	}

	private LinearLayout bottomBar(LinearLayout root) {
		LinearLayout bottom = box(mActivity, true);
		bottom.setPadding(ui.dp(20), ui.dp(8), ui.dp(20), ui.dp(28));
		root.addView(bottom, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
		return bottom;
	}

	private void show(View root) {
		mFrame.removeAllViews();
		mFrame.addView(root, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
	}

	private LinearLayout card() {
		LinearLayout c = box(mActivity, true);
		c.setBackground(ui.rounded(ui.surface, 18));
		c.setClipToOutline(true);
		return c;
	}

	private TextView sectionTitle(String s) {
		TextView t = text(mActivity, s.toUpperCase(), 13, ui.muted, true);
		t.setLetterSpacing(0.03f);
		t.setPadding(ui.dp(4), ui.dp(20), 0, ui.dp(8));
		return t;
	}

	private View divider() {
		View v = new View(mActivity);
		v.setBackgroundColor(ui.line);
		v.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, ui.dp(1) / 2 + 1)));
		return v;
	}

	private View noteRow(int icon, String s, int color) {
		LinearLayout row = box(mActivity, false);
		row.setPadding(ui.dp(4), ui.dp(14), ui.dp(4), 0);
		ImageView iv = new ImageView(mActivity);
		iv.setImageResource(icon);
		iv.setColorFilter(color);
		LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(ui.dp(18), ui.dp(18));
		ilp.topMargin = ui.dp(1);
		row.addView(iv, ilp);
		TextView t = text(mActivity, s, 13, color, false);
		t.setLineSpacing(0, 1.15f);
		t.setPadding(ui.dp(10), 0, 0, 0);
		row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		return row;
	}

	private View noteInCard(String s) {
		LinearLayout row = box(mActivity, false);
		row.setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(14));
		row.setBackgroundColor((ui.accent & 0x00FFFFFF) | 0x10000000);
		ImageView iv = new ImageView(mActivity);
		iv.setImageResource(R.drawable.rovka_ic_clock);
		iv.setColorFilter(ui.accent);
		LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(ui.dp(18), ui.dp(18));
		ilp.topMargin = ui.dp(1);
		row.addView(iv, ilp);
		TextView t = text(mActivity, s, 13, ui.ink, false);
		t.setLineSpacing(0, 1.15f);
		t.setPadding(ui.dp(12), 0, 0, 0);
		row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		return row;
	}

	/** One group with an icon, its numbers and a check box. backup: the save choices, else the restore choices. */
	private void addGroup(LinearLayout card, boolean backup, int group, int icon, int title, String sub) {
		if (card.getChildCount() > 0)
			card.addView(divider());
		LinearLayout row = box(mActivity, false);
		row.setGravity(Gravity.CENTER_VERTICAL);
		row.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(12));
		row.setBackground(ui.clickable(Color.TRANSPARENT, 0));
		row.setClickable(true);
		if (backup)
			row.addView(iconCircle(mActivity, ui, icon, 36, 18));
		LinearLayout t = box(mActivity, true);
		t.setPadding(backup ? ui.dp(14) : 0, 0, ui.dp(12), 0);
		t.addView(text(mActivity, mActivity.getString(title), 15, ui.ink, true));
		t.addView(text(mActivity, sub, 13, ui.muted, false));
		row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		boolean on = ((backup ? mSaveGroups : mRestoreGroups) & group) != 0;
		FrameLayout box = checkBox(on);
		row.addView(box);
		row.setContentDescription(mActivity.getString(title));
		row.setOnClickListener(v -> {
			if (mBusy)
				return;
			if (backup) {
				mSaveGroups ^= group;
				showMain();
			} else {
				mRestoreGroups ^= group;
				showPreview();
			}
		});
		card.addView(row);
	}

	private FrameLayout checkBox(boolean on) {
		FrameLayout f = new FrameLayout(mActivity);
		GradientDrawable bg = ui.rounded(on ? ui.accent : Color.TRANSPARENT, 6);
		bg.setStroke(ui.dp(2), on ? ui.accent : ui.muted);
		f.setBackground(bg);
		if (on) {
			ImageView iv = new ImageView(mActivity);
			iv.setImageResource(R.drawable.rovka_ic_check);
			iv.setColorFilter(ui.onAccent);
			f.addView(iv, new FrameLayout.LayoutParams(ui.dp(16), ui.dp(16), Gravity.CENTER));
		}
		f.setLayoutParams(new LinearLayout.LayoutParams(ui.dp(22), ui.dp(22)));
		return f;
	}

	/** A wide pill button with an optional icon before the label. */
	private View actionButton(String label, int icon, boolean primary) {
		LinearLayout b = box(mActivity, false);
		b.setGravity(Gravity.CENTER);
		b.setClickable(true);
		b.setFocusable(true);
		b.setBackground(primary ? ui.clickable(ui.accent, 27) : ui.outlined(27));
		if (icon != 0) {
			ImageView iv = new ImageView(mActivity);
			iv.setImageResource(icon);
			iv.setColorFilter(primary ? ui.onAccent : ui.accent);
			LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ui.dp(20), ui.dp(20));
			lp.rightMargin = ui.dp(10);
			b.addView(iv, lp);
		}
		b.addView(text(mActivity, label, 16, primary ? ui.onAccent : ui.ink, true));
		b.setContentDescription(label);
		return b;
	}

	private LinearLayout.LayoutParams buttonLp(int topDp) {
		LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(52));
		lp.topMargin = ui.dp(topDp);
		return lp;
	}
}
