/*
 * CoolReader for Android
 * Copyright (C) 2011,2012,2014,2015,2020 Vadim Lopatin <coolreader.org@gmail.com>
 * Copyright (C) 2012 Daniel Savard <daniels@xsoli.com>
 * Copyright (C) 2018 Aleksey Chernov <valexlin@gmail.com>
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

import android.annotation.SuppressLint;

import org.coolreader.CoolReader;
import org.coolreader.crengine.Engine.DelayedProgress;
import org.xml.sax.Attributes;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.Authenticator;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.PasswordAuthentication;
import java.net.Proxy;
import java.net.URL;
import java.net.URLConnection;
import java.security.cert.X509Certificate;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.Stack;
import java.util.concurrent.Callable;

import java.net.CookieHandler;
import java.net.CookieManager;
import java.net.CookieStore;
import java.net.CookiePolicy;
import java.net.HttpCookie;
import java.net.URI;


import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;
import javax.xml.parsers.SAXParser;
import javax.xml.parsers.SAXParserFactory;

@SuppressLint("SimpleDateFormat")
public class OPDSUtil {

	// Egyertelmu, azonosithato kliens-azonosito (egyes szerverek, pl. Project Gutenberg,
	// a regi "CoolReader/3(Android)" azonositot 503-mal utasitjak el)
	public static final String USER_AGENT = "RovkaReader/0.1 (Linux; Android "
			+ android.os.Build.VERSION.RELEASE + ")";

	public static final boolean EXTENDED_LOG = false; // set to false for production
    public static final int CONNECT_TIMEOUT = 60000;
    public static final int READ_TIMEOUT = 60000;
	/*
<?xml version="1.0" encoding="utf-8"?>
<feed xmlns:opensearch="http://a9.com/-/spec/opensearch/1.1/" xmlns:relevance="http://a9.com/-/opensearch/extensions/relevance/1.0/" 
xmlns="http://www.w3.org/2005/Atom" 
xml:base="http://lib.ololo.cc/opds/">
<id>http://lib.ololo.cc/opds/</id>
<updated>2011-05-31T10:28:22+04:00</updated>
<title>OPDS: lib.ololo.cc</title>
<subtitle>Librusec mirror.</subtitle>
<author>
  <name>ololo team</name>
  <uri>http://lib.ololo.cc</uri><email>libololo@gmail.com</email>
</author>
<icon>http://lib.ololo.cc/book.png</icon>
<link rel="self" title="This Page" type="application/atom+xml" href="/opds/"/>
<link rel="alternate" type="text/html" title="HTML Page" href="/"/>
<entry>
   <updated>2011-05-31T10:28:22+04:00</updated>
   <id>http://lib.ololo.cc/opds/asearch/</id>
   <title>sample type</title>
   <content type="text">sample content</content>
   <link type="application/atom+xml" href="http://lib.ololo.cc/opds/asearch/"/>
</entry>
</feed>
	 */
	/**
	 * Callback interface for OPDS.
	 */
	public interface DownloadCallback {
		/**
		 * Some entries are downloaded.
		 * @param doc is document
		 * @param entries is list of entries to add
		 */
		public boolean onEntries( DocInfo doc, Collection<EntryInfo> entries );
		/**
		 * All entries are downloaded.
		 * @param doc is document
		 * @param entries is list of entries to add
		 */
		public boolean onFinish( DocInfo doc, Collection<EntryInfo> entries );
		/**
		 * Before download: request filename to save as.
		 */
		public File onDownloadStart( String type, String url );
		/**
		 * Download progress
		 */
		public void onDownloadProgress( String type, String url, int percent );
		/**
		 * Book is downloaded.
		 */
		public void onDownloadEnd( String type, String url, File file );
		/**
		 * Error occured
		 */
		public void onError( String message );
	}
	
	public static class DocInfo {
		public String id;
		public long updated;
		public String title;
		public String subtitle;
		public String icon;
		public String language;
		public LinkInfo selfLink;
		public LinkInfo alternateLink;
		public LinkInfo nextLink;
		public LinkInfo searchLink; // Rovka Reader: OpenSearch description or {searchTerms} template
	}
	
	// ===== Rovka Reader: catalog search (OpenSearch) =====

	/** Search state stored in the tag of a search result folder. */
	public static class SearchState {
		public final String query;
		public final String template;
		public final ArrayList<String> variants;
		public final String[] words;
		private final int fullQueryCount;
		public int index = 0;
		public SearchState(String query, String template) {
			this.query = query;
			this.template = template;
			this.variants = searchVariants(query);
			this.words = Utils.searchWords(query);
			String q = query.trim().replaceAll("\\s+", " ");
			this.fullQueryCount = q.equals(Utils.foldForSearch(q)) ? 1 : 2;
		}
		/** The broader fallback queries (single word, prefix) are filtered on the client. */
		public boolean needsFilter() {
			return index >= fullQueryCount;
		}
		public boolean hasNext() {
			return index + 1 < variants.size();
		}
		public String currentUrl() {
			return buildSearchUrl(template, variants.get(index));
		}
		public boolean matches(EntryInfo e) {
			String text = Utils.foldForSearch((e.title != null ? e.title : "") + " "
					+ (e.getAuthors() != null ? e.getAuthors() : "") + " "
					+ Utils.htmlText(e.content) + " " + Utils.htmlText(e.summary));
			for (String w : words) {
				if (w.length() >= 2 && !text.contains(w))
					return false;
			}
			return true;
		}
	}

	/**
	 * Queries tried one after the other until one gives results: as typed, without accents,
	 * the longest word alone (as typed / without accents), and a prefix of it that stops
	 * before o/u (servers often cannot match o to ö/ő or u to ü/ű).
	 */
	public static ArrayList<String> searchVariants(String query) {
		ArrayList<String> list = new ArrayList<>();
		String q = query.trim().replaceAll("\\s+", " ");
		addUnique(list, q);
		addUnique(list, Utils.foldForSearch(q));
		String[] parts = q.split(" ");
		String longest = "";
		for (String p : parts)
			if (p.length() > longest.length())
				longest = p;
		if (parts.length > 1) {
			addUnique(list, longest);
			addUnique(list, Utils.foldForSearch(longest));
		}
		String folded = Utils.foldForSearch(longest);
		int cut = folded.length();
		for (int i = 0; i < folded.length(); i++) {
			char ch = folded.charAt(i);
			if (ch == 'o' || ch == 'u') {
				cut = i;
				break;
			}
		}
		if (cut >= 3 && cut < folded.length())
			addUnique(list, folded.substring(0, cut));
		return list;
	}

	private static void addUnique(ArrayList<String> list, String s) {
		if (s != null && s.length() > 0 && !list.contains(s))
			list.add(s);
	}

	public static String buildSearchUrl(String template, String query) {
		String enc;
		try {
			enc = java.net.URLEncoder.encode(query, "UTF-8").replace("+", "%20");
		} catch (Exception e) {
			enc = query;
		}
		String url = template.replace("{searchTerms}", enc);
		// other OpenSearch parameters ({startPage?}, {count?}, {language} ...) are left empty
		url = url.replaceAll("\\{[^}]*\\}", "");
		return url;
	}

	/**
	 * Resolves the search URL template of a catalog: either the link itself
	 * (contains {searchTerms}) or the Atom template of its OpenSearch description.
	 * Network access: call it on a background thread.
	 */
	public static String resolveSearchTemplate(LinkInfo link, String username, String password) {
		if (link == null || link.href == null)
			return null;
		if (link.href.contains("{searchTerms}"))
			return link.href;
		try {
			String xml = httpGetText(link.href, username, password);
			if (xml == null)
				return knownSearchTemplate(link.href);
			java.util.regex.Matcher m = java.util.regex.Pattern.compile("<Url\\b[^>]*>",
					java.util.regex.Pattern.CASE_INSENSITIVE).matcher(xml);
			String best = null;
			while (m.find()) {
				String tag = m.group();
				String tpl = xmlAttr(tag, "template");
				if (tpl == null)
					continue;
				tpl = tpl.replace("&amp;", "&");
				String type = xmlAttr(tag, "type");
				if (type != null && type.contains("atom")) {
					best = tpl;
					break;
				}
				if (best == null)
					best = tpl;
			}
			if (best == null)
				return knownSearchTemplate(link.href);
			URL base = new URL(link.href);
			if (!best.startsWith("http://") && !best.startsWith("https://"))
				best = new URL(base, best).toString();
			// Android blocks plain http; the servers we know answer on https too (e.g. MEK)
			if (best.startsWith("http://") && "https".equalsIgnoreCase(base.getProtocol()))
				best = "https://" + best.substring(7);
			return best;
		} catch (Exception e) {
			L.e("Cannot resolve search template from " + link.href, e);
			return knownSearchTemplate(link.href);
		}
	}

	/**
	 * Rovka Reader: search template of catalogs whose OpenSearch description is gone.
	 * Project Gutenberg's /catalog/osd-books.xml answers 404 (December 2026), its search feed still works.
	 */
	private static String knownSearchTemplate(String descriptionUrl) {
		if (descriptionUrl != null && descriptionUrl.toLowerCase().contains("gutenberg.org")) {
			L.i("search: using the built-in Project Gutenberg search template");
			return "https://www.gutenberg.org/ebooks/search.opds/?query={searchTerms}";
		}
		return null;
	}

	private static String xmlAttr(String tag, String name) {
		java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\b" + name + "\\s*=\\s*([\"'])(.*?)\\1",
				java.util.regex.Pattern.CASE_INSENSITIVE | java.util.regex.Pattern.DOTALL).matcher(tag);
		return m.find() ? m.group(2) : null;
	}

	private static String httpGetText(String url, String username, String password) throws IOException {
		return httpGetText(url, username, password, 5);
	}

	private static String httpGetText(String url, String username, String password, int redirectsLeft) throws IOException {
		HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
		try {
			conn.setConnectTimeout(30000);
			conn.setReadTimeout(30000);
			conn.setRequestProperty("User-Agent", USER_AGENT);
			if (username != null && username.length() > 0) {
				String raw = username + ":" + (password != null ? password : "");
				conn.setRequestProperty("Authorization", "Basic " + android.util.Base64.encodeToString(
						raw.getBytes(java.nio.charset.StandardCharsets.UTF_8), android.util.Base64.NO_WRAP));
			}
			int code = conn.getResponseCode();
			// Rovka Reader: HttpURLConnection does not follow a redirect from http to https
			// (the MEK's links are http, the server answers with a redirect to https)
			if ((code == 301 || code == 302 || code == 303 || code == 307 || code == 308) && redirectsLeft > 0) {
				String loc = conn.getHeaderField("Location");
				if (loc != null) {
					String next = new URL(new URL(url), loc).toString();
					L.d("HTTP " + code + " " + url + " -> " + next);
					return httpGetText(next, username, password, redirectsLeft - 1);
				}
			}
			if (code != 200) {
				L.w("HTTP " + code + " for " + url);
				return null;
			}
			try (InputStream in = conn.getInputStream()) {
				java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
				byte[] buf = new byte[8192];
				int n;
				while ((n = in.read(buf)) > 0)
					out.write(buf, 0, n);
				return new String(out.toByteArray(), java.nio.charset.StandardCharsets.UTF_8);
			}
		} finally {
			conn.disconnect();
		}
	}

	// ===== Rovka Reader: synchronous feed page download (search results, tag lists) =====

	public static class FeedPage {
		public final ArrayList<EntryInfo> entries = new ArrayList<>();
		public String nextUrl;
	}

	/** Downloads and parses one feed page. Network: call it off the GUI thread. Null on HTTP error. */
	public static FeedPage fetchFeedPage(String url, String username, String password) throws Exception {
		String xml = httpGetText(url, username, password);
		if (xml == null)
			return null;
		OPDSHandler h = new OPDSHandler(new URL(url));
		SAXParserFactory spf = SAXParserFactory.newInstance();
		spf.setValidating(false);
		spf.newSAXParser().parse(new ByteArrayInputStream(xml.getBytes(java.nio.charset.StandardCharsets.UTF_8)), h);
		FeedPage page = new FeedPage();
		page.entries.addAll(h.entries);
		if (h.docInfo.nextLink != null && h.docInfo.nextLink.href != null && !h.docInfo.nextLink.href.equals(url))
			page.nextUrl = h.docInfo.nextLink.href;
		return page;
	}

	public static String dirPath(String filePath) {
		int pos = filePath.lastIndexOf("/");
		if (pos < 0)
			return filePath;
		return filePath.substring(0, pos+1);
	}
	
	// Rovka Reader: short, readable format name from a MIME type (application/pdf -> PDF)
	public static String formatNameForMimeType(String type) {
		if (type == null)
			return "?";
		String s = type;
		int p = s.indexOf(';');
		if (p >= 0) s = s.substring(0, p);
		p = s.indexOf('/');
		if (p >= 0) s = s.substring(p + 1);
		p = s.indexOf('+');
		if (p >= 0) s = s.substring(0, p);
		if (s.startsWith("x-")) s = s.substring(2);
		p = s.lastIndexOf('.');
		if (p >= 0) s = s.substring(p + 1);
		return s.trim().toUpperCase();
	}

	// Rovka Reader: OPDS 1.0/1.1 and Stanza cover link relations
	static boolean isThumbnailRel(String rel) {
		return "http://opds-spec.org/image/thumbnail".equals(rel)
				|| "http://opds-spec.org/thumbnail".equals(rel)
				|| "x-stanza-cover-image-thumbnail".equals(rel);
	}

	static boolean isCoverRel(String rel) {
		return "http://opds-spec.org/image".equals(rel)
				|| "http://opds-spec.org/cover".equals(rel)
				|| "x-stanza-cover-image".equals(rel);
	}

	public static class LinkInfo {
		public String href;
		public String rel;
		public String title;
		public String type;
		public LinkInfo( URL baseURL, Attributes attributes ) {
			rel = attributes.getValue("rel");
			type = attributes.getValue("type");
			title = attributes.getValue("title");
			href = convertHref( baseURL, attributes.getValue("href") );
		}
		public static String convertHref( URL baseURL, String href ) {
			if ( href==null )
				return href;
			// Rovka Reader: an inline data: image (e.g. Gutenberg's generic book icon in its
			// search results) is not a downloadable link; turning it into a URL only gave 404s
			if ( href.regionMatches(true, 0, "data:", 0, 5) )
				return null;
			String port = "";
			if (baseURL.getPort() != 80 && baseURL.getPort() > 0)
				port = ":" + baseURL.getPort();
			String hostPort = baseURL.getHost() + port;
			if ( href.startsWith("//") )
				return baseURL.getProtocol() + ":" + href;
			if ( href.startsWith("/") )
				return baseURL.getProtocol() + "://" + hostPort + href;
			if ( !href.startsWith("http://") && !href.startsWith("https://") ) {
				return baseURL.getProtocol() + "://" + hostPort + dirPath(baseURL.getPath()) + "/" + href;
			}
			// Rovka Reader: if this feed was loaded over https, upgrade absolute http links
			// pointing to the same host to https (some servers, e.g. MEK, list http links
			// whose http address redirects to an unrelated site).
			if ("https".equalsIgnoreCase(baseURL.getProtocol()) && href.startsWith("http://")) {
				try {
					if (baseURL.getHost().equalsIgnoreCase(new URL(href).getHost()))
						return "https://" + href.substring(7);
				} catch (Exception ignored) {}
			}
			return href;
		}
		public boolean isValid() {
			return href!=null && href.length()!=0;
		}
		public int getPriority() {
			if ( type==null )
				return 0;
			DocumentFormat df = DocumentFormat.byMimeType(type);
			if ( rel!=null && rel.indexOf("acquisition")<0 && df!=DocumentFormat.FB2 && df!=DocumentFormat.EPUB)
				return 0;
			return df!=null ? df.getPriority() : 0;
		}
		@Override
		public String toString() {
			return "[ rel=" + rel + ", type=" + type
					+ ", title=" + title + ", href=" + href + "]";
		}
		
	}
	
	public static class AuthorInfo {
		public String name;
		public String uri;
	}
	
	public static class EntryInfo {
		public String id;
		public long updated;
		public String title="";
		public String content="";
		public String summary="";
		public LinkInfo link;
		public ArrayList<LinkInfo> links = new ArrayList<LinkInfo>();
		public String icon;
		public boolean iconIsThumbnail = false;
		public ArrayList<String> categories = new ArrayList<String>(); 
		public ArrayList<AuthorInfo> authors = new ArrayList<AuthorInfo>(); 
		public LinkInfo getBestAcquisitionLink() {
			LinkInfo best = null;
			int bestPriority = 0; 
			for ( LinkInfo link : links ) {
				//boolean isAcquisition = link.rel!=null && link.rel.indexOf("acquisition")>=0;
				int priority = link.getPriority();
				if (priority>0 && priority>bestPriority) {
					if ( link.getPriority()>0 && (best==null || best.getPriority()<link.getPriority()) ) {
						best = link;
						bestPriority = priority;
					}
				}
			}
			return best;
		}
		// Rovka Reader: acquisition link in a format the app cannot open (e.g. PDF)
		public LinkInfo getUnsupportedAcquisitionLink() {
			for ( LinkInfo link : links ) {
				if ( link.rel != null && link.rel.startsWith("http://opds-spec.org/acquisition")
						&& link.type != null && !link.type.startsWith("application/atom+xml")
						&& !link.type.startsWith("image/") )
					return link;
			}
			return null;
		}
		// ===== Rovka Reader: calibre-web puts "TAGS: a, b" / "SERIES: x [2]" lines in front of
		// the description; split them off once and offer them as tags / series =====
		private static final java.util.regex.Pattern META_LINE =
				java.util.regex.Pattern.compile("^([\\p{Lu} ]{3,30}):\\s*(.+)$");
		private static final java.util.regex.Pattern SERIES_NUMBER =
				java.util.regex.Pattern.compile("^(.*?)\\s*\\[(\\d+)(?:\\.\\d+)?\\]$");
		private boolean metaParsed = false;
		private String metaSeries;
		private int metaSeriesNumber;
		private int metaRating; // 0..5 stars (calibre "RATING:" line)
		private final ArrayList<String> allTags = new ArrayList<>();
		private String descriptionRaw;

		private static boolean isTagsLabel(String l) {
			return l.equals("TAGS") || l.startsWith("C\u00cdMKE") || l.equals("CATEGORIES") || l.equals("KATEG\u00d3RI\u00c1K");
		}

		private static boolean isSeriesLabel(String l) {
			return l.equals("SERIES") || l.startsWith("SOROZAT");
		}

		private void parseMeta() {
			if (metaParsed)
				return;
			metaParsed = true;
			for (String c : categories)
				if (c != null && c.trim().length() > 0 && !allTags.contains(c.trim()))
					allTags.add(c.trim());
			StringBuilder rest = new StringBuilder();
			String text = content != null ? content : "";
			for (String line : text.split("\n")) {
				java.util.regex.Matcher m = META_LINE.matcher(line.trim());
				if (rest.toString().trim().length() == 0 && m.matches()) {
					String label = m.group(1).trim().toUpperCase(java.util.Locale.ROOT);
					String value = m.group(2).trim();
					if (isTagsLabel(label)) {
						for (String tag : value.split(",")) {
							String t = tag.trim();
							if (t.length() > 0 && !allTags.contains(t))
								allTags.add(t);
						}
					} else if (label.equals("RATING") || label.startsWith("\u00c9RT\u00c9KEL")) {
						int stars = 0;
						for (int i = 0; i < value.length(); i++)
							if (value.charAt(i) == '\u2605')
								stars++;
						if (stars == 0) {
							try { stars = Math.round(Float.parseFloat(value.replace(',', '.'))); } catch (Exception ignored) {}
						}
						metaRating = Math.max(0, Math.min(5, stars));
					} else if (isSeriesLabel(label)) {
						java.util.regex.Matcher sm = SERIES_NUMBER.matcher(value);
						if (sm.matches()) {
							metaSeries = sm.group(1).trim();
							try { metaSeriesNumber = Integer.parseInt(sm.group(2)); } catch (Exception ignored) {}
						} else {
							metaSeries = value;
						}
					}
					continue; // other calibre fields (rating, publisher...) are not description text
				}
				rest.append(line).append('\n');
			}
			String r = rest.toString().trim();
			descriptionRaw = r.length() > 0 ? r : (summary != null && summary.trim().length() > 0 ? summary.trim() : null);
		}

		/** Series name from the feed (calibre "SERIES:" line), or null. */
		public String getSeriesName() { parseMeta(); return metaSeries; }
		public int getSeriesNumber() { parseMeta(); return metaSeriesNumber; }
		/** Rating as 5 stars (filled / empty), or null when the feed gives none. */
		public String getRatingStars() {
			parseMeta();
			if (metaRating <= 0)
				return null;
			StringBuilder b = new StringBuilder();
			for (int i = 0; i < 5; i++)
				b.append(i < metaRating ? '\u2605' : '\u2606');
			return b.toString();
		}
		/** Categories of the entry and calibre "TAGS:" together, without duplicates. */
		public ArrayList<String> getTags() { parseMeta(); return allTags; }
		/** Description without the metadata lines (may contain HTML), or null. */
		public String getDescriptionRaw() { parseMeta(); return descriptionRaw; }

		public String getAuthors() {
			if ( authors.size()==0 )
				return null;
			StringBuilder buf = new StringBuilder(100);
			for ( AuthorInfo a : authors ) {
				if ( buf.length()>0 )
					buf.append(", ");
				buf.append(a.name);
			}
			return buf.toString();
		}

		/** Rovka Reader: the authors as a book's authors field ('|' between them), so each stays one name. */
		public String getAuthorsField() {
			if ( authors.size()==0 )
				return null;
			StringBuilder buf = new StringBuilder(100);
			for ( AuthorInfo a : authors ) {
				if ( a.name == null || a.name.trim().length() == 0 )
					continue;
				if ( buf.length()>0 )
					buf.append('|');
				buf.append(a.name.trim());
			}
			return buf.length() > 0 ? buf.toString() : null;
		}
	}
	
	public static class OPDSHandler extends DefaultHandler {
		private URL url;
		private DocInfo docInfo = new DocInfo(); 
		private EntryInfo entryInfo = new EntryInfo(); 
		private ArrayList<EntryInfo> entries = new ArrayList<EntryInfo>(); 
		private Stack<String> elements = new Stack<String>();
		//private Attributes currentAttributes;
		private AuthorInfo authorInfo;
		private boolean insideFeed;
		private boolean insideEntry;
		private boolean insideEntryTitle;
		//private boolean singleEntry;
		private int level = 0;
		private int contentDepth = 0; // Rovka Reader: > 0 while inside an entry's <content>
		//2011-05-31T10:28:22+04:00
		private static SimpleDateFormat tsFormat = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZ"); 
		private static SimpleDateFormat tsFormat2 = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'");
		public OPDSHandler( URL url ) {
			this.url = url;
		}
		public void setUrl(URL url) {
			this.url = url;
		}
		private long parseTimestamp( String ts ) {
			if ( ts==null )
				return 0;
			ts = ts.trim();
			try {
				if ( ts.length()=="2010-01-10T10:01:10Z".length() )
					return tsFormat2.parse(ts).getTime();
				if ( ts.length()=="2011-11-11T11:11:11+67:87".length()&& ts.lastIndexOf(":")==ts.length()-3 ) {
					ts = ts.substring(0, ts.length()-3) + ts.substring(0, ts.length()-2);
					return tsFormat.parse(ts).getTime();
				}
				if ( ts.length()=="2011-11-11T11:11:11+6787".length()) {
					return tsFormat.parse(ts).getTime();
				}
			} catch (ParseException e) {
			}
			L.e("cannot parse timestamp " + ts);
			return 0;
		}
		
		@Override
		public void characters(char[] ch, int start, int length)
				throws SAXException {
			super.characters(ch, start, length);
			
			String s = new String( ch, start, length);
			// Rovka Reader: XHTML content (e.g. calibre-web: <content type="xhtml"><div><p>...)
			// - collect the text of every nested element, untrimmed: SAX splits text at
			// entities (&lt; &amp; ...), so the pieces must be joined exactly as they come
			if ( insideEntry && contentDepth > 0 && entryInfo != null ) {
				entryInfo.content = entryInfo.content + s;
				return;
			}
			s = s.trim();
			if (s.length()==0 || (s.length()==1 && s.charAt(0) == '\n') )
				return; // ignore empty line
			//L.d(tab() + "  {" + s + "}");
			String currentElement = elements.peek();
			if ( currentElement==null )
				return;
			if ( insideFeed ) {
				if ( "id".equals(currentElement) ) {
					if ( insideEntry )
						entryInfo.id = s;
					else
						docInfo.id = s;
				} else if ( "updated".equals(currentElement) ) {
					long ts = parseTimestamp(s);
					if ( insideEntry )
						entryInfo.updated = ts;
					else
						docInfo.updated = ts;
				} else if ( "title".equals(currentElement) ) {
					if ( !insideEntry ) {
						docInfo.title = s;
					} else {
						entryInfo.title = entryInfo.title + s;
					}
				} else if ( "summary".equals(currentElement) ) {
					if ( insideEntry )
						entryInfo.summary = entryInfo.summary + s;
				} else if ( "name".equals(currentElement) ) {
					if ( authorInfo != null )
						authorInfo.name = s;
				} else if ( "uri".equals(currentElement) ) {
					if ( authorInfo!=null )
						authorInfo.uri = s;
				} else if ( "icon".equals(currentElement) ) {
					if ( !insideEntry )
						docInfo.icon = s;
					else
						entryInfo.icon = s;
				} else if ( "link".equals(currentElement) ) {
					// rel, type, title, href
//					if ( !insideEntry )
//						docInfo.icon = s;
//					else
//						entryInfo.icon = s;
				} else if ( "content".equals(currentElement) ) {
					if ( insideEntry )
						entryInfo.content = entryInfo.content + s;
				} else if ( "subtitle".equals(currentElement) ) {
					if ( !insideEntry )
						docInfo.subtitle = s;
				} else if ( "language".equals(currentElement) ) {
					if ( !insideEntry )
						docInfo.language = s;
				} else if ( insideEntryTitle ) {
					if (entryInfo.title.length() > 0)
						entryInfo.title = entryInfo.title + " ";
					entryInfo.title = entryInfo.title + s;
				}
			}
		}

		@Override
		public void endDocument() throws SAXException {
			super.endDocument();
			if (EXTENDED_LOG) L.d("endDocument: " + entries.size() + " entries parsed");
			if (EXTENDED_LOG) 
				for ( EntryInfo entry : entries ) {
					L.d("   " + entry.title + " : " + entry.link.toString());
				}
		}

		private String tab() {
			if ( level<=1 )
				return "";
			StringBuffer buf = new StringBuffer(level*2);
			for ( int i=1; i<level; i++ )
				buf.append("  ");
			return buf.toString();
		}
		
		@Override
		public void startElement(String uri, String localName,
				String qName, Attributes attributes)
				throws SAXException {
			super.startElement(uri, localName, qName, attributes);
			if ( qName!=null && qName.length()>0 )
				localName = qName;
			level++;
			//L.d(tab() + "<" + localName + ">");
			//currentAttributes = attributes;
			elements.push(localName);
			if ( insideEntry && (contentDepth > 0 || "content".equals(localName)) )
				contentDepth++;
			//String currentElement = elements.peek();
			if ( !insideFeed && "feed".equals(localName) ) {
				insideFeed = true;
			} else if ( "entry".equals(localName) ) {
				if ( !insideFeed ) {
					insideFeed = true;
					//singleEntry = true;
				}
				insideEntry = true;
				entryInfo = new EntryInfo();
				contentDepth = 0;
			} else if ( "category".equals(localName) ) {
				if ( insideEntry ) {
					String category = attributes.getValue("label");
					if ( category!=null )
						entryInfo.categories.add(category);
				}
			} else if ( "id".equals(localName) ) {
				
			} else if ( "updated".equals(localName) ) {
				
			} else if ( "title".equals(localName) ) {
				insideEntryTitle = insideEntry;
			} else if ( "name".equals(localName) ) {

			} else if ( "link".equals(localName) ) {
				LinkInfo link = new LinkInfo(url, attributes);
				if ( link.isValid() && insideFeed ) {
					if (EXTENDED_LOG) L.d(tab()+link.toString());
					if ( insideEntry ) {
						if ( link.type!=null ) {
							entryInfo.links.add(link);
							int priority = link.getPriority();
							if ( link.type.startsWith("application/atom+xml") ) {
								if (entryInfo.link == null || !entryInfo.link.type.startsWith("application/atom+xml"))
									entryInfo.link = link;
							} else if ( isThumbnailRel(link.rel) && link.type.startsWith("image/") ) {
								// Rovka Reader: the thumbnail is preferred for the book list
								entryInfo.icon = link.href;
								entryInfo.iconIsThumbnail = true;
							} else if ( isCoverRel(link.rel) && link.type.startsWith("image/") ) {
								if (entryInfo.icon == null || !entryInfo.iconIsThumbnail)
									entryInfo.icon = link.href;
							} else if (priority>0 && (entryInfo.link==null || entryInfo.link.getPriority()<priority)) {
								entryInfo.link = link;
							}
						}
					} else {
						if ( "self".equals(link.rel) )
							docInfo.selfLink = link;
						else if ( "alternate".equals(link.rel) )
							docInfo.alternateLink = link;
						else if ( "next".equals(link.rel) )
							docInfo.nextLink = link;
						else if ( "search".equals(link.rel) ) {
							// prefer a direct Atom template over an OpenSearch description
							if (docInfo.searchLink == null || link.href.contains("{searchTerms}"))
								docInfo.searchLink = link;
						}
					}
				}
			} else if ( "author".equals(localName) ) {
				authorInfo = new AuthorInfo();
			}
		}
		
		@Override
		public void endElement(String uri, String localName,
				String qName) throws SAXException {
			super.endElement(uri, localName, qName);
			if ( qName!=null && qName.length()>0 )
				localName = qName;
			//L.d(tab() + "</" + localName + ">");
			//String currentElement = elements.peek();
			if ( contentDepth > 0 ) {
				contentDepth--;
				// paragraph-like elements end with a line break
				if ( contentDepth > 0 && entryInfo != null && ("p".equals(localName) || "div".equals(localName)
						|| "br".equals(localName) || "li".equals(localName)) && entryInfo.content.length() > 0
						&& !entryInfo.content.endsWith("\n") )
					entryInfo.content = entryInfo.content + "\n";
			}
			if ( insideFeed && "feed".equals(localName) ) {
				insideFeed = false;
			} else if ( "title".equals(localName) ) {
				insideEntryTitle = false;
			} else if ( "entry".equals(localName) ) {
				if ( !insideFeed || !insideEntry )
					throw new SAXException("unexpected element " + localName);
				// Rovka Reader: MEK menu titles carry a "(csak EPUB+PDF)" suffix - drop it
				if ( url != null && url.getHost() != null && url.getHost().toLowerCase().endsWith("mek.oszk.hu") && entryInfo.title != null )
					entryInfo.title = entryInfo.title.replaceAll("\\s*\\(csak [^)]*\\)\\s*$", "");
				if ( entryInfo.link!=null || entryInfo.getBestAcquisitionLink()!=null || entryInfo.getUnsupportedAcquisitionLink()!=null ) {
					entries.add(entryInfo);
				}
				insideEntry = false;
				entryInfo = null;
			} else if ( "author".equals(localName) ) {
				if (insideEntry) {
					if ( authorInfo!=null && authorInfo.name!=null )
						entryInfo.authors.add(authorInfo);
				}
				authorInfo = null;
			} 
			//currentAttributes = null;
			if ( level>0 )
				level--;
		}

		@Override
		public void startDocument() throws SAXException {
			// TODO Auto-generated method stub
			super.startDocument();
		}

	}
	
	public static class DownloadTask {
		final private CoolReader coolReader; 
		private URL url;
		private String username;
		private String password;
		final private String expectedType;
		final private String referer;
		final private String defaultFileName;
		final private DownloadCallback callback;
		private String progressMessage = "Dowloading...";
		private HttpURLConnection connection;
		private DelayedProgress delayedProgress;
		OPDSHandler handler;
		public DownloadTask(CoolReader coolReader, URL url, String defaultFileName, String expectedType, String referer, DownloadCallback callback, String username, String password) {
			this.url = url;
			this.coolReader = coolReader;
			this.callback = callback; 
			this.referer = referer;
			this.expectedType = expectedType;
			this.defaultFileName = defaultFileName;
			this.username = username;
			this.password = password;
			L.d("Created DownloadTask for " + url);
		}

		private static boolean hasCookiesFor(URL u) {
			try {
				CookieHandler h = CookieHandler.getDefault();
				if (!(h instanceof CookieManager)) return false;
				CookieStore store = ((CookieManager) h).getCookieStore();
				if (store == null) return false;
				URI uri = new URI(u.getProtocol(), u.getHost(), null, null);
				for (HttpCookie c : store.get(uri)) {
					if (!c.hasExpired()) return true;
				}
				// Fallback: any cookie at all (some servers set broader-domain cookies)
				return !store.getCookies().isEmpty();
			} catch (Throwable ignore) {
				return false;
			}
		}

		private void setProgressMessage( String url, int totalSize ) {
			progressMessage = coolReader.getString(org.coolreader.R.string.progress_downloading) + " " + url;
			if ( totalSize>0 )
				progressMessage = progressMessage + " (" + totalSize + ")";
		}
		// call in GUI thread only!
		private void hideProgress() {
			if ( progressShown && Services.getEngine() != null)
				Services.getEngine().hideProgress();
			if ( delayedProgress != null ) {
				delayedProgress.cancel();
				delayedProgress.hide();
			}
		}
		private String errorText(int resId, int code) {
			try {
				if (coolReader != null)
					return code != 0 ? coolReader.getString(resId, code) : coolReader.getString(resId);
			} catch (Exception ignore) {}
			return code != 0 ? ("Error " + code) : "Error occurred while reading OPDS catalog";
		}
		// Rovka Reader: erthetobb hibauzenet a HTTP valaszkod alapjan
		private String httpErrorMessage(int code) {
			int resId;
			if (code == 401 || code == 403)
				resId = org.coolreader.R.string.opds_error_auth;
			else if (code == 404 || code == 410)
				resId = org.coolreader.R.string.opds_error_not_found;
			else if (code == 429)
				resId = org.coolreader.R.string.opds_error_too_many;
			else if (code >= 500 && code < 600)
				resId = org.coolreader.R.string.opds_error_server;
			else
				resId = org.coolreader.R.string.opds_error_http;
			return errorText(resId, code);
		}
		private void onError(final String msg) {
			BackgroundThread.instance().executeGUI(() -> {
				hideProgress();
				callback.onError(msg);
			});
		}
		private void parseFeed( InputStream is ) throws Exception {
			try {
				if (handler==null)
					handler = new OPDSHandler(url);
				else
					handler.setUrl(url); // download next part
				String[] namespaces = new String[] { 
                        "access", "http://www.bloglines.com/about/specs/fac-1.0",
                        "admin", "http://webns.net/mvcb/",
                        "ag", "http://purl.org/rss/1.0/modules/aggregation/",
                        "annotate", "http://purl.org/rss/1.0/modules/annotate/",
                        "app", "http://www.w3.org/2007/app",
                        "atom", "http://www.w3.org/2005/Atom",
                        "audio", "http://media.tangent.org/rss/1.0/",
                        "blogChannel", "http://backend.userland.com/blogChannelModule",
                        "cc", "http://web.resource.org/cc/",
                        "cf", "http://www.microsoft.com/schemas/rss/core/2005",
                        "company", "http://purl.org/rss/1.0/modules/company",
                        "content", "http://purl.org/rss/1.0/modules/content/",
                        "conversationsNetwork", "http://conversationsnetwork.org/rssNamespace-1.0/",
                        "cp", "http://my.theinfo.org/changed/1.0/rss/",
                        "creativeCommons", "http://backend.userland.com/creativeCommonsRssModule",
                        "dc", "http://purl.org/dc/elements/1.1/",
                        "dcterms", "http://purl.org/dc/terms/",
                        "email", "http://purl.org/rss/1.0/modules/email/",
                        "ev", "http://purl.org/rss/1.0/modules/event/",
                        "feedburner", "http://rssnamespace.org/feedburner/ext/1.0",
                        "fh", "http://purl.org/syndication/history/1.0",
                        "foaf", "http://xmlns.com/foaf/0.1/",
                        "foaf", "http://xmlns.com/foaf/0.1",
                        "geo", "http://www.w3.org/2003/01/geo/wgs84_pos#",
                        "georss", "http://www.georss.org/georss",
                        "geourl", "http://geourl.org/rss/module/",
                        "g", "http://base.google.com/ns/1.0",
                        "gml", "http://www.opengis.net/gml",
                        "icbm", "http://postneo.com/icbm",
                        "image", "http://purl.org/rss/1.0/modules/image/",
                        "indexing", "urn:atom-extension:indexing",
                        "itunes", "http://www.itunes.com/dtds/podcast-1.0.dtd",
                        "kml20", "http://earth.google.com/kml/2.0",
                        "kml21", "http://earth.google.com/kml/2.1",
                        "kml22", "http://www.opengis.net/kml/2.2",
                        "l", "http://purl.org/rss/1.0/modules/link/",
                        "mathml", "http://www.w3.org/1998/Math/MathML",
                        "media", "http://search.yahoo.com/mrss/",
                        "openid", "http://openid.net/xmlns/1.0",
                        "opensearch10", "http://a9.com/-/spec/opensearchrss/1.0/",
                        "opensearch", "http://a9.com/-/spec/opensearch/1.1/",
                        "opml", "http://www.opml.org/spec2",
                        "rdf", "http://www.w3.org/1999/02/22-rdf-syntax-ns#",
                        "rdfs", "http://www.w3.org/2000/01/rdf-schema#",
                        "ref", "http://purl.org/rss/1.0/modules/reference/",
                        "reqv", "http://purl.org/rss/1.0/modules/richequiv/",
                        "rss090", "http://my.netscape.com/rdf/simple/0.9/",
                        "rss091", "http://purl.org/rss/1.0/modules/rss091#",
                        "rss1", "http://purl.org/rss/1.0/",
                        "rss11", "http://purl.org/net/rss1.1#",
                        "search", "http://purl.org/rss/1.0/modules/search/",
                        "slash", "http://purl.org/rss/1.0/modules/slash/",
                        "ss", "http://purl.org/rss/1.0/modules/servicestatus/",
                        "str", "http://hacks.benhammersley.com/rss/streaming/",
                        "sub", "http://purl.org/rss/1.0/modules/subscription/",
                        "svg", "http://www.w3.org/2000/svg",
                        "sx", "http://feedsync.org/2007/feedsync",
                        "sy", "http://purl.org/rss/1.0/modules/syndication/",
                        "taxo", "http://purl.org/rss/1.0/modules/taxonomy/",
                        "thr", "http://purl.org/rss/1.0/modules/threading/",
                        "thr", "http://purl.org/syndication/thread/1.0",
                        "trackback", "http://madskills.com/public/xml/rss/module/trackback/",
                        "wfw", "http://wellformedweb.org/CommentAPI/",
                        "wiki", "http://purl.org/rss/1.0/modules/wiki/",
                        "xhtml", "http://www.w3.org/1999/xhtml",
                        "xlink", "http://www.w3.org/1999/xlink",
                        "xrd", "xri://$xrd*($v*2.0)",
                        "xrds", "xri://$xrds"
				};
				for ( int i=0; i<namespaces.length-1; i+=2 )
					handler.startPrefixMapping(namespaces[i], namespaces[i+1]);
				SAXParserFactory spf = SAXParserFactory.newInstance();
				spf.setValidating(false);
//				spf.setNamespaceAware(true);
//				spf.setFeature("http://xml.org/sax/features/namespaces", false);
				SAXParser sp = spf.newSAXParser();
				//XMLReader xr = sp.getXMLReader();				
				sp.parse(is, handler);
			} catch (SAXException se) {
				L.e("sax error", se);
				throw se;
			} catch (IOException ioe) {
				L.e("sax parse io error", ioe);
				throw ioe;
			}
		}
		
		// Rovka Reader: earlier downloads of the same book (Name.epub, Name(1).epub, ...)
		private ArrayList<File> existingDownloads( File outDir, String fileName, String type, boolean isZip ) {
			ArrayList<File> result = new ArrayList<>();
			String[] se = stemAndExt(fileName, type, isZip);
			for (int i = 0; i < 50; i++) {
				File f = new File(outDir, se[0] + (i == 0 ? "" : "(" + i + ")") + "." + se[1]);
				if (f.isFile())
					result.add(f);
			}
			return result;
		}

		private static boolean sameContent( File a, File b ) {
			if (a.length() != b.length())
				return false;
			try (java.io.FileInputStream ia = new java.io.FileInputStream(a);
				 java.io.FileInputStream ib = new java.io.FileInputStream(b)) {
				byte[] ba = new byte[16384], bb = new byte[16384];
				for (;;) {
					int na = ia.read(ba);
					if (na <= 0)
						return true;
					int nb = 0;
					while (nb < na) {
						int r = ib.read(bb, nb, na - nb);
						if (r <= 0)
							return false;
						nb += r;
					}
					for (int i = 0; i < na; i++)
						if (ba[i] != bb[i])
							return false;
				}
			} catch (Exception e) {
				return false;
			}
		}

		private static String[] stemAndExt( String fileName, String type, boolean isZip ) {
			DocumentFormat fmt = type!=null ? DocumentFormat.byMimeType(type) : null;
			if ( fileName==null )
				fileName = "noname";
			String ext = null;
			if ( fileName.lastIndexOf(".")>0 ) {
				ext = fileName.substring(fileName.lastIndexOf(".")+1);
				fileName = fileName.substring(0, fileName.lastIndexOf("."));
			}
			fileName = Utils.transcribeFileName( fileName );
			if ( fmt!=null ) {
				if ( fmt==DocumentFormat.FB2 && isZip )
					ext = ".fb2.zip";
				else
					ext = fmt.getExtensions()[0].substring(1);
			}
			return new String[] { fileName, ext };
		}
		private File generateFileName( File outDir, String fileName, String type, boolean isZip ) {
			String[] se = stemAndExt(fileName, type, isZip);
			for (int i=0; i<1000; i++ ) {
				String fn = se[0] + (i==0 ? "" : "(" + i + ")") + "." + se[1];
				File f = new File(outDir, fn);
				if ( !f.exists() && !f.isDirectory() )
					return f;
			}
			return null;
		}
		private void downloadBook( final String type, final String url, InputStream is, int contentLength, final String fileName, final boolean isZip ) throws Exception {
			L.d("Download requested: " + type + " " + url + " " + contentLength);
			DocumentFormat fmt = DocumentFormat.byMimeType(type);
			if ( fmt==null ) {
				L.d("Download: unknown type " + type);
				throw new Exception("Unknown file type " + type);
			}
			final File outDir = BackgroundThread.instance().callGUI(new Callable<File>() {
				@Override
				public File call() throws Exception {
					return callback.onDownloadStart(type, url);
				}
			});
			if ( outDir==null ) {
				L.d("Cannot find writable location for downloaded file " + url);
				throw new Exception("Cannot save file " + url);
			}
			// Rovka Reader: a book that is already downloaded is opened from disk instead of
			// being saved again as Name(1).epub, Name(2).epub ... (one entry in recent books)
			final ArrayList<File> earlier = existingDownloads(outDir, fileName, type, isZip);
			if (contentLength > 0) {
				for (File f : earlier) {
					if (f.length() == contentLength) {
						L.d("Already downloaded (same size), opening " + f.getAbsolutePath());
						final File existing = f;
						BackgroundThread.instance().executeGUI(() -> callback.onDownloadEnd(type, url, existing));
						return;
					}
				}
			}
			final File outFile = generateFileName( outDir, fileName, type, isZip );
			if ( outFile==null ) {
				L.d("Cannot generate file name");
				throw new Exception("Cannot generate file name");
			}
			L.d("Creating file: " + outFile.getAbsolutePath());
			if ( outFile.exists() || !outFile.createNewFile() ) {
				L.d("Cannot create file " + outFile.getAbsolutePath());
				throw new Exception("Cannot create file");
			}
			
			L.d("Download started: " + outFile.getAbsolutePath());
//			long lastTs = System.currentTimeMillis(); 
//			int lastPercent = -1;
			boolean success = false;
			try (FileOutputStream os = new FileOutputStream(outFile)) {
				byte[] buf = new byte[16384];
				int totalWritten = 0;
				while (totalWritten<contentLength || contentLength==-1) {
					int bytesRead = is.read(buf);
					if ( bytesRead<=0 )
						break;
					os.write(buf, 0, bytesRead);
					totalWritten += bytesRead;
//					final int percent = totalWritten * 100 / contentLength;
//					long ts = System.currentTimeMillis(); 
//					if ( percent!=lastPercent && ts - lastTs > 1500 ) {
//						L.d("Download progress: " + percent + "%");
//						BackgroundThread.instance().postGUI(new Runnable() {
//							@Override
//							public void run() {
//								callback.onDownloadProgress(type, url, percent);
//							}
//						});
//					}
				}
				success = true;
			} finally {
				if ( !success ) {
					if ( outFile.exists() && outFile.isFile() ) {
						L.w("deleting unsuccessully downloaded file " + outFile);
						outFile.delete();
					}
				}
			}
			L.d("Download finished");
			// size was unknown before the download: drop the new copy if it is identical to an earlier one
			File result = outFile;
			for (File f : earlier) {
				if (sameContent(f, outFile)) {
					L.d("Downloaded file is identical to " + f.getAbsolutePath() + ", keeping the earlier copy");
					//noinspection ResultOfMethodCallIgnored
					outFile.delete();
					result = f;
					break;
				}
			}
			final File finalFile = result;
			BackgroundThread.instance().executeGUI(() -> callback.onDownloadEnd(type, url, finalFile));
		}
		public static int findSubstring( byte[]buf, String str ) {
			for ( int i=0; i<buf.length-str.length(); i++ ) {
				boolean found = true;
				for ( int j=0; j<str.length(); j++ )
					if ( str.charAt(j)!=buf[i+j] ) {
						found = false;
						break;
					}
				if ( found )
					return i;
			}
			return -1; // not found
		}

		public static String basicAuthHeader(String username, String password) {
			String b64 = Base64.encodeToString(
					(username + ":" + password).getBytes(java.nio.charset.StandardCharsets.UTF_8),
					Base64.NO_WRAP);
			return "Basic " + b64;
		}


		public void runInternal() {
			connection = null;

			boolean itemsLoadedPartially = false;
			boolean loadNext = false;

			do {
				try {
					setProgressMessage(url.toString(), -1);
					visited.add(url.toString());
					long startTimeStamp = System.currentTimeMillis();
					if (!partialDownloadCompleted) {
						if (delayedProgress != null)
							delayedProgress.cancel();
						delayedProgress = Services.getEngine().showProgressDelayed(0, progressMessage, PROGRESS_DELAY_MILLIS);
					}

					URL newURL = url;
					boolean useOrobotProxy = false;
					String host = url.getHost();
					if (host.endsWith(".onion"))
						useOrobotProxy = true;
					String oldAddress = url.toString();
					if (oldAddress.startsWith("orobot://")) {
						newURL = new URL("http://" + oldAddress.substring(9));
						useOrobotProxy = true;
						L.d("Converting url - " + oldAddress + " to " + newURL + " for using ORobot proxy");
					} else if (oldAddress.startsWith("orobots://")) {
						newURL = new URL("https://" + oldAddress.substring(10));
						useOrobotProxy = true;
						L.d("Converting url - " + oldAddress + " to " + newURL + " for using ORobot proxy");
					}

					Proxy proxy = null;
					System.setProperty("http.keepAlive", "false");
					if (useOrobotProxy) {
						proxy = new Proxy(Proxy.Type.HTTP, new InetSocketAddress("127.0.0.1", 8118));
						L.d("Using ORobot proxy: " + proxy);
					}

					// Ensure a shared CookieManager exists
					if (CookieHandler.getDefault() == null) {
						CookieHandler.setDefault(new CookieManager(null, CookiePolicy.ACCEPT_ALL));
					}

					URLConnection conn = proxy == null ? newURL.openConnection() : newURL.openConnection(proxy);
					if (conn instanceof HttpsURLConnection) {
						HttpsURLConnection https = (HttpsURLConnection) conn;
						TrustManager[] trustAllCerts = new TrustManager[]{new X509TrustManager() {
							public java.security.cert.X509Certificate[] getAcceptedIssuers() { return null; }
							public void checkClientTrusted(X509Certificate[] certs, String authType) { }
							public void checkServerTrusted(X509Certificate[] certs, String authType) { }
						}};
						final SSLContext sc = SSLContext.getInstance("SSL");
						sc.init(null, trustAllCerts, new java.security.SecureRandom());
						HttpsURLConnection.setDefaultSSLSocketFactory(sc.getSocketFactory());
						https.setHostnameVerifier((arg0, arg1) -> true);
					}

					if (!(conn instanceof HttpURLConnection)) {
						onError("Only HTTP supported");
						return;
					}

					connection = (HttpURLConnection) conn;
					connection.setRequestProperty("User-Agent", USER_AGENT);
					connection.setRequestProperty("Accept", "application/atom+xml,application/xml;q=0.9,text/xml;q=0.8,*/*;q=0.5");
					if (referer != null)
						connection.setRequestProperty("Referer", referer);
					connection.setInstanceFollowRedirects(true);
					connection.setUseCaches(false);

					// Check if we already have cookies for this host
					boolean haveSessionCookies = false;
					try {
						CookieHandler h = CookieHandler.getDefault();
						if (h instanceof CookieManager) {
							CookieStore store = ((CookieManager) h).getCookieStore();
							URI uri = new URI(newURL.getProtocol(), newURL.getHost(), null, null);
							for (HttpCookie c : store.get(uri)) {
								if (!c.hasExpired()) {
									haveSessionCookies = true;
									break;
								}
							}
						}
					} catch (Exception ignore) {}

					// Only send Basic auth if no session cookies exist
					if (!haveSessionCookies && username != null && !username.isEmpty()
							&& password != null && !password.isEmpty()) {
						connection.setRequestProperty("Authorization", basicAuthHeader(username, password));
						Authenticator.setDefault(new Authenticator() {
							@Override
							protected PasswordAuthentication getPasswordAuthentication() {
								return new PasswordAuthentication(username, password.toCharArray());
							}
						});
					}

					connection.setAllowUserInteraction(false);
					connection.setConnectTimeout(CONNECT_TIMEOUT);
					connection.setReadTimeout(READ_TIMEOUT);
					connection.setDoInput(true);

					// Read filename if present
					String fileName = null;
					String disp = connection.getHeaderField("Content-Disposition");
					if (disp != null) {
						for (String part : disp.split(";")) {
							part = part.trim();
							if (part.startsWith("filename=")) {
								fileName = part.substring(9).replace("\"", "");
								break;
							}
						}
					}

					int response = connection.getResponseCode();
					if (EXTENDED_LOG) L.d("Response: " + response);
					if (response == 301 || response == 302 || response == 307 || response == 303) {
						String redirect = connection.getHeaderField("Location");
						if (redirect == null) {
							onError("Invalid redirect " + response);
							return;
						}
						L.d("Redirecting to " + redirect);
						url = new URL(redirect);
						if (visited.contains(url.toString())) {
							onError("Duplicate redirect " + url);
							return;
						}
						loadNext = true;
						continue;
					}
					if (response != 200) {
						onError(httpErrorMessage(response));
						return;
					}

					if (cancelled)
						break;

					String contentType = connection.getContentType();
					String contentEncoding = connection.getContentEncoding();
					int contentLen = connection.getContentLength();
					if (EXTENDED_LOG) {
						L.d("Entity content length: " + contentLen);
						L.d("Entity content type: " + contentType);
						L.d("Entity content encoding: " + contentEncoding);
					}

					setProgressMessage(url.toString(), contentLen);
					InputStream is = connection.getInputStream();
					if (delayedProgress != null)
						delayedProgress.cancel();
					is = new ProgressInputStream(is, startTimeStamp, progressMessage, contentLen, 80);

					final int MAX_CONTENT_LEN_TO_BUFFER = 256 * 1024;
					boolean isZip = contentType != null && contentType.equals("application/zip");

					if (expectedType != null)
						contentType = expectedType;
					else if (contentLen > 0 && contentLen < MAX_CONTENT_LEN_TO_BUFFER) {
						byte[] buf = new byte[contentLen];
						if (is.read(buf) != contentLen) {
							onError("Wrong content length");
							return;
						}
						is.close();
						is = new ByteArrayInputStream(buf);
						if (findSubstring(buf, "<?xml version=") >= 0 && findSubstring(buf, "<feed") >= 0)
							contentType = "application/atom+xml";
					}

					if (contentType.startsWith("application/atom+xml")) {
						if (EXTENDED_LOG) L.d("Parsing feed");
						int entriesBefore = handler != null ? handler.entries.size() : 0; // no handler before the first page
						parseFeed(is);
						itemsLoadedPartially = true;

						// Rovka Reader: a next page given as plain "application/atom+xml" (the MEK) is
						// followed too; a page that brought no books ends the paging (the MEK's
						// popularity list links to empty pages without end)
						if (handler.docInfo.nextLink != null && handler.docInfo.nextLink.type != null
								&& handler.docInfo.nextLink.type.startsWith("application/atom+xml")
								&& handler.entries.size() > entriesBefore) {
							if (handler.entries.size() < MAX_OPDS_ITEMS) {
								// Rovka Reader: the next page is not downloaded right away,
								// only when the list is scrolled near its end (loadMore())
								URL next = new URL(handler.docInfo.nextLink.href);
								if (!visited.contains(next.toString())) {
									pendingNextUrl = next;
									L.d("Next part available, loaded on scroll: " + next);
								}
								loadNext = false;
							} else {
								L.d("Max item count reached: " + handler.entries.size());
								loadNext = false;
							}
						} else {
							if (handler.docInfo.nextLink != null && handler.entries.size() == entriesBefore)
								L.d("Empty page, paging stopped: " + url);
							loadNext = false;
						}

					} else {
						if (fileName == null)
							fileName = defaultFileName;
						L.d("Downloading book: " + contentEncoding);
						downloadBook(contentType, url.toString(), is, contentLen, fileName, isZip);
						hideProgress();
						loadNext = false;
						itemsLoadedPartially = false;
					}

				} catch (Exception e) {
					L.e("Exception while trying to open URI " + url.toString(), e);
					if (progressShown)
						Services.getEngine().hideProgress();
					onError(errorText(e instanceof java.io.IOException
							? org.coolreader.R.string.opds_error_network
							: org.coolreader.R.string.opds_error_read, 0));
					break;
				} finally {
					if (connection != null) {
						try {
							connection.disconnect();
						} catch (Exception ignore) {}
					}
				}

				partialDownloadCompleted = true;

				if (loadNext && !cancelled) {
					if (progressShown)
						Services.getEngine().hideProgress();
					final ArrayList<EntryInfo> entries = new ArrayList<>(handler.entries);
					BackgroundThread.instance().executeGUI(() -> {
						L.d("Parsing is partially complete. " + handler.entries.size() + " entries found -- updating view");
						if (!callback.onEntries(handler.docInfo, entries))
							cancel();
					});
				}

			} while (loadNext && !cancelled);

			if (delayedProgress != null)
				delayedProgress.cancel();
			hideProgress();

			if (itemsLoadedPartially && !cancelled) {
				BackgroundThread.instance().executeGUI(() -> {
					L.d("Parsing finished successfully. " + handler.entries.size() + " entries found");
					hideProgress();
					if (!callback.onFinish(handler.docInfo, handler.entries))
						cancel();
				});
			}
		}

		public void run() {
			BackgroundThread.instance().postBackground(() -> {
				try {
					runInternal();
				} catch ( Exception e ) {
					L.e("exception while opening OPDS", e);
				} finally {
					loadingMore = false;
				}
			});
		}

		// Rovka Reader: page-by-page loading of long catalogs
		private final HashSet<String> visited = new HashSet<>();
		private volatile URL pendingNextUrl = null;
		private volatile boolean loadingMore = false;

		/** True if the feed has a next page that has not been downloaded yet. */
		public boolean hasMore() {
			return pendingNextUrl != null && !loadingMore;
		}

		/** Downloads the next page of the feed; the entries arrive through the same callback. */
		public synchronized void loadMore() {
			if (pendingNextUrl == null || loadingMore)
				return;
			L.d("Loading next part: " + pendingNextUrl);
			url = pendingNextUrl;
			pendingNextUrl = null;
			loadingMore = true;
			// the task may have been cancelled when another catalog page was opened in between
			cancelled = false;
			currentTask = this;
			run();
		}

		public void cancel() {
			if (!cancelled) {
				L.d("cancelling current download task");
				cancelled = true;
			}
		}

		volatile private boolean cancelled = false;
		
		private boolean progressShown = false;
		
		private boolean partialDownloadCompleted = false;
	
		public class ProgressInputStream extends InputStream {

			private static final int TIMEOUT = 1500;  
			
			private final InputStream sourceStream;
			private final int totalSize;
			private final String progressMessage;
			private long lastUpdate;
			private int lastPercent;
			private int maxPercentToStartShowingProgress;
			private int bytesRead;
			
			public ProgressInputStream( InputStream sourceStream, long startTimeStamp, String progressMessage, int totalSize, int maxPercentToStartShowingProgress ) {
				this.sourceStream = sourceStream;
				this.totalSize = totalSize;
				this.maxPercentToStartShowingProgress = maxPercentToStartShowingProgress * 100;
				this.progressMessage = progressMessage;
				this.lastUpdate = startTimeStamp;
				this.bytesRead = 0;
			}

			private void updateProgress() {
				long ts = System.currentTimeMillis();
				long delay = ts - lastUpdate;
				if ( delay > TIMEOUT ) {
					lastUpdate = ts;
					int percent = 0;
					if ( totalSize>0 ) {
						percent = bytesRead * 100 / totalSize * 100;
					}
					if ( !partialDownloadCompleted && (!progressShown || percent!=lastPercent) && (progressShown || percent<maxPercentToStartShowingProgress || delay > TIMEOUT*2 ) ) {
						Services.getEngine().showProgress(percent, progressMessage);
						lastPercent = percent;
						progressShown = true;
					}
				}
					
			}
			
			@Override
			public int read() throws IOException {
				bytesRead++;
				updateProgress();
				return sourceStream.read();
			}

			@Override
			public void close() throws IOException {
				super.close();
			}
		}
		
	}
	private static DownloadTask currentTask;
	public static DownloadTask create(CoolReader coolReader, URL uri, String defaultFileName, String expectedType, String referer, DownloadCallback callback, String username, String password) {
		if (currentTask != null)
			currentTask.cancel();
		final DownloadTask task = new DownloadTask(coolReader, uri, defaultFileName, expectedType, referer, callback, username, password);
		currentTask = task;
		return task;
	}

	static class SubstTable {
		private final int startChar;
		private final String[] replacements;
		public SubstTable( int startChar, String[] replacements ) {
			this.startChar = startChar;
			this.replacements = replacements;
		}
		boolean isInRange( char ch ) {
			return ch>=startChar && ch<startChar + replacements.length;
		}
		String get( char ch ) {
			return (ch>=startChar && ch<startChar + replacements.length) ? replacements[ch - startChar] : "";
		}
	}
	
	public static final int PROGRESS_DELAY_MILLIS = 2000;
	public static final int MAX_OPDS_ITEMS = 1000;
}
