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

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Rovka Reader: reading statistics, kept only on the device (own small database).
 *
 * A "reading" is one read-through of a book: started, finished (null while in progress), the time spent
 * reading and listening (read aloud). Time is counted between page moves (a gap longer than IDLE_LIMIT
 * is not counted: the phone was put down) and while read aloud is playing. At 95% a reading is finished
 * automatically (with an undo); it can also be marked by hand. Opening a finished book again from
 * before 90% starts a new reading. Per-day totals feed the charts and the streaks.
 *
 * All database work runs on one background thread; results come back on the GUI thread.
 */
public class ReadingStats {

	public static final int FINISH_PERCENT = 9500;		// in 1/100 %
	private static final int RESTART_PERCENT = 9000;
	private static final long IDLE_LIMIT = 5 * 60 * 1000L;
	private static final long FLUSH_EVERY = 60 * 1000L;

	private static final Logger log = L.create("stats");
	private static ReadingStats sInstance;

	public interface FinishedListener {
		/** A reading was finished automatically (at 95%): show it with an undo. */
		void onFinished(String title, long readingId);
	}

	public interface StateListener {
		/** A book became finished (true) or not finished any more (false) in the statistics. */
		void onFinishedChanged(String path, boolean finished);
	}

	public interface Callback<T> {
		void onResult(T result);
	}

	public static class Reading {
		public long id;
		public String path;
		public String title;
		public String authors;
		public long started;
		public long finished;		// 0: in progress
		public long readMs;
		public long listenMs;
		public boolean manual;
		public int number;			// 1, 2, ... for the same book
		public long totalMs() { return readMs + listenMs; }
	}

	public static class Summary {
		public int books;
		public long readMs;
		public long listenMs;
		public int longestStreak;
		public long[] buckets;		// per day (month view) or per month (year view), total ms
		public final List<Reading> finished = new ArrayList<>();
		public int goal;			// yearly goal (0: off) - year view
		public int booksThisYear;
		public long totalMs() { return readMs + listenMs; }
	}

	public static synchronized ReadingStats get(Context c) {
		if (sInstance == null)
			sInstance = new ReadingStats(c.getApplicationContext());
		return sInstance;
	}

	private final Helper mHelper;
	private final ExecutorService mExec = Executors.newSingleThreadExecutor();
	private final Handler mGui = new Handler(Looper.getMainLooper());
	private FinishedListener mFinishedListener;
	private StateListener mStateListener;

	// tracking state (GUI thread)
	private String mPath;
	private String mTitle;
	private String mAuthors;
	private int mPercent;
	private long mLastActivity;		// elapsedRealtime, 0: none
	private long mPendingRead;
	private long mListenStart;		// elapsedRealtime, 0: not listening
	private long mPendingListen;
	private long mLastFlush;
	private volatile long mNoAutoFinishId = -1;	// an automatic finish undone: not again for this reading

	private ReadingStats(Context c) {
		mHelper = new Helper(c);
	}

	public void setFinishedListener(FinishedListener l) {
		mFinishedListener = l;
	}

	/** Rovka Reader: the library's "Finished" shelf follows the statistics. */
	public void setStateListener(StateListener l) {
		mStateListener = l;
	}

	private void notifyState(String path, boolean finished) {
		if (path == null)
			return;
		mGui.post(() -> {
			if (mStateListener != null)
				mStateListener.onFinishedChanged(path, finished);
		});
	}

	/** Paths of the books whose last reading is finished (GUI thread callback). */
	public void finishedPaths(Callback<List<String>> cb) {
		mExec.execute(() -> {
			java.util.LinkedHashMap<String, Boolean> last = new java.util.LinkedHashMap<>();
			try (Cursor c = mHelper.getReadableDatabase().rawQuery("SELECT path, finished FROM readings ORDER BY id", null)) {
				while (c.moveToNext()) {
					if (!c.isNull(0))
						last.put(c.getString(0), !c.isNull(1));
				}
			} catch (Exception e) {
				log.e("stats finished paths", e);
			}
			final List<String> res = new ArrayList<>();
			for (java.util.Map.Entry<String, Boolean> e : last.entrySet())
				if (e.getValue())
					res.add(e.getKey());
			mGui.post(() -> cb.onResult(res));
		});
	}

	// ===================== tracking (call on the GUI thread) =====================

	/** A book was opened in the reader. */
	public void onBookOpened(FileInfo fi, int percent) {
		if (fi == null)
			return;
		String path = fi.getPathName();
		if (path == null)
			return;
		if (!path.equals(mPath))
			flush();
		mPath = path;
		mTitle = !Utils.empty(fi.title) ? fi.title : fi.getFileNameToDisplay();
		mAuthors = fi.authors;
		if (percent >= 0)
			mPercent = percent;
		mLastActivity = SystemClock.elapsedRealtime();
	}

	/** The position changed (page turn, scroll, link, read aloud moving on). */
	public void onPosition(FileInfo fi, int percent) {
		if (fi == null || fi.getPathName() == null)
			return;
		if (!fi.getPathName().equals(mPath))
			onBookOpened(fi, percent);
		long now = SystemClock.elapsedRealtime();
		if (mListenStart == 0 && mLastActivity > 0) {
			long gap = now - mLastActivity;
			if (gap > 0 && gap <= IDLE_LIMIT)
				mPendingRead += gap;
		}
		mLastActivity = now;
		mPercent = percent;
		if (percent >= FINISH_PERCENT) {
			flush();
			checkAutoFinish();
		} else if (now - mLastFlush >= FLUSH_EVERY) {
			flush();
		}
	}

	/** Read aloud started (true) or paused / stopped (false). */
	public void setListening(boolean listening) {
		long now = SystemClock.elapsedRealtime();
		if (listening) {
			if (mListenStart == 0)
				mListenStart = now;
		} else if (mListenStart != 0) {
			mPendingListen += now - mListenStart;
			mListenStart = 0;
			mLastActivity = now;
			flush();
		}
	}

	/** The reader is left (pause, other book, closing): the counted time is saved. */
	public void onPause() {
		long now = SystemClock.elapsedRealtime();
		if (mListenStart == 0 && mLastActivity > 0) {
			long gap = now - mLastActivity;
			if (gap > 0 && gap <= IDLE_LIMIT)
				mPendingRead += Math.min(gap, 60 * 1000L);	// the last page, at most a minute
			mLastActivity = 0;
		}
		flush();
	}

	public void onResume() {
		if (mPath != null)
			mLastActivity = SystemClock.elapsedRealtime();
	}

	/** Saves the counted time (listening goes on counting). */
	public void flush() {
		long now = SystemClock.elapsedRealtime();
		if (mListenStart != 0) {
			mPendingListen += now - mListenStart;
			mListenStart = now;
		}
		mLastFlush = now;
		final long read = mPendingRead, listen = mPendingListen;
		mPendingRead = 0;
		mPendingListen = 0;
		if (mPath == null || (read <= 0 && listen <= 0))
			return;
		final String path = mPath, title = mTitle, authors = mAuthors;
		final int percent = mPercent;
		final long wall = System.currentTimeMillis();
		mExec.execute(() -> {
			try {
				SQLiteDatabase db = mHelper.getWritableDatabase();
				long id = currentReadingId(db, path, title, authors, percent, wall);
				db.execSQL("UPDATE readings SET read_ms = read_ms + ?, listen_ms = listen_ms + ?, title = ?, authors = ? WHERE id = ?",
						new Object[] { read, listen, title, authors, id });
				int day = dayKey(wall);
				db.execSQL("INSERT OR IGNORE INTO days(day, read_ms, listen_ms) VALUES(?, 0, 0)", new Object[] { day });
				db.execSQL("UPDATE days SET read_ms = read_ms + ?, listen_ms = listen_ms + ? WHERE day = ?",
						new Object[] { read, listen, day });
			} catch (Exception e) {
				log.e("stats flush", e);
			}
		});
	}

	private void checkAutoFinish() {
		final String path = mPath, title = mTitle, authors = mAuthors;
		final int percent = mPercent;
		final long wall = System.currentTimeMillis();
		mExec.execute(() -> {
			try {
				SQLiteDatabase db = mHelper.getWritableDatabase();
				long id = currentReadingId(db, path, title, authors, percent, wall);
				Reading r = loadReading(db, id);
				if (r != null && r.finished == 0 && r.id != mNoAutoFinishId) {
					db.execSQL("UPDATE readings SET finished = ? WHERE id = ?", new Object[] { wall, id });
					notifyState(path, true);
					mGui.post(() -> {
						if (mFinishedListener != null)
							mFinishedListener.onFinished(title, id);
					});
				}
			} catch (Exception e) {
				log.e("stats auto finish", e);
			}
		});
	}

	/**
	 * The reading the time belongs to: the open one of the book; a new one when the last reading
	 * is finished and the book is read again from before 90%; the finished one while still at its end.
	 */
	private long currentReadingId(SQLiteDatabase db, String path, String title, String authors, int percent, long wall) {
		try (Cursor c = db.rawQuery("SELECT id, finished FROM readings WHERE path = ? ORDER BY id DESC LIMIT 1", new String[] { path })) {
			if (c.moveToFirst()) {
				long id = c.getLong(0);
				boolean finished = !c.isNull(1);
				if (!finished || percent >= RESTART_PERCENT)
					return id;
			}
		}
		ContentValues v = new ContentValues();
		v.put("path", path);
		v.put("title", title);
		v.put("authors", authors);
		v.put("started", wall);
		v.put("read_ms", 0L);
		v.put("listen_ms", 0L);
		v.put("manual", 0);
		return db.insert("readings", null, v);
	}

	// ===================== marking by hand =====================

	/** Marks the book read now (finishes the open reading, or adds one). */
	public void markFinished(FileInfo fi, Runnable done) {
		if (fi == null || fi.getPathName() == null)
			return;
		flush();
		final String path = fi.getPathName();
		final String title = !Utils.empty(fi.title) ? fi.title : fi.getFileNameToDisplay();
		final String authors = fi.authors;
		final long wall = System.currentTimeMillis();
		mExec.execute(() -> {
			try {
				SQLiteDatabase db = mHelper.getWritableDatabase();
				Long open = null;
				try (Cursor c = db.rawQuery("SELECT id FROM readings WHERE path = ? AND finished IS NULL ORDER BY id DESC LIMIT 1", new String[] { path })) {
					if (c.moveToFirst())
						open = c.getLong(0);
				}
				if (open != null) {
					db.execSQL("UPDATE readings SET finished = ? WHERE id = ?", new Object[] { wall, open });
				} else {
					insertManual(db, path, title, authors, wall);
				}
				notifyState(path, true);
			} catch (Exception e) {
				log.e("stats mark finished", e);
			}
			if (done != null)
				mGui.post(done);
		});
	}

	/** Rovka Reader: the book was set finished / not finished on its details: the statistics follow (if they differ). */
	public void setFinished(final FileInfo fi, final boolean finished) {
		if (fi == null || fi.getPathName() == null)
			return;
		final String path = fi.getPathName();
		mExec.execute(() -> {
			boolean last = false;
			try (Cursor c = mHelper.getReadableDatabase().rawQuery("SELECT finished FROM readings WHERE path = ? ORDER BY id DESC LIMIT 1", new String[] { path })) {
				if (c.moveToFirst())
					last = !c.isNull(0);
			} catch (Exception e) {
				log.e("stats set finished", e);
			}
			if (last == finished)
				return;
			mGui.post(() -> {
				if (finished)
					markFinished(fi, null);
				else
					unmarkFinished(path, null);
			});
		});
	}

	/** Undoes the last finish of the book: a hand-added reading without time goes, others are open again. */
	public void unmarkFinished(String path, Runnable done) {
		mExec.execute(() -> {
			try {
				SQLiteDatabase db = mHelper.getWritableDatabase();
				try (Cursor c = db.rawQuery("SELECT id, manual, read_ms + listen_ms FROM readings WHERE path = ? AND finished IS NOT NULL ORDER BY finished DESC LIMIT 1", new String[] { path })) {
					if (c.moveToFirst()) {
						long id = c.getLong(0);
						if (c.getInt(1) != 0 && c.getLong(2) == 0)
							db.delete("readings", "id = ?", new String[] { String.valueOf(id) });
						else
							db.execSQL("UPDATE readings SET finished = NULL WHERE id = ?", new Object[] { id });
					}
				}
				notifyState(path, false);
			} catch (Exception e) {
				log.e("stats unmark", e);
			}
			if (done != null)
				mGui.post(done);
		});
	}

	/** Undo of an automatic finish. */
	public void undoFinish(long readingId) {
		mNoAutoFinishId = readingId;
		mExec.execute(() -> {
			try {
				SQLiteDatabase db = mHelper.getWritableDatabase();
				String path = null;
				try (Cursor c = db.rawQuery("SELECT path FROM readings WHERE id = ?", new String[] { String.valueOf(readingId) })) {
					if (c.moveToFirst())
						path = c.getString(0);
				}
				db.execSQL("UPDATE readings SET finished = NULL WHERE id = ?", new Object[] { readingId });
				notifyState(path, false);
			} catch (Exception e) {
				log.e("stats undo", e);
			}
		});
	}

	/** A reading from before the statistics (no time), finished on the given day. */
	public void addPastReading(FileInfo fi, long finishedAt, Runnable done) {
		if (fi == null || fi.getPathName() == null)
			return;
		final String path = fi.getPathName();
		final String title = !Utils.empty(fi.title) ? fi.title : fi.getFileNameToDisplay();
		final String authors = fi.authors;
		mExec.execute(() -> {
			try {
				insertManual(mHelper.getWritableDatabase(), path, title, authors, finishedAt);
				notifyState(path, true);
			} catch (Exception e) {
				log.e("stats add past", e);
			}
			if (done != null)
				mGui.post(done);
		});
	}

	private static void insertManual(SQLiteDatabase db, String path, String title, String authors, long when) {
		ContentValues v = new ContentValues();
		v.put("path", path);
		v.put("title", title);
		v.put("authors", authors);
		v.put("started", when);
		v.put("finished", when);
		v.put("read_ms", 0L);
		v.put("listen_ms", 0L);
		v.put("manual", 1);
		db.insert("readings", null, v);
	}

	// ===================== queries =====================

	/** All readings of a book, oldest first, numbered. */
	public void bookHistory(String path, Callback<List<Reading>> cb) {
		mExec.execute(() -> {
			List<Reading> list = new ArrayList<>();
			try (Cursor c = mHelper.getReadableDatabase().rawQuery(
					"SELECT id, path, title, authors, started, finished, read_ms, listen_ms, manual FROM readings WHERE path = ? ORDER BY COALESCE(finished, 9e18), started",
					new String[] { path })) {
				int n = 0;
				while (c.moveToNext()) {
					Reading r = readRow(c);
					r.number = ++n;
					list.add(r);
				}
			} catch (Exception e) {
				log.e("stats history", e);
			}
			mGui.post(() -> cb.onResult(list));
		});
	}

	/** Month view (month 0..11) or year view (month < 0). */
	public void summary(int year, int month, int goal, Callback<Summary> cb) {
		mExec.execute(() -> {
			Summary s = new Summary();
			s.goal = goal;
			try {
				SQLiteDatabase db = mHelper.getReadableDatabase();
				Calendar from = Calendar.getInstance();
				from.clear();
				from.set(year, Math.max(0, month), 1);
				Calendar to = (Calendar) from.clone();
				if (month < 0) to.add(Calendar.YEAR, 1); else to.add(Calendar.MONTH, 1);
				long fromMs = from.getTimeInMillis(), toMs = to.getTimeInMillis();
				int fromDay = dayKey(fromMs), toDay = dayKey(toMs - 1);

				int days = from.getActualMaximum(Calendar.DAY_OF_MONTH);
				s.buckets = new long[month < 0 ? 12 : days];
				int streak = 0, best = 0, prevDay = -1;
				try (Cursor c = db.rawQuery("SELECT day, read_ms, listen_ms FROM days WHERE day >= ? AND day <= ? ORDER BY day",
						new String[] { String.valueOf(fromDay), String.valueOf(toDay) })) {
					while (c.moveToNext()) {
						int day = c.getInt(0);
						long r = c.getLong(1), l = c.getLong(2);
						s.readMs += r;
						s.listenMs += l;
						int idx = month < 0 ? (day / 100) % 100 - 1 : day % 100 - 1;
						if (idx >= 0 && idx < s.buckets.length)
							s.buckets[idx] += r + l;
						if (r + l >= 60 * 1000L) {
							streak = (prevDay >= 0 && isNextDay(prevDay, day)) ? streak + 1 : 1;
							prevDay = day;
							best = Math.max(best, streak);
						}
					}
				}
				s.longestStreak = best;

				try (Cursor c = db.rawQuery(
						"SELECT id, path, title, authors, started, finished, read_ms, listen_ms, manual FROM readings WHERE finished >= ? AND finished < ? ORDER BY finished DESC",
						new String[] { String.valueOf(fromMs), String.valueOf(toMs) })) {
					while (c.moveToNext()) {
						Reading r = readRow(c);
						try (Cursor n = db.rawQuery("SELECT COUNT(*) FROM readings WHERE path = ? AND finished IS NOT NULL AND finished <= ?",
								new String[] { r.path, String.valueOf(r.finished) })) {
							r.number = n.moveToFirst() ? n.getInt(0) : 1;
						}
						s.finished.add(r);
					}
				}
				s.books = s.finished.size();

				Calendar y = Calendar.getInstance();
				y.clear();
				y.set(year, 0, 1);
				long ys = y.getTimeInMillis();
				y.add(Calendar.YEAR, 1);
				try (Cursor c = db.rawQuery("SELECT COUNT(*) FROM readings WHERE finished >= ? AND finished < ?",
						new String[] { String.valueOf(ys), String.valueOf(y.getTimeInMillis()) })) {
					s.booksThisYear = c.moveToFirst() ? c.getInt(0) : 0;
				}
			} catch (Exception e) {
				log.e("stats summary", e);
			}
			mGui.post(() -> cb.onResult(s));
		});
	}

	/** For the home card: this month (books, time) and the last six months' time, oldest first. */
	public void homeCard(Callback<long[]> cb) {
		mExec.execute(() -> {
			long[] out = new long[2 + 6];	// books, ms, 6 months
			try {
				SQLiteDatabase db = mHelper.getReadableDatabase();
				Calendar m = Calendar.getInstance();
				m.set(Calendar.DAY_OF_MONTH, 1);
				m.set(Calendar.HOUR_OF_DAY, 0);
				m.set(Calendar.MINUTE, 0);
				m.set(Calendar.SECOND, 0);
				m.set(Calendar.MILLISECOND, 0);
				long monthStart = m.getTimeInMillis();
				try (Cursor c = db.rawQuery("SELECT COUNT(*) FROM readings WHERE finished >= ?", new String[] { String.valueOf(monthStart) })) {
					out[0] = c.moveToFirst() ? c.getInt(0) : 0;
				}
				for (int i = 5; i >= 0; i--) {
					Calendar a = (Calendar) m.clone();
					a.add(Calendar.MONTH, -i);
					Calendar b = (Calendar) a.clone();
					b.add(Calendar.MONTH, 1);
					try (Cursor c = db.rawQuery("SELECT COALESCE(SUM(read_ms + listen_ms), 0) FROM days WHERE day >= ? AND day <= ?",
							new String[] { String.valueOf(dayKey(a.getTimeInMillis())), String.valueOf(dayKey(b.getTimeInMillis() - 1)) })) {
						out[2 + 5 - i] = c.moveToFirst() ? c.getLong(0) : 0;
					}
				}
				out[1] = out[7];
			} catch (Exception e) {
				log.e("stats home", e);
			}
			mGui.post(() -> cb.onResult(out));
		});
	}

	/** Number of finished readings this year (for the yearly goal). */
	public void booksThisYear(Callback<Integer> cb) {
		summary(Calendar.getInstance().get(Calendar.YEAR), -1, 0, s -> cb.onResult(s.booksThisYear));
	}

	/** All readings as CSV (for keeping them when changing phones). */
	public void exportCsv(Callback<String> cb) {
		mExec.execute(() -> {
			StringBuilder sb = new StringBuilder("title;authors;started;finished;read_minutes;listen_minutes;manual;path\n");
			try (Cursor c = mHelper.getReadableDatabase().rawQuery(
					"SELECT id, path, title, authors, started, finished, read_ms, listen_ms, manual FROM readings ORDER BY started", null)) {
				java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.ROOT);
				while (c.moveToNext()) {
					Reading r = readRow(c);
					sb.append(csv(r.title)).append(';').append(csv(r.authors)).append(';')
							.append(f.format(new java.util.Date(r.started))).append(';')
							.append(r.finished > 0 ? f.format(new java.util.Date(r.finished)) : "").append(';')
							.append(r.readMs / 60000).append(';').append(r.listenMs / 60000).append(';')
							.append(r.manual ? 1 : 0).append(';').append(csv(r.path)).append('\n');
				}
			} catch (Exception e) {
				log.e("stats export", e);
			}
			String out = sb.toString();
			mGui.post(() -> cb.onResult(out));
		});
	}

	// ===================== backup / restore =====================

	/** All readings, per-day totals as JSON (for the backup file). Comes back on the GUI thread. */
	public void exportJson(Callback<org.json.JSONObject> cb) {
		flush();
		mExec.execute(() -> {
			org.json.JSONObject out = new org.json.JSONObject();
			try {
				SQLiteDatabase db = mHelper.getReadableDatabase();
				org.json.JSONArray readings = new org.json.JSONArray();
				try (Cursor c = db.rawQuery(
						"SELECT id, path, title, authors, started, finished, read_ms, listen_ms, manual FROM readings ORDER BY started", null)) {
					while (c.moveToNext()) {
						Reading r = readRow(c);
						org.json.JSONObject o = new org.json.JSONObject();
						o.put("path", r.path);
						o.put("title", r.title);
						o.put("authors", r.authors);
						o.put("started", r.started);
						o.put("finished", r.finished);
						o.put("readMs", r.readMs);
						o.put("listenMs", r.listenMs);
						o.put("manual", r.manual);
						readings.put(o);
					}
				}
				org.json.JSONArray days = new org.json.JSONArray();
				try (Cursor c = db.rawQuery("SELECT day, read_ms, listen_ms FROM days ORDER BY day", null)) {
					while (c.moveToNext()) {
						org.json.JSONObject o = new org.json.JSONObject();
						o.put("day", c.getInt(0));
						o.put("readMs", c.getLong(1));
						o.put("listenMs", c.getLong(2));
						days.put(o);
					}
				}
				out.put("readings", readings);
				out.put("days", days);
			} catch (Exception e) {
				log.e("stats export json", e);
			}
			mGui.post(() -> cb.onResult(out));
		});
	}

	/**
	 * Adds the readings of a backup that are not here yet (same start time and same book = already here).
	 * Per-day totals: the larger of the two, so restoring the same backup twice counts nothing twice.
	 * pathMap: backup path -> path of the same book on this device. Comes back with the number of readings added.
	 */
	public void importJson(org.json.JSONObject in, java.util.Map<String, String> pathMap, Callback<Integer> cb) {
		flush();
		mExec.execute(() -> {
			int added = 0;
			SQLiteDatabase db = null;
			try {
				db = mHelper.getWritableDatabase();
				db.beginTransaction();
				org.json.JSONArray readings = in.optJSONArray("readings");
				if (readings != null) {
					for (int i = 0; i < readings.length(); i++) {
						org.json.JSONObject o = readings.getJSONObject(i);
						String path = o.optString("path", "");
						String mapped = pathMap != null ? pathMap.get(path) : null;
						if (mapped != null)
							path = mapped;
						String title = o.optString("title", null);
						long started = o.optLong("started", 0);
						if (started <= 0)
							continue;
						boolean exists;
						try (Cursor c = title != null
								? db.rawQuery("SELECT id FROM readings WHERE started = ? AND (path = ? OR title = ?)",
										new String[] { String.valueOf(started), path, title })
								: db.rawQuery("SELECT id FROM readings WHERE started = ? AND path = ?",
										new String[] { String.valueOf(started), path })) {
							exists = c.moveToFirst();
						}
						if (exists)
							continue;
						ContentValues v = new ContentValues();
						v.put("path", path);
						v.put("title", title);
						v.put("authors", o.optString("authors", null));
						v.put("started", started);
						long finished = o.optLong("finished", 0);
						if (finished > 0)
							v.put("finished", finished);
						else
							v.putNull("finished");
						v.put("read_ms", o.optLong("readMs", 0));
						v.put("listen_ms", o.optLong("listenMs", 0));
						v.put("manual", o.optBoolean("manual", false) ? 1 : 0);
						db.insert("readings", null, v);
						added++;
					}
				}
				org.json.JSONArray days = in.optJSONArray("days");
				if (days != null) {
					for (int i = 0; i < days.length(); i++) {
						org.json.JSONObject o = days.getJSONObject(i);
						int day = o.optInt("day", 0);
						if (day <= 0)
							continue;
						long read = o.optLong("readMs", 0), listen = o.optLong("listenMs", 0);
						db.execSQL("INSERT OR IGNORE INTO days(day, read_ms, listen_ms) VALUES(?, 0, 0)", new Object[] { day });
						db.execSQL("UPDATE days SET read_ms = MAX(read_ms, ?), listen_ms = MAX(listen_ms, ?) WHERE day = ?",
								new Object[] { read, listen, day });
					}
				}
				db.setTransactionSuccessful();
			} catch (Exception e) {
				log.e("stats import json", e);
			} finally {
				if (db != null && db.inTransaction())
					db.endTransaction();
			}
			final int n = added;
			mGui.post(() -> cb.onResult(n));
		});
	}

	/** A restored book was found later under another path: its readings follow it. */
	public void remapPath(String oldPath, String newPath) {
		if (oldPath == null || newPath == null || oldPath.equals(newPath))
			return;
		mExec.execute(() -> {
			try {
				mHelper.getWritableDatabase().execSQL("UPDATE readings SET path = ? WHERE path = ?", new Object[] { newPath, oldPath });
			} catch (Exception e) {
				log.e("stats remap", e);
			}
		});
	}

	// ===================== helpers =====================

	private static String csv(String s) {
		if (s == null)
			return "";
		return "\"" + s.replace("\"", "\"\"") + "\"";
	}

	private static Reading readRow(Cursor c) {
		Reading r = new Reading();
		r.id = c.getLong(0);
		r.path = c.getString(1);
		r.title = c.getString(2);
		r.authors = c.getString(3);
		r.started = c.getLong(4);
		r.finished = c.isNull(5) ? 0 : c.getLong(5);
		r.readMs = c.getLong(6);
		r.listenMs = c.getLong(7);
		r.manual = c.getInt(8) != 0;
		return r;
	}

	private static Reading loadReading(SQLiteDatabase db, long id) {
		try (Cursor c = db.rawQuery("SELECT id, path, title, authors, started, finished, read_ms, listen_ms, manual FROM readings WHERE id = ?",
				new String[] { String.valueOf(id) })) {
			return c.moveToFirst() ? readRow(c) : null;
		}
	}

	/** yyyymmdd of a time, in local time. */
	static int dayKey(long ms) {
		Calendar c = Calendar.getInstance();
		c.setTimeInMillis(ms);
		return c.get(Calendar.YEAR) * 10000 + (c.get(Calendar.MONTH) + 1) * 100 + c.get(Calendar.DAY_OF_MONTH);
	}

	private static boolean isNextDay(int a, int b) {
		Calendar c = Calendar.getInstance();
		c.clear();
		c.set(a / 10000, (a / 100) % 100 - 1, a % 100);
		c.add(Calendar.DAY_OF_MONTH, 1);
		return dayKey(c.getTimeInMillis()) == b;
	}

	/** "6 ó 40 p" / "6 h 40 m" */
	public static String formatDuration(Context c, long ms) {
		long min = ms / 60000;
		long h = min / 60, m = min % 60;
		if (h == 0)
			return c.getString(org.coolreader.R.string.stats_minutes, m);
		return c.getString(org.coolreader.R.string.stats_hours_minutes, h, m);
	}

	private static class Helper extends SQLiteOpenHelper {
		Helper(Context c) {
			super(c, "rovka_stats.db", null, 1);
		}

		@Override
		public void onCreate(SQLiteDatabase db) {
			db.execSQL("CREATE TABLE readings (id INTEGER PRIMARY KEY AUTOINCREMENT, path TEXT NOT NULL, title TEXT, authors TEXT, "
					+ "started INTEGER NOT NULL, finished INTEGER, read_ms INTEGER NOT NULL DEFAULT 0, listen_ms INTEGER NOT NULL DEFAULT 0, "
					+ "manual INTEGER NOT NULL DEFAULT 0)");
			db.execSQL("CREATE INDEX readings_path ON readings(path)");
			db.execSQL("CREATE INDEX readings_finished ON readings(finished)");
			db.execSQL("CREATE TABLE days (day INTEGER PRIMARY KEY, read_ms INTEGER NOT NULL DEFAULT 0, listen_ms INTEGER NOT NULL DEFAULT 0)");
		}

		@Override
		public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
		}
	}
}
