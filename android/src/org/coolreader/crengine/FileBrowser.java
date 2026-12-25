/*
 * CoolReader for Android
 * Copyright (C) 2010-2014 Vadim Lopatin <coolreader.org@gmail.com>
 * Copyright (C) 2012 Michael Berganovsky <mike0berg@gmail.com>
 * Copyright (C) 2012 Jeff Doozan <jeff@doozan.com>
 * Copyright (C) 2013 Alexey Kabelitskiy <akabelytskyi@hmstn.com>
 * Copyright (C) 2018,2020,2021 Aleksey Chernov <valexlin@gmail.com>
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

import android.content.Context;
import android.view.ContextMenu;
import android.view.GestureDetector;
import android.view.GestureDetector.SimpleOnGestureListener;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.Adapter;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import org.coolreader.CoolReader;
import org.coolreader.R;
import org.coolreader.crengine.OPDSUtil.DocInfo;
import org.coolreader.crengine.OPDSUtil.DownloadCallback;
import org.coolreader.crengine.OPDSUtil.EntryInfo;
import org.coolreader.db.CRDBService;

import java.io.File;
import java.net.MalformedURLException;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collection;

public class FileBrowser extends LinearLayout implements FileInfoChangeListener {

	public static final Logger log = L.create("fb");
	
	Engine mEngine;
	Scanner mScanner;
	Scanner.ScanControl mScanControl;
	CoolReader mActivity;
	LayoutInflater mInflater;
	History mHistory;
	ListView mListView;
	boolean mHideEmptyGenres;

	public static final int MAX_SUBDIR_LEN = 32;
	
	private class FileBrowserListView extends BaseListView {

		public FileBrowserListView(Context context) {
			super(context, true);
	        setLongClickable(true);
	        //registerForContextMenu(this);
	        //final FileBrowser _this = this;
	        setFocusable(true);
	        setFocusableInTouchMode(true);
	        requestFocus();
	        
	        setOnItemLongClickListener((arg0, arg1, position, id) -> {
				log.d("onItemLongClick("+position+")");
				//return super.performItemClick(view, position, id);
				FileInfo item = (FileInfo) getAdapter().getItem(position);
				if ( item==null )
					return false;
				//openContextMenu(_this);
				//mActivity.loadDocument(item);
				selectedItem = item;

				boolean bookInfoDialogEnabled = true; // TODO: it's for debug
				if (!item.isDirectory && !item.isOPDSBook() && bookInfoDialogEnabled) {
					// Rovka Reader: the book details (with "Edit" there), like on the home screen
					new BookDetailsDialog(mActivity, BookDetailsDialog.forLocal(mActivity, item, false)).show();
					return true;
				}

				// Rovka Reader: a bottom sheet with what can be done with this item (no navigation items)
				showItemSheet(item);
				return true;
			});
			setChoiceMode(CHOICE_MODE_SINGLE);
		}
		
		@Override
		public boolean performItemClick(View view, int position, long id) {
			log.d("performItemClick("+position+")");
			//return super.performItemClick(view, position, id);
			FileInfo item = (FileInfo) getAdapter().getItem(position);
			if ( item==null )
				return false;
			if ( item.isDirectory ) {
				showDirectory(item, null);
				return true;
			}
			if (item.isOPDSBook())
				showOPDSBookDetails(item); // Rovka Reader: details first, download from there
			else if (item.isOPDSDir())
				showOPDSDir(item, null);
			else
				mActivity.loadDocument(item, true);
			return true;
		}

		@Override
		public boolean onKeyDown(int keyCode, KeyEvent event) {
			//log.d("FileBrowser.ListView.onKeyDown(" + keyCode + ")");
			if (keyCode == KeyEvent.KEYCODE_BACK) {
				if ( isRootDir() ) {
					mActivity.showRootWindow();
//					if (mActivity.isBookOpened()) {
//						mActivity.showReader();
//						return true;
//					} else
//						return super.onKeyDown(keyCode, event);
				}
				showParentDirectory();
				return true;
			}
			if (keyCode == KeyEvent.KEYCODE_SEARCH) {
				showFindBookDialog();
				return true;
			}
			return super.onKeyDown(keyCode, event);
		}

		@Override
		public void setSelection(int position) {
			super.setSelection(position);
		}
		
	}

	private void invalidateAdapter(final FileListAdapter adapter) {
		adapter.notifyInvalidated();
	}
	
	CoverpageManager.CoverpageReadyListener coverpageListener;
	public FileBrowser(CoolReader activity, Engine engine, Scanner scanner, History history, boolean hideEmptyGenres) {
		super(activity);
		this.mActivity = activity;
		this.mEngine = engine;
		this.mScanner = scanner;
		this.mScanControl = new Scanner.ScanControl();
		this.mInflater = LayoutInflater.from(activity);// activity.getLayoutInflater();
		this.mHistory = history;
		this.mCoverpageManager = Services.getCoverpageManager();
		this.mHideEmptyGenres = hideEmptyGenres;

		coverpageListener = files -> {
			if (currDirectory == null)
				return;
			boolean found = false;
			for (CoverpageManager.ImageItem file : files) {
				if (currDirectory.findItemByPathName(file.file.getPathName()) != null)
					found = true;
			}
			if (found) // && mListView.getS
				invalidateAdapter(currentListAdapter);
		};
		this.mCoverpageManager.addCoverpageReadyListener(coverpageListener);
		super.onAttachedToWindow();
		
		setLayoutParams(new LayoutParams(LayoutParams.FILL_PARENT, LayoutParams.FILL_PARENT));
		createListView(true);
		history.addListener(this);
		scanner.addListener(this);
		showDirectory( null, null );

	}

	public void setHideEmptyGenres(boolean value) {
		mHideEmptyGenres = value;
		if (null != currDirectory && (currDirectory.isBooksByGenreDir() || currDirectory.isBooksByGenreRoot())) {
			// update
			showDirectory(currDirectory, null);
		}
	}

	public void onClose() {
		mScanControl.stop();
		this.mCoverpageManager.removeCoverpageReadyListener(coverpageListener);
		coverpageListener = null;
		super.onDetachedFromWindow();
	}

	public void stopCurrentScan() {
		mScanControl.stop();
	}

	public CoverpageManager getCoverpageManager() {
		return mCoverpageManager;
	}
	private CoverpageManager mCoverpageManager;
	
	private ProgressPopup progress;
	private void createListView(boolean recreateAdapter) {
		if (progress != null)
			progress.hide();
		mListView = new FileBrowserListView(mActivity);
		final GestureDetector detector = new GestureDetector(new MyGestureListener());
		mListView.setOnTouchListener((v, event) -> {
			try {
				return detector.onTouchEvent(event);
			} catch (Exception e) {
				L.e("Exception in onTouch", e);
				return false;
			}
		});
		if (currentListAdapter == null || recreateAdapter) {
			currentListAdapter = new FileListAdapter();
			mListView.setAdapter(currentListAdapter);
		} else {
			currentListAdapter.notifyDataSetChanged();
		}
		mListView.setLayoutParams(new LayoutParams(LayoutParams.FILL_PARENT, LayoutParams.FILL_PARENT));
		mListView.setCacheColorHint(0);
		// Rovka Reader: rows are rounded cards on the plain background, with gaps instead of lines
		rovkaUi = RovkaUi.of(mActivity);
		mListView.setBackgroundColor(rovkaUi.bg);
		mListView.setDivider(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
		mListView.setDividerHeight(rovkaUi.dp(8));
		mListView.setPadding(rovkaUi.dp(16), rovkaUi.dp(8), rovkaUi.dp(16), rovkaUi.dp(16));
		mListView.setClipToPadding(false);
		mListView.setSelector(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
		mListView.setOnScrollListener(new AbsListView.OnScrollListener() {
			@Override
			public void onScrollStateChanged(AbsListView view, int scrollState) { }
			@Override
			public void onScroll(AbsListView view, int firstVisibleItem, int visibleItemCount, int totalItemCount) {
				updateVisibleCovers(firstVisibleItem, visibleItemCount);
			}
		});
		//mListView.setBackgroundResource(R.drawable.background_tiled_light);
		removeAllViews();
		addView(mListView);
		mListView.setVisibility(VISIBLE);
		progress = new ProgressPopup(mActivity, mListView);
	}
	
	public void onThemeChanged() {
		createListView(true);
		currentListAdapter.notifyDataSetChanged();
	}
	
	FileInfo selectedItem = null;
	
	public boolean onContextItemSelected(MenuItem item) {
		return runItemAction(item.getItemId());
	}

	/** Rovka Reader: the long press sheet of a folder, a catalog or a catalog entry. */
	private void showItemSheet(FileInfo item) {
		java.util.ArrayList<ActionSheet.Item> items = new java.util.ArrayList<>();
		String sub;
		if (item.isOPDSBook()) {
			showOPDSBookDetails(item);
			return;
		} else if (currDirectory != null && currDirectory.isOPDSRoot() && item.isOPDSDir()) {
			sub = mActivity.getString(R.string.menu_title_catalog);
			items.add(sheetItem(R.drawable.rovka_rm_arrow_right, R.string.mi_catalog_open, false, R.id.catalog_open));
			items.add(sheetItem(R.drawable.rovka_ic_note, R.string.mi_catalog_edit, false, R.id.catalog_edit));
			items.add(sheetItem(R.drawable.rovka_rm_plus, R.string.mi_catalog_add, false, R.id.catalog_add));
			items.add(sheetItem(R.drawable.rovka_rm_delete, R.string.mi_catalog_delete, true, R.id.catalog_delete));
		} else if (item.isDirectory && !item.isOPDSDir()) {
			sub = mActivity.getString(R.string.context_menu_title_folder);
			// Rovka Reader: only the library's own groups (an author, a series...) - no real folders
			items.add(sheetItem(R.drawable.rovka_rm_arrow_right, R.string.mi_folder_open, false, R.id.folder_open));
		} else {
			return;
		}
		String name = item.title != null && item.title.trim().length() > 0 ? item.title.trim() : item.getFileNameToDisplay();
		ActionSheet.showItems(mActivity, name, sub, items);
	}

	private ActionSheet.Item sheetItem(int icon, int label, boolean danger, final int actionId) {
		return new ActionSheet.Item(icon, mActivity.getString(label), danger, () -> runItemAction(actionId));
	}

	private boolean runItemAction(int actionId) {
		
		if ( selectedItem==null )
			return false;
			
		switch (actionId) {
		case R.id.book_open:
			log.d("book_open menu item selected");
			if ( selectedItem.isOPDSBookPage() )
				showOPDSBookDetails(selectedItem);
			else if ( selectedItem.isOPDSUnsupportedBook() )
				showUnsupportedOPDSBook(selectedItem);
			else if ( selectedItem.isOPDSDir() || selectedItem.isOPDSBook() )
				showOPDSDir(selectedItem, null);
			else
				mActivity.loadDocument(selectedItem, true);
			return true;
		case R.id.book_sort_order:
			mActivity.showToast("Sorry, sort order selection is not yet implemented");
			return true;
		case R.id.book_recent_books:
			showRecentBooks();
			return true;
		case R.id.book_opds_root:
			showOPDSRootDirectory();
			return true;
		case R.id.book_root:
			showRootDirectory();
			return true;
		case R.id.book_back_to_reading:
			if (mActivity.isBookOpened())
				mActivity.showReader();
			else
				mActivity.showToast("No book opened");
			return true;
		case R.id.book_delete:
			log.d("book_delete menu item selected");
			mActivity.askDeleteBook(selectedItem);
			return true;
		case R.id.book_recent_goto:
			log.d("book_recent_goto menu item selected");
			showDirectory(selectedItem, selectedItem);
			return true;
		case R.id.book_recent_remove:
			log.d("book_recent_remove menu item selected");
			mActivity.askDeleteRecent(selectedItem);
			return true;
		case R.id.catalog_add:
			log.d("catalog_add menu item selected");
			mActivity.editOPDSCatalog(null);
			return true;
		case R.id.catalog_delete:
			log.d("catalog_delete menu item selected");
			mActivity.askDeleteCatalog(selectedItem);
			return true;
		case R.id.catalog_edit:
			log.d("catalog_edit menu item selected");
			mActivity.editOPDSCatalog(selectedItem);
			return true;
		case R.id.catalog_open:
			log.d("catalog_open menu item selected");
			showOPDSDir(selectedItem, null);
			return true;
        case R.id.folder_open:
            log.d("folder_open menu item selected");
            showDirectory(selectedItem, null);
            return true;
		}
		return false;
	}

    public void refreshOPDSRootDirectory(final boolean showInBrowser) {
		final FileInfo opdsRoot = mScanner.getOPDSRoot();
		if (opdsRoot != null) {
			mActivity.getDB().loadOPDSCatalogs(catalogs -> {
				opdsRoot.clear();
				for (FileInfo f : catalogs)
					opdsRoot.addDir(f);
				if (showInBrowser || (currDirectory!=null && currDirectory.isOPDSRoot()))
					showDirectory(opdsRoot, null);
			});
		}
	}
	
	public void refreshDirectory(FileInfo dir, FileInfo selected) {
		if (dir.isSpecialDir()) {
			if (dir.isOPDSRoot())
				refreshOPDSRootDirectory(false);
		} else {
			if (dir.pathNameEquals(currDirectory))
				showDirectory(currDirectory, selected);
		}
	}

	/** Rovka Reader: takes a deleted book off the list on screen (and the list it came from). */
	public void onBookDeleted(FileInfo book) {
		if (currDirectory == null || book == null || book.getPathName() == null)
			return;
		FileInfo found = currDirectory.findItemByPathName(book.getPathName());
		if (found == null)
			return;
		currDirectory.removeChild(found);
		if (currentListAdapter != null)
			currentListAdapter.notifyDataSetChanged();
	}

	/** Rovka Reader: a book's reading state / rating changed: a list made from those is loaded again. */
	public void onBookMarksChanged() {
		FileInfo d = currDirectory;
		if (d == null)
			return;
		if (d.isBooksByStateFinishedRoot() || d.isBooksByStateReadingRoot() || d.isBooksByStateToReadRoot()
				|| d.isBooksByRatingRoot() || d.isBooksByFavoritesRoot())
			showDirectory(d, null);
	}

	/** Rovka Reader: a book taken out of the favorites leaves the favorites list at once. */
	public void onBookFavoriteChanged(FileInfo book) {
		if (book == null || book.isFavorite() || currDirectory == null || !currDirectory.isBooksByFavoritesRoot())
			return;
		onBookDeleted(book);
	}

	public void showParentDirectory()
	{
		if (currDirectory == null || currDirectory.parent == null || currDirectory.parent.isRootDir()) {
			mScanControl.stop();
			// Rovka Reader: the library's lists go back to the library, catalogs to the home screen
			if (currDirectory != null && !currDirectory.isOPDSRoot() && !currDirectory.isOPDSDir())
				mActivity.showLibrary();
			else
				mActivity.showRootWindow();
		} else
			showDirectory(currDirectory.parent, currDirectory);
	}
	
	boolean mInitStarted = false;
	public void init()
	{
		if ( mInitStarted )
			return;
		log.e("FileBrowser.init() called");
		mInitStarted = true;
		
		//showDirectory( mScanner.mRoot, null );
		mListView.setSelection(0);
	}
	
	private FileInfo currDirectory;

	public boolean isRootDir()
	{
		return currDirectory != null && (currDirectory == mScanner.getRoot() || currDirectory.parent == mScanner.getRoot());
	}

	public boolean isRecentDir()
	{
		return currDirectory!=null && currDirectory.isRecentDir();
	}

	public void showRecentBooks()
	{
		showDirectory(mScanner.getRecentDir(), null);
	}

	public boolean isBookShownInRecentList(FileInfo book) {
		if (currDirectory==null || !currDirectory.isRecentDir())
			return false;
		return currDirectory.findItemByPathName(book.getPathName())!=null;
	}
	
	public void showLastDirectory()
	{
		if ( currDirectory==null || currDirectory==mScanner.getRoot() )
			showRecentBooks();
		else
			showDirectory(currDirectory, null);
	}

	public void showSearchResult( FileInfo[] books ) {
		FileInfo dir = mScanner.setSearchResults( books );
		showDirectory(dir, null);
	}
	
	public void showFindBookDialog()
	{
		// Rovka Reader: one field, hits while typing (replaces BookSearchDialog)
		LibrarySearchScreen.show(mActivity);
	}

	public void showRootDirectory()
	{
		log.v("showRootDirectory()");
		showDirectory(mScanner.getRoot(), null);
	}

	public void showOPDSRootDirectory()
	{
		log.v("showOPDSRootDirectory()");
		final FileInfo opdsRoot = mScanner.getOPDSRoot();
		if (opdsRoot != null) {
			mActivity.getDB().loadOPDSCatalogs(catalogs -> {
				opdsRoot.setItems(catalogs);
				showDirectoryInternal(opdsRoot, null);
			});
		}
	}

	private FileInfo.SortOrder mSortOrder = FileInfo.DEF_SORT_ORDER; 
	public void setSortOrder(FileInfo.SortOrder order) {
		if ( mSortOrder == order )
			return;
		mSortOrder = order!=null ? order : FileInfo.DEF_SORT_ORDER;
		if (currDirectory != null && currDirectory.allowSorting()) {
			currDirectory.sort(mSortOrder);
			showDirectory(currDirectory, selectedItem);
		}
		mActivity.setSetting(ReaderView.PROP_APP_BOOK_SORT_ORDER, mSortOrder.name(), false);
	}
	public void setSortOrder(String orderName) {
		setSortOrder(FileInfo.SortOrder.fromName(orderName));
	}
	public void showSortOrderMenu() {
		final Properties properties = new Properties();
		properties.setProperty(ReaderView.PROP_APP_BOOK_SORT_ORDER, mActivity.settings().getProperty(ReaderView.PROP_APP_BOOK_SORT_ORDER));
		final String oldValue = properties.getProperty(ReaderView.PROP_APP_BOOK_SORT_ORDER);
		int[] optionLabels = {
			FileInfo.SortOrder.FILENAME.resourceId,	
			FileInfo.SortOrder.FILENAME_DESC.resourceId,	
			FileInfo.SortOrder.AUTHOR_TITLE.resourceId,	
			FileInfo.SortOrder.AUTHOR_TITLE_DESC.resourceId,	
			FileInfo.SortOrder.TITLE_AUTHOR.resourceId,	
			FileInfo.SortOrder.TITLE_AUTHOR_DESC.resourceId,
			FileInfo.SortOrder.TIMESTAMP.resourceId,	
			FileInfo.SortOrder.TIMESTAMP_DESC.resourceId,	
		};
		String[] optionValues = {
			FileInfo.SortOrder.FILENAME.name(),	
			FileInfo.SortOrder.FILENAME_DESC.name(),	
			FileInfo.SortOrder.AUTHOR_TITLE.name(),	
			FileInfo.SortOrder.AUTHOR_TITLE_DESC.name(),
			FileInfo.SortOrder.TITLE_AUTHOR.name(),	
			FileInfo.SortOrder.TITLE_AUTHOR_DESC.name(),	
			FileInfo.SortOrder.TIMESTAMP.name(),	
			FileInfo.SortOrder.TIMESTAMP_DESC.name(),	
		};
		// Rovka Reader: a bottom sheet, the current order checked
		String current = oldValue != null ? oldValue : mSortOrder.name();
		java.util.ArrayList<ActionSheet.Item> items = new java.util.ArrayList<>();
		for (int i = 0; i < optionValues.length; i++) {
			final String value = optionValues[i];
			items.add(ActionSheet.Item.choice(mActivity.getString(optionLabels[i]), value.equals(current), () -> {
				if (!value.equals(current)) {
					log.d("New sort order: " + value);
					setSortOrder(value);
				}
			}));
		}
		ActionSheet.showItems(mActivity, mActivity.getString(R.string.mi_book_sort_order), null, items);
	}
	
	// Rovka Reader: the book exists only in a format we cannot open (e.g. PDF):
	// tell the user and offer to open the download link in the browser.
	// No extra permission is needed: the browser downloads the file and other apps can open it.
	private void showUnsupportedOPDSBook(final FileInfo item) {
		final OPDSUtil.LinkInfo link = item.getOPDSUnsupportedLink();
		if (link == null)
			return;
		String fmt = OPDSUtil.formatNameForMimeType(link.type);
		mActivity.askConfirmation(mActivity.getString(R.string.opds_unsupported_title),
				mActivity.getString(R.string.opds_unsupported_format, fmt),
				() -> {
					try {
						android.content.Intent intent = new android.content.Intent(android.content.Intent.ACTION_VIEW,
								android.net.Uri.parse(link.href));
						intent.addCategory(android.content.Intent.CATEGORY_BROWSABLE);
						mActivity.startActivity(intent);
					} catch (Exception e) {
						log.e("Cannot open link " + link.href, e);
						mActivity.showToast(mActivity.getString(R.string.opds_no_browser));
					}
				}, null);
	}

	// ===== Rovka Reader: list look (cards, vector icons) =====
	private RovkaUi rovkaUi;

	private RovkaUi ui() {
		if (rovkaUi == null)
			rovkaUi = RovkaUi.of(mActivity);
		return rovkaUi;
	}

	/** Last path segment of a calibre-web OPDS section (books, new, hot, author, category...), or null. */
	private static String calibreSection(String url) {
		if (url == null)
			return null;
		int q = url.indexOf('?');
		if (q >= 0)
			url = url.substring(0, q);
		while (url.endsWith("/"))
			url = url.substring(0, url.length() - 1);
		int p = url.lastIndexOf("/opds/");
		if (p < 0)
			return null;
		String seg = url.substring(p + 6);
		return seg.length() > 0 && seg.indexOf('/') < 0 ? seg : null;
	}

	private static final String[] CALIBRE_SECTIONS = { "books", "hot", "rated", "new", "discover", "readbooks", "unreadbooks",
			"author", "publisher", "category", "series", "language", "ratings", "formats", "shelfindex" };
	private static final int[] CALIBRE_TITLES = { R.string.cw_books, R.string.cw_hot, R.string.cw_rated, R.string.cw_new,
			R.string.cw_discover, R.string.cw_read, R.string.cw_unread, R.string.cw_author, R.string.cw_publisher,
			R.string.cw_category, R.string.cw_series, R.string.cw_language, R.string.cw_ratings, R.string.cw_formats, R.string.cw_shelves };
	private static final int[] CALIBRE_SUBTITLES = { R.string.cw_books_sub, R.string.cw_hot_sub, R.string.cw_rated_sub, R.string.cw_new_sub,
			R.string.cw_discover_sub, R.string.cw_read_sub, R.string.cw_unread_sub, R.string.cw_author_sub, R.string.cw_publisher_sub,
			R.string.cw_category_sub, R.string.cw_series_sub, R.string.cw_language_sub, R.string.cw_ratings_sub, R.string.cw_formats_sub, R.string.cw_shelves_sub };
	private static final int[] CALIBRE_ICONS = { R.drawable.rovka_ic_az, R.drawable.rovka_ic_flame, R.drawable.rovka_ic_star,
			R.drawable.rovka_ic_clock, R.drawable.rovka_ic_shuffle, R.drawable.rovka_ic_check, R.drawable.rovka_ic_circle,
			R.drawable.rovka_ic_person, R.drawable.rovka_ic_building, R.drawable.rovka_ic_tag, R.drawable.rovka_ic_stack,
			R.drawable.rovka_ic_globe, R.drawable.rovka_ic_star, R.drawable.rovka_ic_file, R.drawable.rovka_ic_bookmark };

	private static int calibreIndex(String url) {
		String seg = calibreSection(url);
		if (seg == null)
			return -1;
		for (int i = 0; i < CALIBRE_SECTIONS.length; i++)
			if (CALIBRE_SECTIONS[i].equals(seg))
				return i;
		return -1;
	}

	/** calibre-web sends partly untranslated section names: use our own for the known ones. */
	private void localizeCalibreSection(FileInfo file, String url) {
		int i = calibreIndex(url);
		if (i < 0)
			return;
		file.filename = mActivity.getString(CALIBRE_TITLES[i]);
		file.title = mActivity.getString(CALIBRE_SUBTITLES[i]);
	}

	private int rovkaIconFor(FileInfo item) {
		if (isOPDSSearchItem(item) || item.isSearchShortcut())
			return R.drawable.rovka_ic_search;
		if (isGutenbergTopicsItem(item))
			return R.drawable.rovka_ic_grid;
		if (item.isOPDSRoot())
			return R.drawable.rovka_ic_globe;
		if (item.isOPDSDir()) {
			int i = calibreIndex(item.getOPDSUrl());
			return i >= 0 ? CALIBRE_ICONS[i] : R.drawable.rovka_ic_globe;
		}
		if (item.isRecentDir())
			return R.drawable.rovka_ic_clock;
		if (item.isBooksByAuthorRoot() || item.isBooksByAuthorDir())
			return R.drawable.rovka_ic_person;
		if (item.isBooksBySeriesRoot() || item.isBooksBySeriesDir())
			return R.drawable.rovka_ic_stack;
		if (item.isBooksByGenreRoot() || item.isBooksByGenreDir())
			return R.drawable.rovka_ic_tag;
		if (item.isBooksByTitleRoot())
			return R.drawable.rovka_ic_az;
		if (item.isBooksByRatingRoot())
			return R.drawable.rovka_ic_star;
		if (item.isBooksByStateFinishedRoot())
			return R.drawable.rovka_ic_check;
		if (item.isBooksByFavoritesRoot())
			return R.drawable.rovka_ic_heart;
		if (item.isBooksByStateReadingRoot() || item.isBooksByStateToReadRoot())
			return R.drawable.rovka_ic_bookmark;
		return R.drawable.rovka_ic_folder;
	}

	private static void goneIfEmpty(TextView v) {
		if (v != null && (v.getText() == null || v.getText().length() == 0))
			v.setVisibility(View.GONE);
	}

	private void rovkaStyle(FileListAdapter.ViewHolder h, FileInfo item, boolean isDirRow, boolean isOpdsBookRow) {
		RovkaUi u = ui();
		if (h.body != null)
			h.body.setBackground(u.clickable(u.surface, 14));
		if (h.name != null)
			h.name.setTextColor(u.ink);
		TextView[] muted = { h.author, h.field1, h.field2, h.filename };
		for (TextView t : muted)
			if (t != null)
				t.setTextColor(u.muted);
		if (h.series != null)
			h.series.setTextColor(isOpdsBookRow ? u.accent : u.muted);
		if (h.chevron != null) {
			h.chevron.setColorFilter(u.muted);
			h.chevron.setVisibility(item != null && item.isDirectory ? View.VISIBLE : View.GONE);
		}
		if (item != null && item.isDirectory && isDirRow && h.image != null) {
			h.image.setImageResource(rovkaIconFor(item));
			h.image.setColorFilter(u.accent);
			h.image.setBackground(u.rounded(u.accentSoft, 18));
			int pad = u.dp(8);
			h.image.setPadding(pad, pad, pad, pad);
			goneIfEmpty(h.field1);
			goneIfEmpty(h.field2);
		}
		if (isOpdsBookRow) {
			goneIfEmpty(h.author);
			goneIfEmpty(h.series);
		}
		// Rovka Reader: book rows - no icon circle (rows are reused), empty lines take no room
		if (item != null && !item.isDirectory && h.image != null) {
			h.image.setBackground(null);
			h.image.clearColorFilter();
			h.image.setPadding(0, 0, 0, 0);
		}
		if (item != null && !item.isDirectory && !isOpdsBookRow) {
			for (TextView t : new TextView[] { h.author, h.series, h.field1, h.field2 })
				if (t != null)
					t.setVisibility(t.getText() == null || t.getText().length() == 0 ? View.GONE : View.VISIBLE);
			if (h.field2 != null)
				h.field2.setTextColor(u.accent);
		}
	}

	// ===== Rovka Reader: book details for catalog entries =====
	private void showOPDSBookDetails(final FileInfo item) {
		showOPDSBookDetails(item, null);
	}

	/** beforeAction: runs before a download / browser open starts (e.g. closes the search results). */
	private void showOPDSBookDetails(final FileInfo item, final Runnable beforeAction) {
		showOPDSBookDetails(item, beforeAction, item);
	}

	/** coverItem: the list item whose (already downloaded) cover the details show. */
	private void showOPDSBookDetails(final FileInfo item, final Runnable beforeAction, final FileInfo coverItem) {
		if (!(item.tag instanceof EntryInfo)) {
			if (beforeAction != null)
				beforeAction.run();
			showOPDSDir(item, null);
			return;
		}
		if (item.isOPDSBookPage()) {
			// Rovka Reader: Project Gutenberg - the book's page is loaded first for its downloads
			// the cover stays the one of the list item: it is already on disk under its address
			OPDSSearch.resolveBookPage(mActivity, item, book -> showOPDSBookDetails(book, beforeAction, item));
			return;
		}
		final EntryInfo entry = (EntryInfo) item.tag;
		final boolean unsupported = item.isOPDSUnsupportedBook();
		OPDSUtil.LinkInfo best = entry.getBestAcquisitionLink();
		OPDSUtil.LinkInfo other = null;
		if (best != null) {
			String bestFormat = OPDSUtil.formatNameForMimeType(best.type);
			for (OPDSUtil.LinkInfo l : entry.links) {
				if (l != best && l.getPriority() > 0 && l.type != null
						&& !OPDSUtil.formatNameForMimeType(l.type).equals(bestFormat)) {
					other = l;
					break;
				}
			}
		}
		final OPDSUtil.LinkInfo otherFormat = other;
		final Runnable before = beforeAction != null ? beforeAction : () -> { };
		BookDetailsDialog.Model model = BookDetailsDialog.forCatalog(mActivity, item, entry,
				unsupported ? null : () -> { before.run(); showOPDSDir(item, null); },
				() -> { before.run(); showUnsupportedOPDSBook(item); },
				otherFormat,
				otherFormat == null ? null : () -> {
					before.run();
					FileInfo alt = new FileInfo(item);
					alt.tag = item.tag;
					alt.parent = item.parent;
					alt.pathname = FileInfo.OPDS_DIR_PREFIX + otherFormat.href;
					alt.format = DocumentFormat.byMimeType(otherFormat.type);
					showOPDSDir(alt, null);
				});
		if (coverItem != null)
			model.coverItem = coverItem;
		new BookDetailsDialog(mActivity, model).show();
	}

	// ===== Rovka Reader: catalog search =====
	private static final String OPDS_SEARCH_PREFIX = "@opdssearch:";

	/** Rovka Reader: true while an online catalog (or the catalog list) is shown. */
	public boolean isOPDSView() {
		return currDirectory != null && (currDirectory.isOPDSRoot() || currDirectory.isOPDSDir());
	}

	private static boolean isOPDSSearchItem(FileInfo item) {
		return item != null && item.pathname != null && item.pathname.startsWith(OPDS_SEARCH_PREFIX);
	}

	// ===== Rovka Reader: the MEK's popularity list =====
	/*
	 * The MEK (bookserver.mek.oszk.hu/siker.php, last month's downloads) has been giving a single
	 * book (the newest one) and then empty pages. It is checked once per run in the background:
	 * with fewer than MEK_POPULAR_MIN books the entry is hidden; while unknown, or if the check
	 * fails, it stays. Once the MEK repairs the list, it comes back by itself.
	 */
	private static final int MEK_POPULAR_MIN = 5;
	private static volatile Boolean mekPopularOk = null;
	private static volatile boolean mekPopularChecking = false;

	private static boolean isMekPopular(String href) {
		return href != null && href.contains("bookserver.mek.oszk.hu/siker");
	}

	private void checkMekPopular(final FileInfo catalog, final FileInfo item) {
		if (mekPopularOk != null || mekPopularChecking)
			return;
		mekPopularChecking = true;
		final String url = item.pathname.substring(FileInfo.OPDS_DIR_PREFIX.length());
		new Thread(() -> {
			Boolean ok = null;
			try {
				OPDSUtil.FeedPage fp = OPDSUtil.fetchFeedPage(url, item.username, item.password);
				if (fp != null) {
					ok = fp.entries.size() >= MEK_POPULAR_MIN;
					log.i("MEK popularity list: " + fp.entries.size() + " books -> " + (ok ? "shown" : "hidden"));
				} else {
					log.w("MEK popularity list: no answer from " + url + " -> shown");
				}
			} catch (Exception e) {
				log.w("MEK popularity list check failed: " + e);
			}
			mekPopularOk = ok;
			mekPopularChecking = false;
			if (ok == Boolean.FALSE) {
				BackgroundThread.instance().postGUI(() -> {
					// removeChild() keeps every "@..." item (catalog entries too), so the list is rebuilt
					java.util.ArrayList<FileInfo> keep = new java.util.ArrayList<>();
					for (int i = 0; i < catalog.itemCount(); i++) {
						FileInfo it = catalog.getItem(i);
						if (it != null && !(it.isDirectory && isMekPopular(it.pathname)))
							keep.add(it);
					}
					if (keep.size() < catalog.itemCount()) {
						catalog.replaceItems(keep);
						if (currDirectory == catalog)
							currentListAdapter.notifyDataSetChanged();
					}
				});
			}
		}).start();
	}

	// ===== Rovka Reader: Project Gutenberg topics =====
	private static final String GUTENBERG_TOPICS_PREFIX = "@gutenbergtopics:";
	/** Marks the feed of one Gutenberg topic (so it is not taken for the catalog's top level). */
	private static final String GUTENBERG_SHELF_TAG = "gutenberg-shelf";

	private static boolean isGutenbergTopicsItem(FileInfo item) {
		return item != null && item.pathname != null && item.pathname.startsWith(GUTENBERG_TOPICS_PREFIX);
	}

	private void showGutenbergTopics(final FileInfo topicsItem) {
		final FileInfo catalog = topicsItem.parent;
		if (catalog == null)
			return;
		OPDSSearch.showGutenbergTopics(mActivity, (topic, name, groupName) -> {
			FileInfo dir = new FileInfo();
			dir.isDirectory = true;
			dir.pathname = FileInfo.OPDS_DIR_PREFIX + topic.url();
			dir.filename = name;
			dir.title = groupName;
			dir.isListed = true;
			dir.isScanned = true;
			dir.parent = catalog;
			dir.tag = GUTENBERG_SHELF_TAG;
			dir.username = catalog.username;
			dir.password = catalog.password;
			log.d("Gutenberg topic: " + dir.pathname);
			showOPDSDir(dir, null);
		});
	}

	/**
	 * Toolbar / menu "Search": inside an online catalog it searches the catalog,
	 * everywhere else it opens the search among the books on the device.
	 */
	public void showSearch() {
		FileInfo dir = currDirectory;
		if (dir != null && dir.isOPDSDir()) {
			// find the catalog top level (tag == null) and its search entry
			FileInfo top = dir;
			while (top != null && top.tag != null && top.parent != null && top.parent.isOPDSDir())
				top = top.parent;
			if (top != null) {
				for (int i = 0; i < top.dirCount(); i++) {
					FileInfo item = top.getDir(i);
					if (isOPDSSearchItem(item)) {
						showOPDSSearchDialog(item);
						return;
					}
				}
			}
			mActivity.showToast(mActivity.getString(R.string.opds_search_unavailable));
			return;
		}
		showFindBookDialog();
	}

	private void showOPDSSearchDialog(final FileInfo searchItem) {
		if (!(searchItem.tag instanceof OPDSUtil.LinkInfo) || searchItem.parent == null)
			return;
		final OPDSUtil.LinkInfo link = (OPDSUtil.LinkInfo) searchItem.tag;
		final FileInfo catalog = searchItem.parent;
		OPDSSearch.showSearchDialog(mActivity, new OPDSSearch.Host() {
			@Override
			public FileInfo getCatalog() {
				return catalog;
			}
			@Override
			public String getTagIndexUrl() {
				return findTagIndexUrl(catalog);
			}
			@Override
			public String resolveSearchTemplate() {
				return OPDSUtil.resolveSearchTemplate(link, catalog.username, catalog.password);
			}
			@Override
			public void openBook(FileInfo item, Runnable beforeAction) {
				showOPDSBookDetails(item, beforeAction);
			}
		}, "", null);
	}

	/** Category / tag index of a catalog (calibre-web: /opds/category), or null. */
	private static String findTagIndexUrl(FileInfo catalog) {
		for (int i = 0; i < catalog.dirCount(); i++) {
			FileInfo d = catalog.getDir(i);
			String url = d.getOPDSUrl();
			if (url == null)
				continue;
			String path = url;
			int q = path.indexOf('?');
			if (q >= 0)
				path = path.substring(0, q);
			if (path.endsWith("/"))
				path = path.substring(0, path.length() - 1);
			String name = d.filename != null ? d.filename.trim() : "";
			if (path.endsWith("/opds/category") || name.equalsIgnoreCase("Categories") || name.equalsIgnoreCase("Tags")
					|| name.equalsIgnoreCase("C\u00edmk\u00e9k") || name.equalsIgnoreCase("Kateg\u00f3ri\u00e1k"))
				return url;
		}
		return null;
	}

	private void startOPDSSearchVariant(FileInfo catalog, OPDSUtil.SearchState state) {
		FileInfo dir = new FileInfo();
		dir.isDirectory = true;
		dir.pathname = FileInfo.OPDS_DIR_PREFIX + state.currentUrl();
		dir.filename = mActivity.getString(R.string.opds_search_results, state.query);
		dir.title = dir.filename;
		dir.isListed = true;
		dir.isScanned = true;
		dir.parent = catalog;
		dir.tag = state;
		dir.username = catalog.username;
		dir.password = catalog.password;
		log.d("OPDS search: " + dir.pathname);
		showOPDSDir(dir, null);
	}

	/** Rovka Reader: set while a catalog is opened from outside the browser (home screen cards). */
	private boolean mOpenCatalogFromOutside;

	/** Rovka Reader: opens a catalog from the home screen - shown at once, and on a load error back to home. */
	public void showCatalogFromOutside(FileInfo catalog) {
		mOpenCatalogFromOutside = catalog != null && catalog.isOPDSDir() && catalog.fileCount() == 0 && catalog.dirCount() == 0;
		showDirectory(catalog, null);
		mOpenCatalogFromOutside = false;
	}

	private void showOPDSDir( final FileInfo fileOrDir, final FileInfo itemToSelect ) {
		
		if ( fileOrDir.fileCount()>0 || fileOrDir.dirCount()>0 ) {
			// already downloaded
			BackgroundThread.instance().executeGUI(() -> showDirectoryInternal(fileOrDir, itemToSelect));
			return;
		}
		
		// Rovka Reader: a catalog opened from outside (e.g. the home screen) is shown at once, even when the
		// browser still shows another catalog - otherwise a failed download left the previous catalog on screen
		final FileInfo prevDirectory = currDirectory;
		final boolean fromOutside = mOpenCatalogFromOutside;
		mOpenCatalogFromOutside = false;
		final boolean shownEmpty = fromOutside || (currDirectory != null && currDirectory != fileOrDir
				&& !currDirectory.isOPDSRoot() && !currDirectory.isOPDSBook() && !currDirectory.isOPDSDir());
		if (shownEmpty) {
			// show empty directory before trying to download catalog
			showDirectoryInternal(fileOrDir, itemToSelect);
			// update last usage
			mActivity.getDB().updateOPDSCatalogLastUsage(fileOrDir.getOPDSUrl());
			mActivity.refreshOPDSRootDirectory(false);
		}
		
		String url = fileOrDir.getOPDSUrl();
		final FileInfo myCurrDirectory = currDirectory;
		if ( url!=null ) {
			try {
				final URL uri = new URL(url);
				DownloadCallback callback = new DownloadCallback() {

					private boolean processNewEntries(DocInfo doc,
							Collection<EntryInfo> entries, boolean notifyNoEntries) {
						log.d("OPDS: processNewEntries: " + entries.size() + (notifyNoEntries ? " - done":" - to continue"));
						if (myCurrDirectory != currDirectory && currDirectory != fileOrDir) {
							log.w("current directory has been changed: ignore downloaded items");
							return false;
						}
						// Rovka Reader: catalog search results (fallback queries + client-side filter)
						if (fileOrDir.tag instanceof OPDSUtil.SearchState) {
							OPDSUtil.SearchState state = (OPDSUtil.SearchState) fileOrDir.tag;
							ArrayList<EntryInfo> filtered = new ArrayList<>();
							for (EntryInfo e : entries)
								if (!state.needsFilter() || state.matches(e))
									filtered.add(e);
							if (notifyNoEntries && filtered.isEmpty()) {
								if (state.hasNext()) {
									state.index++;
									log.d("OPDS search: no results, trying \"" + state.variants.get(state.index) + "\"");
									startOPDSSearchVariant((FileInfo) fileOrDir.parent, state);
									return true;
								}
								if (entries.isEmpty()) {
									mActivity.showToast(mActivity.getString(R.string.opds_search_not_found));
									return true;
								}
								filtered.addAll(entries); // the filter was too strict: show what the server found
							}
							entries = filtered;
						}
						ArrayList<FileInfo> items = new ArrayList<>();
						if (doc != null && doc.searchLink != null && fileOrDir.tag == null) {
							// catalog top level: search entry first
							FileInfo search = new FileInfo();
							search.isDirectory = true;
							search.pathname = OPDS_SEARCH_PREFIX + fileOrDir.getOPDSUrl();
							search.filename = mActivity.getString(R.string.opds_search_item);
							search.title = search.filename;
							search.isListed = true;
							search.isScanned = true;
							search.parent = fileOrDir;
							search.tag = doc.searchLink;
							search.username = fileOrDir.username;
							search.password = fileOrDir.password;
							items.add(search);
						}
						if (fileOrDir.tag == null && GutenbergTopics.isGutenberg(fileOrDir.getOPDSUrl())) {
							// Rovka Reader: Project Gutenberg - browse by topic
							FileInfo topics = new FileInfo();
							topics.isDirectory = true;
							topics.pathname = GUTENBERG_TOPICS_PREFIX + fileOrDir.getOPDSUrl();
							topics.filename = mActivity.getString(R.string.opds_gutenberg_topics_item);
							topics.title = mActivity.getString(R.string.opds_gutenberg_topics_sub,
									GutenbergTopics.topicCount(), GutenbergTopics.GROUPS.length);
							topics.isListed = true;
							topics.isScanned = true;
							topics.parent = fileOrDir;
							topics.username = fileOrDir.username;
							topics.password = fileOrDir.password;
							items.add(topics);
						}
						final boolean gutenberg = GutenbergTopics.isGutenberg(fileOrDir.getOPDSUrl());
						for ( EntryInfo entry : entries ) {
							OPDSUtil.LinkInfo acquisition = entry.getBestAcquisitionLink();
							// Rovka Reader: Project Gutenberg lists books only by a link to their page:
							// shown as books (with cover), the downloads are looked up when one is opened
							FileInfo bookPage = gutenberg && acquisition == null && entry.getUnsupportedAcquisitionLink() == null
									? OPDSSearch.gutenbergBookPage(fileOrDir, entry) : null;
							if (bookPage != null) {
								items.add(bookPage);
							} else if ( acquisition!=null ) {
								FileInfo file = new FileInfo();
								file.isDirectory = false;
								file.pathname = FileInfo.OPDS_DIR_PREFIX + acquisition.href;
								file.filename = Utils.cleanupHtmlTags(entry.content);
								file.title = entry.title;
								file.format = DocumentFormat.byMimeType(acquisition.type);
								file.authors = entry.getAuthorsField();
								file.series = entry.getSeriesName();
								file.seriesNumber = entry.getSeriesNumber();
								file.isListed = true;
								file.isScanned = true;
								file.parent = fileOrDir;
								file.tag = entry;
								file.username = fileOrDir.username;
								file.password = fileOrDir.password;
								items.add(file);
							} else if ( entry.getUnsupportedAcquisitionLink()!=null
									&& (entry.link==null || entry.link.type==null || !entry.link.type.startsWith("application/atom+xml")) ) {
								// Rovka Reader: listed, but only offered for opening in another app
								OPDSUtil.LinkInfo unsupported = entry.getUnsupportedAcquisitionLink();
								FileInfo file = new FileInfo();
								file.isDirectory = false;
								file.pathname = FileInfo.OPDS_DIR_PREFIX + unsupported.href;
								file.filename = Utils.cleanupHtmlTags(entry.content);
								file.title = entry.title;
								file.format = DocumentFormat.NONE;
								file.authors = entry.getAuthorsField();
								file.series = entry.getSeriesName();
								file.seriesNumber = entry.getSeriesNumber();
								file.isListed = true;
								file.isScanned = true;
								file.parent = fileOrDir;
								file.tag = entry;
								file.username = fileOrDir.username;
								file.password = fileOrDir.password;
								items.add(file);
							} else if ( entry.link!=null && entry.link.type!=null && entry.link.type.startsWith("application/atom+xml") ) {
								if (isMekPopular(entry.link.href) && mekPopularOk == Boolean.FALSE)
									continue; // Rovka Reader: the MEK's popularity list is broken (see checkMekPopular)
								FileInfo file = new FileInfo();
								file.isDirectory = true;
								file.pathname = FileInfo.OPDS_DIR_PREFIX + entry.link.href;
								file.title = Utils.cleanupHtmlTags(entry.content);
								file.filename = entry.title;
								localizeCalibreSection(file, entry.link.href);
								file.isListed = true;
								file.isScanned = true;
								file.tag = entry;
								file.parent = fileOrDir;
								file.username = fileOrDir.username;
								file.password = fileOrDir.password;
								items.add(file);
							}
						}
						if ( items.size()>0 ) {
							fileOrDir.replaceItems(items);
							if (currDirectory == fileOrDir)
								currentListAdapter.notifyDataSetChanged();
							else
								showDirectoryInternal(fileOrDir, null);
							for (FileInfo it : items)
								if (it.isDirectory && it.pathname != null && isMekPopular(it.pathname))
									checkMekPopular(fileOrDir, it);
						} else {
							if (notifyNoEntries)
								mActivity.showToast("No OPDS entries found");
						}
						return true;
					}
					
					@Override
					public boolean onEntries(DocInfo doc,
							Collection<EntryInfo> entries) {
						return processNewEntries(doc, entries, false);
					}

					@Override
					public boolean onFinish(DocInfo doc,
							Collection<EntryInfo> entries) {
						return processNewEntries(doc, entries, true);
					}

					@Override
					public void onError(String message) {
						mEngine.hideProgress();
						mActivity.showToast(message);
						// Rovka Reader: the catalog could not be loaded - don't leave its empty page on screen
						if (shownEmpty) {
							BackgroundThread.instance().executeGUI(() -> {
								if (currDirectory != fileOrDir || fileOrDir.fileCount() > 0 || fileOrDir.dirCount() > 0)
									return;
								if (!fromOutside && prevDirectory != null && prevDirectory.isOPDSRoot())
									showOPDSRootDirectory();
								else
									mActivity.showRootWindow();
							});
						}
					}

					FileInfo downloadDir;
					@Override
					public File onDownloadStart(String type, String url) {
						//mEngine.showProgress(0, "Downloading " + url);
						//mActivity.showToast("Starting download of " + type + " from " + url);
						log.d("onDownloadStart: called for " + type + " " + url );
						downloadDir = Services.getScanner().getDownloadDirectory();
						log.d("onDownloadStart: after getDownloadDirectory()" );
						String subdir = null;
						if ( fileOrDir.authors!=null ) {
							subdir = Utils.transcribeFileName(fileOrDir.authors.replace("|", ", "));	// same folder as before
							if ( subdir.length()>MAX_SUBDIR_LEN )
								subdir = subdir.substring(0, MAX_SUBDIR_LEN);
						} else {
							subdir = "NoAuthor";
						}
						if ( downloadDir==null )
							return null;
						File result = new File(downloadDir.getPathName());
						result = new File(result, subdir);
						result.mkdirs();
						downloadDir.findItemByPathName(result.getAbsolutePath());
						log.d("onDownloadStart: returning " + result.getAbsolutePath() );
						return result;
					}

					@Override
					public void onDownloadEnd(String type, String url, File file) {
						mEngine.hideProgress();
						//mActivity.showToast("Download is finished");
						FileInfo fi = new FileInfo(file);
						FileInfo dir = mScanner.findParent(fi, downloadDir);
						if ( dir==null )
							dir = downloadDir;
						mScanner.listDirectory(dir);
						FileInfo item = dir.findItemByPathName(file.getAbsolutePath());
						// Rovka Reader: keep the catalog title/authors and cover for the downloaded book
						// (e.g. MEK html zips have no usable metadata, the home screen showed "00137html")
						adoptCatalogMetadata(fileOrDir, item != null ? item : fi);
						mCoverpageManager.adoptOpdsCover(mActivity.getDB(), fileOrDir, item != null ? item : fi);
						if ( item!=null )
							mActivity.loadDocument(item, true);
						else
							mActivity.loadDocument(fi, true);
					}

					@Override
					public void onDownloadProgress(String type, String url,
							int percent) {
						mEngine.showProgress(percent * 100, "Downloading");
					}
					
				};
				String fileMimeType = fileOrDir.format!=null ? fileOrDir.format.getMimeFormat() : null;
				String defFileName = Utils.transcribeFileName( fileOrDir.title!=null ? fileOrDir.title : fileOrDir.filename );
				if ( fileOrDir.format!=null )
					defFileName = defFileName + fileOrDir.format.getExtensions()[0];
				final OPDSUtil.DownloadTask downloadTask = OPDSUtil.create(mActivity, uri, defFileName, fileOrDir.isDirectory?"application/atom+xml":fileMimeType, 
						myCurrDirectory.getOPDSUrl(), callback, fileOrDir.username, fileOrDir.password);
				if (fileOrDir.isDirectory)
					putPagingTask(fileOrDir, downloadTask);
				downloadTask.run();
			} catch (MalformedURLException e) {
				log.e("MalformedURLException: " + url);
				mActivity.showToast("Wrong URI: " + url);
			}
		}
	}
	
	/** Rovka Reader: title, authors and series of the catalog entry for a downloaded book without its own. */
	private void adoptCatalogMetadata(FileInfo opdsItem, FileInfo book) {
		if (opdsItem == null || book == null)
			return;
		// the catalog's data wins over what is written inside the file (and the reader keeps it, see CatalogBooks)
		boolean changed = false;
		if (!Utils.empty(opdsItem.title) && !opdsItem.title.equals(book.title)) {
			book.title = opdsItem.title;
			changed = true;
		}
		if (!Utils.empty(opdsItem.authors) && !opdsItem.authors.equals(book.authors)) {
			book.authors = opdsItem.authors;
			changed = true;
		}
		if (!Utils.empty(opdsItem.series) && !opdsItem.series.equals(book.series)) {
			book.series = opdsItem.series;
			book.seriesNumber = opdsItem.seriesNumber;
			changed = true;
		}
		CatalogBooks.remember(mActivity, book.getPathName());
		// a copy already in the recent books list gets the same data
		BookInfo known = Services.getHistory() != null ? Services.getHistory().getBookInfo(book.getPathName()) : null;
		if (known != null && known.getFileInfo() != null && known.getFileInfo() != book) {
			FileInfo k = known.getFileInfo();
			if (!Utils.empty(opdsItem.title))
				k.title = book.title;
			if (!Utils.empty(opdsItem.authors))
				k.authors = book.authors;
			if (!Utils.empty(opdsItem.series)) {
				k.series = book.series;
				k.seriesNumber = book.seriesNumber;
			}
		}
		if (changed && mActivity.getDB() != null)
			mActivity.getDB().saveFileInfos(java.util.Collections.singletonList(book));
	}

	private class ItemGroupsLoadingCallback implements CRDBService.ItemGroupsLoadingCallback {
		private final FileInfo baseDir;
		private final FileInfo itemToSelect;
		public ItemGroupsLoadingCallback(FileInfo baseDir, FileInfo itemToSelect) {
			this.baseDir = baseDir;
			this.itemToSelect = itemToSelect;
		}
		@Override
		public void onItemGroupsLoaded(FileInfo parent) {
			baseDir.setItems(parent);
			if (baseDir.isBooksByTitleRoot() && baseDir.allowSorting())
				baseDir.sort(mSortOrder);	// Rovka Reader: the flat library list follows the chosen order
			showDirectoryInternal(baseDir, itemToSelect);
		}
	};
	
	private class FileInfoLoadingCallback implements CRDBService.FileInfoLoadingCallback {
		private final FileInfo baseDir;
		private final FileInfo itemToSelect;
		public FileInfoLoadingCallback(FileInfo baseDir, FileInfo itemToSelect) {
			this.baseDir = baseDir;
			this.itemToSelect = itemToSelect;
		}
		@Override
		public void onFileInfoListLoaded(ArrayList<FileInfo> list) {
			baseDir.setItems(list);
			showDirectoryInternal(baseDir, itemToSelect);
		}
	};

	@Override
	public void onChange(FileInfo object, boolean filePropsOnly) {
		if (currDirectory == null)
			return;
		if (!currDirectory.pathNameEquals(object) && !currDirectory.hasItem(object))
			return;
		if (currDirectory != object) {
			if (currDirectory.pathNameEquals(object)) {
				currDirectory.setItems(object);
			} else if (currDirectory.hasItem(object)) {
				currDirectory.updateItem(object);
			}
		}
		// refresh
		if (filePropsOnly)
			currentListAdapter.notifyInvalidated();
		else
			showDirectoryInternal(currDirectory, null);
	}

	public void showDirectory(FileInfo fileOrDir, FileInfo itemToSelect)
	{
		BackgroundThread.ensureGUI();
		if (fileOrDir != null) {
			if (fileOrDir.isRootDir()) {
				mActivity.showRootWindow();
				return;
			}
			if (fileOrDir.isOPDSRoot()) {
				showOPDSRootDirectory();
				return;
			}
			if (fileOrDir.pathname != null && fileOrDir.pathname.startsWith(OPDS_SEARCH_PREFIX)) {
				showOPDSSearchDialog(fileOrDir);
				return;
			}
			if (isGutenbergTopicsItem(fileOrDir)) {
				showGutenbergTopics(fileOrDir);
				return;
			}
			if (fileOrDir.isOPDSDir()) {
				showOPDSDir(fileOrDir, itemToSelect);
				return;
			}
			if (fileOrDir.isSearchShortcut()) {
				showFindBookDialog();
				return;
			}
			if (fileOrDir.isBooksByGenreRoot()) {
				// Display genres list
				log.d("Show genres list");
				mActivity.getDB().loadGenresList(fileOrDir, !mHideEmptyGenres, new ItemGroupsLoadingCallback(fileOrDir, itemToSelect));
				return;
			}
			if (fileOrDir.isBooksByAuthorRoot()) {
				// refresh authors list
				log.d("Updating authors list");
				mActivity.getDB().loadAuthorsList(fileOrDir, new ItemGroupsLoadingCallback(fileOrDir, itemToSelect));
				return;
			}
			if (fileOrDir.isBooksBySeriesRoot()) {
				// refresh authors list
				log.d("Updating series list");
				mActivity.getDB().loadSeriesList(fileOrDir, new ItemGroupsLoadingCallback(fileOrDir, itemToSelect));
				return;
			}
			if (fileOrDir.isBooksByRatingRoot()) {
				log.d("Updating rated books list");
				mActivity.getDB().loadBooksByRating(1, 10, new FileInfoLoadingCallback(fileOrDir, itemToSelect));
				return;
			}
			if (fileOrDir.isBooksByStateFinishedRoot()) {
				log.d("Updating books by state=finished");
				mActivity.getDB().loadBooksByState(FileInfo.STATE_FINISHED, new FileInfoLoadingCallback(fileOrDir, itemToSelect));
				return;
			}
			if (fileOrDir.isBooksByFavoritesRoot()) {
				log.d("Updating favorite books");
				mActivity.getDB().loadFavoriteBooks(new FileInfoLoadingCallback(fileOrDir, itemToSelect));
				return;
			}
			if (fileOrDir.isBooksByStateReadingRoot()) {
				log.d("Updating books by state=reading");
				mActivity.getDB().loadBooksByState(FileInfo.STATE_READING, new FileInfoLoadingCallback(fileOrDir, itemToSelect));
				return;
			}
			if (fileOrDir.isBooksByStateToReadRoot()) {
				log.d("Updating books by state=toRead");
				mActivity.getDB().loadBooksByState(FileInfo.STATE_TO_READ, new FileInfoLoadingCallback(fileOrDir, itemToSelect));
				return;
			}
			if (fileOrDir.isBooksByTitleRoot()) {
				// refresh authors list
				log.d("Updating title list");
				mActivity.getDB().loadTitleList(fileOrDir, new ItemGroupsLoadingCallback(fileOrDir, itemToSelect));
				return;
			}
			if (fileOrDir.isBooksByGenreDir()) {
				log.d("Updating genres book list");
				mActivity.getDB().loadGenresBooks(fileOrDir.getGenreCode(), !mHideEmptyGenres, new FileInfoLoadingCallback(fileOrDir, itemToSelect));
				return;
			}
			if (fileOrDir.isBooksByAuthorDir()) {
				log.d("Updating author book list");
				mActivity.getDB().loadAuthorBooks(fileOrDir.getAuthorId(), new FileInfoLoadingCallback(fileOrDir, itemToSelect));
				return;
			}
			if (fileOrDir.isBooksBySeriesDir()) {
				log.d("Updating series book list");
				mActivity.getDB().loadSeriesBooks(fileOrDir.getSeriesId(), new FileInfoLoadingCallback(fileOrDir, itemToSelect));
				return;
			}
		} else {
			// fileOrDir == null
			if (currDirectory != null)
				return; // just show current directory
			if (mScanner.getRoot() != null && mScanner.getRoot().dirCount() > 0) {
				if ( mScanner.getRoot().getDir(0).fileCount()>0 ) {
					fileOrDir = mScanner.getRoot().getDir(0);
					itemToSelect = mScanner.getRoot().getDir(0).getFile(0);
				} else {
					fileOrDir = mScanner.getRoot();
					itemToSelect = mScanner.getRoot().dirCount()>1 ? mScanner.getRoot().getDir(1) : null;
				}
			}
		}
		final FileInfo file = fileOrDir==null || fileOrDir.isDirectory ? itemToSelect : fileOrDir;
		final FileInfo dir = fileOrDir!=null && !fileOrDir.isDirectory ? mScanner.findParent(file, mScanner.getRoot()) : fileOrDir;
		if ( dir!=null ) {
			if (dir.isSpecialDir()) {
				showDirectoryInternal(dir, file);
			} else {
				// if previous scan is in progress, interrupt it
				if (!mScanControl.isStopped())
					mScanControl.stop();
				mScanControl = new Scanner.ScanControl();
				mScanner.scanDirectory(mActivity.getDB(), dir, () -> {
					if (dir.allowSorting())
						dir.sort(mSortOrder);
					showDirectoryInternal(dir, file);
					mActivity.setBrowserProgressStatus(true);
				}, (scanControl) -> {
					if (!scanControl.isStopped()) {
						if (dir.allowSorting())
							dir.sort(mSortOrder);
						showDirectoryInternal(dir, file);
					}
					mActivity.setBrowserProgressStatus(false);
				}, false, mScanControl);
			}
		} else
			showDirectoryInternal(null, file);
	}
	
	public boolean isSimpleViewMode() {
		return isSimpleViewMode;
	}

	public void setSimpleViewMode( boolean isSimple ) {
		if ( isSimpleViewMode!=isSimple ) {
			isSimpleViewMode = isSimple;
			if (isSimple) {
				mSortOrder = FileInfo.SortOrder.FILENAME;
				mActivity.saveSetting(ReaderView.PROP_APP_BOOK_SORT_ORDER, mSortOrder.name());
			}
			if ( isShown() && currDirectory!=null ) {
				showDirectory(currDirectory, null);
			}
		}
	}
	private boolean isSimpleViewMode = true;

	private FileListAdapter currentListAdapter;
	
	private class FileListAdapter extends BaseListAdapter {
		public boolean areAllItemsEnabled() {
			return true;
		}

		public boolean isEnabled(int arg0) {
			return true;
		}

		public int getCount() {
			if (currDirectory == null)
				return 0;
			return currDirectory.fileCount() + currDirectory.dirCount();
		}

		public Object getItem(int position) {
			if (currDirectory == null)
				return null;
			if ( position<0 )
				return null;
			return currDirectory.getItem(position);
		}

		public long getItemId(int position) {
			if (currDirectory == null)
				return 0;
			return position;
		}

		public final int VIEW_TYPE_LEVEL_UP = 0;
		public final int VIEW_TYPE_DIRECTORY = 1;
		public final int VIEW_TYPE_FILE = 2;
		public final int VIEW_TYPE_FILE_SIMPLE = 3;
		public final int VIEW_TYPE_OPDS_BOOK = 4;
		public final int VIEW_TYPE_COUNT = 5;
		public int getItemViewType(int position) {
			if (currDirectory == null)
				return 0;
			if (position < 0)
				return Adapter.IGNORE_ITEM_VIEW_TYPE;
			if (position < currDirectory.dirCount())
				return VIEW_TYPE_DIRECTORY;
			if (position - currDirectory.dirCount() < currDirectory.fileCount()) {
				// Rovka Reader: getItem() takes the list position (folders first); with the folders
				// subtracted the first books got the plain book row (cover on the right)
				Object itm = getItem(position);
				if (itm instanceof FileInfo) {
					FileInfo fi = (FileInfo)itm;
					if (fi.isOPDSBook())
						return VIEW_TYPE_OPDS_BOOK;
				}
				return isSimpleViewMode ? VIEW_TYPE_FILE_SIMPLE : VIEW_TYPE_FILE;
			}
			return Adapter.IGNORE_ITEM_VIEW_TYPE;
		}

		class ViewHolder {
			int viewType;
			ImageView image;
			TextView name;
			TextView author;
			TextView series;
			TextView filename;
			TextView field1;
			TextView field2;
			//TextView field3;
			ImageView infoButton;
			ImageView chevron;
			View body;
			void setText( TextView view, String text )
			{
				if ( view==null )
					return;
				if ( text!=null && text.length()>0 ) {
					view.setText(text);
					view.setVisibility(ViewGroup.VISIBLE);
				} else {
					view.setText(null);
					view.setVisibility(ViewGroup.INVISIBLE);
				}
			}
			void setItem(FileInfo item, FileInfo parentItem)
			{
				if ( item==null ) {
					image.setImageResource(Utils.resolveResourceIdByAttr(mActivity, R.attr.cr3_browser_back_drawable, R.drawable.cr3_browser_back));
					String thisDir = "";
					if ( parentItem!=null ) {
						if ( parentItem.pathname.startsWith("@") )
							thisDir = "/" + parentItem.filename;
//						else if ( parentItem.isArchive )
//							thisDir = parentItem.arcname;
						else
							thisDir = parentItem.pathname;
						//parentDir = parentItem.path;
					}
					name.setText(thisDir);
					return;
				}
				if ( item.isDirectory ) {
					if (item.isBooksByGenreRoot() || item.isBooksByGenreDir())
						image.setImageResource(Utils.resolveResourceIdByAttr(mActivity, R.attr.cr3_browser_folder_authors_drawable, R.drawable.cr3_browser_folder_authors));
					else if (item.isBooksByAuthorRoot())
						image.setImageResource(Utils.resolveResourceIdByAttr(mActivity, R.attr.cr3_browser_folder_authors_drawable, R.drawable.cr3_browser_folder_authors));
					else if (item.isBooksBySeriesRoot())
						image.setImageResource(Utils.resolveResourceIdByAttr(mActivity, R.attr.cr3_browser_folder_authors_drawable, R.drawable.cr3_browser_folder_authors));
					else if (item.isBooksByTitleRoot())
						image.setImageResource(Utils.resolveResourceIdByAttr(mActivity, R.attr.cr3_browser_folder_authors_drawable, R.drawable.cr3_browser_folder_authors));
					else if (item.isBooksByRatingRoot() || item.isBooksByStateReadingRoot() || item.isBooksByStateToReadRoot() || item.isBooksByStateFinishedRoot())
						image.setImageResource(Utils.resolveResourceIdByAttr(mActivity, R.attr.cr3_browser_folder_authors_drawable, R.drawable.cr3_browser_folder_authors));
					else if (item.isOPDSRoot() || item.isOPDSDir())
						image.setImageResource(Utils.resolveResourceIdByAttr(mActivity, R.attr.cr3_browser_folder_opds_drawable, R.drawable.cr3_browser_folder_opds));
					else if (item.isSearchShortcut() || isOPDSSearchItem(item))
						image.setImageResource(Utils.resolveResourceIdByAttr(mActivity, R.attr.cr3_browser_find_drawable, R.drawable.cr3_browser_find));
					else if ( item.isRecentDir() )
						image.setImageResource(Utils.resolveResourceIdByAttr(mActivity, R.attr.cr3_browser_folder_recent_drawable, R.drawable.cr3_browser_folder_recent));
					else if ( item.isArchive )
						image.setImageResource(Utils.resolveResourceIdByAttr(mActivity, R.attr.cr3_browser_folder_zip_drawable, R.drawable.cr3_browser_folder_zip));
					else
						image.setImageResource(Utils.resolveResourceIdByAttr(mActivity, R.attr.cr3_browser_folder_drawable, R.drawable.cr3_browser_folder));

					String title = item.filename;
					
					setText(name, title);

					if ( item.isBooksByGenreDir() ) {
						if (item.tag instanceof Integer) {
							int code = (Integer) item.tag;
							setText(field1, mActivity.getString(R.string.lib_count_books, (code & FileInfo.GENRE_DATA_BOOKCOUNT_MASK)));
							if ((code & FileInfo.GENRE_DATA_INCCHILD_MASK) == FileInfo.GENRE_DATA_INCCHILD_MASK) {
								setText(field2, mActivity.getString(R.string.including_subgenres));
							} else {
								setText(field2, "");
							}
						} else {
							setText(field1, "");
							setText(field2, "");
						}
					} else if ( item.isBooksByAuthorDir() ) {
						int bookCount = 0;
						if (item.fileCount() > 0)
							bookCount = item.fileCount();
						else if (item.tag != null && item.tag instanceof Integer)
							bookCount = (Integer)item.tag;
						setText(field1, mActivity.getString(R.string.lib_count_books, bookCount));
						setText(field2, "");
					} else if ( item.isBooksBySeriesDir() ) {
						int bookCount = 0;
						if (item.fileCount() > 0)
							bookCount = item.fileCount();
						else if (item.tag != null && item.tag instanceof Integer)
							bookCount = (Integer)item.tag;
						setText(field1, mActivity.getString(R.string.lib_count_books, bookCount));
						setText(field2, "");
					} else  if (isOPDSSearchItem(item)) {
						setText(field1, mActivity.getString(R.string.opds_search_prompt));
						setText(field2, "");
					} else  if (isGutenbergTopicsItem(item)) {
						setText(field1, item.title);
						setText(field2, "");
					} else  if (item.isOPDSDir()) {
						setText(field1, item.title);
						setText(field2, "");
					} else  if ( !item.isOPDSDir() && !item.isSearchShortcut() && ((!item.isOPDSRoot() && !item.isBooksByAuthorRoot() && !item.isBooksBySeriesRoot() && !item.isBooksByTitleRoot()) || item.dirCount()>0)) {
						setText(field1, mActivity.getString(R.string.lib_count_books, item.fileCount()));
						setText(field2, item.dirCount() > 0 ? mActivity.getString(R.string.lib_count_folders, item.dirCount()) : "");
					} else {
						setText(field1, "");
						setText(field2, "");
					}
				} else {
					boolean isSimple = (viewType == VIEW_TYPE_FILE_SIMPLE);
					if ( image!=null ) {
						if ( isSimple ) {
							image.setImageResource(item.format.getIconResourceId());
						} else {
							if (coverPagesEnabled) {
								image.setImageDrawable(mCoverpageManager.getCoverpageDrawableFor(mActivity.getDB(), item));
								image.setMinimumHeight(coverPageHeight);
								image.setMinimumWidth(coverPageWidth);
								image.setMaxHeight(coverPageHeight);
								image.setMaxWidth(coverPageWidth);
								image.setTag(item);
							} else {
								image.setImageDrawable(null);
								image.setMinimumHeight(0);
								image.setMinimumWidth(0);
								image.setMaxHeight(0);
								image.setMaxWidth(0);
							}
						}
					}
					if ( isSimple ) {
						String fn = item.getFileNameToDisplay();
						setText( filename, fn );
					} else {
						setText( author, Utils.formatAuthors(item.authors) );
						String seriesName = Utils.formatSeries(item.series, item.seriesNumber);
						String title = item.title;
						String filename1 = item.filename;
						String filename2 = item.isArchive && item.arcname != null /*&& !item.isDirectory */
								? new File(item.arcname).getName() : null;
								
						if ( title==null || title.length()==0 ) {
							title = filename1;
							if (seriesName==null)
								seriesName = filename2;
						} else if (seriesName==null && !item.isOPDSBook())
							seriesName = filename1; // Rovka Reader: for catalog books this would be the raw description
						// Rovka Reader: catalog rating (stars) under the title, before the series
						if (item.isOPDSBook() && item.tag instanceof EntryInfo) {
							String stars = ((EntryInfo) item.tag).getRatingStars();
							if (stars != null)
								seriesName = seriesName != null ? stars + "  \u00b7  " + seriesName : stars;
						}
						
						setText( name, title );
						setText( series, seriesName );

//						field1.setVisibility(VISIBLE);
//						field2.setVisibility(VISIBLE);
//						field3.setVisibility(VISIBLE);
						// Rovka Reader: "EPUB · 446 KB · ★★★" and "18% · nov. 22." (or "Finished")
						if (field1 != null) {
							StringBuilder sb = new StringBuilder();
							if (item.format != null && item.format != DocumentFormat.NONE)
								sb.append(item.format.name().toUpperCase());
							if (item.size > 0)
								sb.append(sb.length() > 0 ? " \u00b7 " : "").append(Utils.formatSize(item.size)).append('B');
							if (item.getRate() > 0 && item.getRate() <= 5)
								sb.append(" \u00b7 ").append("\u2605\u2605\u2605\u2605\u2605".substring(0, item.getRate()));
							field1.setText(sb.toString());
						}
						if (field2 != null) {
							Bookmark pos = mHistory.getLastPos(item);
							String p = "";
							if (item.getReadingState() == FileInfo.STATE_FINISHED)
								p = mActivity.getString(R.string.be_state_finished);
							else if (pos != null && pos.getPercent() > 0)
								p = (pos.getPercent() / 100) + "%" + (pos.getTimeStamp() > 0 ? " \u00b7 " + Utils.formatDate(mActivity, pos.getTimeStamp()) : "");
							else if (item.getReadingState() == FileInfo.STATE_TO_READ)
								p = mActivity.getString(R.string.be_state_toread);
							field2.setText(p);
						}
						if (infoButton != null)
							infoButton.setVisibility(View.GONE);	// long press opens the book details
					} 
					
				}
			}
		}
		
		public View getView(int position, View convertView, ViewGroup parent) {
			if (currDirectory == null)
				return null;
			View view;
			ViewHolder holder;
			int vt = getItemViewType(position);
			if (convertView == null) {
				if ( vt==VIEW_TYPE_LEVEL_UP )
					view = mInflater.inflate(R.layout.browser_item_parent_dir, null);
				else if ( vt==VIEW_TYPE_DIRECTORY )
					view = mInflater.inflate(R.layout.browser_item_folder, null);
				else if ( vt==VIEW_TYPE_FILE_SIMPLE )
					view = mInflater.inflate(R.layout.browser_item_book_simple, null);
				else if (vt == VIEW_TYPE_OPDS_BOOK)
					view = mInflater.inflate(R.layout.browser_item_opds_book, null);
				else
					view = mInflater.inflate(R.layout.browser_item_book, null);
				holder = new ViewHolder();
				holder.image = view.findViewById(R.id.book_icon);
				holder.name = view.findViewById(R.id.book_name);
				holder.author = view.findViewById(R.id.book_author);
				holder.series = view.findViewById(R.id.book_series);
				holder.filename = view.findViewById(R.id.book_filename);
				holder.field1 = view.findViewById(R.id.browser_item_field1);
				holder.field2 = view.findViewById(R.id.browser_item_field2);
				//holder.field3 = (TextView)view.findViewById(R.id.browser_item_field3);
				holder.infoButton = view.findViewById(R.id.browser_item_button_info);
				holder.chevron = view.findViewById(R.id.browser_item_chevron);
				holder.body = view;
				view.setTag(holder);
			} else {
				view = convertView;
				holder = (ViewHolder)view.getTag();
			}
			holder.viewType = vt;
			FileInfo item = (FileInfo)getItem(position);
			FileInfo parentItem = null;//item!=null ? item.parent : null;
			if ( vt == VIEW_TYPE_LEVEL_UP ) {
				item = null;
				parentItem = currDirectory;
			}
			holder.setItem(item, parentItem);
			rovkaStyle(holder, item, vt == VIEW_TYPE_DIRECTORY, vt == VIEW_TYPE_OPDS_BOOK);
//			if ( DeviceInfo.FORCE_HC_THEME ) {
//				view.setBackgroundColor(Color.WHITE);
//			}
			return view;
		}

		public int getViewTypeCount() {
			if (currDirectory == null)
				return 1;
			return VIEW_TYPE_COUNT;
		}

		public boolean hasStableIds() {
			return true;
		}

		public boolean isEmpty() {
			if (currDirectory == null)
				return true;
			return mScanner.mFileList.size()==0;
		}

	}
	
	// Rovka Reader: only the visible OPDS items (and a few around them) get their covers downloaded
	private static final int COVER_PRELOAD_MARGIN = 4;
	private int lastVisibleFirst = -1, lastVisibleCount = -1;
	private FileInfo lastVisibleDir = null;

	// Rovka Reader: the feed task of each OPDS folder, to load its next page on scroll
	// (identity-based list: FileInfo.hashCode() walks parent and children, so it cannot be a hash key)
	private static final int MAX_PAGING_TASKS = 20;
	private final ArrayList<PagingEntry> opdsPagingTasks = new ArrayList<>();

	private static class PagingEntry {
		final java.lang.ref.WeakReference<FileInfo> dir;
		final OPDSUtil.DownloadTask task;
		PagingEntry(FileInfo dir, OPDSUtil.DownloadTask task) {
			this.dir = new java.lang.ref.WeakReference<>(dir);
			this.task = task;
		}
	}

	private void putPagingTask(FileInfo dir, OPDSUtil.DownloadTask task) {
		for (int i = opdsPagingTasks.size() - 1; i >= 0; i--) {
			FileInfo d = opdsPagingTasks.get(i).dir.get();
			if (d == null || d == dir) opdsPagingTasks.remove(i);
		}
		opdsPagingTasks.add(new PagingEntry(dir, task));
		while (opdsPagingTasks.size() > MAX_PAGING_TASKS) opdsPagingTasks.remove(0);
	}

	private OPDSUtil.DownloadTask getPagingTask(FileInfo dir) {
		for (PagingEntry e : opdsPagingTasks) {
			if (e.dir.get() == dir) return e.task;
		}
		return null;
	}
	private static final int OPDS_LOAD_MORE_THRESHOLD = 10;

	private void checkLoadMore(FileInfo dir, int first, int count) {
		if (dir == null || !dir.isOPDSDir()) return;
		int total = dir.dirCount() + dir.fileCount();
		if (total == 0 || first + count < total - OPDS_LOAD_MORE_THRESHOLD) return;
		OPDSUtil.DownloadTask task = getPagingTask(dir);
		if (task != null && task.hasMore())
			task.loadMore();
	}

	private void updateVisibleCovers(int first, int count) {
		FileInfo dir = currDirectory;
		checkLoadMore(dir, first, count);
		if (dir == null || !dir.isOPDSDir()) {
			if (lastVisibleDir != null) {
				mCoverpageManager.clearVisibleItems();
				lastVisibleDir = null;
			}
			return;
		}
		if (count <= 0) return;
		if (dir == lastVisibleDir && first == lastVisibleFirst && count == lastVisibleCount) return;
		lastVisibleDir = dir;
		lastVisibleFirst = first;
		lastVisibleCount = count;
		int from = Math.max(0, first - COVER_PRELOAD_MARGIN);
		int to = Math.min(dir.dirCount() + dir.fileCount() - 1, first + count - 1 + COVER_PRELOAD_MARGIN);
		ArrayList<FileInfo> visible = new ArrayList<>();
		for (int i = from; i <= to; i++) {
			FileInfo item = dir.getItem(i);
			if (item != null) visible.add(item);
		}
		mCoverpageManager.setVisibleItems(visible);
	}

	private void setCurrDirectory(FileInfo newCurrDirectory) {
		if (currDirectory != null && currDirectory != newCurrDirectory) {
			ArrayList<CoverpageManager.ImageItem> filesToUqueue = new ArrayList<CoverpageManager.ImageItem>();
			for (int i=0; i<currDirectory.fileCount(); i++)
				filesToUqueue.add(new CoverpageManager.ImageItem(currDirectory.getFile(i), -1, -1));
			mCoverpageManager.unqueue(filesToUqueue);
		}
		if (currDirectory != newCurrDirectory) {
			// visibility of the old list no longer applies; the next onScroll sets the new one
			mCoverpageManager.clearVisibleItems();
			lastVisibleDir = null;
			lastVisibleFirst = lastVisibleCount = -1;
		}
		currDirectory = newCurrDirectory;
	}
	
	private void showDirectoryInternal( final FileInfo dir, final FileInfo file )
	{
		BackgroundThread.ensureGUI();
		setCurrDirectory(dir);
		
		if (dir!=null && dir != currDirectory) {
			log.i("Showing directory " + dir + " " + Thread.currentThread().getName());
			if (dir.isRecentDir())
				mActivity.setLastLocation(dir.getPathName());
			else if (!dir.isSpecialDir())
				mActivity.setLastDirectory(dir.getPathName());
		}
		if ( !BackgroundThread.isGUIThread() )
			throw new IllegalStateException("showDirectoryInternal should be called from GUI thread!");
		int index = dir!=null ? dir.getItemIndex(file) : -1;

		String title = "";
		if (dir != null) {
			title = dir.filename;
			if (!dir.isSpecialDir())
				title = dir.getPathName();
		}
		
		mActivity.setBrowserTitle(title);
		if (mListView.getAdapter() != currentListAdapter)
			mListView.setAdapter(currentListAdapter);
		currentListAdapter.notifyDataSetChanged();
		mListView.setSelection(index);
		mListView.setChoiceMode(ListView.CHOICE_MODE_SINGLE);
		mListView.invalidate();
	}

	private class MyGestureListener extends SimpleOnGestureListener {

		@Override
		public boolean onFling(MotionEvent e1, MotionEvent e2, float velocityX,
				float velocityY) {
			if (e1 == null || e2 == null)
				return false;
			int thresholdDistance = mActivity.getPalmTipPixels() * 2;
			int thresholdVelocity = mActivity.getPalmTipPixels();
			int x1 = (int)e1.getX();
			int x2 = (int)e2.getX();
			int y1 = (int)e1.getY();
			int y2 = (int)e2.getY();
			int dist = x2 - x1;
			int adist = dist > 0 ? dist : -dist;
			int ydist = y2 - y1;
			int aydist = ydist > 0 ? ydist : -ydist;
			int vel = (int)velocityX;
			if (vel<0)
				vel = -vel;
			if (vel > thresholdVelocity && adist > thresholdDistance && adist > aydist * 2) {
				if (dist > 0) {
					log.d("LTR fling detected: moving to parent");
					showParentDirectory();
					return true;
				} else {
					log.d("RTL fling detected: show menu");
					mActivity.openOptionsMenu();
					return true;
				}
			}
			return false;
		}
		
	}
	
    private abstract class Task implements Engine.EngineTask {
    	
		public void done() {
			// override to do something useful
		}

		public void fail(Exception e) {
			// do nothing, just log exception
			// override to do custom action
			log.e("Task " + this.getClass().getSimpleName() + " is failed with exception " + e.getMessage(), e);
		}
    }

    public FileInfo getCurrentDir() {
    	return currDirectory;
    }

    private boolean coverPagesEnabled = true;
    private int coverPageHeight = 120;
    private int coverPageWidth = 90;
    private int coverPageSizeOption = 1; // 0==small, 2==BIG
    private int screenWidth = 480;
    private int screenHeight = 320;
    private void setCoverSizes(int screenWidth, int screenHeight) {
    	this.screenWidth = screenWidth;
    	this.screenHeight = screenHeight;
    	int minScreenSize = Math.min(screenWidth, screenHeight);
    	// Rovka Reader: in dp, so the covers are not tiny on dense screens
    	float density = getResources().getDisplayMetrics().density;
    	int minh = (int) (72 * density);
    	int maxh = Math.max(minh, Math.min(minScreenSize / 3, (int) (150 * density)));
    	int avgh = (int) (96 * density);
    	if (avgh > maxh) avgh = maxh;
    	int h = avgh; // medium
    	if (coverPageSizeOption == 2)
    		h = maxh; // big
    	else if (coverPageSizeOption == 0)
    		h = minh; // small
    	int w = h * 3 / 4;
    	if (coverPageHeight != h) {
	    	coverPageHeight = h;
	    	coverPageWidth = w;
	    	if (mCoverpageManager.setCoverpageSize(coverPageWidth, coverPageHeight))
	    		currentListAdapter.notifyDataSetChanged();
    	}
    }

    @Override
	protected void onSizeChanged(final int w, final int h, int oldw, int oldh) {
    	setCoverSizes(w, h);
	}
    
    public void setCoverPageSizeOption(int coverPageSizeOption) {
    	if (this.coverPageSizeOption == coverPageSizeOption)
    		return;
    	this.coverPageSizeOption = coverPageSizeOption;
    	setCoverSizes(screenWidth, screenHeight);
    }

    public void setCoverPageFontFace(String face) {
    	if (mCoverpageManager.setFontFace(face))
    		currentListAdapter.notifyDataSetChanged();
    }

	public void setCoverPagesEnabled(boolean coverPagesEnabled)
	{
		this.coverPagesEnabled = coverPagesEnabled;
		if ( !coverPagesEnabled ) {
			//mCoverpageManager.clear();
		}
		currentListAdapter.notifyDataSetChanged();
	}

	public void setCoverpageData(FileInfo fileInfo, byte[] data) {
		mCoverpageManager.setCoverpageData(mActivity.getDB(), fileInfo, data);
		currentListAdapter.notifyInvalidated();
	}
	
	@Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
		mActivity.onUserActivity();
       if( this.mListView != null ) {
            if (this.mListView.onKeyDown(keyCode, event))
            	return true;
        }
        return super.onKeyDown(keyCode, event);
    }
}

