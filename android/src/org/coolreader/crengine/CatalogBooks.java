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

import java.util.HashSet;
import java.util.Set;

/**
 * Rovka Reader: books downloaded from an online catalog. For them the catalog's title, authors and
 * series win over the ones written inside the file (the catalog, e.g. the user's own calibre library,
 * is usually kept in order, the file often is not).
 */
public class CatalogBooks {

	private static final String PREFS = "rovka_catalog_books";
	private static final String KEY = "paths";

	public static synchronized void remember(Context c, String path) {
		if (c == null || path == null)
			return;
		SharedPreferences p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
		Set<String> set = new HashSet<>(p.getStringSet(KEY, new HashSet<>()));
		if (set.add(path))
			p.edit().putStringSet(KEY, set).apply();
	}

	public static synchronized boolean isFromCatalog(Context c, String path) {
		if (c == null || path == null)
			return false;
		Set<String> set = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getStringSet(KEY, null);
		return set != null && set.contains(path);
	}
}
