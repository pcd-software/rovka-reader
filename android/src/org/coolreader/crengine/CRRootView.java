/*
 * CoolReader for Android
 * Copyright (C) 2012-2015 Vadim Lopatin <coolreader.org@gmail.com>
 * Copyright (C) 2013 Alexey Kabelitskiy <akabelytskyi@hmstn.com>
 * Copyright (C) 2018-2021 Aleksey Chernov <valexlin@gmail.com>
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

import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.Color;
import android.graphics.drawable.ClipDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import org.coolreader.CoolReader;
import org.coolreader.R;
import org.coolreader.crengine.CoverpageManager.CoverpageReadyListener;

import java.util.ArrayList;
import java.util.List;

public class CRRootView extends ViewGroup implements CoverpageReadyListener {

	public static final Logger log = L.create("cr");

	private final CoolReader mActivity;
	private ViewGroup mView;
	private LinearLayout mRecentBooksScroll;
	private LinearLayout mFilesystemScroll;
	private LinearLayout mLibraryScroll;
	private LinearLayout mOnlineCatalogsScroll;
	private CoverpageManager mCoverpageManager;
	private int coverWidth;
	private int coverHeight;
	private int currentCoverWidth;
	private int currentCoverHeight;
	private FileInfo searchShortcut;

	// ===== Rovka Reader: home screen palette (light / dark) =====
	private int cBg, cSurface, cInk, cMuted, cTrack, cLine, cAccent, cOnAccent, cAccentSoft, cRipple;

	private boolean isDarkTheme() {
		InterfaceTheme t = mActivity.getCurrentTheme();
		String c = t != null ? t.getCode() : "";
		return "DARK".equals(c) || "BLACK".equals(c) || "GRAY1".equals(c) || "HICONTRAST2".equals(c);
	}

	private void loadPalette() {
		if (isDarkTheme()) {
			// warm graphite instead of pure black
			cBg = 0xFF24211E; cSurface = 0xFF302C28; cInk = 0xFFF0EBE4; cMuted = 0xFFB8B0A6;
			cTrack = 0xFF48433D; cLine = 0xFF524C45; cAccent = 0xFF8DD3C9; cOnAccent = 0xFF0F1F1D;
			cAccentSoft = 0x338DD3C9; cRipple = 0x33FFFFFF;
		} else {
			// Rovka Reader: the app color chosen in the settings (paper, rose, sage, lavender)
			RovkaUi u = RovkaUi.of(mActivity, false);
			cBg = u.bg; cSurface = u.surface; cInk = u.ink; cMuted = u.muted;
			cTrack = u.track; cLine = u.line; cAccent = u.accent; cOnAccent = u.onAccent;
			cAccentSoft = u.accentSoft; cRipple = u.ripple;
		}
	}

	private int dp(int v) {
		return Math.round(v * getResources().getDisplayMetrics().density);
	}

	private GradientDrawable rounded(int color, int radiusDp) {
		GradientDrawable d = new GradientDrawable();
		d.setShape(GradientDrawable.RECTANGLE);
		d.setCornerRadius(dp(radiusDp));
		d.setColor(color);
		return d;
	}

	/** Rounded background with touch ripple. */
	private Drawable clickable(int color, int radiusDp) {
		return new RippleDrawable(ColorStateList.valueOf(cRipple), rounded(color, radiusDp), rounded(Color.WHITE, radiusDp));
	}

	private Drawable dashedOutline(int radiusDp) {
		GradientDrawable d = rounded(Color.TRANSPARENT, radiusDp);
		d.setStroke(dp(1) + dp(1) / 2, cLine, dp(6), dp(4));
		return new RippleDrawable(ColorStateList.valueOf(cRipple), d, rounded(Color.WHITE, radiusDp));
	}

	private void styleProgress(ProgressBar pb, int heightDp) {
		int r = Math.max(1, heightDp / 2);
		Drawable progress = new ClipDrawable(rounded(cAccent, r), Gravity.START, ClipDrawable.HORIZONTAL);
		LayerDrawable ld = new LayerDrawable(new Drawable[] { rounded(cTrack, r), progress });
		ld.setId(0, android.R.id.background);
		ld.setId(1, android.R.id.progress);
		pb.setProgressDrawable(ld);
		pb.setIndeterminate(false);
	}

	private int readPercent(FileInfo item) {
		if (Services.getHistory() == null || item == null)
			return 0;
		Bookmark b = Services.getHistory().getLastPos(item);
		return b != null ? Math.max(0, Math.min(10000, b.getPercent())) : 0;
	}

	private boolean isFinished(FileInfo item, int percent) {
		return item.getReadingState() == FileInfo.STATE_FINISHED || percent >= 9950;
	}

	private void setCoverSize(ImageView cover, int w, int h) {
		// CoverImage reserves 6% for its shadow
		ViewGroup.LayoutParams lp = cover.getLayoutParams();
		int lw = w * 106 / 100, lh = h * 106 / 100;
		if (lp == null)
			lp = new LinearLayout.LayoutParams(lw, lh);
		lp.width = lw;
		lp.height = lh;
		cover.setLayoutParams(lp);
	}
	private BookInfo currentBook;
	private CoverpageReadyListener coverpageListener;
	public CRRootView(CoolReader activity) {
		super(activity);
		this.mActivity = activity;
		this.setLayoutParams(new LayoutParams(LayoutParams.FILL_PARENT, LayoutParams.FILL_PARENT));
		this.mCoverpageManager = Services.getCoverpageManager();


		// Rovka Reader: fixed, density based cover sizes (recent books / continue reading card)
		coverWidth = dp(104);
		coverHeight = dp(156);
		currentCoverWidth = dp(96);
		currentCoverHeight = dp(144);
    	setFocusable(true);
    	setFocusableInTouchMode(true);
		createViews();
		
	}
	
	
	
	private long menuDownTs = 0;
	private long backDownTs = 0;

	@Override
	public boolean onKeyDown(int keyCode, KeyEvent event) {
		if (event.getKeyCode() == KeyEvent.KEYCODE_MENU) {
			//L.v("CRRootView.onKeyDown(" + keyCode + ")");
			if (event.getRepeatCount() == 0)
				menuDownTs = Utils.timeStamp();
			return true;
		}
		if (event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
			//L.v("CRRootView.onKeyDown(" + keyCode + ")");
			if (event.getRepeatCount() == 0)
				backDownTs = Utils.timeStamp();
			return true;
		}
		return super.onKeyDown(keyCode, event);
	}

	@Override
	public boolean onKeyUp(int keyCode, KeyEvent event) {
		if (event.getKeyCode() == KeyEvent.KEYCODE_MENU) {
			long duration = Utils.timeInterval(menuDownTs);
			L.v("CRRootView.onKeyUp(" + keyCode + ") duration = " + duration);
			if (duration > 700 && duration < 10000)
				mActivity.showBrowserOptionsDialog();
			else
				showMenu();
			return true;
		}
		if (event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
			long duration = Utils.timeInterval(backDownTs);
			L.v("CRRootView.onKeyUp(" + keyCode + ") duration = " + duration);
			if (duration > 700 && duration < 10000 || !mActivity.isBookOpened()) {
				mActivity.finish();
				return true;
			} else {
				mActivity.showReader();
				return true;
			}
		}
		return super.onKeyUp(keyCode, event);
	}



	private InterfaceTheme lastTheme;
	public void onThemeChange(InterfaceTheme theme) {
		if (lastTheme != theme) {
			lastTheme = theme;
			createViews();
		}
	}

	/** Rovka Reader: the app color changed: built again in it. */
	public void onPaletteChange() {
		createViews();
	}
	
	public void onClose() {
		this.mCoverpageManager.removeCoverpageReadyListener(coverpageListener);
		coverpageListener = null;
		super.onDetachedFromWindow();
	}

	private void setBookInfoItem(ViewGroup baseView, int viewId, String value) {
		TextView view = (TextView)baseView.findViewById(viewId);
		if (view != null) {
			if (value != null && value.length() > 0) {
				view.setText(value);
			} else {
				view.setText("");
			}
		}
	}
	
	private void updateCurrentBook(BookInfo book) {
		currentBook = book;
		ImageView cover = mView.findViewById(R.id.book_cover);
		ProgressBar progress = mView.findViewById(R.id.progress_current);
		View continueBtn = mView.findViewById(R.id.btn_continue);
		View continueLbl = mView.findViewById(R.id.lbl_continue);
		if (currentBook != null) {
			FileInfo item = currentBook.getFileInfo();
			setCoverSize(cover, currentCoverWidth, currentCoverHeight);
			cover.setVisibility(VISIBLE);
			cover.setImageDrawable(mCoverpageManager.getCoverpageDrawableFor(mActivity.getDB(), item, currentCoverWidth, currentCoverHeight));
			cover.setTag(new CoverpageManager.ImageItem(item, currentCoverWidth, currentCoverHeight));

			String title = !Utils.empty(item.title) ? item.title : item.getFileNameToDisplay();
			setBookInfoItem(mView, R.id.lbl_book_title, title);
			String authors = Utils.formatAuthors(item.authors);
			if (authors != null && authors.trim().equalsIgnoreCase("unknown"))
				authors = "";
			setBookInfoItem(mView, R.id.lbl_book_author, authors);
			setBookInfoItem(mView, R.id.lbl_book_series, Utils.formatSeries(item.series, item.seriesNumber));
			// the text column is at least as tall as the cover
			mView.findViewById(R.id.current_book_text).setMinimumHeight(currentCoverHeight * 106 / 100);
			int percent = readPercent(item);
			progress.setVisibility(VISIBLE);
			progress.setProgress(percent);
			String info = isFinished(item, percent) ? mActivity.getString(R.string.home_finished)
					: (percent > 0 ? (percent / 100) + "%" : "");
			setBookInfoItem(mView, R.id.lbl_book_info, info);
			continueBtn.setVisibility(VISIBLE);
			continueLbl.setVisibility(VISIBLE);
		} else {
			log.w("No current book in history");
			cover.setImageDrawable(null);
			cover.setVisibility(GONE);
			progress.setVisibility(GONE);
			continueBtn.setVisibility(GONE);
			continueLbl.setVisibility(GONE);
			setBookInfoItem(mView, R.id.lbl_book_title, mActivity.getString(R.string.home_no_book));
			setBookInfoItem(mView, R.id.lbl_book_author, "");
			setBookInfoItem(mView, R.id.lbl_book_series, "");
			setBookInfoItem(mView, R.id.lbl_book_info, "");
		}
		TextView series = mView.findViewById(R.id.lbl_book_series);
		series.setVisibility(Utils.empty(series.getText().toString()) ? GONE : VISIBLE);
		TextView author = mView.findViewById(R.id.lbl_book_author);
		author.setVisibility(Utils.empty(author.getText().toString()) ? GONE : VISIBLE);
	}

	private final static int MAX_RECENT_BOOKS = 12;
	private void updateRecentBooks(ArrayList<BookInfo> books) {
		ArrayList<FileInfo> files = new ArrayList<>();
		for (int i = 1; i <= MAX_RECENT_BOOKS && books != null && i < books.size(); i++)
			files.add(books.get(i).getFileInfo());
		mView.findViewById(R.id.recent_header).setVisibility(files.isEmpty() ? GONE : VISIBLE);
		mView.findViewById(R.id.recent_scroll).setVisibility(files.isEmpty() ? GONE : VISIBLE);
		LayoutInflater inflater = LayoutInflater.from(mActivity);
		mRecentBooksScroll.removeAllViews();
		for (final FileInfo item : files) {
			final View view = inflater.inflate(R.layout.root_item_recent_book, mRecentBooksScroll, false);
			ImageView cover = view.findViewById(R.id.book_cover);
			ProgressBar progress = view.findViewById(R.id.book_progress);
			TextView label = view.findViewById(R.id.book_name);
			TextView status = view.findViewById(R.id.book_status);
			setCoverSize(cover, coverWidth, coverHeight);
			cover.setTag(new CoverpageManager.ImageItem(item, coverWidth, coverHeight));
			cover.setImageDrawable(mCoverpageManager.getCoverpageDrawableFor(mActivity.getDB(), item, coverWidth, coverHeight));
			int percent = readPercent(item);
			styleProgress(progress, 4);
			progress.setProgress(percent);
			String title = !Utils.empty(item.title) ? item.title : item.getFileNameToDisplay();
			label.setText(title != null ? title : "");
			label.setTextColor(cInk);
			label.setMaxWidth(coverWidth);
			label.setWidth(coverWidth);
			String st = isFinished(item, percent) ? mActivity.getString(R.string.home_finished)
					: (percent > 0 ? (percent / 100) + "%" : Utils.formatAuthors(item.authors));
			status.setText(st != null ? st : "");
			status.setTextColor(cMuted);
			status.setMaxWidth(coverWidth);
			view.setBackground(clickable(Color.TRANSPARENT, 8));
			view.setOnClickListener(v -> mActivity.loadDocument(item, true));
			view.setOnLongClickListener(v -> {
				showDetails(item);
				return true;
			});
			mRecentBooksScroll.addView(view);
		}
		mRecentBooksScroll.invalidate();
	}

	// ===== Rovka Reader: reading statistics card =====

	private LinearLayout mStatsCard;

	/** "This month: 2 books · 9 hours" card under the current book; opens the statistics. */
	private void refreshStatsCard() {
		if (mView == null)
			return;
		final LinearLayout content = mView.findViewById(R.id.root_content);
		final View currentBook = mView.findViewById(R.id.current_book);
		if (content == null || currentBook == null) {
			log.w("stats card: home layout not found");
			return;
		}
		log.d("stats card: refreshing");
		ReadingStats.get(mActivity).homeCard(data -> {
			log.d("stats card: books=" + data[0] + " ms=" + data[1] + " card=" + (mStatsCard != null));
			final RovkaUi ui = RovkaUi.of(mActivity);
			// the home view may have been rebuilt (theme) while the data was loading: attach to the current one
			if (mView == null || content != mView.findViewById(R.id.root_content))
				return;
			if (mStatsCard == null || mStatsCard.getParent() != content) {
				if (mStatsCard != null && mStatsCard.getParent() instanceof ViewGroup)
					((ViewGroup) mStatsCard.getParent()).removeView(mStatsCard);
				mStatsCard = new LinearLayout(mActivity);
				mStatsCard.setOrientation(LinearLayout.HORIZONTAL);
				mStatsCard.setGravity(Gravity.CENTER_VERTICAL);
				mStatsCard.setClickable(true);
				mStatsCard.setFocusable(true);
				mStatsCard.setOnClickListener(v -> new StatsDialog(mActivity).show());
				LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
				lp.leftMargin = lp.rightMargin = ui.dp(20);
				lp.topMargin = ui.dp(12);
				int at = content.indexOfChild(currentBook);
				content.addView(mStatsCard, at >= 0 ? at + 1 : Math.min(3, content.getChildCount()), lp);
			}
			mStatsCard.removeAllViews();
			mStatsCard.setPadding(ui.dp(16), ui.dp(14), ui.dp(12), ui.dp(14));
			mStatsCard.setBackground(clickable(ui.surface, 22));

			LinearLayout left = new LinearLayout(mActivity);
			left.setOrientation(LinearLayout.VERTICAL);
			TextView label = new TextView(mActivity);
			label.setText(mActivity.getString(R.string.stats_this_month).toUpperCase(java.util.Locale.getDefault()));
			label.setTextSize(12);
			label.setTextColor(ui.muted);
			label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
			left.addView(label);
			TextView nums = new TextView(mActivity);
			long books = data[0], hours = Math.round(data[1] / 3600000.0);
			android.text.SpannableStringBuilder sb = new android.text.SpannableStringBuilder();
			appendBig(sb, String.valueOf(books), ui);
			sb.append(" ").append(mActivity.getResources().getQuantityString(R.plurals.stats_books_unit, (int) books)).append("    ");
			appendBig(sb, String.valueOf(hours), ui);
			sb.append(" ").append(mActivity.getResources().getQuantityString(R.plurals.stats_hours_unit, (int) hours));
			nums.setText(sb);
			nums.setTextSize(14);
			nums.setTextColor(ui.muted);
			nums.setPadding(0, ui.dp(2), 0, 0);
			left.addView(nums);
			int goal = 0;
			try {
				goal = Integer.parseInt(mActivity.settings().getProperty(Settings.PROP_APP_STATS_YEAR_GOAL, "0"));
			} catch (Exception ignored) {}
			final TextView goalView = new TextView(mActivity);
			goalView.setTextSize(13);
			goalView.setTextColor(ui.accent);
			goalView.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
			goalView.setVisibility(View.GONE);
			left.addView(goalView);
			if (goal > 0) {
				final int g = goal;
				ReadingStats.get(mActivity).booksThisYear(n -> {
					goalView.setText(mActivity.getString(R.string.stats_goal_home, n, g));
					goalView.setVisibility(View.VISIBLE);
				});
			}
			mStatsCard.addView(left, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

			long[] months = new long[6];
			System.arraycopy(data, 2, months, 0, 6);
			StatsDialog.BarChartView bars = new StatsDialog.BarChartView(mActivity, months, 5, ui);
			LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ui.dp(66), ui.dp(44));
			blp.rightMargin = ui.dp(8);
			mStatsCard.addView(bars, blp);
			ImageView chevron = new ImageView(mActivity);
			chevron.setImageResource(R.drawable.rovka_ic_forward);
			chevron.setColorFilter(ui.muted);
			mStatsCard.addView(chevron, new LinearLayout.LayoutParams(ui.dp(18), ui.dp(18)));
			mStatsCard.setContentDescription(mActivity.getString(R.string.stats_title) + ": " + nums.getText());
		});
	}

	private static void appendBig(android.text.SpannableStringBuilder sb, String s, RovkaUi ui) {
		int start = sb.length();
		sb.append(s);
		sb.setSpan(new android.text.style.TextAppearanceSpan("serif", Typeface.BOLD, ui.dp(24), ColorStateList.valueOf(ui.ink), null),
				start, sb.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
	}

	public void refreshRecentBooks() {
		BackgroundThread.instance().postGUI(() -> mActivity.waitForCRDBService(() -> {
			if (Services.getHistory() != null && mActivity.getDB() != null)
				Services.getHistory().getOrLoadRecentBooks(mActivity.getDB(), bookList -> {
					updateCurrentBook(bookList != null && bookList.size() > 0 ? bookList.get(0) : null);
					updateRecentBooks(bookList);
				});
		}));
		refreshStatsCard();
	}

	public void refreshOnlineCatalogs() {
		mActivity.waitForCRDBService(() -> mActivity.getDB().loadOPDSCatalogs(this::updateOnlineCatalogs));
	}

    public void refreshFileSystemFolders() {
        hideFolders(mFilesystemScroll);	// Rovka Reader: no folders on the home screen
    }

	ArrayList<FileInfo> lastCatalogs = new ArrayList<>();
	private void updateOnlineCatalogs(ArrayList<FileInfo> catalogs) {
		if (Services.getScanner() == null)
			return;
		FileInfo opdsRoot = Services.getScanner().getOPDSRoot();
		if (opdsRoot.dirCount() == 0)
			opdsRoot.addItems(catalogs);
		catalogs.add(0, opdsRoot);
		
//		if (lastCatalogs.equals(catalogs)) {
//			return; // not changed
//		}
		lastCatalogs = catalogs;

		// Rovka Reader: catalog cards, the "new catalog" card last
		LayoutInflater inflater = LayoutInflater.from(mActivity);
		mOnlineCatalogsScroll.removeAllViews();
		ArrayList<View> cards = new ArrayList<>();
		for (final FileInfo item : catalogs) {
			if (item.isOPDSRoot())
				continue;
			final View view = inflater.inflate(R.layout.root_item_online_catalog, null);
			ImageView icon = view.findViewById(R.id.item_icon);
			TextView label = view.findViewById(R.id.item_name);
			TextView sub = view.findViewById(R.id.item_sub);
			icon.setBackground(rounded(cAccentSoft, 18));
			icon.setColorFilter(cAccent);
			label.setText(item.getFileNameToDisplay());
			label.setTextColor(cInk);
			String host = null;
			try {
				// Rovka Reader: the address can be hidden in the catalog's settings
				if (!LibrarySheets.catalogUrlHidden(mActivity, item.getOPDSUrl()))
					host = new java.net.URL(item.getOPDSUrl()).getHost();
				if (host != null && host.startsWith("www."))
					host = host.substring(4);
			} catch (Exception ignored) {}
			sub.setText(host != null ? host : "");
			sub.setTextColor(cMuted);
			sub.setVisibility(Utils.empty(host) ? GONE : VISIBLE);
			view.setBackground(clickable(cSurface, 16));
			view.setOnClickListener(v -> mActivity.showCatalog(item));
			view.setOnLongClickListener(v -> {
				mActivity.editOPDSCatalog(item);
				return true;
			});
			cards.add(view);
		}
		View add = inflater.inflate(R.layout.root_item_online_catalog, null);
		ImageView addIcon = add.findViewById(R.id.item_icon);
		addIcon.setImageResource(R.drawable.rovka_ic_plus);
		addIcon.setColorFilter(cAccent);
		TextView addLabel = add.findViewById(R.id.item_name);
		addLabel.setText(R.string.home_add_catalog);
		addLabel.setTextColor(cAccent);
		add.findViewById(R.id.item_sub).setVisibility(GONE);
		add.setBackground(dashedOutline(16));
		add.setOnClickListener(v -> mActivity.editOPDSCatalog(null));
		cards.add(add);

		// one card per row: long catalog names stay readable with large system font sizes
		int gap = dp(10);
		for (int i = 0; i < cards.size(); i++) {
			View card = cards.get(i);
			LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
			if (i > 0)
				lp.topMargin = gap;
			card.setLayoutParams(lp);
			mOnlineCatalogsScroll.addView(card);
		}
		mOnlineCatalogsScroll.invalidate();
	}

	/** Rovka Reader: the home screen shows no folders (the library has none). */
	private static boolean hideFolders(View strip) {
		View parent = strip != null ? (View) strip.getParent() : null;
		if (parent != null)
			parent.setVisibility(View.GONE);
		return true;
	}

    private void updateLibraryItems(ArrayList<FileInfo> dirs) {
		LayoutInflater inflater = LayoutInflater.from(mActivity);
		mLibraryScroll.removeAllViews();
		for (final FileInfo item : dirs) {
			if (item.isSearchShortcut()) {
				searchShortcut = item; // opened by the search field at the top
				continue;
			}
			final TextView view = (TextView) inflater.inflate(R.layout.root_item_chip, mLibraryScroll, false);
			view.setText(item.filename);
			view.setTextColor(cInk);
			view.setBackground(clickable(cSurface, 20));
			view.setOnClickListener(v -> mActivity.showDirectory(item));
			mLibraryScroll.addView(view);
		}
		mLibraryScroll.invalidate();
	}

//	private HorizontalListView createHScroll(int layoutId, OnLongClickListener longClickListener) {
//		LinearLayout layout = (LinearLayout)mView.findViewById(layoutId);
//		layout.removeAllViews();
//		HorizontalListView view = new HorizontalListView(mActivity, null);
//		view.setLayoutParams(new LayoutParams(LayoutParams.FILL_PARENT, LayoutParams.WRAP_CONTENT));
////		view.setFadingEdgeLength(10);
////		view.setHorizontalFadingEdgeEnabled(true);
//		layout.addView(view);
//		if (longClickListener != null)
//			layout.setOnLongClickListener(longClickListener); 
//		return view;
//	}
	
	/** Rovka Reader: book details (long press on a book). */
	private void showDetails(FileInfo item) {
		new BookDetailsDialog(mActivity, BookDetailsDialog.forLocal(mActivity, item, false)).show();
	}

	private void applyPalette() {
		loadPalette();
		mView.setBackgroundColor(cBg);
		int[] inkText = { R.id.app_title, R.id.lbl_book_title, R.id.lbl_recent, R.id.lbl_catalogs, R.id.lbl_browse };
		for (int id : inkText)
			((TextView) mView.findViewById(id)).setTextColor(cInk);
		int[] mutedText = { R.id.home_search_hint, R.id.lbl_book_author, R.id.lbl_book_series, R.id.lbl_book_info };
		for (int id : mutedText)
			((TextView) mView.findViewById(id)).setTextColor(cMuted);
		((TextView) mView.findViewById(R.id.lbl_continue)).setTextColor(cAccent);
		((TextView) mView.findViewById(R.id.btn_recent_all)).setTextColor(cAccent);
		TextView btnContinue = mView.findViewById(R.id.btn_continue);
		btnContinue.setTextColor(cOnAccent);
		btnContinue.setBackground(clickable(cAccent, 20));
		mView.findViewById(R.id.btn_recent_all).setBackground(clickable(Color.TRANSPARENT, 20));
		mView.findViewById(R.id.home_search).setBackground(clickable(cSurface, 24));
		((ImageView) mView.findViewById(R.id.home_search_icon)).setColorFilter(cMuted);
		mView.findViewById(R.id.current_book).setBackground(clickable(cSurface, 20));
		ImageButton menu = mView.findViewById(R.id.btn_menu);
		menu.setColorFilter(cInk);
		menu.setBackground(new RippleDrawable(ColorStateList.valueOf(cRipple), null, rounded(Color.WHITE, 24)));
		styleProgress(mView.findViewById(R.id.progress_current), 6);
	}

	private void createViews() {
		LayoutInflater inflater = LayoutInflater.from(mActivity);
		View view = inflater.inflate(R.layout.root_window, null);
		// Rovka Reader: the scrolling home content with the bottom navigation under it
		LinearLayout frame = new LinearLayout(mActivity);
		frame.setOrientation(LinearLayout.VERTICAL);
		frame.addView(view, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
		frame.addView(mActivity.createBottomNav(RovkaBottomNav.HOME),
				new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
		mView = frame;
		mStatsCard = null;
		applyPalette();
		setupTulip();
		
		
		mRecentBooksScroll = mView.findViewById(R.id.scroll_recent_books);
		
		mFilesystemScroll = mView.findViewById(R.id.scroll_filesystem);

		mLibraryScroll = mView.findViewById(R.id.scroll_library);
		
		mOnlineCatalogsScroll = mView.findViewById(R.id.scroll_online_catalogs);

		updateCurrentBook(Services.getHistory().getLastBook());
		
//		((ImageButton)mView.findViewById(R.id.btn_recent_books)).setOnClickListener(new OnClickListener() {
//			@Override
//			public void onClick(View v) {
//				Activities.showRecentBooks();
//			}
//		});
//
//		((ImageButton)mView.findViewById(R.id.btn_online_catalogs)).setOnClickListener(new OnClickListener() {
//			@Override
//			public void onClick(View v) {
//				Activities.showOnlineCatalogs();
//			}
//		});
		
//		((ImageButton)mView.findViewById(R.id.btn_settings)).setOnClickListener(new OnClickListener() {
//			@Override
//			public void onClick(View v) {
//				showSettings();
//			}
//		});

		((ImageButton)mView.findViewById(R.id.btn_menu)).setOnClickListener(v -> showMenu());

		mView.findViewById(R.id.current_book).setOnClickListener(v -> {
			if (currentBook != null) {
				mActivity.loadDocument(currentBook.getFileInfo(), true);
			}

		});
		mView.findViewById(R.id.btn_continue).setOnClickListener(v -> {
			if (currentBook != null)
				mActivity.loadDocument(currentBook.getFileInfo(), true);
		});
		mView.findViewById(R.id.btn_recent_all).setOnClickListener(v -> mActivity.showRecentBooks());
		// Rovka Reader: the new library search
		mView.findViewById(R.id.home_search).setOnClickListener(v -> LibrarySearchScreen.show(mActivity));
		mView.findViewById(R.id.current_book).setOnLongClickListener(v -> {
			if (currentBook != null)
				showDetails(currentBook.getFileInfo());
			return true;
		});

		refreshRecentBooks();

		hideFolders(mFilesystemScroll);	// Rovka Reader: no folders (and no favorite folders) any more

		BackgroundThread.instance().postGUI(this::refreshOnlineCatalogs);

		BackgroundThread.instance().postGUI(() -> {
			if (Services.getScanner() != null)
				updateLibraryItems(Services.getScanner().getLibraryItems());
		});

		removeAllViews();
		addView(mView);
		//setFocusable(false);
		//setFocusableInTouchMode(false);
//		requestFocus();
//		setOnTouchListener(new OnTouchListener() {
//			@Override
//			public boolean onTouch(View v, MotionEvent event) {
//				return true;
//			}
//		});
	}

	/** Rovka Reader: the tulip bouquet next to the title - opens once when the app starts. */
	private void setupTulip() {
		TulipView tulip = mView.findViewById(R.id.home_tulip);
		if (tulip == null)
			return;
		tulip.setDark(isDarkTheme());
		String caption = mActivity.getString(R.string.rovka_tulip_caption);
		tulip.setContentDescription(caption);
		if (android.os.Build.VERSION.SDK_INT >= 26) {
			tulip.setTooltipText(caption);	// long press
		} else {
			tulip.setOnLongClickListener(v -> {
				mActivity.showToast(caption);
				return true;
			});
		}
		tulip.onHomeShown(mActivity.settings().getBool(Settings.PROP_APP_TULIP_ANIM, true));
	}

	// called after user grant permissions for external storage
	public void refreshView() {

		updateCurrentBook(Services.getHistory().getLastBook());
		refreshRecentBooks();

		BackgroundThread.instance().postGUI(this::refreshFileSystemFolders);

		BackgroundThread.instance().postGUI(() -> {
			refreshOnlineCatalogs();
			if (Services.getScanner() != null)
				updateLibraryItems(Services.getScanner().getLibraryItems());
		});
	}

	@Override
	public boolean onTouchEvent(MotionEvent event) {
		log.d("CRRootView.onTouchEvent(" + event.getAction() + ")");
		return false;
	}
	
	

	@Override
	public void onWindowFocusChanged(boolean hasWindowFocus) {
		log.d("CRRootView.onWindowFocusChanged(" + hasWindowFocus + ")");
		super.onWindowFocusChanged(hasWindowFocus);
	}

	public void onCoverpagesReady(ArrayList<CoverpageManager.ImageItem> files) {
		//invalidate();
		log.d("CRRootView.onCoverpagesReady(" + files + ")");
		CoverpageManager.invalidateChildImages(mView, files);
//		for (int i=0; i<mRecentBooksScroll.getChildCount(); i++) {
//			mRecentBooksScroll.getChildAt(i).invalidate();
//		}
//		//mRecentBooksScroll.invalidate();
		//ImageView cover = (ImageView)mView.findViewById(R.id.book_cover);
		//cover.invalidate();
//		//mView.invalidate();
	}

	@Override
	protected void onLayout(boolean changed, int l, int t, int r, int b) {
		r -= l;
		b -= t;
		t = 0;
		l = 0;
		mView.layout(l, t, r, b);
	}

	@Override
	protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
		// the bottom navigation needs an exact height to sit at the bottom
		mView.measure(MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.EXACTLY),
				MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(heightMeasureSpec), MeasureSpec.EXACTLY));
        setMeasuredDimension(mView.getMeasuredWidth(), mView.getMeasuredHeight());
	}
	
	@Override
	protected void onSizeChanged(int w, int h, int oldw, int oldh) {
		super.onSizeChanged(w, h, oldw, oldh);
	}

	public void showMenu() {
		// Rovka Reader: the home screen menu - about, user manual, exit (the rest is on the home screen itself)
		ReaderAction[] actions = mActivity.isDeveloperMode() ? new ReaderAction[] {
			ReaderAction.ABOUT,
			ReaderAction.USER_MANUAL,
			ReaderAction.SAVE_LOGCAT,
			ReaderAction.EXIT,
		} : new ReaderAction[] {
			ReaderAction.ABOUT,
			ReaderAction.USER_MANUAL,
			ReaderAction.EXIT,
		};
		mActivity.showActionsPopupMenu(actions, item -> {
			if (item == ReaderAction.EXIT) {
				mActivity.finish();
				return true;
			} else if (item == ReaderAction.ABOUT) {
				mActivity.showAboutDialog();
				return true;
			} else if (item == ReaderAction.RECENT_BOOKS) {
				mActivity.showRecentBooks();
				return true;
			} else if (item == ReaderAction.CURRENT_BOOK) {
				mActivity.showCurrentBook();
				return true;
			} else if (item == ReaderAction.USER_MANUAL) {
				mActivity.showManual();
				return true;
			} else if (item == ReaderAction.OPTIONS) {
				mActivity.showBrowserOptionsDialog();
				return true;
			} else if (item == ReaderAction.BACKUP) {
				mActivity.showBackupDialog();
				return true;
			} else if (item == ReaderAction.SAVE_LOGCAT) {
				mActivity.createLogcatFile();
			}
			return false;
		});
	}
}
