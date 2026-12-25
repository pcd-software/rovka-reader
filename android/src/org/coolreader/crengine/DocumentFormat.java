/*
 * CoolReader for Android
 * Copyright (C) 2010-2012 Vadim Lopatin <coolreader.org@gmail.com>
 * Copyright (C) 2019,2020 Aleksey Chernov <valexlin@gmail.com>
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

import org.coolreader.R;

public enum DocumentFormat {
	/// lvtinydom.h: source document formats
	// Add new types of formats only at the end of this enum to save the correct format number in the history file/database!
	//typedef enum {
	NONE("fb2.css", R.raw.fb2, R.drawable.cr3_browser_book, false, false, 0, 
			new String[] {},
			new String[] {}),// doc_format_none,
	FB2("fb2.css", R.raw.fb2, R.drawable.cr3_browser_book_fb2, true, true, 12,
			new String[] {".fb2", ".fb2.zip"},
			new String[] {"application/fb2+zip"}), // doc_format_fb2,
	FB3("fb3.css", R.raw.fb3, R.drawable.cr3_browser_book_fb3, true, true, 11,
			new String[] {".fb3" },
			new String[] {"application/fb3"}), // doc_format_fb3,
	TXT("txt.css", R.raw.txt, R.drawable.cr3_browser_book_txt, false, false, 3,
			new String[] {".txt", ".tcr", ".pml"},
			new String[] {"text/plain"}), // doc_format_txt,
	// Rovka Reader: RTF support removed; entry kept only to preserve format numbering
	RTF("htm.css", R.raw.htm, R.drawable.cr3_browser_book, false, false, 0,
			new String[] {},
			new String[] {}), // doc_format_rtf,
	// Rovka Reader: EPUB has the highest priority when an OPDS entry offers several formats
	EPUB("epub.css", R.raw.epub, R.drawable.cr3_browser_book_epub, true, true, 13,
			new String[] {".epub"},
			new String[] {"application/epub+zip"}),// doc_format_epub,
	HTML("htm.css", R.raw.htm, R.drawable.cr3_browser_book_html, false, false, 9,
			new String[] {".htm", ".html", ".shtml", ".xhtml"},
			new String[] {"text/html"}),// doc_format_html,
	TXT_BOOKMARK("fb2.css", R.raw.fb2, R.drawable.cr3_browser_book_fb2, false, false, 0, 
			new String[] {".txt.bmk"},
			new String[] {}), // doc_format_txt_bookmark, // coolreader TXT format bookmark
	// Rovka Reader: CHM support removed; entry kept only to preserve format numbering
	CHM("htm.css", R.raw.htm, R.drawable.cr3_browser_book, false, false, 0,
			new String[] {},
			new String[] {}), //  doc_format_chm,
	// Rovka Reader: DOC (antiword) support removed; entry kept only to preserve format numbering
	DOC("htm.css", R.raw.htm, R.drawable.cr3_browser_book, false, false, 0,
			new String[] {},
			new String[] {}), // doc_format_doc,
	DOCX("docx.css", R.raw.docx, R.drawable.cr3_browser_book_doc, true, false, 6,
			new String[] {".docx"},
			new String[] {}), // doc_format_docx,
	PDB("htm.css", R.raw.htm, R.drawable.cr3_browser_book_pdb, false, true, 2,
			new String[] {".mobi", ".prc", ".azw", ".pdb"},
			new String[] {"application/x-mobipocket-ebook", "application/x-mobi8-ebook", "application/x-pilot-prc"}), // doc_format_txt/html/...,
	ODT("docx.css", R.raw.docx, R.drawable.cr3_browser_book_odt, true, false, 7,
			new String[] {".odt"},
			new String[] {"application/vnd.oasis.opendocument.text"}), // doc_format_odt,
	;
	// don't forget update getDocFormatName() when changing this enum
	// Add new types of formats only at the end of this enum to save the correct format number in the history file/database!
	//} doc_format_t;
	
	public String getCssName()
	{
		return cssFileName;
	}
	
	public int getPriority()
	{
		return priority;
	}
	
	public String[] getExtensions()
	{
		return extensions;
	}
	
	public int getCSSResourceId()
	{
		return cssResourceId;
	}
	
	public int getIconResourceId()
	{
		return iconResourceId;
	}
	
	public String[] getMimeFormats()
	{
		return mimeFormats;
	}
	
	public String getMimeFormat()
	{
		return mimeFormats.length>0 ? mimeFormats[0] : null;
	}
	
	public boolean canParseProperties()
	{
		return canParseProperties;
	}
	
	public boolean canParseCoverpages()
	{
		return canParseCoverpages;
	}
	
	public boolean needCoverPageCaching()
	{
		return this == FB2;
	}
	
	public static DocumentFormat byId( int i )
	{
		if ( i>=0 && i<DocumentFormat.values().length )
			return values()[i];
		return null;
	}
	
	public boolean matchExtension( String filename )
	{
		for ( String ext : extensions )
			if ( filename.endsWith(ext) )
				return true;
		return false;
	}
	
	public boolean matchMimeType( String type )
	{
		for ( String s : mimeFormats ) {
			if ( type.equals(s) || type.startsWith(s+";"))
				return true;
		}
		return false;
	}
	
	public static DocumentFormat byExtension( String filename )
	{
		String s = filename.toLowerCase();
		for ( int i=0; i<DocumentFormat.values().length; i++ )
			if ( values()[i].matchExtension(s))
				return values()[i];
		return null;
	}
	
	public static DocumentFormat byMimeType( String format )
	{
		if ( format==null )
			return null;
		String s = format.toLowerCase();
		for ( int i=0; i<DocumentFormat.values().length; i++ )
			if ( values()[i].matchMimeType(s))
				return values()[i];
		return null;
	}

	public static String getSupportedExtension( String filename ) {
		String s = filename.toLowerCase();
		for ( int i=0; i<DocumentFormat.values().length; i++ ) {
			for ( String ext : values()[i].extensions ) {
				if (s.endsWith(ext))
					return ext;
			}
		}
		return null;
	}

	private DocumentFormat( String cssFileName, int cssResourceId, int iconResourceId, boolean canParseProperties, boolean canParseCoverpages, int priority, String extensions[], String mimeFormats[] )
	{
		this.cssFileName = cssFileName;
		this.cssResourceId = cssResourceId;
		this.iconResourceId = iconResourceId;
		this.extensions = extensions;
		this.canParseProperties = canParseProperties;
		this.canParseCoverpages = canParseCoverpages;
		this.mimeFormats = mimeFormats;
		this.priority = priority;
	}
	final private String cssFileName;
	final private int cssResourceId;
	final private int iconResourceId;
	final private String[] extensions;
	final boolean canParseProperties;
	final boolean canParseCoverpages;
	final private String[] mimeFormats;
	final private int priority;
}
