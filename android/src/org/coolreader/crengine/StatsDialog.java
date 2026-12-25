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

import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.NumberPicker;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import org.coolreader.CoolReader;
import org.coolreader.R;

import java.text.DateFormatSymbols;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

import static org.coolreader.crengine.SupportDialog.box;
import static org.coolreader.crengine.SupportDialog.header;
import static org.coolreader.crengine.SupportDialog.text;

/** Rovka Reader: reading statistics - month / year view, chart, read vs. listened, yearly goal, books read. */
public class StatsDialog extends BaseDialog {

	static final int LISTEN_COLOR = 0xFFC98A5E;

	private final CoolReader mActivity;
	private final RovkaUi ui;
	private boolean mYearView;
	private int mYear;
	private int mMonth;
	private final LinearLayout mBody;
	private TextView mMonthTab, mYearTab, mPeriod;
	private ImageButton mNext;

	public StatsDialog(CoolReader activity) {
		super(activity, null, false, true, activity.isNightMode(), false);
		mActivity = activity;
		ui = RovkaUi.of(activity);
		Calendar now = Calendar.getInstance();
		mYear = now.get(Calendar.YEAR);
		mMonth = now.get(Calendar.MONTH);

		LinearLayout root = box(activity, true);
		root.setBackgroundColor(ui.bg);
		LinearLayout head = header(activity, ui, R.drawable.rovka_ic_back, R.string.details_back,
				activity.getString(R.string.stats_title), v -> dismiss());
		ImageButton export = new ImageButton(activity);
		export.setImageResource(R.drawable.rovka_ic_share);
		export.setColorFilter(ui.ink);
		export.setBackground(ui.clickable(Color.TRANSPARENT, 22));
		export.setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12));
		export.setScaleType(ImageView.ScaleType.FIT_CENTER);
		export.setContentDescription(activity.getString(R.string.stats_export));
		export.setOnClickListener(v -> exportCsv());
		head.addView(export, new LinearLayout.LayoutParams(ui.dp(44), ui.dp(44)));
		root.addView(head);

		// month / year
		LinearLayout tabs = box(activity, false);
		tabs.setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4));
		tabs.setBackground(ui.rounded(ui.track, 24));
		mMonthTab = tab(activity.getString(R.string.stats_month), v -> { mYearView = false; refresh(); });
		mYearTab = tab(activity.getString(R.string.stats_year), v -> { mYearView = true; refresh(); });
		tabs.addView(mMonthTab, new LinearLayout.LayoutParams(0, ui.dp(40), 1f));
		LinearLayout.LayoutParams ylp = new LinearLayout.LayoutParams(0, ui.dp(40), 1f);
		ylp.leftMargin = ui.dp(4);
		tabs.addView(mYearTab, ylp);
		LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
		tlp.leftMargin = tlp.rightMargin = ui.dp(20);
		tlp.topMargin = ui.dp(8);
		root.addView(tabs, tlp);

		// period
		LinearLayout nav = box(activity, false);
		nav.setGravity(Gravity.CENTER_VERTICAL);
		nav.setPadding(ui.dp(12), ui.dp(8), ui.dp(12), 0);
		ImageButton prev = navButton(R.drawable.rovka_ic_back, R.string.stats_prev);
		prev.setOnClickListener(v -> step(-1));
		mNext = navButton(R.drawable.rovka_ic_forward, R.string.stats_next);
		mNext.setOnClickListener(v -> step(1));
		mPeriod = text(activity, "", 20, ui.ink, false);
		mPeriod.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD));
		mPeriod.setGravity(Gravity.CENTER);
		nav.addView(prev, new LinearLayout.LayoutParams(ui.dp(44), ui.dp(44)));
		nav.addView(mPeriod, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		nav.addView(mNext, new LinearLayout.LayoutParams(ui.dp(44), ui.dp(44)));
		root.addView(nav);

		ScrollView scroll = new ScrollView(activity);
		mBody = box(activity, true);
		mBody.setPadding(ui.dp(20), ui.dp(4), ui.dp(20), ui.dp(24));
		scroll.addView(mBody);
		root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
		setView(root);
		refresh();
	}

	private TextView tab(String label, View.OnClickListener l) {
		TextView t = text(mActivity, label, 15, ui.ink, true);
		t.setGravity(Gravity.CENTER);
		t.setClickable(true);
		t.setOnClickListener(l);
		return t;
	}

	private ImageButton navButton(int icon, int desc) {
		ImageButton b = new ImageButton(mActivity);
		b.setImageResource(icon);
		b.setColorFilter(ui.ink);
		b.setBackground(ui.clickable(Color.TRANSPARENT, 22));
		b.setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12));
		b.setScaleType(ImageView.ScaleType.FIT_CENTER);
		b.setContentDescription(mActivity.getString(desc));
		return b;
	}

	private void step(int delta) {
		if (mYearView) {
			mYear += delta;
		} else {
			mMonth += delta;
			if (mMonth < 0) { mMonth = 11; mYear--; }
			if (mMonth > 11) { mMonth = 0; mYear++; }
		}
		refresh();
	}

	private int goal() {
		try {
			return Math.max(0, Integer.parseInt(mActivity.settings().getProperty(Settings.PROP_APP_STATS_YEAR_GOAL, "0")));
		} catch (Exception e) {
			return 0;
		}
	}

	private void refresh() {
		mMonthTab.setBackground(mYearView ? null : ui.rounded(ui.surface, 20));
		mYearTab.setBackground(mYearView ? ui.rounded(ui.surface, 20) : null);
		Calendar now = Calendar.getInstance();
		boolean atNow = mYearView ? mYear >= now.get(Calendar.YEAR)
				: (mYear > now.get(Calendar.YEAR) || (mYear == now.get(Calendar.YEAR) && mMonth >= now.get(Calendar.MONTH)));
		mNext.setEnabled(!atNow);
		mNext.setAlpha(atNow ? 0.35f : 1f);
		String monthName = new DateFormatSymbols(Locale.getDefault()).getMonths()[mMonth];
		mPeriod.setText(mYearView ? String.valueOf(mYear) : mActivity.getString(R.string.stats_period_month, mYear, monthName));
		ReadingStats.get(mActivity).summary(mYear, mYearView ? -1 : mMonth, goal(), this::show);
	}

	private void show(ReadingStats.Summary s) {
		mBody.removeAllViews();
		Context c = mActivity;

		// tiles
		LinearLayout tiles = box(c, false);
		long hrs = Math.round(s.totalMs() / 3600000.0);
		addTile(tiles, String.valueOf(s.books), c.getResources().getQuantityString(R.plurals.stats_books_unit, (int) s.books), false);
		addTile(tiles, String.valueOf(hrs), c.getResources().getQuantityString(R.plurals.stats_hours_unit, (int) hrs), true);
		addTile(tiles, String.valueOf(s.longestStreak), c.getString(R.string.stats_streak), true);
		mBody.addView(tiles, lp(12));

		// chart + read / listened
		LinearLayout chart = card();
		LinearLayout ct = box(c, false);
		ct.addView(text(c, c.getString(mYearView ? R.string.stats_chart_monthly : R.string.stats_chart_daily), 14, ui.ink, true),
				new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		ct.addView(text(c, c.getString(R.string.stats_hours), 13, ui.muted, false));
		chart.addView(ct);
		Calendar now = Calendar.getInstance();
		int highlight = -1;
		if (mYearView && mYear == now.get(Calendar.YEAR))
			highlight = now.get(Calendar.MONTH);
		else if (!mYearView && mYear == now.get(Calendar.YEAR) && mMonth == now.get(Calendar.MONTH))
			highlight = now.get(Calendar.DAY_OF_MONTH) - 1;
		BarChartView bars = new BarChartView(c, s.buckets, highlight, ui);
		LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(120));
		blp.topMargin = ui.dp(12);
		chart.addView(bars, blp);
		LinearLayout axis = box(c, false);
		axis.setPadding(0, ui.dp(6), 0, 0);
		String[] months = new DateFormatSymbols(Locale.getDefault()).getShortMonths();
		String a0 = mYearView ? months[0] : "1.";
		String a1 = mYearView ? months[5] : "15.";
		String a2 = mYearView ? months[11] : s.buckets.length + ".";
		TextView t0 = text(c, a0, 11, ui.muted, false), t1 = text(c, a1, 11, ui.muted, false), t2 = text(c, a2, 11, ui.muted, false);
		t1.setGravity(Gravity.CENTER);
		t2.setGravity(Gravity.END);
		axis.addView(t0, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		axis.addView(t1, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		axis.addView(t2, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		chart.addView(axis);
		chart.addView(splitBar(c, ui, s.readMs, s.listenMs, true), lp(12));
		mBody.addView(chart, lp(12));

		// yearly goal
		final int goal = goal();
		LinearLayout g = card();
		LinearLayout gr = box(c, false);
		gr.setGravity(Gravity.CENTER_VERTICAL);
		LinearLayout gt = box(c, true);
		gt.addView(text(c, c.getString(R.string.stats_goal), 15, ui.ink, true));
		gt.addView(text(c, goal > 0 ? c.getString(R.string.stats_goal_value, mYearView ? mYear : now.get(Calendar.YEAR), goal)
				: c.getString(R.string.stats_goal_off), 13, ui.muted, false));
		gr.addView(gt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		Switch sw = new Switch(c);
		sw.setChecked(goal > 0);
		sw.setThumbTintList(ColorStateList.valueOf(Color.WHITE));
		sw.setTrackTintList(new ColorStateList(new int[][] { { android.R.attr.state_checked }, {} }, new int[] { ui.accent, ui.line }));
		sw.setOnCheckedChangeListener((b, on) -> {
			if (on) pickGoal(goal > 0 ? goal : 24);
			else setGoal(0);
		});
		gr.addView(sw);
		g.addView(gr);
		if (goal > 0) {
			ProgressBar pb = new ProgressBar(c, null, android.R.attr.progressBarStyleHorizontal);
			ui.styleProgress(pb, 8);
			pb.setMax(goal);
			pb.setProgress(Math.min(goal, s.booksThisYear));
			g.addView(pb, lpH(10, 8));
			LinearLayout gl = box(c, false);
			gl.setPadding(0, ui.dp(6), 0, 0);
			gl.addView(text(c, c.getString(R.string.stats_goal_progress, s.booksThisYear, goal), 13, ui.muted, false),
					new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
			TextView change = text(c, c.getString(R.string.stats_goal_change), 13, ui.accent, true);
			change.setOnClickListener(v -> pickGoal(goal));
			gl.addView(change);
			g.addView(gl);
		}
		mBody.addView(g, lp(12));

		// books read
		TextView lt = text(c, c.getString(mYearView ? R.string.stats_read_year : R.string.stats_read_month).toUpperCase(Locale.getDefault()), 13, ui.muted, true);
		lt.setPadding(ui.dp(4), ui.dp(20), 0, ui.dp(8));
		mBody.addView(lt);
		LinearLayout list = box(c, true);
		list.setBackground(ui.rounded(ui.surface, 18));
		list.setClipToOutline(true);
		if (s.finished.isEmpty()) {
			TextView none = text(c, c.getString(R.string.stats_none), 14, ui.muted, false);
			none.setPadding(ui.dp(16), ui.dp(16), ui.dp(16), ui.dp(16));
			list.addView(none);
		}
		for (ReadingStats.Reading r : s.finished) {
			if (list.getChildCount() > 0) {
				View line = new View(c);
				line.setBackgroundColor(ui.line);
				list.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, ui.dp(1))));
			}
			LinearLayout row = box(c, true);
			row.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(12));
			LinearLayout tr = box(c, false);
			tr.setGravity(Gravity.CENTER_VERTICAL);
			TextView title = text(c, r.title != null ? r.title : "", 15, ui.ink, true);
			title.setMaxLines(2);
			tr.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
			if (r.number > 1) {
				TextView badge = text(c, c.getString(R.string.stats_nth_reading, r.number), 11, ui.accent, true);
				badge.setGravity(Gravity.CENTER);
				badge.setPadding(ui.dp(8), 0, ui.dp(8), 0);
				badge.setBackground(ui.rounded(ui.accentSoft, 10));
				LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(20));
				bl.leftMargin = ui.dp(8);
				tr.addView(badge, bl);
			}
			row.addView(tr);
			StringBuilder meta = new StringBuilder();
			if (!Utils.empty(r.authors))
				meta.append(Utils.formatAuthors(r.authors)).append(" · ");
			meta.append(Utils.formatDate(mActivity, r.finished));
			if (r.totalMs() > 0)
				meta.append(" · ").append(ReadingStats.formatDuration(c, r.totalMs()));
			row.addView(text(c, meta.toString(), 13, ui.muted, false));
			list.addView(row);
		}
		mBody.addView(list);
	}

	private void addTile(LinearLayout parent, String value, String label, boolean margin) {
		LinearLayout t = box(mActivity, true);
		t.setPadding(ui.dp(12), ui.dp(14), ui.dp(12), ui.dp(14));
		t.setBackground(ui.rounded(ui.surface, 18));
		TextView v = text(mActivity, value, 26, ui.ink, false);
		v.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD));
		t.addView(v);
		t.addView(text(mActivity, label, 13, ui.muted, false));
		LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
		if (margin)
			l.leftMargin = ui.dp(10);
		parent.addView(t, l);
	}

	private LinearLayout card() {
		LinearLayout c = box(mActivity, true);
		c.setPadding(ui.dp(16), ui.dp(16), ui.dp(16), ui.dp(16));
		c.setBackground(ui.rounded(ui.surface, 18));
		return c;
	}

	private LinearLayout.LayoutParams lp(int topDp) {
		LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
		l.topMargin = ui.dp(topDp);
		return l;
	}

	private LinearLayout.LayoutParams lpH(int topDp, int heightDp) {
		LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(heightDp));
		l.topMargin = ui.dp(topDp);
		return l;
	}

	private void setGoal(int goal) {
		mActivity.setSetting(Settings.PROP_APP_STATS_YEAR_GOAL, String.valueOf(goal), false);
		refresh();
	}

	private void pickGoal(int current) {
		final NumberPicker np = new NumberPicker(mActivity);
		np.setMinValue(1);
		np.setMaxValue(365);
		np.setValue(Math.max(1, current));
		np.setWrapSelectorWheel(false);
		new AlertDialog.Builder(mActivity)
				.setTitle(R.string.stats_goal_pick)
				.setView(np)
				.setPositiveButton(android.R.string.ok, (d, w) -> setGoal(np.getValue()))
				.setNegativeButton(android.R.string.cancel, (d, w) -> refresh())
				.setOnCancelListener(d -> refresh())
				.show();
	}

	private void exportCsv() {
		ReadingStats.get(mActivity).exportCsv(csv -> {
			try {
				Intent i = new Intent(Intent.ACTION_SEND);
				i.setType("text/plain");
				i.putExtra(Intent.EXTRA_SUBJECT, mActivity.getString(R.string.stats_export_subject));
				i.putExtra(Intent.EXTRA_TEXT, csv);
				mActivity.startActivity(Intent.createChooser(i, mActivity.getString(R.string.stats_export)));
			} catch (Exception e) {
				L.e("stats export", e);
			}
		});
	}

	// ===================== shared views =====================

	/** "Read 68% · Listened 32%" bar with legend; with durations when withPercent is false. */
	static View splitBar(Context c, RovkaUi ui, long readMs, long listenMs, boolean withPercent) {
		LinearLayout box = box(c, true);
		long total = readMs + listenMs;
		int readPct = total > 0 ? (int) Math.round(readMs * 100.0 / total) : 100;
		LinearLayout bar = box(c, false);
		bar.setBackground(ui.rounded(ui.track, 5));
		bar.setClipToOutline(true);
		if (total > 0) {
			View r = new View(c);
			r.setBackgroundColor(ui.accent);
			View l = new View(c);
			l.setBackgroundColor(LISTEN_COLOR);
			bar.addView(r, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, Math.max(0, readPct)));
			bar.addView(l, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, Math.max(0, 100 - readPct)));
		}
		box.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(10)));
		LinearLayout legend = box(c, false);
		legend.setPadding(0, ui.dp(8), 0, 0);
		String rl = withPercent ? c.getString(R.string.stats_read_pct, readPct) : c.getString(R.string.stats_read_time, ReadingStats.formatDuration(c, readMs));
		String ll = withPercent ? c.getString(R.string.stats_listen_pct, total > 0 ? 100 - readPct : 0) : c.getString(R.string.stats_listen_time, ReadingStats.formatDuration(c, listenMs));
		legend.addView(legendItem(c, ui, ui.accent, rl));
		View gap = new View(c);
		legend.addView(gap, new LinearLayout.LayoutParams(ui.dp(18), 1));
		legend.addView(legendItem(c, ui, LISTEN_COLOR, ll));
		box.addView(legend);
		return box;
	}

	private static View legendItem(Context c, RovkaUi ui, int color, String label) {
		LinearLayout l = box(c, false);
		l.setGravity(Gravity.CENTER_VERTICAL);
		View dot = new View(c);
		dot.setBackground(ui.rounded(color, 5));
		l.addView(dot, new LinearLayout.LayoutParams(ui.dp(10), ui.dp(10)));
		TextView t = text(c, label, 13, ui.ink, false);
		t.setPadding(ui.dp(6), 0, 0, 0);
		l.addView(t);
		return l;
	}

	/**
	 * The reading history of a book for the details screen: total time (read / listened), the
	 * readings with dates (the last one, the others behind "All n readings"), "add an earlier reading".
	 * The read state is set on the details' own state buttons.
	 */
	static View bookHistory(final CoolReader a, final RovkaUi ui, final FileInfo fi) {
		final LinearLayout section = box(a, true);
		fillBookHistory(a, ui, fi, section);
		return section;
	}

	/** Loads the history again (the book's read state changed on the details screen). */
	static void refreshBookHistory(final CoolReader a, final RovkaUi ui, final FileInfo fi, final View section) {
		if (section instanceof LinearLayout)
			fillBookHistory(a, ui, fi, (LinearLayout) section);
	}

	private static void fillBookHistory(final CoolReader a, final RovkaUi ui, final FileInfo fi, final LinearLayout section) {
		final String path = fi.getPathName();
		if (path == null)
			return;
		ReadingStats.get(a).bookHistory(path, list -> {
			section.removeAllViews();
			final boolean expanded = Boolean.TRUE.equals(section.getTag());
			long read = 0, listen = 0;
			for (ReadingStats.Reading r : list) {
				read += r.readMs;
				listen += r.listenMs;
			}

			LinearLayout head = box(a, false);
			head.setGravity(Gravity.CENTER_VERTICAL);
			head.setPadding(ui.dp(4), ui.dp(20), 0, ui.dp(8));
			head.addView(text(a, a.getString(R.string.stats_history).toUpperCase(Locale.getDefault()), 13, ui.muted, true),
					new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
			section.addView(head);

			if (read + listen > 0) {
				LinearLayout total = box(a, true);
				total.setPadding(ui.dp(16), ui.dp(16), ui.dp(16), ui.dp(16));
				total.setBackground(ui.rounded(ui.surface, 18));
				LinearLayout tr = box(a, false);
				tr.setGravity(Gravity.CENTER_VERTICAL);
				tr.addView(text(a, a.getString(R.string.stats_total), 14, ui.muted, false), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
				TextView tv = text(a, ReadingStats.formatDuration(a, read + listen), 22, ui.ink, false);
				tv.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD));
				tr.addView(tv);
				total.addView(tr);
				LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
				sl.topMargin = ui.dp(12);
				total.addView(splitBar(a, ui, read, listen, false), sl);
				section.addView(total);
			}

			if (!list.isEmpty()) {
				LinearLayout rows = box(a, true);
				rows.setBackground(ui.rounded(ui.surface, 18));
				rows.setClipToOutline(true);
				int shown = expanded ? list.size() : 1;	// collapsed: the last reading only
				for (int i = list.size() - 1; i >= list.size() - shown; i--) {
					ReadingStats.Reading r = list.get(i);
					if (rows.getChildCount() > 0) {
						View line = new View(a);
						line.setBackgroundColor(ui.line);
						rows.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, ui.dp(1))));
					}
					LinearLayout row = box(a, false);
					row.setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(14));
					TextView n = text(a, String.valueOf(r.number), 14, r.finished > 0 ? ui.onAccent : ui.accent, true);
					n.setGravity(Gravity.CENTER);
					n.setBackground(ui.rounded(r.finished > 0 ? ui.accent : ui.accentSoft, 16));
					row.addView(n, new LinearLayout.LayoutParams(ui.dp(32), ui.dp(32)));
					LinearLayout t = box(a, true);
					t.setPadding(ui.dp(14), 0, 0, 0);
					t.addView(text(a, a.getString(r.finished > 0 ? R.string.stats_reading_done : R.string.stats_reading_open, r.number), 15, ui.ink, true));
					String dates = r.finished > 0
							? (r.manual && r.started == r.finished ? Utils.formatDate(a, r.finished)
								: Utils.formatDate(a, r.started) + " – " + Utils.formatDate(a, r.finished))
							: a.getString(R.string.stats_started, Utils.formatDate(a, r.started));
					t.addView(text(a, dates, 13, ui.muted, false));
					if (r.totalMs() > 0) {
						String time = ReadingStats.formatDuration(a, r.totalMs());
						if (r.listenMs > 0)
							time += " · " + a.getString(R.string.stats_of_which_listened, ReadingStats.formatDuration(a, r.listenMs));
						t.addView(text(a, time, 13, ui.muted, false));
					}
					row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
					rows.addView(row);
				}
				if (list.size() > 1) {
					View line = new View(a);
					line.setBackgroundColor(ui.line);
					rows.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, ui.dp(1))));
					TextView more = text(a, expanded ? a.getString(R.string.stats_history_less)
							: a.getString(R.string.stats_history_all, list.size()), 14, ui.accent, true);
					more.setGravity(Gravity.CENTER);
					more.setBackground(ui.clickable(Color.TRANSPARENT, 0));
					android.graphics.drawable.Drawable chev = a.getDrawable(R.drawable.rovka_rm_chev_down);
					if (chev != null) {
						chev = chev.mutate();
						chev.setTint(ui.accent);
						chev.setBounds(0, 0, ui.dp(18), ui.dp(18));
						if (expanded) {
							// pointing up: the same chevron turned over
							android.graphics.drawable.RotateDrawable up = new android.graphics.drawable.RotateDrawable();
							up.setDrawable(chev);
							up.setFromDegrees(180f);
							up.setToDegrees(180f);
							up.setLevel(10000);
							up.setBounds(0, 0, ui.dp(18), ui.dp(18));
							more.setCompoundDrawables(null, null, up, null);
						} else {
							more.setCompoundDrawables(null, null, chev, null);
						}
						more.setCompoundDrawablePadding(ui.dp(6));
					}
					more.setContentDescription(more.getText());
					more.setOnClickListener(v -> {
						section.setTag(!expanded);
						fillBookHistory(a, ui, fi, section);
					});
					rows.addView(more, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(48)));
				}
				LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
				rl.topMargin = ui.dp(10);
				section.addView(rows, rl);
			}

			TextView add = text(a, a.getString(R.string.stats_add_past), 14, ui.ink, true);
			add.setGravity(Gravity.CENTER);
			android.graphics.drawable.GradientDrawable dashed = ui.rounded(Color.TRANSPARENT, 22);
			dashed.setStroke(ui.dp(1) + ui.dp(1) / 2, ui.line, ui.dp(6), ui.dp(4));
			add.setBackground(dashed);
			add.setOnClickListener(v -> {
				Calendar now = Calendar.getInstance();
				DatePickerDialog dp = new DatePickerDialog(a, (picker, y, m, d) -> {
					Calendar when = Calendar.getInstance();
					when.set(y, m, d, 12, 0, 0);
					ReadingStats.get(a).addPastReading(fi, when.getTimeInMillis(), () -> fillBookHistory(a, ui, fi, section));
				}, now.get(Calendar.YEAR), now.get(Calendar.MONTH), now.get(Calendar.DAY_OF_MONTH));
				dp.getDatePicker().setMaxDate(System.currentTimeMillis());
				dp.setTitle(R.string.stats_add_past_pick);
				dp.show();
			});
			LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(44));
			al.topMargin = ui.dp(10);
			section.addView(add, al);
		});
	}

	/** Simple bar chart: one bar per value, the highlighted one in the accent color. */
	static class BarChartView extends View {
		private final long[] mValues;
		private final int mHighlight;
		private final RovkaUi ui;
		private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
		private final RectF mRect = new RectF();

		BarChartView(Context c, long[] values, int highlight, RovkaUi ui) {
			super(c);
			mValues = values != null ? values : new long[0];
			mHighlight = highlight;
			this.ui = ui;
			setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
		}

		@Override
		protected void onDraw(Canvas canvas) {
			int n = mValues.length;
			if (n == 0)
				return;
			long max = 1;
			for (long v : mValues) max = Math.max(max, v);
			float w = getWidth(), h = getHeight();
			float gap = n > 15 ? ui.dp(3) : ui.dp(8);
			float bw = (w - gap * (n - 1)) / n;
			float r = Math.min(bw / 2, ui.dp(4));
			for (int i = 0; i < n; i++) {
				long v = mValues[i];
				float bh = v > 0 ? Math.max(ui.dp(4), h * v / max) : ui.dp(2);
				float x = i * (bw + gap);
				mRect.set(x, h - bh, x + bw, h);
				mPaint.setColor(i == mHighlight ? ui.accent : (v > 0 ? blend(ui.accent, ui.surface, 0.55f) : ui.track));
				canvas.drawRoundRect(mRect, r, r, mPaint);
			}
		}

		private static int blend(int a, int b, float t) {
			int ar = Color.red(a), ag = Color.green(a), ab = Color.blue(a);
			int br = Color.red(b), bg = Color.green(b), bb = Color.blue(b);
			return Color.rgb((int) (ar + (br - ar) * t), (int) (ag + (bg - ag) * t), (int) (ab + (bb - ab) * t));
		}
	}
}
