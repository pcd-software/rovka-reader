/*
 * CoolReader for Android
 * Copyright (C) 2012 Vadim Lopatin <coolreader.org@gmail.com>
 * Copyright (C) 2019-2022 Aleksey Chernov <valexlin@gmail.com>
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

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;

import java.net.CookieHandler;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.CookieStore;
import java.net.HttpCookie;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;

import java.nio.charset.StandardCharsets;

import java.security.MessageDigest;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.net.ssl.HttpsURLConnection;

import org.coolreader.db.CRDBService;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.util.Log;
import android.util.Base64; // <-- required for Basic auth header
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;

public class CoverpageManager {
	// --- Ensure this is called once in app startup (e.g., CoolReader.onCreate) ---
	private static void ensureGlobalCookieManager() {
		if (CookieHandler.getDefault() == null) {
			CookieHandler.setDefault(new CookieManager(null, CookiePolicy.ACCEPT_ALL));
			log.d("B|net| installed global CookieManager(ACCEPT_ALL)");
		}
	}

	// --- Helper: build Cookie header manually for a URI (works on all Android versions) ---
	private static String cookieHeaderFor(URI uri) {
		try {
			CookieHandler h = CookieHandler.getDefault();
			if (h instanceof CookieManager) {
				CookieStore store = ((CookieManager) h).getCookieStore();
				String host = uri.getHost() == null ? "" : uri.getHost();
				String path = uri.getPath() == null ? "/" : uri.getPath();
				StringBuilder sb = new StringBuilder();
				for (HttpCookie c : store.getCookies()) {
					if (c.hasExpired()) continue;
					// domain match
					String dom = c.getDomain();
					boolean domainOk = (dom == null || dom.isEmpty())
							|| host.equalsIgnoreCase(dom)
							|| (dom.startsWith(".") && host.endsWith(dom.substring(1)));
					// path match
					String cp = c.getPath();
					boolean pathOk = (cp == null || cp.isEmpty()) || path.startsWith(cp);
					if (domainOk && pathOk) {
						if (sb.length() > 0) sb.append("; ");
						sb.append(c.getName()).append("=").append(c.getValue());
					}
				}
				return sb.length() == 0 ? null : sb.toString();
			}
		} catch (Throwable ignore) {}
		return null;
	}

	// --- Helper: Basic Authorization header ---
	private static String basicAuthHeader(String user, String pass) {
		if (user == null || pass == null) return null;
		String raw = user + ":" + pass;
		String b64 = Base64.encodeToString(raw.getBytes(StandardCharsets.ISO_8859_1), Base64.NO_WRAP);
		return "Basic " + b64;
	}

	// --- REPLACEMENT: cover downloader that attaches cookies + follows redirects ---
	private static byte[] downloadCoverBytesWithFallbackAuth(String coverUrl,
															 String username,
															 String password) {
		ensureGlobalCookieManager();

		final int maxRedirects = 5;
		String referer = coverUrl; // optional: set to OPDS entry URL if you have it
		String authHeader = basicAuthHeader(username, password);
		boolean triedAuth = false;

		String current = coverUrl;

		for (int redirects = 0; redirects <= maxRedirects; redirects++) {
			HttpURLConnection conn = null;
			InputStream in = null;
			boolean keepAlive = false;
			try {
				URL u = new URL(current);
				URI uri = new URI(u.getProtocol(), u.getHost(), null, null);

				conn = (HttpURLConnection) u.openConnection();
				conn.setInstanceFollowRedirects(false); // we’ll handle manually to preserve headers
				conn.setUseCaches(false);
				conn.setConnectTimeout(60000);
				conn.setReadTimeout(60000);
				conn.setDoInput(true);
				conn.setRequestProperty("User-Agent", OPDSUtil.USER_AGENT);
				if (referer != null) conn.setRequestProperty("Referer", referer);

				// Manually attach cookies to be safe
				String cookies = cookieHeaderFor(uri);
				if (cookies != null) conn.setRequestProperty("Cookie", cookies);

				// Attach Basic auth only if we already decided to
				if (triedAuth && authHeader != null) {
					conn.setRequestProperty("Authorization", authHeader);
				}

				int code = conn.getResponseCode();
				log.d("B|cp| GET " + current + " -> " + code);

				// Persist any Set-Cookie into the global store (so later calls benefit)
				try {
					CookieHandler ch = CookieHandler.getDefault();
					if (ch != null) ch.put(u.toURI(), conn.getHeaderFields());
				} catch (Throwable ignore) {}

				// Redirects
				if (code == HttpURLConnection.HTTP_MOVED_PERM
						|| code == HttpURLConnection.HTTP_MOVED_TEMP
						|| code == HttpURLConnection.HTTP_SEE_OTHER
						|| code == 307 || code == 308) {
					String loc = conn.getHeaderField("Location");
					if (loc == null) {
						log.w("B|cp| redirect without Location");
						return null;
					}
					// Detect login redirect and try auth once
					if (!triedAuth && authHeader != null && loc.toLowerCase().contains("login")) {
						triedAuth = true;
						log.d("B|cp| login redirect detected, retrying with Basic auth");
						// don’t advance URL; just loop again with triedAuth=true
						continue;
					}
					// Normal redirect (resolve relative)
					if (!loc.startsWith("http")) {
						current = new URL(u, loc).toString();
					} else {
						current = loc;
					}
					continue;
				}

				// Unauthorized — try Basic once
				if (code == HttpURLConnection.HTTP_UNAUTHORIZED && !triedAuth && authHeader != null) {
					triedAuth = true;
					log.d("B|cp| 401 -> retrying with Basic auth");
					continue;
				}

				if (code != HttpURLConnection.HTTP_OK) {
					log.w("B|cp| cover HTTP error " + code);
					return null;
				}

				// OK: read bytes
				in = conn.getInputStream();
				ByteArrayOutputStream out = new ByteArrayOutputStream();
				byte[] buf = new byte[8192];
				int n;
				while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
				byte[] data = out.toByteArray();
				// Rovka Reader: a fully read answer leaves the connection reusable for the next cover
				keepAlive = true;
				return (data.length == 0) ? null : data;

			} catch (Throwable t) {
				log.w("B|cp| cover download error: " + t.getMessage());
				return null;
			} finally {
				try { if (in != null) in.close(); } catch (Throwable ignore) {}
				// Rovka Reader: disconnect() closes the socket, so every cover needed a new
				// TCP + TLS handshake; it is only done when the answer was not read to the end
				if (conn != null && !keepAlive) try { conn.disconnect(); } catch (Throwable ignore) {}
			}
		}

		log.w("B|cp| too many redirects for " + coverUrl);
		return null;
	}

	// Inside CoverpageManager
	private static class CoverDiskCache {
		private static final String DIR_NAME = "covers";
		private static final long MAX_BYTES = 80L * 1024L * 1024L;

		private final android.content.Context ctx;
		private final File internalDir;          // /data/data/<pkg>/files/covers
		private final File externalAppCoversDir; // /Android/data/<pkg>/files/covers (may be null)

		CoverDiskCache(android.content.Context ctx) {
			this.ctx = ctx;

			// Internal (always)
			File base = (ctx != null ? ctx.getFilesDir() : new File("/dev/null"));
			internalDir = new File(base, DIR_NAME);
			if (!internalDir.exists()) internalDir.mkdirs();

			// App-specific external (persists until uninstall; no runtime perms on modern Android)
			File extBase = (ctx != null ? ctx.getExternalFilesDir(null) : null);
			File ext = (extBase != null ? new File(extBase, DIR_NAME) : null);
			if (ext != null && !ext.exists()) ext.mkdirs();
			externalAppCoversDir = ext;

			// Prevent gallery indexing
			try {
				if (externalAppCoversDir != null) {
					File nomedia = new File(externalAppCoversDir, ".nomedia");
					if (!nomedia.exists()) nomedia.createNewFile();
				}
			} catch (Throwable ignore) {}

			log.d("B|cp| disk: internal=" + internalDir.getAbsolutePath()
					+ " appExternal=" + (externalAppCoversDir != null ? externalAppCoversDir.getAbsolutePath() : "none"));
		}

		static String keyFor(FileInfo fi) { return fi != null ? fi.getPathName() : "unknown"; }

		private static String sha1(String s) {
			try {
				MessageDigest md = MessageDigest.getInstance("SHA-1");
				byte[] bytes = md.digest(s.getBytes(StandardCharsets.UTF_8));
				StringBuilder sb = new StringBuilder(bytes.length * 2);
				for (byte b : bytes) sb.append(String.format("%02x", b));
				return sb.toString();
			} catch (Exception e) { return Integer.toHexString(s.hashCode()); }
		}

		private File basePreferred() { return (externalAppCoversDir != null ? externalAppCoversDir : internalDir); }
		private File fileFor(File baseDir, String key) { return new File(baseDir, sha1(key) + ".bin"); }

		byte[] read(String key) {
			File f1 = fileFor(basePreferred(), key);
			byte[] b = readFile(f1);
			if (b != null) {
				log.d("B|cp| disk HIT " + f1.getAbsolutePath() + " (" + f1.length() + " bytes)");
				return b;
			}
			if (basePreferred() != internalDir) {
				File f2 = fileFor(internalDir, key);
				b = readFile(f2);
				if (b != null) {
					log.d("B|cp| disk HIT (fallback) " + f2.getAbsolutePath() + " (" + f2.length() + " bytes)");
					return b;
				}
			}
			log.d("B|cp| disk MISS " + f1.getAbsolutePath());
			return null;
		}

		void write(String key, byte[] data) {
			if (data == null || data.length == 0) {
				log.d("B|cp| disk: skip write (empty/placeholder)");
				return;
			}
			File target = fileFor(basePreferred(), key);
			boolean ok = writeFile(target, data);
			log.d("B|cp| disk " + (ok ? "WROTE " : "WRITE FAIL ") + target.getAbsolutePath() + " (" + data.length + " bytes)");
			if (!ok && basePreferred() != internalDir) {
				File alt = fileFor(internalDir, key);
				boolean ok2 = writeFile(alt, data);
				log.d("B|cp| disk " + (ok2 ? "WROTE " : "WRITE FAIL ") + alt.getAbsolutePath() + " (" + data.length + " bytes)");
			}
			maybeTrim();
		}

		// Rovka Reader: listing the whole cover folder after every single write slowed the
		// catalog covers down; the size limit is checked every 25 writes or once a minute
		private int writesSinceTrim = 0;
		private long lastTrim = 0;

		private synchronized void maybeTrim() {
			long now = System.currentTimeMillis();
			if (++writesSinceTrim < 25 && now - lastTrim < 60_000L)
				return;
			writesSinceTrim = 0;
			lastTrim = now;
			trimInternal();
		}

		private static byte[] readFile(File f) {
			if (f == null || !f.exists() || f.length() == 0) return null;
			try (FileInputStream in = new FileInputStream(f);
				 ByteArrayOutputStream out = new ByteArrayOutputStream((int) f.length())) {
				byte[] buf = new byte[8192]; int n;
				while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
				// touch for simple LRU
				//noinspection ResultOfMethodCallIgnored
				f.setLastModified(System.currentTimeMillis());
				return out.toByteArray();
			} catch (Exception e) { return null; }
		}

		private static boolean writeFile(File f, byte[] data) {
			try (FileOutputStream out = new FileOutputStream(f)) {
				out.write(data);
				return true;
			} catch (Exception e) { return false; }
		}

		private void trimInternal() {
			trimDir(internalDir);
			if (externalAppCoversDir != null) trimDir(externalAppCoversDir);
		}

		private static void trimDir(File dir) {
			File[] files = dir.listFiles((d, name) -> name.endsWith(".bin"));
			if (files == null || files.length == 0) return;
			long total = 0; for (File f : files) total += f.length();
			if (total <= MAX_BYTES) return;
			Arrays.sort(files, (a,b) -> Long.compare(a.lastModified(), b.lastModified()));
			for (File f : files) {
				if (total <= MAX_BYTES) break;
				long len = f.length();
				//noinspection ResultOfMethodCallIgnored
				f.delete();
				total -= len;
			}
		}
	}

	// Restore global logger for full visibility in Logcat
	// (All "B|cp|" messages will show under Android tag "cr3")
	public static final class CpLog {
		private static final String TAG = "cr3";

		public void v(String msg) { L.v(msg); android.util.Log.v(TAG, msg); }
		public void v(String msg, Throwable t) { L.v(msg); android.util.Log.v(TAG, msg, t); }

		public void d(String msg) { L.d(msg); android.util.Log.d(TAG, msg); }
		public void d(String msg, Throwable t) { L.d(msg); android.util.Log.d(TAG, msg, t); }

		public void w(String msg) { L.w(msg); android.util.Log.w(TAG, msg); }
		public void w(String msg, Throwable t) {
			if (t instanceof Exception) L.w(msg, (Exception) t); else L.w(msg);
			android.util.Log.w(TAG, msg, t);
		}

		public void e(String msg) { L.e(msg); android.util.Log.e(TAG, msg); }
		public void e(String msg, Throwable t) {
			if (t instanceof Exception) L.e(msg, (Exception) t); else L.e(msg);
			android.util.Log.e(TAG, msg, t);
		}
	}

	public static final CpLog log = new CpLog();

	public static class ImageItem {
		public FileInfo file;
		public int maxWidth;
		public int maxHeight;
		public ImageItem(FileInfo file, int maxWidth, int maxHeight) {
			this.file = file;
			this.maxWidth = maxWidth;
			this.maxHeight = maxHeight;
		}
		public boolean fileMatches(ImageItem item) {
			return file.pathNameEquals(item.file);
		}
		public boolean sizeMatches(ImageItem item) {
			return (maxWidth == item.maxWidth && maxHeight == item.maxHeight)
					|| (item.maxHeight <= -1 && item.maxWidth <= -1)
					|| (maxHeight <= -1 && maxWidth <= -1);
		}
		public boolean matches(ImageItem item) {
			return fileMatches(item) && sizeMatches(item);
		}
		@Override
		public String toString() {
			return "[" + file + " " + maxWidth + "x" + maxHeight + "]";
		}
	}

	/**
	 * Callback on coverpage decoding finish.
	 */
	public interface CoverpageReadyListener {
		void onCoverpagesReady(ArrayList<ImageItem> file);
	}

	public interface CoverpageBitmapReadyListener {
		void onCoverpageReady(ImageItem file, Bitmap bitmap);
	}

	// Rovka Reader: OPDS covers are downloaded only for the items visible in the file browser
	// (plus a few around them); everything else waits until it is scrolled into view
	private final java.util.Set<String> visibleOpds = new java.util.HashSet<>();
	private volatile boolean opdsVisibilityKnown = false;

	private static boolean isOpdsItem(ImageItem item) {
		String pn = (item != null && item.file != null) ? item.file.getPathName() : null;
		return pn != null && pn.startsWith(FileInfo.OPDS_DIR_PREFIX);
	}

	/** Items the file browser currently shows (with a small margin); queued OPDS covers outside it are dropped. */
	public void setVisibleItems(Collection<FileInfo> files) {
		synchronized (LOCK) {
			visibleOpds.clear();
			for (FileInfo f : files) {
				if (f != null && f.getPathName() != null) visibleOpds.add(f.getPathName());
			}
			opdsVisibilityKnown = true;
			pruneInvisible(mCheckFileCacheQueue);
			pruneInvisible(mScanFileQueue);
		}
	}

	/** No visibility filter (e.g. the browser is not showing an OPDS catalog). */
	public void clearVisibleItems() {
		synchronized (LOCK) {
			visibleOpds.clear();
			opdsVisibilityKnown = false;
		}
	}

	private boolean isWanted(ImageItem item) {
		if (!opdsVisibilityKnown || !isOpdsItem(item)) return true;
		synchronized (LOCK) {
			return visibleOpds.contains(item.file.getPathName());
		}
	}

	private void pruneInvisible(FileInfoQueue queue) {
		for (int i = queue.list.size() - 1; i >= 0; i--) {
			ImageItem item = queue.list.get(i);
			if (isOpdsItem(item) && !visibleOpds.contains(item.file.getPathName())) {
				queue.list.remove(i);
				mCache.unqueue(item);
			}
		}
	}

	/**
	 * Cancel queued tasks for specified files.
	 */
	public void unqueue(Collection<ImageItem> filesToUnqueue) {
		synchronized(LOCK) {
			for (ImageItem file : filesToUnqueue) {
				mCheckFileCacheQueue.remove(file);
				mScanFileQueue.remove(file);
				mReadyQueue.remove(file);
				mCache.unqueue(file);
			}
		}
	}

	/**
	 * Set listener for cover page load completion.
	 */
	public void addCoverpageReadyListener(CoverpageReadyListener listener) {
		if (listener != null && !this.listeners.contains(listener))
			this.listeners.add(listener);
	}

	/**
	 * Set listener for cover page load completion.
	 */
	public void removeCoverpageReadyListener(CoverpageReadyListener listener) {
		this.listeners.remove(listener);
	}

	public boolean setCoverpageSize(int width, int height) {
		synchronized(LOCK) {
			if (maxWidth == width && maxHeight == height)
				return false;
			maxWidth = width;
			maxHeight = height;
			return true;
		}
	}

	public boolean setFontFace(String face) {
		synchronized(LOCK) {
			clear();
			if (fontFace.equals(face))
				return false;
			fontFace = face;
			return true;
		}
	}

	public void setCoverpageData(final CRDBService.LocalBinder db, FileInfo fileInfo, byte[] data) {
		synchronized(LOCK) {
			ImageItem item = new ImageItem(fileInfo, -1, -1);
			unqueue(Collections.singleton(item));
			mCache.remove(item);
			db.saveBookCoverpage(item.file, data);
			coverpageLoaded(item, data);
		}
	}

	/**
	 * Rovka Reader: a book downloaded from an OPDS catalog gets the cover shown in the catalog,
	 * so the home screen and the recent books show the same picture (also for EPUBs without
	 * an embedded cover). Uses the catalog cover from the disk cache; does nothing if it is not there.
	 */
	public void adoptOpdsCover(final CRDBService.LocalBinder db, final FileInfo opdsItem, final FileInfo localFile) {
		if (db == null || opdsItem == null || localFile == null) return;
		BackgroundThread.instance().postBackground(() -> {
			CoverDiskCache d = disk();
			if (d == null) return;
			byte[] cached = d.read(CoverDiskCache.keyFor(opdsItem));
			if (!isLikelyImage(cached)) {
				// not shown yet (e.g. opened from the search results): fetch it from the entry's cover link
				FileInfo src = copyForCover(opdsItem);
				String coverUrl = src.getOPDSCoverUrl();
				if ((coverUrl == null || coverUrl.isEmpty()) && src.getPathName() != null)
					coverUrl = guessCoverUrlFromOpdsPath(src.getPathName());
				if (coverUrl != null && !coverUrl.isEmpty()) {
					try {
						cached = downloadCoverBytesWithFallbackAuth(coverUrl, src.username, src.password);
					} catch (Throwable t) {
						log.w("B|cp| adopt: cover download failed: " + t.getMessage());
					}
				}
			}
			final byte[] data = cached;
			if (!isLikelyImage(data)) {
				log.d("B|cp| no OPDS cover to adopt for " + localFile);
				return;
			}
			d.write(CoverDiskCache.keyFor(localFile), data);
			log.d("B|cp| adopted OPDS cover for " + localFile + " bytes=" + data.length);
			BackgroundThread.instance().postGUI(() -> {
				db.saveBookCoverpage(localFile, data);
				ImageItem any = new ImageItem(localFile, -1, -1);
				synchronized (LOCK) {
					mCheckFileCacheQueue.remove(any);
					mScanFileQueue.remove(any);
					while (mCache.find(any) >= 0)
						mCache.remove(any);
				}
				notifyBitmapIsReady(any); // views redraw and load the new cover
			});
		});
	}

	public void clear() {
		log.d("CoverpageManager.clear()");
		synchronized(LOCK) {
			mCache.clear();
			mCheckFileCacheQueue.clear();
			mScanFileQueue.clear();
			mReadyQueue.clear();
		}
	}

	/**
	 * Constructor.
	 */
	public CoverpageManager () {}

	/**
	 * Returns coverpage drawable for book.
	 * Internally it will load coverpage in background.
	 * @param book is file to get coverpage for.
	 * @return Drawable which can be used to draw coverpage.
	 */
	public Drawable getCoverpageDrawableFor(final CRDBService.LocalBinder db, FileInfo book) {
		return new CoverImage(db, new ImageItem(copyForCover(book), maxWidth, maxHeight));
	}

	/**
	 * Returns coverpage drawable for book.
	 * Internally it will load coverpage in background.
	 * @param book is file to get coverpage for.
	 * @param maxWidth is width in pixel of destination image size.
	 * @param maxHeight is height in pixel of destination image size.
	 * @return Drawable which can be used to draw coverpage.
	 */
	public Drawable getCoverpageDrawableFor(final CRDBService.LocalBinder db, FileInfo book, int maxWidth, int maxHeight) {
		return new CoverImage(db, new ImageItem(copyForCover(book), maxWidth, maxHeight));
	}

	/**
	 * Rovka Reader: FileInfo.assign() does not copy the tag, but for OPDS books the tag
	 * holds the feed entry with the cover link, so it has to be carried over explicitly.
	 */
	private static FileInfo copyForCover(FileInfo book) {
		FileInfo copy = new FileInfo(book);
		copy.tag = book.tag;
		if ((copy.username == null || copy.username.isEmpty()) && book.parent != null) {
			// inherit catalog credentials from the nearest parent that has them
			for (FileInfo p = book.parent; p != null; p = p.parent) {
				if (p.username != null && !p.username.isEmpty()) {
					copy.username = p.username;
					copy.password = p.password;
					break;
				}
			}
		}
		return copy;
	}

	// At class level
	private CoverDiskCache diskCache;

	// Lazy, thread-safe init. No CR dependency.
	private CoverDiskCache disk() {
		if (diskCache != null) return diskCache;
		synchronized (LOCK) {
			if (diskCache != null) return diskCache;
			Engine eng = Services.getEngine();
			if (eng == null) return null;
			android.content.Context ctx = eng.getContext();
			if (ctx == null && eng.getActivity() != null) {
				ctx = eng.getActivity().getApplicationContext();
			}
			if (ctx == null) return null;
			diskCache = new CoverDiskCache(ctx);
			return diskCache;
		}
	}

	// Rovka Reader: catalog covers are downloaded on their own thread, so they do not hold up
	// the drawing of the covers (that runs on the shared background thread). One at a time:
	// a Calibre-Web server answers parallel cover requests one after another, so three
	// parallel downloads took ~270 ms per cover instead of ~180 ms in a row.
	private static final java.util.concurrent.ExecutorService OPDS_COVER_POOL =
			java.util.concurrent.Executors.newFixedThreadPool(1, r -> {
				Thread t = new Thread(r, "rovka-covers");
				t.setDaemon(true);
				t.setPriority(Thread.NORM_PRIORITY - 1);
				return t;
			});

	// ==== OPDS cover fetching guards ====
	private final Map<String, Long> opdsTried = new ConcurrentHashMap<>();
	private static final long OPDS_RETRY_WINDOW_MS = 10_000L; // do not re-try same book within 10s

	// Prefer md, then lg, then og
	private static final String[] COVER_VARIANTS = new String[]{"md","lg","og"};

	// CoverpageManager fields (near other fields)
	// Rovka Reader: OPDS covers that could not be downloaded in this session
	private static final java.util.Set<String> FAILED_OPDS =
			java.util.Collections.synchronizedSet(new java.util.HashSet<String>());
	private static final java.util.Set<String> IN_FLIGHT_OPDS = java.util.Collections.newSetFromMap(
			new ConcurrentHashMap<String, Boolean>());

	// ---- Cookie helpers (share session across cover + other requests) ----
	private static void ensureCookieManager() {
		if (CookieHandler.getDefault() == null) {
			CookieManager cm = new CookieManager();
			cm.setCookiePolicy(CookiePolicy.ACCEPT_ALL);
			CookieHandler.setDefault(cm);
		}
	}

	private static void applyRequestCookies(HttpURLConnection conn) {
		try {
			CookieHandler ch = CookieHandler.getDefault();
			if (ch == null) return;
			URI uri = conn.getURL().toURI();
			Map<String, List<String>> headers = new HashMap<>();
			Map<String, List<String>> cookieHeaders = ch.get(uri, headers);
			if (cookieHeaders != null) {
				for (Map.Entry<String, List<String>> e : cookieHeaders.entrySet()) {
					String key = e.getKey();
					for (String v : e.getValue()) {
						if (key != null && v != null) conn.addRequestProperty(key, v);
					}
				}
			}
		} catch (Throwable ignore) {}
	}

	private static void storeResponseCookies(HttpURLConnection conn) {
		try {
			CookieHandler ch = CookieHandler.getDefault();
			if (ch == null) return;
			URI uri = conn.getURL().toURI();
			Map<String, List<String>> hdrs = conn.getHeaderFields();
			if (hdrs != null) ch.put(uri, hdrs);
		} catch (Throwable ignore) {}
	}

	private static String resolveAgainstBase(String current, String location) {
		try {
			URL base = new URL(current);
			URL next = new URL(base, location);
			return next.toString();
		} catch (Throwable t) { return location; }
	}

	private static boolean isHtmlContentType(String ct) {
		if (ct == null) return false;
		String s = ct.toLowerCase();
		return s.contains("text/html") || s.contains("application/xhtml");
	}

	private static byte[] readAll(InputStream in) throws java.io.IOException {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		byte[] buf = new byte[8192];
		int n;
		while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
		return out.toByteArray();
	}

	private static String absolutize(String base, String href) {
		try {
			URL b = new URL(base);
			return new URL(b, href).toString();
		} catch (Throwable t) { return href; }
	}

	private static String extractIdFromOpdsDownload(String opdsUrl) {
		if (opdsUrl == null) return null;
		try {
			URI u = URI.create(opdsUrl);
			String p = u.getPath();
			Matcher m = Pattern.compile("/download/(\\d+)/").matcher(p);
			if (m.find()) return m.group(1);
		} catch (Throwable ignore) {}
		return null;
	}

	private static List<String> makeKonyvekCoverCandidates(String opdsUrl, String id) {
		ArrayList<String> out = new ArrayList<>();
		if (opdsUrl == null || id == null) return out;
		try {
			URL u = new URL(opdsUrl);
			String base = u.getProtocol() + "://" + u.getHost() + (u.getPort() > 0 ? (":" + u.getPort()) : "");
			long ts = System.currentTimeMillis() / 1000L;
			for (String v : COVER_VARIANTS) out.add(base + "/cover/" + id + "/" + v + "?c=" + ts);
		} catch (Throwable ignore) {}
		return out;
	}

	private int maxWidth = 110;
	private int maxHeight = 140;
	private String fontFace = "Droid Sans";

	private enum State {
		UNINITIALIZED,
		LOAD_SCHEDULED,
		FILE_CACHE_LOOKUP,
		IMAGE_DRAW_SCHEDULED,
		DRAWING,
		READY,
	}

	// hack for heap size limit
	private static final VMRuntimeHack runtime = new VMRuntimeHack();

	private class BitmapCacheItem {
		private final ImageItem file;
		private Bitmap bitmap;
		private State state = State.UNINITIALIZED;
		public BitmapCacheItem(ImageItem file) { this.file = file; }
		private boolean canUnqueue() {
			switch (state) {
				case FILE_CACHE_LOOKUP:
				case LOAD_SCHEDULED:
				case UNINITIALIZED:
					return true;
				default:
					return false;
			}
		}
		private void setBitmap(Bitmap bmp) {
			if (bitmap != null) removed();
			bitmap = bmp;
			if (bitmap != null) {
				int bytes = bitmap.getRowBytes() * bitmap.getHeight();
				runtime.trackFree(bytes); // hack for heap size limit
			}
		}
		private void removed() {
			if (bitmap != null) {
				int bytes = bitmap.getRowBytes() * bitmap.getHeight();
				runtime.trackAlloc(bytes); // hack for heap size limit
				bitmap.recycle();
				bitmap = null;
			}
		}
		@Override
		protected void finalize() throws Throwable {
			removed();
			super.finalize();
		}
	}

	private class BitmapCache {
		public BitmapCache(int maxSize) { this.maxSize = maxSize; }
		private final ArrayList<BitmapCacheItem> list = new ArrayList<>();
		private final int maxSize;
		private int find(ImageItem file) {
			for (int i = 0; i < list.size(); i++) {
				BitmapCacheItem item = list.get(i);
				if (item.file.matches(file)) return i;
			}
			return -1;
		}
		private void moveOnTop(int index) {
			if (index >= list.size() - 1) return;
			BitmapCacheItem item = list.get(index);
			list.remove(index);
			list.add(item);
		}
		private void checkMaxSize() {
			int itemsToRemove = list.size() - maxSize;
			for (int i = itemsToRemove - 1; i >= 0; i--) {
				BitmapCacheItem item = list.get(i);
				list.remove(i);
				item.removed();
			}
		}
		public void clear() {
			for (BitmapCacheItem item : list) {
				if (item.bitmap != null) item.removed();
			}
			list.clear();
		}
		public BitmapCacheItem getItem(ImageItem file) {
			int index = find(file);
			if (index < 0) return null;
			BitmapCacheItem item = list.get(index);
			moveOnTop(index);
			return item;
		}
		public BitmapCacheItem addItem(ImageItem file) {
			BitmapCacheItem item = new BitmapCacheItem(file);
			list.add(item);
			checkMaxSize();
			return item;
		}
		public void unqueue(ImageItem file) {
			int index = find(file);
			if (index < 0) return;
			BitmapCacheItem item = list.get(index);
			if (item.canUnqueue()) {
				list.remove(index);
				item.removed();
			}
		}
		public void remove(ImageItem file) {
			int index = find(file);
			if (index < 0) return;
			BitmapCacheItem item = list.get(index);
			list.remove(index);
			item.removed();
		}
		public Bitmap getBitmap(ImageItem file) {
			synchronized (LOCK) {
				BitmapCacheItem item = getItem(file);
				if (item == null || item.bitmap == null || item.bitmap.isRecycled()) return null;
				return item.bitmap;
			}
		}
	}
	private final BitmapCache mCache = new BitmapCache(48);

	private FileInfoQueue mCheckFileCacheQueue = new FileInfoQueue();
	private FileInfoQueue mScanFileQueue = new FileInfoQueue();
	private FileInfoQueue mReadyQueue = new FileInfoQueue();

	private static class FileInfoQueue {
		ArrayList<ImageItem> list = new ArrayList<>();
		public int indexOf(ImageItem file) {
			for (int i = list.size() - 1; i >= 0; i--) {
				if (file.matches(list.get(i))) return i;
			}
			return -1;
		}
		public void remove(ImageItem file) {
			int index = indexOf(file);
			if (index >= 0) list.remove(index);
		}
		public void moveOnTop(ImageItem file) {
			int index = indexOf(file);
			if (index == 0) return;
			moveOnTop(index);
		}
		public void moveOnTop(int index) {
			ImageItem item = list.get(index);
			list.remove(index);
			list.add(0, item);
		}
		public boolean empty() { return list.size() == 0; }
		public void add(ImageItem file) {
			int index = indexOf(file);
			if (index >= 0) return;
			list.add(file);
		}
		public void clear() { list.clear(); }
		public boolean addOnTop(ImageItem file) {
			int index = indexOf(file);
			if (index >= 0) {
				if (index > 0) moveOnTop(index);
				return false;
			}
			list.add(0, file);
			return true;
		}
		public ImageItem next() {
			if (list.size() == 0) return null;
			ImageItem item = list.get(0);
			list.remove(0);
			return item;
		}
	}

	private final Object LOCK = new Object();

	private Runnable lastCheckCacheTask = null;
	private Runnable lastScanFileTask = null;
	private BitmapCacheItem setItemState(ImageItem file, State state) {
		synchronized(LOCK) {
			BitmapCacheItem item = mCache.getItem(file);
			if (item == null) item = mCache.addItem(file);
			item.state = state;
			return item;
		}
	}

	private final static int COVERPAGE_UPDATE_DELAY = DeviceInfo.EINK_SCREEN ? 1000 : 100;
	private final static int COVERPAGE_MAX_UPDATE_DELAY = DeviceInfo.EINK_SCREEN ? 3000 : 300;
	private Runnable lastReadyNotifyTask;
	private long firstReadyTimestamp;
	private void notifyBitmapIsReady(final ImageItem file) {
		synchronized(LOCK) {
			if (mReadyQueue.empty()) firstReadyTimestamp = Utils.timeStamp();
			mReadyQueue.add(file);
		}
		Runnable task = () -> {
			ArrayList<ImageItem> list = new ArrayList<>();
			synchronized(LOCK) {
				for (;;) {
					ImageItem f = mReadyQueue.next();
					if (f == null) break;
					list.add(f);
				}
				mReadyQueue.clear();
				if (list.size() > 0) log.v("ready coverpages: " + list.size());
			}
			if (list.size() > 0) {
				for (CoverpageReadyListener listener : listeners) listener.onCoverpagesReady(list);
				firstReadyTimestamp = Utils.timeStamp();
			}
		};
		lastReadyNotifyTask = task;
		BackgroundThread.instance().postGUI(task, COVERPAGE_UPDATE_DELAY);
	}

	private void draw(ImageItem file, byte[] data) {
		BitmapCacheItem item;
		synchronized(LOCK) {
			item = mCache.getItem(file);
			if (item == null) return;
			if (item.state == State.DRAWING || item.state == State.READY) return;
			item.state = State.DRAWING;
		}
		Bitmap bmp = drawCoverpage(data, file);
		if (bmp != null) {
			log.v("coverpage is decoded for " + file);
			item.setBitmap(bmp);
			item.state = State.READY;
			notifyBitmapIsReady(file);
		}
	}

	private void coverpageLoaded(final ImageItem file, final byte[] data) {
		log.v("coverpage data is loaded for " + file);
		setItemState(file, State.IMAGE_DRAW_SCHEDULED);
		BackgroundThread.instance().postBackground(() -> draw(file, data));
	}

	private void scheduleCheckCache(final CRDBService.LocalBinder db) {
		// cache lookup
		lastCheckCacheTask = new Runnable() {
			@Override
			public void run() {
				ImageItem file = null;
				synchronized (LOCK) {
					if (lastCheckCacheTask == this) file = mCheckFileCacheQueue.next();
				}
				if (file != null) {
					final ImageItem request = file;

					// ensure disk cache
					CoverDiskCache d = null;
					try { d = disk(); } catch (Throwable t) { log.w("B|cp| disk(): init error: " + t.getMessage()); }
					if (d == null) {
						synchronized (LOCK) { mCheckFileCacheQueue.addOnTop(request); }
						BackgroundThread.instance().postGUI(this, 200);
						log.w("B|cp| disk unavailable; requeue " + request.file);
						return;
					}

					// 1) Disk cache
					try {
						byte[] cached = d.read(CoverDiskCache.keyFor(file.file));
						if (cached != null && isLikelyImage(cached)) {
							log.v("B|cp| disk cache HIT for " + file.file);
							coverpageLoaded(request, cached);
							scheduleCheckCache(db);
							return;
						} else {
							log.v("B|cp| disk cache MISS for " + file.file);
						}
					} catch (Throwable t) { log.w("B|cp| disk cache read failed: " + t.getMessage()); }

					// 2) DB
					db.loadBookCoverpage(file.file, (fileInfo, data) -> {
						// Rovka Reader: an OPDS item whose stored cover is only the empty placeholder
						// (an earlier download failed) is fetched again, once per app session
						String reqPath = request.file.getPathName();
						boolean retryOpds = reqPath != null && reqPath.startsWith(FileInfo.OPDS_DIR_PREFIX)
								&& data != null && !isLikelyImage(data) && !FAILED_OPDS.contains(reqPath);
						if (data == null || retryOpds) {
							log.v("cover not found in DB for " + fileInfo + ", scheduling scan");
							mScanFileQueue.addOnTop(request);
							scheduleScanFile(db);
						} else {
							try {
								if (isLikelyImage(data)) {
									CoverDiskCache d2 = disk();
									if (d2 != null) d2.write(CoverDiskCache.keyFor(fileInfo), data);
								}
							} catch (Throwable t) { log.w("B|cp| disk cache write failed: " + t.getMessage()); }
							coverpageLoaded(request, data);
						}
					});

					scheduleCheckCache(db);
				}
			}
		};
		BackgroundThread.instance().postGUI(lastCheckCacheTask);
	}

	private void scheduleScanFile(final CRDBService.LocalBinder db) {
		// file scan
		lastScanFileTask = new Runnable() {
			@Override
			public void run() {
				ImageItem file = null;
				synchronized (LOCK) {
					if (lastScanFileTask == this) file = mScanFileQueue.next();
				}
				if (file != null) {
					final ImageItem fileInfo = file;

					CoverDiskCache d = null;
					try { d = disk(); } catch (Throwable t) { log.w("B|cp| disk(): init error (scan stage): " + t.getMessage()); }
					if (d == null) {
						synchronized (LOCK) { mScanFileQueue.addOnTop(fileInfo); }
						BackgroundThread.instance().postGUI(this, 200);
						log.w("B|cp| disk unavailable (scan stage); requeue " + fileInfo.file);
						return;
					}

					// fast path: disk again
					try {
						final String diskKey = CoverDiskCache.keyFor(fileInfo.file);
						byte[] diskBytes = d.read(diskKey);
						if (isLikelyImage(diskBytes)) {
							log.v("B|cp| disk cache HIT (scan stage) for " + fileInfo.file + " bytes=" + (diskBytes != null ? diskBytes.length : 0));
							coverpageLoaded(fileInfo, diskBytes);
							scheduleScanFile(db);
							return;
						} else {
							log.v("B|cp| disk cache MISS (scan stage) for " + fileInfo.file);
						}
					} catch (Throwable t) { log.w("B|cp| disk cache read failed (scan stage): " + t.getMessage()); }

					// OPDS branch
					String pn = fileInfo.file.getPathName();
					if (pn != null && pn.startsWith(FileInfo.OPDS_DIR_PREFIX)) {
						final String diskKey = CoverDiskCache.keyFor(fileInfo.file);
						final ImageItem req = fileInfo;

						db.loadBookCoverpage(req.file, (fi, dbData) -> {
							if (dbData != null && isLikelyImage(dbData)) {
								log.v("B|cp| DB HIT (OPDS) for " + fi + " bytes=" + dbData.length);
								try {
									CoverDiskCache dDb = disk();
									if (dDb != null) dDb.write(diskKey, dbData);
								} catch (Throwable t) { log.w("B|cp| disk cache write failed (OPDS DB backfill): " + t.getMessage()); }
								coverpageLoaded(req, dbData);
							} else {
								log.v("B|cp| DB MISS (OPDS) for " + fi + " -> fetching over network");
								OPDS_COVER_POOL.execute(() -> {
									byte[] data = null;
									String inFlightKey = req.file.getPathName();
									if (!isWanted(req)) {
										// scrolled out of view meanwhile: fetched again when it is shown
										log.v("B|cp| skip OPDS fetch, not visible: " + inFlightKey);
										synchronized (LOCK) { mCache.unqueue(req); }
										return;
									}
									if (!IN_FLIGHT_OPDS.add(inFlightKey)) {
										log.d("B|cp| skip duplicate OPDS fetch for " + inFlightKey);
										return;
									}
									try {
										// Rovka Reader: the same book is often queued again while its cover is
										// being downloaded; once it is on disk, it is not downloaded again
										CoverDiskCache dHave = disk();
										byte[] have = dHave != null ? dHave.read(diskKey) : null;
										if (isLikelyImage(have)) {
											log.v("B|cp| OPDS cover already downloaded for " + req.file);
											coverpageLoaded(req, have);
											return;
										}
										// Rovka Reader: the cover link of the OPDS entry comes first;
										// the Calibre-style guess from the download path is only a fallback
										String coverUrl = req.file.getOPDSCoverUrl();
										if (coverUrl == null || coverUrl.isEmpty())
											coverUrl = guessCoverUrlFromOpdsPath(pn);
										if (coverUrl != null && !coverUrl.isEmpty()) {
											log.d("B|cp| OPDS cover URL: " + coverUrl);
											data = downloadCoverBytesWithFallbackAuth(
													coverUrl, req.file.username, req.file.password);
										}
										if (isLikelyImage(data)) {
											log.v("B|cp| OPDS network OK for " + req.file + " bytes=" + (data != null ? data.length : 0));
											try {
												CoverDiskCache d2 = disk();
												if (d2 != null) d2.write(diskKey, data);
											} catch (Throwable t) { log.w("B|cp| disk cache write failed (OPDS): " + t.getMessage()); }
											db.saveBookCoverpage(req.file, data);
											coverpageLoaded(req, data);
										} else {
											log.d("B|cp| OPDS network returned non-image; using placeholder for " + req.file);
											FAILED_OPDS.add(inFlightKey);
											byte[] placeholder = new byte[]{}; // engine draws generated cover
											db.saveBookCoverpage(req.file, placeholder);
											coverpageLoaded(req, placeholder);
										}
									} finally {
										IN_FLIGHT_OPDS.remove(inFlightKey);
									}
								});
							}
						});

						scheduleScanFile(db);
						return;
					}

					// local files
					if (fileInfo.file.format != null && fileInfo.file.format.canParseCoverpages) {
						BackgroundThread.instance().postBackground(() -> {
							byte[] data = Services.getEngine().scanBookCover(fileInfo.file.getPathName());
							if (!isLikelyImage(data)) {
								// Rovka Reader: no embedded cover, but a catalog cover may have been adopted meanwhile
								try {
									CoverDiskCache dA = disk();
									byte[] adopted = dA != null ? dA.read(CoverDiskCache.keyFor(fileInfo.file)) : null;
									if (isLikelyImage(adopted)) data = adopted;
								} catch (Throwable t) { log.w("B|cp| disk cache read failed (adopted): " + t.getMessage()); }
							}
							if (data == null) data = new byte[]{};

							if (fileInfo.file.format.needCoverPageCaching())
								db.saveBookCoverpage(fileInfo.file, data);

							if (isLikelyImage(data)) {
								try {
									CoverDiskCache d3 = disk();
									if (d3 != null) d3.write(CoverDiskCache.keyFor(fileInfo.file), data);
								} catch (Throwable t) { log.w("B|cp| disk cache write failed (local): " + t.getMessage()); }
							}

							coverpageLoaded(fileInfo, data);
						});
					} else {
						coverpageLoaded(fileInfo, new byte[]{});
					}
					scheduleScanFile(db);
				}
			}
		};
		BackgroundThread.instance().postGUI(lastScanFileTask);
	}

	/** Try to infer the calibre-web OPDS cover URL (/opds/cover/<id>) from @opds:.../opds/download/<id>/... */
	private static String guessCoverUrlFromOpdsPath(String opdsPathOrUrl) {
		if (opdsPathOrUrl == null) return null;
		try {
			String u = opdsPathOrUrl.startsWith(FileInfo.OPDS_DIR_PREFIX)
					? opdsPathOrUrl.substring(FileInfo.OPDS_DIR_PREFIX.length())
					: opdsPathOrUrl;

			URI uri = new URI(u);
			String scheme = uri.getScheme();
			String host = uri.getHost();
			int port = uri.getPort();
			String path = uri.getPath() == null ? "" : uri.getPath();

			Matcher m = Pattern.compile("/download/(\\d+)/").matcher(path);
			if (!m.find() || scheme == null || host == null) return null;

			String id = m.group(1);
			String base = scheme + "://" + host + (port > 0 ? (":" + port) : "");
			// the /opds/ route accepts HTTP Basic auth, the web UI route (/cover/<id>/og)
			// redirects to the login page instead
			return base + "/opds/cover/" + id;
		} catch (Throwable ignore) {
			return null;
		}
	}

	private static boolean isLikelyImage(byte[] data) {
		if (data == null || data.length < 8) return false;
		// JPEG
		if ((data[0] & 0xFF) == 0xFF && (data[1] & 0xFF) == 0xD8) return true;
		// PNG
		if ((data[0] & 0xFF) == 0x89 && data[1] == 0x50 && data[2] == 0x4E && data[3] == 0x47) return true;
		// GIF
		if (data[0] == 'G' && data[1] == 'I' && data[2] == 'F') return true;
		// WebP (RIFF....WEBP)
		if (data[0] == 'R' && data[1] == 'I' && data[2] == 'F' && data[3] == 'F'
				&& data.length >= 12 && data[8] == 'W' && data[9] == 'E' && data[10] == 'B' && data[11] == 'P') return true;
		return false;
	}

	// ----------------------------------------------------

	private void queueForDrawing(final CRDBService.LocalBinder db, ImageItem file) {
		synchronized (LOCK) {
			if (file == null || file.file == null || file.file.format == null) return;

			BitmapCacheItem item = mCache.getItem(file);
			if (item != null && (item.state == State.READY || item.state == State.DRAWING)) return;

			final boolean isOpds = file.file.getPathName() != null
					&& file.file.getPathName().startsWith(FileInfo.OPDS_DIR_PREFIX);

			if (isOpds || file.file.format.needCoverPageCaching()) {
				if (mCheckFileCacheQueue.addOnTop(file)) {
					log.v("Scheduled coverpage DB lookup for " + file);
					scheduleCheckCache(db);
				}
			} else {
				if (mScanFileQueue.addOnTop(file)) {
					log.v("Scheduled coverpage filescan for " + file);
					scheduleScanFile(db);
				}
			}
		}
	}

	public static abstract class CoverImageBase extends Drawable {
		protected ImageItem book;
		public CoverImageBase(ImageItem book) { this.book = book; }
	}

	private class CoverImage extends CoverImageBase {

		Paint defPaint;
		final CRDBService.LocalBinder db;
		final static int alphaLevels = 16;
		final static int shadowSizePercent = 6;
		final static int minAlpha = 40;
		final static int maxAlpha = 180;
		final Paint[] shadowPaints = new Paint[alphaLevels + 1];

		public CoverImage(final CRDBService.LocalBinder db, ImageItem book) {
			super(book);
			this.db = db;
			defPaint = new Paint();
			defPaint.setColor(0xFF000000);
			defPaint.setFilterBitmap(true);
			for (int i=0; i <= alphaLevels; i++) {
				int alpha = (maxAlpha - minAlpha) * i / alphaLevels + minAlpha;
				shadowPaints[i] = new Paint();
				shadowPaints[i].setColor((alpha << 24) | 0x101010);
			}
		}

		public void drawShadow(Canvas canvas, Rect bookRect, Rect shadowRect) {
			int d = shadowRect.bottom - bookRect.bottom;
			if (d <= 0) return;
			Rect l = new Rect(shadowRect);
			Rect r = new Rect(shadowRect);
			Rect t = new Rect(shadowRect);
			Rect b = new Rect(shadowRect);
			for (int i = 0; i < d; i++) {
				shadowRect.left++;
				shadowRect.right--;
				shadowRect.top++;
				shadowRect.bottom--;
				if (shadowRect.bottom < bookRect.bottom || shadowRect.right < bookRect.right) break;
				l.set(shadowRect);
				l.top = bookRect.bottom;
				l.right = l.left + 1;
				t.set(shadowRect);
				t.left = bookRect.right;
				t.right--;
				t.bottom = t.top + 1;
				r.set(shadowRect);
				r.left = r.right - 1;
				b.set(shadowRect);
				b.top = b.bottom - 1;
				b.left++;
				b.right--;
				int index = i * alphaLevels / d;
				Paint paint = shadowPaints[index];
				if (!l.isEmpty()) canvas.drawRect(l, paint);
				if (!r.isEmpty()) canvas.drawRect(r, paint);
				if (!t.isEmpty()) canvas.drawRect(t, paint);
				if (!b.isEmpty()) canvas.drawRect(b, paint);
			}
		}
		boolean checkShadowSize(int bookSize, int shadowSize) {
			if (bookSize < 10) return false;
			int p = 100 * shadowSize / bookSize;
			return p >= 0 && p >= shadowSizePercent - 2 && p <= shadowSizePercent + 2;
		}
		@Override
		public void draw(Canvas canvas) {
			try {
				Rect fullrc = getBounds();
				if (fullrc.width() < 5 || fullrc.height() < 5) return;
				int w = book.maxWidth;
				int h = book.maxHeight;
				int shadowW = fullrc.width() - w;
				int shadowH = fullrc.height() - h;
				if (!checkShadowSize(w, shadowW) || !checkShadowSize(h, shadowH)) {
					w = fullrc.width() * 100 / (100 + shadowSizePercent);
					h = fullrc.height() * 100 / (100 + shadowSizePercent);
					shadowW = fullrc.width() - w;
					shadowH = fullrc.height() - h;
				}
				Rect rc = new Rect(fullrc.left, fullrc.top, fullrc.right - shadowW, fullrc.bottom - shadowH);
				synchronized (mCache) {
					Bitmap bitmap = mCache.getBitmap(book);
					if (bitmap != null) {
						log.d("Image for " + book + " is found in cache, drawing...");
						Rect dst = getBestCoverSize(rc, bitmap.getWidth(), bitmap.getHeight());
						try {
							canvas.drawBitmap(bitmap, null, dst, defPaint);
						} catch (Exception ignored) {
							log.e("Exception thrown while drawing coverpage");
							mCache.remove(book);
						}
						if (shadowSizePercent > 0) {
							Rect shadowRect = new Rect(rc.left + shadowW, rc.top + shadowH, rc.right + shadowW, rc.bottom + shadowH);
							drawShadow(canvas, rc, shadowRect);
						}
						return;
					}
				}
				log.d("Image for " + book + " is not found in cache, scheduling generation...");
				queueForDrawing(db, book);
			} catch (Exception e) {
				log.e("exception in draw", e);
			}
		}

		@Override
		public int getIntrinsicHeight() {
			return book.maxHeight * (100 + shadowSizePercent) / 100;
		}

		@Override
		public int getIntrinsicWidth() {
			return book.maxWidth * (100 + shadowSizePercent) / 100;
		}

		@Override
		public int getOpacity() {
			return PixelFormat.TRANSPARENT; // part of pixels are transparent
		}

		@Override
		public void setAlpha(int alpha) { /* not supported */ }

		@Override
		public void setColorFilter(ColorFilter cf) { /* not supported */ }
	}

	public void drawCoverpageFor(final CRDBService.LocalBinder db, final FileInfo file, final Bitmap buffer, boolean respectAspectRatio, final CoverpageBitmapReadyListener callback) {
		db.loadBookCoverpage(file, (fileInfo, data) -> BackgroundThread.instance().postBackground(() -> {
			byte[] imageData = data;
			if (data == null && file.format != null && file.format.canParseCoverpages) {
				imageData = Services.getEngine().scanBookCover(file.getPathName());
				if (imageData == null) imageData = new byte[] {};
				if (file.format.needCoverPageCaching())
					db.saveBookCoverpage(file, imageData);
			}
			Services.getEngine().drawBookCover(buffer, imageData, respectAspectRatio, fontFace, file.getTitleOrFileName(), file.authors, file.series, file.seriesNumber, DeviceInfo.EINK_SCREEN ? 4 : 16);
			BackgroundThread.instance().postGUI(() -> {
				ImageItem item = new ImageItem(file, buffer.getWidth(), buffer.getHeight());
				callback.onCoverpageReady(item, buffer);
			});
		}));
	}

	private Rect getBestCoverSize(Rect dst, int srcWidth, int srcHeight) {
		int w = dst.width();
		int h = dst.height();
		if (srcWidth < 20 || srcHeight < 20) return dst;
		int sw = srcHeight * w / h;
		int sh = srcWidth * h / w;
		if (sw <= w) sh = h; else sw = w;
		int dx = (w - sw) / 2;
		int dy = (h - sh) / 2;
		return new Rect(dst.left + dx, dst.top + dy, dst.left + sw + dx, dst.top + sh + dy);
	}

	private Bitmap drawCoverpage(byte[] data, ImageItem file) {
		try {
			Bitmap bmp = Bitmap.createBitmap(file.maxWidth, file.maxHeight, DeviceInfo.BUFFER_COLOR_FORMAT);
			Services.getEngine().drawBookCover(bmp, data, false, fontFace, file.file.getTitleOrFileName(), file.file.authors, file.file.series, file.file.seriesNumber, DeviceInfo.EINK_SCREEN ? 4 : 16);
			return bmp;
		} catch ( Exception e ) {
			Log.e("cr3", "exception while decoding coverpage " + e.getMessage());
			return null;
		}
	}

	private ArrayList<CoverpageReadyListener> listeners = new ArrayList<>();

	public static void invalidateChildImages(View view, ArrayList<CoverpageManager.ImageItem> files) {
		if (view instanceof ViewGroup) {
			ViewGroup vg = (ViewGroup)view;
			for (int i=0; i<vg.getChildCount(); i++) {
				invalidateChildImages(vg.getChildAt(i), files);
			}
		} else if (view instanceof ImageView) {
			if (view.getTag() instanceof CoverpageManager.ImageItem) {
				CoverpageManager.ImageItem item = (CoverpageManager.ImageItem)view.getTag();
				for (CoverpageManager.ImageItem v : files)
					if (v.matches(item)) {
						log.v("invalidating view for " + item);
						view.invalidate();
					}
			}
		}
	}
}
