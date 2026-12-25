/*
 * CoolReader for Android
 * Copyright (C) 2013 Vadim Lopatin <coolreader.org@gmail.com>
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

public interface OPDSConst {
	/*
	 * Hosts of OPDS catalogs that distribute copyrighted books without permission.
	 * Originally added to CoolReader by request of LitRes; in Rovka Reader the list is
	 * enforced (BLACK_LIST_MODE_FORCE): such catalogs cannot be added, and existing ones
	 * are removed from the database. Matching is done by host name (subdomains included).
	 */
	final static int BLACK_LIST_MODE_NONE = 0;
	final static int BLACK_LIST_MODE_WARN = 1;
	final static int BLACK_LIST_MODE_FORCE = 2;
	static int BLACK_LIST_MODE = BLACK_LIST_MODE_FORCE;
	final static String[] BLACK_LIST = {
		"109.163.230.117",
		"213.5.65.159",
		"flibusta.net",
		"flibusta.is",
		"flibusta.site",
		"dimonvideo.ru",
		"lib.rus.ec",
		"books.vnuki.org",
		"coollib.net",
		"iflip.ru",
		"zone4iphone.ru"
	};

	/**
	 * Returns true if the URL points to a blacklisted host (or one of its subdomains).
	 */
	static boolean isBlackListed(String url) {
		if (url == null)
			return false;
		String host;
		try {
			String u = url.trim();
			if (!u.contains("://"))
				u = "http://" + u;
			host = new java.net.URI(u).getHost();
		} catch (Exception e) {
			return false;
		}
		if (host == null)
			return false;
		host = host.toLowerCase(java.util.Locale.ROOT);
		if (host.startsWith("www."))
			host = host.substring(4);
		for (String bl : BLACK_LIST) {
			if (host.equals(bl) || host.endsWith("." + bl))
				return true;
		}
		return false;
	}
}
