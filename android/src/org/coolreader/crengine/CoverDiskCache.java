package org.coolreader.crengine;

import android.content.Context;

import java.io.*;
import java.security.MessageDigest;

final class CoverDiskCache {
	private static final String DIR_NAME = "covers";
	private static final long MAX_BYTES = 80L * 1024L * 1024L; // ~80 MB

	private final File dir;

	// in CoverDiskCache
	CoverDiskCache(Context ctx) {
		// Persistent app-private storage:
		File base = ctx.getFilesDir();        // <- was getCacheDir()
		this.dir = new File(base, "covers");
		dir.mkdirs();
	}

	/** Stable key: for OPDS use entry path; otherwise use absolute file path. */
	static String keyFor(FileInfo fi) {
		// avoid size in the key: bytes are size-agnostic (we decode to any size later)
		return fi != null ? fi.getPathName() : "unknown";
	}

	private static String sha1(String s) {
		try {
			MessageDigest md = MessageDigest.getInstance("SHA-1");
			byte[] d = md.digest(s.getBytes(java.nio.charset.StandardCharsets.UTF_8));
			StringBuilder sb = new StringBuilder(d.length * 2);
			for (byte b : d) sb.append(String.format("%02x", b));
			return sb.toString();
		} catch (Exception e) { return Integer.toHexString(s.hashCode()); }
	}

	private File fileForKey(String key) {
		return new File(dir, sha1(key) + ".bin");
	}

	byte[] read(String key) {
		File f = fileForKey(key);
		if (!f.exists() || f.length() == 0) return null;
		try (FileInputStream in = new FileInputStream(f);
			 ByteArrayOutputStream out = new ByteArrayOutputStream((int) f.length())) {
			byte[] buf = new byte[8192];
			int n;
			while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
			// touch for LRU-ish behavior
			//noinspection ResultOfMethodCallIgnored
			f.setLastModified(System.currentTimeMillis());
			return out.toByteArray();
		} catch (IOException ignore) { return null; }
	}

	void write(String key, byte[] data) {
		if (data == null) return;
		File f = fileForKey(key);
		try (FileOutputStream out = new FileOutputStream(f)) {
			out.write(data);
		} catch (IOException ignore) { /* ignore */ }
		trim();
	}

	/** Very simple LRU trim by lastModified. */
	private void trim() {
		File[] files = dir.listFiles();
		if (files == null || files.length == 0) return;
		long total = 0;
		for (File f : files) total += f.length();
		if (total <= MAX_BYTES) return;

		java.util.Arrays.sort(files, (a, b) -> Long.compare(a.lastModified(), b.lastModified())); // oldest first
		for (File f : files) {
			if (total <= MAX_BYTES) break;
			long len = f.length();
			//noinspection ResultOfMethodCallIgnored
			f.delete();
			total -= len;
		}
	}
}
