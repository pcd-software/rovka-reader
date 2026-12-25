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

import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;

import org.coolreader.CoolReader;
import org.coolreader.db.CRDBService;
import org.coolreader.db.MainDB;
import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Rovka Reader: backup and restore in one .rovka file (a ZIP of JSON files).
 *
 * What goes in: reading statistics, positions / bookmarks / highlights per book, online catalogs
 * (no user name, no password), reading settings, favorite folders, the supporter badge. Not the books.
 *
 * Restoring only adds what is missing: nothing here is deleted, a catalog that is already here keeps its
 * name and login, a reading or a bookmark already here is not added twice. Books are found by path,
 * else by file name and size, else by CRC and size. A book that is not on this device waits: when it is
 * opened later (downloaded again, copied over), its position and highlights are put on it then.
 */
public class BackupManager {

	public static final int G_STATS = 1;
	public static final int G_BOOKS = 2;
	public static final int G_CATALOGS = 4;
	public static final int G_SETTINGS = 8;
	public static final int G_FAVORITES = 16;
	public static final int G_SUPPORTER = 32;
	public static final int G_ALL = 63;

	private static final int FORMAT = 1;
	private static final String PENDING_FILE = "rovka_pending_restore.json";
	private static final String PREFS = "rovka_backup";

	private static final Logger log = L.create("backup");
	private static final ExecutorService sIo = Executors.newSingleThreadExecutor();
	private static final Handler sGui = new Handler(Looper.getMainLooper());

	public interface Callback<T> {
		void onResult(T result);
	}

	/** What a backup holds: gathered on this device, or read from a file. */
	public static class Data {
		public long createdAt;
		public String appVersion;
		public String device;
		public int groups;				// groups present
		public JSONObject stats;		// readings, days, goal
		public JSONArray books;
		public JSONArray catalogs;
		public JSONObject settings;
		public JSONArray favorites;
		public boolean supporter;

		// counts shown on the screens
		public int readingCount, dayCount, goal;
		public int bookCount, bookmarkCount, highlightCount;
		public int catalogCount, favoriteCount, settingCount;
		// restore preview: how much of it fits this device
		public int booksHere, catalogsNew, favoritesMissing;
		public String fileName;
	}

	public static class Result {
		public int readingsAdded;
		public int booksRestored;
		public int catalogsAdded;
		public int favoritesAdded;
		public boolean settingsRestored;
		public final List<JSONObject> pending = new ArrayList<>();
		public final List<FileInfo> needLogin = new ArrayList<>();
	}

	// ===================== last backup (shown on the screen) =====================

	public static long lastBackupTime(Context c) {
		return prefs(c).getLong("time", 0);
	}

	public static String lastBackupName(Context c) {
		return prefs(c).getString("name", null);
	}

	public static long lastBackupSize(Context c) {
		return prefs(c).getLong("size", 0);
	}

	private static SharedPreferences prefs(Context c) {
		return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
	}

	// ===================== gathering =====================

	/** Gathers everything that can go into a backup. Comes back on the GUI thread. */
	public static void collect(CoolReader a, Callback<Data> cb) {
		final Data d = new Data();
		d.createdAt = System.currentTimeMillis();
		d.appVersion = a.getVersion();
		d.device = deviceName();
		Properties props = a.settings();
		d.goal = props.getInt(Settings.PROP_APP_STATS_YEAR_GOAL, 0);
		d.supporter = props.getBool(Settings.PROP_APP_SUPPORTER, false);
		d.settings = settingsToJson(props);
		d.settingCount = d.settings.length();
		ReadingStats.get(a).exportJson(stats -> {
			try {
				stats.put("goal", d.goal);
			} catch (Exception ignored) {
			}
			d.stats = stats;
			JSONArray r = stats.optJSONArray("readings");
			JSONArray days = stats.optJSONArray("days");
			d.readingCount = r != null ? r.length() : 0;
			d.dayCount = days != null ? days.length() : 0;
			final ArrayList<BookInfo> books = new ArrayList<>();
			final ArrayList<FileInfo> catalogs = new ArrayList<>();
			final ArrayList<FileInfo> favorites = new ArrayList<>();
			a.getDB().runWithMainDB(db -> {
				books.addAll(db.loadBooksForBackup());
				db.loadOPDSCatalogs(catalogs);
				favorites.addAll(db.loadFavoriteFolders());
			}, () -> {
				d.books = new JSONArray();
				for (BookInfo b : books) {
					JSONObject o = bookToJson(b, d);
					if (o != null)
						d.books.put(o);
				}
				d.bookCount = d.books.length();
				d.catalogs = new JSONArray();
				for (FileInfo c : catalogs) {
					try {
						JSONObject o = new JSONObject();
						o.put("name", c.filename);
						o.put("url", catalogUrl(c));
						o.put("login", !Utils.empty(c.username));
						d.catalogs.put(o);
					} catch (Exception ignored) {
					}
				}
				d.catalogCount = d.catalogs.length();
				d.favorites = new JSONArray();
				for (FileInfo f : favorites) {
					try {
						JSONObject o = new JSONObject();
						o.put("path", f.pathname);
						o.put("position", f.seriesNumber);
						d.favorites.put(o);
					} catch (Exception ignored) {
					}
				}
				d.favoriteCount = d.favorites.length();
				d.groups = G_STATS | G_BOOKS | G_CATALOGS | G_SETTINGS | G_FAVORITES | (d.supporter ? G_SUPPORTER : 0);
				cb.onResult(d);
			});
		});
	}

	private static JSONObject bookToJson(BookInfo b, Data counts) {
		FileInfo fi = b.getFileInfo();
		if (fi == null || fi.getPathName() == null)
			return null;
		try {
			JSONObject o = new JSONObject();
			o.put("path", fi.getPathName());
			o.put("filename", fi.filename);
			o.put("size", fi.size);
			o.put("crc32", fi.crc32);
			o.put("title", fi.title);
			o.put("authors", fi.authors);
			o.put("lastAccess", fi.lastAccessTime);
			o.put("flags", fi.flags);
			JSONArray bms = new JSONArray();
			for (Bookmark bm : b.getAllBookmarks()) {
				if (bm == null || bm.getStartPos() == null)
					continue;
				JSONObject j = new JSONObject();
				j.put("type", bm.getType());
				j.put("percent", bm.getPercent());
				j.put("shortcut", bm.getShortcut());
				j.put("time", bm.getTimeStamp());
				j.put("start", bm.getStartPos());
				j.put("end", bm.getEndPos());
				j.put("title", bm.getTitleText());
				j.put("pos", bm.getPosText());
				j.put("comment", bm.getCommentText());
				j.put("elapsed", bm.getTimeElapsed());
				bms.put(j);
				if (bm.getType() == Bookmark.TYPE_POSITION)
					counts.bookmarkCount++;
				else if (bm.getType() == Bookmark.TYPE_COMMENT || bm.getType() == Bookmark.TYPE_CORRECTION)
					counts.highlightCount++;
			}
			o.put("bookmarks", bms);
			return o;
		} catch (Exception e) {
			return null;
		}
	}

	/** Reading settings only: no logs, caches, paths, developer switches or things kept elsewhere in the backup. */
	private static JSONObject settingsToJson(Properties props) {
		JSONObject o = new JSONObject();
		for (String key : props.stringPropertyNames()) {
			String v = props.getProperty(key);
			if (v == null || !keepSetting(key, v))
				continue;
			try {
				o.put(key, v);
			} catch (Exception ignored) {
			}
		}
		return o;
	}

	private static boolean keepSetting(String key, String value) {
		if (value.startsWith("/") || value.contains("://"))
			return false;	// a path or an address of this device
		String[] skip = { "crengine.log.", "crengine.cache.", "crengine.profile.number", "crengine.hyphenation.directory",
				"app.developer.", "app.support.", "app.stats.", "app.screen.backlight", "app.init." };
		for (String s : skip) {
			if (key.startsWith(s))
				return false;
		}
		return true;
	}

	// ===================== writing =====================

	/** Writes the chosen groups to the file the user picked. Comes back with the file size (-1: failed). */
	public static void write(Context c, Uri uri, Data d, int groups, Callback<Long> cb) {
		final Context app = c.getApplicationContext();
		sIo.execute(() -> {
			long size = -1;
			try (OutputStream raw = openForWrite(app, uri)) {
				if (raw == null)
					throw new IOException("no output stream");
				CountingStream counter = new CountingStream(raw);
				try (ZipOutputStream zip = new ZipOutputStream(counter)) {
					JSONObject manifest = new JSONObject();
					manifest.put("app", "Rovka Reader");
					manifest.put("format", FORMAT);
					manifest.put("version", d.appVersion);
					manifest.put("created", d.createdAt);
					manifest.put("device", d.device);
					int present = 0;
					if ((groups & G_STATS) != 0 && d.stats != null) {
						put(zip, "stats.json", d.stats.toString());
						present |= G_STATS;
					}
					if ((groups & G_BOOKS) != 0 && d.books != null) {
						put(zip, "books.json", d.books.toString());
						present |= G_BOOKS;
					}
					if ((groups & G_CATALOGS) != 0 && d.catalogs != null) {
						put(zip, "catalogs.json", d.catalogs.toString());
						present |= G_CATALOGS;
					}
					if ((groups & G_SETTINGS) != 0 && d.settings != null) {
						put(zip, "settings.json", d.settings.toString());
						present |= G_SETTINGS;
					}
					if ((groups & G_FAVORITES) != 0 && d.favorites != null) {
						put(zip, "favorites.json", d.favorites.toString());
						present |= G_FAVORITES;
					}
					if ((groups & G_SUPPORTER) != 0 && d.supporter) {
						manifest.put("supporter", true);
						present |= G_SUPPORTER;
					}
					manifest.put("groups", present);
					put(zip, "manifest.json", manifest.toString());
				}
				size = counter.count;
				prefs(app).edit()
						.putLong("time", d.createdAt)
						.putString("name", displayName(app, uri))
						.putLong("size", size)
						.apply();
			} catch (Exception e) {
				log.e("backup write failed", e);
				size = -1;
			}
			final long result = size;
			sGui.post(() -> cb.onResult(result));
		});
	}

	private static OutputStream openForWrite(Context c, Uri uri) throws IOException {
		try {
			return c.getContentResolver().openOutputStream(uri, "wt");	// truncate an old file of the same name
		} catch (Exception e) {
			return c.getContentResolver().openOutputStream(uri);		// some providers know only "w"
		}
	}

	private static void put(ZipOutputStream zip, String name, String text) throws IOException {
		zip.putNextEntry(new ZipEntry(name));
		zip.write(text.getBytes(StandardCharsets.UTF_8));
		zip.closeEntry();
	}

	private static class CountingStream extends FilterOutputStream {
		long count;

		CountingStream(OutputStream out) {
			super(out);
		}

		@Override
		public void write(int b) throws IOException {
			out.write(b);
			count++;
		}

		@Override
		public void write(byte[] b, int off, int len) throws IOException {
			out.write(b, off, len);
			count += len;
		}
	}

	// ===================== reading =====================

	/** Reads a backup file and checks how much of it fits this device. Null: not a Rovka backup. */
	public static void read(CoolReader a, Uri uri, Callback<Data> cb) {
		final Context app = a.getApplicationContext();
		sIo.execute(() -> {
			Data d = null;
			try {
				d = parse(app, uri);
			} catch (Exception e) {
				log.e("backup read failed", e);
			}
			final Data data = d;
			sGui.post(() -> {
				if (data == null) {
					cb.onResult(null);
					return;
				}
				preview(a, data, cb);
			});
		});
	}

	private static Data parse(Context c, Uri uri) throws Exception {
		Map<String, String> files = new HashMap<>();
		try (InputStream in = c.getContentResolver().openInputStream(uri);
			 ZipInputStream zip = new ZipInputStream(in)) {
			ZipEntry e;
			while ((e = zip.getNextEntry()) != null) {
				if (e.isDirectory())
					continue;
				ByteArrayOutputStream buf = new ByteArrayOutputStream();
				byte[] b = new byte[16384];
				int n;
				while ((n = zip.read(b)) > 0) {
					buf.write(b, 0, n);
					if (buf.size() > 64 * 1024 * 1024)
						throw new IOException("entry too big");
				}
				files.put(e.getName(), buf.toString("UTF-8"));
			}
		}
		String m = files.get("manifest.json");
		if (m == null)
			return null;
		JSONObject manifest = new JSONObject(m);
		if (!"Rovka Reader".equals(manifest.optString("app")) || manifest.optInt("format", 0) > FORMAT)
			return null;
		Data d = new Data();
		d.fileName = displayName(c, uri);
		d.createdAt = manifest.optLong("created", 0);
		d.appVersion = manifest.optString("version", "");
		d.device = manifest.optString("device", "");
		d.supporter = manifest.optBoolean("supporter", false);
		if (files.containsKey("stats.json")) {
			d.stats = new JSONObject(files.get("stats.json"));
			JSONArray r = d.stats.optJSONArray("readings");
			JSONArray days = d.stats.optJSONArray("days");
			d.readingCount = r != null ? r.length() : 0;
			d.dayCount = days != null ? days.length() : 0;
			d.goal = d.stats.optInt("goal", 0);
			d.groups |= G_STATS;
		}
		if (files.containsKey("books.json")) {
			d.books = new JSONArray(files.get("books.json"));
			d.bookCount = d.books.length();
			for (int i = 0; i < d.books.length(); i++) {
				JSONArray bms = d.books.getJSONObject(i).optJSONArray("bookmarks");
				if (bms == null)
					continue;
				for (int j = 0; j < bms.length(); j++) {
					int t = bms.getJSONObject(j).optInt("type", 0);
					if (t == Bookmark.TYPE_POSITION)
						d.bookmarkCount++;
					else if (t == Bookmark.TYPE_COMMENT || t == Bookmark.TYPE_CORRECTION)
						d.highlightCount++;
				}
			}
			d.groups |= G_BOOKS;
		}
		if (files.containsKey("catalogs.json")) {
			d.catalogs = new JSONArray(files.get("catalogs.json"));
			d.catalogCount = d.catalogs.length();
			d.groups |= G_CATALOGS;
		}
		if (files.containsKey("settings.json")) {
			d.settings = new JSONObject(files.get("settings.json"));
			d.settingCount = d.settings.length();
			d.groups |= G_SETTINGS;
		}
		if (files.containsKey("favorites.json")) {
			d.favorites = new JSONArray(files.get("favorites.json"));
			d.favoriteCount = d.favorites.length();
			for (int i = 0; i < d.favorites.length(); i++) {
				String p = d.favorites.getJSONObject(i).optString("path", "");
				if (!new File(p).isDirectory())
					d.favoritesMissing++;
			}
			d.groups |= G_FAVORITES;
		}
		if (d.supporter)
			d.groups |= G_SUPPORTER;
		return d;
	}

	private static void preview(CoolReader a, Data d, Callback<Data> cb) {
		a.getDB().runWithMainDB(db -> {
			if (d.books != null) {
				for (int i = 0; i < d.books.length(); i++) {
					JSONObject b = d.books.optJSONObject(i);
					if (b != null && findLocal(db, b) != null)
						d.booksHere++;
				}
			}
			if (d.catalogs != null) {
				Set<String> have = new HashSet<>();
				ArrayList<FileInfo> list = new ArrayList<>();
				db.loadOPDSCatalogs(list);
				for (FileInfo c : list)
					have.add(normalizeUrl(catalogUrl(c)));
				for (int i = 0; i < d.catalogs.length(); i++) {
					JSONObject c = d.catalogs.optJSONObject(i);
					if (c != null && !have.contains(normalizeUrl(c.optString("url"))))
						d.catalogsNew++;
				}
			}
		}, () -> cb.onResult(d));
	}

	// ===================== restoring =====================

	/** Restores the chosen groups, adding only what is missing. Comes back on the GUI thread. */
	public static void restore(CoolReader a, Data d, int groups, Callback<Result> cb) {
		final Result res = new Result();
		final Map<String, String> pathMap = new HashMap<>();
		a.getDB().runWithMainDB(db -> {
			if ((groups & G_BOOKS) != 0 && d.books != null) {
				for (int i = 0; i < d.books.length(); i++) {
					JSONObject b = d.books.optJSONObject(i);
					if (b == null)
						continue;
					FileInfo local = findLocal(db, b);
					if (local == null) {
						res.pending.add(b);
						continue;
					}
					BookInfo bi = db.loadBookInfo(local);
					if (bi == null)
						bi = new BookInfo(local);
					mergeBook(bi, b);
					db.saveBookInfo(bi);
					pathMap.put(b.optString("path"), local.getPathName());
					res.booksRestored++;
				}
			}
			if ((groups & G_CATALOGS) != 0 && d.catalogs != null) {
				ArrayList<FileInfo> list = new ArrayList<>();
				db.loadOPDSCatalogs(list);
				Map<String, FileInfo> have = new HashMap<>();
				Set<String> names = new HashSet<>();
				for (FileInfo c : list) {
					have.put(normalizeUrl(catalogUrl(c)), c);
					if (c.filename != null)
						names.add(c.filename.toLowerCase());
				}
				Set<String> loginUrls = new HashSet<>();
				for (int i = 0; i < d.catalogs.length(); i++) {
					JSONObject c = d.catalogs.optJSONObject(i);
					if (c == null)
						continue;
					String url = c.optString("url", "").trim();
					if (url.length() == 0)
						continue;
					String key = normalizeUrl(url);
					if (c.optBoolean("login", false))
						loginUrls.add(key);
					if (have.containsKey(key))
						continue;	// already here: its name and login stay as they are
					String name = c.optString("name", url).trim();
					if (name.length() == 0)
						name = url;
					String unique = name;
					for (int n = 2; names.contains(unique.toLowerCase()); n++)
						unique = name + " (" + n + ")";
					if (db.saveOPDSCatalog(null, url, unique, null, null)) {
						names.add(unique.toLowerCase());
						res.catalogsAdded++;
					}
				}
				list.clear();
				db.loadOPDSCatalogs(list);
				for (FileInfo c : list) {
					if (loginUrls.contains(normalizeUrl(catalogUrl(c))) && Utils.empty(c.username))
						res.needLogin.add(c);
				}
			}
			if ((groups & G_FAVORITES) != 0 && d.favorites != null) {
				Set<String> have = new HashSet<>();
				ArrayList<FileInfo> favs = db.loadFavoriteFolders();
				int pos = 0;
				for (FileInfo f : favs) {
					have.add(f.pathname);
					pos = Math.max(pos, f.seriesNumber);
				}
				for (int i = 0; i < d.favorites.length(); i++) {
					JSONObject f = d.favorites.optJSONObject(i);
					if (f == null)
						continue;
					String path = f.optString("path", "");
					if (path.length() == 0 || have.contains(path) || !new File(path).isDirectory())
						continue;
					FileInfo fi = new FileInfo(path);
					fi.seriesNumber = ++pos;
					db.createFavoritesFolder(fi);
					have.add(path);
					res.favoritesAdded++;
				}
			}
		}, () -> {
			if ((groups & G_SETTINGS) != 0 && d.settings != null) {
				Properties props = new Properties();
				java.util.Iterator<String> keys = d.settings.keys();
				while (keys.hasNext()) {
					String k = keys.next();
					String v = d.settings.optString(k, null);
					if (v != null && keepSetting(k, v))
						props.setProperty(k, v);
				}
				if (props.size() > 0) {
					a.mergeSettings(props, true);
					res.settingsRestored = true;
				}
			}
			if ((groups & G_SUPPORTER) != 0 && d.supporter)
				a.setSetting(Settings.PROP_APP_SUPPORTER, "1", false);
			if ((groups & G_STATS) != 0 && d.goal > 0 && a.settings().getInt(Settings.PROP_APP_STATS_YEAR_GOAL, 0) == 0)
				a.setSetting(Settings.PROP_APP_STATS_YEAR_GOAL, String.valueOf(d.goal), false);
			if (!res.pending.isEmpty())
				addPending(a, res.pending);
			Runnable finish = () -> {
				a.onBackupRestored();
				cb.onResult(res);
			};
			if ((groups & G_STATS) != 0 && d.stats != null) {
				ReadingStats.get(a).importJson(d.stats, pathMap, n -> {
					res.readingsAdded = n;
					finish.run();
				});
			} else {
				finish.run();
			}
		});
	}

	private static FileInfo findLocal(MainDB db, JSONObject b) {
		return db.findBookForRestore(b.optString("path", null), b.optString("filename", null),
				b.optLong("size", 0), b.optLong("crc32", 0));
	}

	/** Puts the backup's position, bookmarks and highlights on a book, keeping what it already has. */
	private static boolean mergeBook(BookInfo bi, JSONObject b) {
		boolean changed = false;
		FileInfo fi = bi.getFileInfo();
		JSONArray bms = b.optJSONArray("bookmarks");
		if (bms != null) {
			for (int i = 0; i < bms.length(); i++) {
				JSONObject j = bms.optJSONObject(i);
				if (j == null)
					continue;
				Bookmark m = new Bookmark();
				m.setType(j.optInt("type", 0));
				m.setPercent(j.optInt("percent", 0));
				m.setShortcut(j.optInt("shortcut", 0));
				m.setTimeStamp(j.optLong("time", 0));
				m.setStartPos(j.optString("start", null));
				m.setEndPos(j.optString("end", null));
				m.setTitleText(j.optString("title", null));
				m.setPosText(j.optString("pos", null));
				m.setCommentText(j.optString("comment", null));
				m.setTimeElapsed(j.optLong("elapsed", 0));
				if (m.getStartPos() == null)
					continue;
				if (m.getType() == Bookmark.TYPE_LAST_POSITION) {
					Bookmark cur = bi.getLastPosition();
					if (cur == null || cur.getTimeStamp() < m.getTimeStamp()) {
						if (cur != null)
							m.setId(cur.getId());
						bi.addBookmark(m);
						changed = true;
					}
				} else if (bi.findBookmark(m) == null) {
					bi.addBookmark(m);
					changed = true;
				}
			}
		}
		long access = b.optLong("lastAccess", 0);
		if (access > fi.lastAccessTime) {
			fi.lastAccessTime = access;
			changed = true;
		}
		int flags = b.optInt("flags", 0);
		if (fi.flags == 0 && flags != 0) {
			fi.flags = flags;
			changed = true;
		}
		if (Utils.empty(fi.title) && !Utils.empty(b.optString("title", ""))) {
			fi.title = b.optString("title");
			changed = true;
		}
		return changed;
	}

	// ===================== books waiting for their file =====================

	private static List<JSONObject> sPending;
	private static Context sApp;

	/** Called once at startup: lets the book opening code look for waiting data. */
	public static void init(Context c) {
		sApp = c.getApplicationContext();
	}

	/** See {@link #applyPendingIfAny(Context, CRDBService.LocalBinder, BookInfo)}; does nothing before init(). */
	public static void applyPendingIfAny(CRDBService.LocalBinder db, BookInfo bi) {
		if (sApp != null)
			applyPendingIfAny(sApp, db, bi);
	}

	private static synchronized List<JSONObject> pending(Context c) {
		if (sPending == null) {
			sPending = new ArrayList<>();
			File f = new File(c.getFilesDir(), PENDING_FILE);
			if (f.exists()) {
				try (InputStream in = new FileInputStream(f)) {
					ByteArrayOutputStream buf = new ByteArrayOutputStream();
					byte[] b = new byte[16384];
					int n;
					while ((n = in.read(b)) > 0)
						buf.write(b, 0, n);
					JSONArray arr = new JSONArray(buf.toString("UTF-8"));
					for (int i = 0; i < arr.length(); i++) {
						JSONObject o = arr.optJSONObject(i);
						if (o != null)
							sPending.add(o);
					}
				} catch (Exception e) {
					log.e("pending read failed", e);
				}
			}
		}
		return sPending;
	}

	private static synchronized void addPending(Context c, List<JSONObject> books) {
		List<JSONObject> list = pending(c);
		for (JSONObject b : books) {
			String path = b.optString("path", "");
			for (int i = list.size() - 1; i >= 0; i--) {
				if (path.equals(list.get(i).optString("path", "")))
					list.remove(i);
			}
			list.add(b);
		}
		savePending(c);
	}

	private static synchronized void savePending(Context c) {
		final File f = new File(c.getFilesDir(), PENDING_FILE);
		final String text;
		if (sPending == null || sPending.isEmpty()) {
			text = null;
		} else {
			JSONArray arr = new JSONArray();
			for (JSONObject o : sPending)
				arr.put(o);
			text = arr.toString();
		}
		sIo.execute(() -> {
			if (text == null) {
				//noinspection ResultOfMethodCallIgnored
				f.delete();
				return;
			}
			try (OutputStream out = new FileOutputStream(f)) {
				out.write(text.getBytes(StandardCharsets.UTF_8));
			} catch (Exception e) {
				log.e("pending save failed", e);
			}
		});
	}

	public static synchronized int pendingCount(Context c) {
		return pending(c).size();
	}

	/**
	 * A book is being opened that has no position or bookmarks yet: if a restored backup has data waiting
	 * for it (same file name and size, or same CRC and size), the data goes on it now. GUI thread.
	 */
	public static synchronized void applyPendingIfAny(Context c, CRDBService.LocalBinder db, BookInfo bi) {
		if (bi == null || bi.getFileInfo() == null || bi.getLastPosition() != null || bi.getBookmarkCount() > 0)
			return;
		List<JSONObject> list = pending(c);
		if (list.isEmpty())
			return;
		FileInfo fi = bi.getFileInfo();
		long size = fi.size;
		if (size <= 0) {
			String path = fi.arcname != null ? null : fi.getPathName();
			if (path != null)
				size = new File(path).length();
		}
		if (size <= 0)
			return;
		for (int i = 0; i < list.size(); i++) {
			JSONObject b = list.get(i);
			if (b.optLong("size", -1) != size)
				continue;
			String name = b.optString("filename", "");
			long crc = b.optLong("crc32", 0);
			boolean sameName = name.length() > 0 && name.equalsIgnoreCase(fi.filename);
			boolean sameCrc = crc != 0 && crc == fi.crc32;
			if (!sameName && !sameCrc)
				continue;
			mergeBook(bi, b);
			if (db != null)
				db.saveBookInfo(bi);
			ReadingStats.get(c).remapPath(b.optString("path", null), fi.getPathName());
			list.remove(i);
			savePending(c);
			log.i("restored waiting data for " + fi.getPathName());
			return;
		}
	}

	// ===================== helpers =====================

	static String catalogUrl(FileInfo c) {
		String p = c.pathname != null ? c.pathname : "";
		return p.startsWith(FileInfo.OPDS_DIR_PREFIX) ? p.substring(FileInfo.OPDS_DIR_PREFIX.length()) : p;
	}

	/** http / https, letter case and a closing slash do not make a catalog different. */
	static String normalizeUrl(String url) {
		if (url == null)
			return "";
		String u = url.trim().toLowerCase();
		int i = u.indexOf("://");
		if (i >= 0)
			u = u.substring(i + 3);
		if (u.startsWith("www."))
			u = u.substring(4);
		while (u.endsWith("/"))
			u = u.substring(0, u.length() - 1);
		return u;
	}

	private static String deviceName() {
		String m = Build.MANUFACTURER != null ? Build.MANUFACTURER : "";
		String model = Build.MODEL != null ? Build.MODEL : "";
		if (model.toLowerCase().startsWith(m.toLowerCase()))
			return model;
		return (m.length() > 0 ? Character.toUpperCase(m.charAt(0)) + m.substring(1) + " " : "") + model;
	}

	static String displayName(Context c, Uri uri) {
		try (Cursor cur = c.getContentResolver().query(uri, new String[] { OpenableColumns.DISPLAY_NAME }, null, null, null)) {
			if (cur != null && cur.moveToFirst()) {
				String n = cur.getString(0);
				if (n != null)
					return n;
			}
		} catch (Exception ignored) {
		}
		String last = uri.getLastPathSegment();
		return last != null ? last : "";
	}
}
