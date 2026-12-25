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

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;

import org.coolreader.CoolReader;
import org.coolreader.R;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Rovka Reader: the library keeps its own copy of every book in the app's private folder.
 * Books come in through the system file picker ("Add book"), "Open with" from other apps
 * and catalog downloads - no storage permission is needed for any of them.
 */
public final class LibraryImport {

	public static final Logger log = L.create("li");

	public static final int REQUEST_CODE = 31;

	private LibraryImport() {
	}

	/** The folder holding the library's books (inside the app, removed with the app). */
	public static File libraryDir(Context ctx) {
		File dir = new File(ctx.getFilesDir(), "books");
		if (!dir.isDirectory() && !dir.mkdirs())
			log.e("cannot create " + dir);
		if (!sOldManualRemoved) {
			// the old FB2 user manual was generated here (replaced by the help screen)
			sOldManualRemoved = true;
			File[] old = dir.listFiles((d, name) -> name.startsWith("cr3_manual_") && name.endsWith(".fb2"));
			if (old != null)
				for (File f : old)
					f.delete();
		}
		return dir;
	}

	private static boolean sOldManualRemoved;

	/** Opens the system file picker; the result arrives in CoolReader.onActivityResult. */
	public static void pick(CoolReader activity) {
		Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
		intent.addCategory(Intent.CATEGORY_OPENABLE);
		intent.setType("*/*");
		intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
		try {
			activity.startActivityForResult(intent, REQUEST_CODE);
		} catch (Exception e) {
			log.e("no document picker", e);
			activity.showToast(R.string.lib_import_no_picker);
		}
	}

	/** The picked files: one (getData) or several (getClipData). */
	public static List<Uri> urisOf(Intent data) {
		ArrayList<Uri> list = new ArrayList<>();
		if (data == null)
			return list;
		if (data.getClipData() != null) {
			for (int i = 0; i < data.getClipData().getItemCount(); i++) {
				Uri u = data.getClipData().getItemAt(i).getUri();
				if (u != null)
					list.add(u);
			}
		} else if (data.getData() != null) {
			list.add(data.getData());
		}
		return list;
	}

	public interface Done {
		/** GUI thread. files: the library copies (new or already there), in the order given. */
		void onDone(List<File> files, int added, int already, int unsupported, int failed);
	}

	/** Copies the books into the library and registers them in the database (title, author, cover). */
	public static void importUris(final BaseActivity activity, final List<Uri> uris, final Done done) {
		final Context app = activity.getApplicationContext();
		new Thread(() -> {
			ArrayList<File> files = new ArrayList<>();
			int added = 0, already = 0, unsupported = 0, failed = 0;
			File dir = libraryDir(app);
			for (Uri uri : uris) {
				try {
					String name = displayName(app, uri);
					String type = app.getContentResolver().getType(uri);
					name = withBookExtension(name, type);
					if (name == null) {
						unsupported++;
						continue;
					}
					long size = sizeOf(app, uri);
					File target = new File(dir, name);
					if (target.exists() && size > 0 && target.length() == size) {
						already++;	// the same book was added before
						files.add(target);
						continue;
					}
					target = freeName(dir, name);
					if (copy(app.getContentResolver(), uri, target)) {
						added++;
						files.add(target);
					} else {
						failed++;
					}
				} catch (Exception e) {
					log.e("import failed: " + uri, e);
					failed++;
				}
			}
			final int a = added, al = already, u = unsupported, f = failed;
			BackgroundThread.instance().postGUI(() -> register(activity, () -> done.onDone(files, a, al, u, f)));
		}, "rovka-import").start();
	}

	/** Lets the scanner read the new books' title, authors and series into the database. */
	public static void register(BaseActivity activity, Runnable after) {
		Scanner scanner = Services.getScanner();
		if (scanner == null || activity.getDB() == null) {
			after.run();
			return;
		}
		FileInfo dir = new FileInfo(libraryDir(activity));
		dir.isDirectory = true;
		try {
			// recursive: scan even when "scan books in folders" is off
			scanner.scanDirectory(activity.getDB(), dir, null, control -> after.run(), true, new Scanner.ScanControl());
		} catch (Exception e) {
			log.e("scan failed", e);
			after.run();
		}
	}

	/** The short message after adding books, e.g. "3 books added · 1 was already there". */
	public static String summary(Context ctx, int added, int already, int unsupported, int failed) {
		ArrayList<String> parts = new ArrayList<>();
		if (added > 0)
			parts.add(ctx.getResources().getQuantityString(R.plurals.lib_import_added, added, added));
		if (already > 0)
			parts.add(ctx.getResources().getQuantityString(R.plurals.lib_import_already, already, already));
		if (unsupported > 0)
			parts.add(ctx.getResources().getQuantityString(R.plurals.lib_import_unsupported, unsupported, unsupported));
		if (failed > 0)
			parts.add(ctx.getResources().getQuantityString(R.plurals.lib_import_failed, failed, failed));
		if (parts.isEmpty())
			return ctx.getString(R.string.lib_import_nothing);
		return android.text.TextUtils.join(" · ", parts);
	}

	private static String displayName(Context ctx, Uri uri) {
		String name = null;
		if ("content".equals(uri.getScheme())) {
			try (Cursor c = ctx.getContentResolver().query(uri, new String[] { OpenableColumns.DISPLAY_NAME }, null, null, null)) {
				if (c != null && c.moveToFirst() && !c.isNull(0))
					name = c.getString(0);
			} catch (Exception e) {
				log.w("no display name for " + uri);
			}
		}
		if (name == null)
			name = uri.getLastPathSegment();
		if (name == null)
			name = "book";
		int slash = name.lastIndexOf('/');
		if (slash >= 0)
			name = name.substring(slash + 1);
		// no characters that are not allowed in file names
		name = name.replaceAll("[\\\\/:*?\"<>|\\x00-\\x1f]", "_").trim();
		return name.isEmpty() ? "book" : name;
	}

	/** The name with a readable book extension, or null if this is not a book we can open. */
	private static String withBookExtension(String name, String mimeType) {
		String lower = name.toLowerCase();
		if (DocumentFormat.getSupportedExtension(lower) != null || lower.endsWith(".zip"))
			return name;
		if (mimeType != null) {
			DocumentFormat f = DocumentFormat.byMimeType(mimeType);
			if (f != null && f.getExtensions().length > 0)
				return name + f.getExtensions()[0];
			if ("application/zip".equals(mimeType))
				return name + ".zip";
		}
		return null;
	}

	private static long sizeOf(Context ctx, Uri uri) {
		if (!"content".equals(uri.getScheme()))
			return -1;
		try (Cursor c = ctx.getContentResolver().query(uri, new String[] { OpenableColumns.SIZE }, null, null, null)) {
			if (c != null && c.moveToFirst() && !c.isNull(0))
				return c.getLong(0);
		} catch (Exception e) {
			// unknown
		}
		return -1;
	}

	/** "name.epub", or "name (2).epub" if a different book has that name already. */
	private static File freeName(File dir, String name) {
		File f = new File(dir, name);
		if (!f.exists())
			return f;
		String ext = DocumentFormat.getSupportedExtension(name.toLowerCase());
		if (ext == null)
			ext = name.toLowerCase().endsWith(".zip") ? ".zip" : "";
		String stem = name.substring(0, name.length() - ext.length());
		String realExt = name.substring(name.length() - ext.length());
		for (int i = 2; i < 1000; i++) {
			f = new File(dir, stem + " (" + i + ")" + realExt);
			if (!f.exists())
				return f;
		}
		return new File(dir, stem + " (" + System.currentTimeMillis() + ")" + realExt);
	}

	private static boolean copy(ContentResolver cr, Uri uri, File target) {
		File tmp = new File(target.getPath() + ".part");
		try (InputStream in = cr.openInputStream(uri); OutputStream out = new FileOutputStream(tmp)) {
			if (in == null)
				return false;
			byte[] buf = new byte[64 * 1024];
			int n;
			while ((n = in.read(buf)) > 0)
				out.write(buf, 0, n);
		} catch (Exception e) {
			log.e("copy failed: " + uri, e);
			tmp.delete();
			return false;
		}
		if (tmp.length() == 0 || !tmp.renameTo(target)) {
			tmp.delete();
			return false;
		}
		return true;
	}
}
