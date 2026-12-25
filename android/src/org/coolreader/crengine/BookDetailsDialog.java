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

import android.text.Html;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import org.coolreader.CoolReader;
import org.coolreader.R;

import java.io.File;
import java.util.ArrayList;
import java.util.Locale;

/**
 * Rovka Reader: book details screen - cover, title, author, series, tags, progress,
 * description (collapsible) and details, with the actions that fit where the book comes
 * from (online catalog or the device).
 */
public class BookDetailsDialog extends BaseDialog {

	/** What the dialog shows; build it with {@link #forCatalog} or {@link #forLocal}. */
	public static class Model {
		public FileInfo coverItem;
		public String title;
		public String authors;
		public String series;
		public String rating;             // stars, or null
		public String source;
		public String description;
		public final ArrayList<String> tags = new ArrayList<>();
		public final ArrayList<String[]> rows = new ArrayList<>();
		public int percent = -1;          // < 0: no progress block
		public String progressText;
		public String primaryLabel;
		public Runnable primaryAction;
		public String secondaryLabel;     // null: hidden
		public Runnable secondaryAction;
		public FileInfo statsBook;        // Rovka Reader: a local book -> reading history
		public FileInfo mine;             // Rovka Reader: a local book -> reading state, rating, favorite
	}

	private final CoolReader mCoolReader;
	private final Model mModel;
	private final RovkaUi ui;
	private View mRoot;
	private boolean expanded = false;
	private CoverpageManager.CoverpageReadyListener coverListener;
	private android.widget.FrameLayout mFrame;
	private View mToast;
	private ImageButton mHeart;
	private LinearLayout mStateRow;
	private LinearLayout mStarRow;
	private TextView mRatingText;
	private View mHistory;

	public BookDetailsDialog(CoolReader activity, Model model) {
		super(activity, null, false, true, activity.isNightMode(), false);
		mCoolReader = activity;
		mModel = model;
		ui = RovkaUi.of(activity);
		mRoot = LayoutInflater.from(activity).inflate(R.layout.book_details, null);
		bind();
		// Rovka Reader: a frame around the screen for the in-dialog message (the activity's snackbar would be under the dialog)
		mFrame = new android.widget.FrameLayout(activity);
		mFrame.addView(mRoot, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
		setView(mFrame);
	}

	// ===== models =====

	private static String nonEmpty(String s) {
		if (s == null)
			return null;
		s = s.trim();
		return s.length() == 0 || s.equalsIgnoreCase("unknown") || s.equals("null") ? null : s;
	}

	private static String htmlToText(String s) {
		s = nonEmpty(s);
		if (s == null)
			return null;
		if (s.indexOf('<') >= 0 || s.indexOf('&') >= 0) {
			// keep the line breaks of plain-text parts, HTML would collapse them
			s = Html.fromHtml(s.replace("\n", "<br>"), Html.FROM_HTML_MODE_COMPACT).toString();
		}
		return nonEmpty(s.replaceAll("[ \\t\\u00a0]+", " ").replaceAll(" *\\n *", "\n").replaceAll("\\n{3,}", "\n\n"));
	}

	private static String languageName(String code) {
		code = nonEmpty(code);
		if (code == null)
			return null;
		try {
			String name = new Locale(code.length() > 3 ? code.substring(0, 2) : code).getDisplayLanguage();
			if (name != null && name.length() > 0 && !name.equalsIgnoreCase(code))
				return name.substring(0, 1).toUpperCase() + name.substring(1);
		} catch (Exception ignored) {}
		return code;
	}

	private static String sizeLabel(long size) {
		String s = Utils.formatSize(size);
		if (s == null || s.length() == 0)
			return null;
		char last = s.charAt(s.length() - 1);
		return (last == 'K' || last == 'M' || last == 'G') ? s + "B" : s + " B";
	}

	/** Online catalog entry: the actions are given by the file browser. */
	public static Model forCatalog(CoolReader a, FileInfo item, OPDSUtil.EntryInfo entry,
								   Runnable download, Runnable openInBrowser,
								   OPDSUtil.LinkInfo otherFormat, Runnable downloadOther) {
		Model m = new Model();
		m.coverItem = item;
		m.title = nonEmpty(entry.title) != null ? entry.title : item.title;
		m.authors = nonEmpty(Utils.formatAuthors(entry.getAuthorsField(), null));

		ArrayList<String> categories = entry.getTags();
		m.rating = entry.getRatingStars();
		if (entry.getSeriesName() != null)
			m.series = Utils.formatSeries(entry.getSeriesName(), entry.getSeriesNumber());
		m.description = htmlToText(entry.getDescriptionRaw());

		// catalog name: the top level of this catalog
		FileInfo top = item.parent;
		while (top != null && top.tag != null && top.parent != null && top.parent.isOPDSDir())
			top = top.parent;
		String host = null;
		try {
			host = new java.net.URL(item.getOPDSUrl()).getHost();
		} catch (Exception ignored) {}
		m.source = top != null && nonEmpty(top.filename) != null ? top.filename : host;

		ArrayList<String> formats = new ArrayList<>();
		for (OPDSUtil.LinkInfo l : entry.links) {
			if (l.rel != null && l.rel.startsWith("http://opds-spec.org/acquisition") && l.type != null
					&& !l.type.startsWith("application/atom+xml") && !l.type.startsWith("image/")) {
				String f = OPDSUtil.formatNameForMimeType(l.type);
				if (!formats.contains(f))
					formats.add(f);
			}
		}
		m.tags.addAll(formats);
		for (int i = 0; i < categories.size() && i < 3; i++)
			m.tags.add(categories.get(i));

		if (m.authors != null)
			m.rows.add(new String[] { a.getString(R.string.details_author), m.authors });
		if (!formats.isEmpty())
			m.rows.add(new String[] { a.getString(R.string.details_formats), android.text.TextUtils.join(", ", formats) });
		if (m.series != null)
			m.rows.add(new String[] { a.getString(R.string.details_series), m.series });
		if (!categories.isEmpty())
			m.rows.add(new String[] { a.getString(R.string.details_categories), android.text.TextUtils.join(", ", categories) });
		if (host != null)
			m.rows.add(new String[] { a.getString(R.string.details_source), host });

		if (download != null) {
			m.primaryLabel = a.getString(R.string.details_download_read);
			m.primaryAction = download;
		} else {
			m.primaryLabel = a.getString(R.string.details_open_browser);
			m.primaryAction = openInBrowser;
		}
		if (otherFormat != null && downloadOther != null) {
			m.secondaryLabel = a.getString(R.string.details_other_format, OPDSUtil.formatNameForMimeType(otherFormat.type));
			m.secondaryAction = downloadOther;
		}
		return m;
	}

	/** Book on the device. inReader: opened from the reader, the main button goes back to reading. */
	public static Model forLocal(final CoolReader a, final FileInfo fi, boolean inReader) {
		Model m = new Model();
		m.coverItem = fi;
		m.title = nonEmpty(fi.title) != null ? fi.title : fi.getFileNameToDisplay();
		m.authors = nonEmpty(Utils.formatAuthors(fi.authors, fi.language));
		m.series = nonEmpty(Utils.formatSeries(fi.series, fi.seriesNumber));
		m.description = htmlToText(fi.description);
		m.source = a.getString(R.string.details_on_device);	// Rovka Reader: no folder name

		if (fi.format != null)
			m.tags.add(fi.format.name());
		String size = sizeLabel(fi.size);
		if (size != null)
			m.tags.add(size);
		String lang = languageName(fi.language);
		if (lang != null)
			m.tags.add(lang);

		Bookmark pos = Services.getHistory() != null ? Services.getHistory().getLastPos(fi) : null;
		int percent = pos != null ? Math.max(0, Math.min(10000, pos.getPercent())) : 0;
		if (percent > 0) {
			m.percent = percent;
			String when = pos.getTimeStamp() > 0 ? Utils.formatDate(a, pos.getTimeStamp()) : "";
			m.progressText = (percent / 100) + "%" + (when.length() > 0 ? " \u00b7 " + a.getString(R.string.details_last_read, when) : "");
		}

		if (m.authors != null)
			m.rows.add(new String[] { a.getString(R.string.details_author), m.authors });
		if (m.series != null)
			m.rows.add(new String[] { a.getString(R.string.details_series), m.series });
		if (lang != null)
			m.rows.add(new String[] { a.getString(R.string.details_language), lang });
		m.rows.add(new String[] { a.getString(R.string.details_file), new File(fi.pathname).getName() });
		// Rovka Reader: no folder row - the books are in the app's own folder

		if (inReader) {
			m.primaryLabel = a.getString(R.string.details_back_to_reading);
			m.primaryAction = null; // just closes the dialog
		} else {
			m.primaryLabel = a.getString(percent > 0 ? R.string.details_continue : R.string.details_read);
			m.primaryAction = () -> a.loadDocument(fi, true);
		}
		m.statsBook = fi;
		m.mine = fi;
		m.secondaryLabel = a.getString(R.string.details_edit);
		m.secondaryAction = () -> a.editBookInfo(Services.getScanner().createRecentRoot(), fi);
		return m;
	}

	// ===== view =====

	private void setTextOrHide(int id, String text, int color) {
		TextView v = mRoot.findViewById(id);
		v.setTextColor(color);
		if (text == null) {
			v.setVisibility(View.GONE);
		} else {
			v.setText(text);
			v.setVisibility(View.VISIBLE);
		}
	}

	private void bind() {
		mRoot.setBackgroundColor(ui.bg);
		ImageButton back = mRoot.findViewById(R.id.details_back);
		back.setColorFilter(ui.ink);
		back.setOnClickListener(v -> dismiss());
		TextView headerTitle = mRoot.findViewById(R.id.details_header);
		headerTitle.setTextColor(ui.ink);
		// Rovka Reader: favorite with one tap
		if (mModel.mine != null && headerTitle.getParent() instanceof ViewGroup) {
			mHeart = new ImageButton(getContext());
			mHeart.setBackground(ui.clickable(android.graphics.Color.TRANSPARENT, 24));
			mHeart.setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12));
			mHeart.setScaleType(ImageView.ScaleType.FIT_CENTER);
			mHeart.setOnClickListener(v -> {
				final boolean fav = !mModel.mine.isFavorite();
				change(f -> f.setFavorite(fav), mCoolReader.getString(fav ? R.string.details_fav_added : R.string.details_fav_removed));
			});
			((ViewGroup) headerTitle.getParent()).addView(mHeart, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
		}
		// Rovka Reader: share what I am reading
		if (mModel.title != null && headerTitle.getParent() instanceof ViewGroup) {
			ImageButton share = new ImageButton(getContext());
			share.setImageResource(R.drawable.rovka_ic_share);
			share.setColorFilter(ui.ink);
			share.setBackground(ui.clickable(android.graphics.Color.TRANSPARENT, 24));
			share.setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12));
			share.setScaleType(ImageView.ScaleType.FIT_CENTER);
			share.setContentDescription(mCoolReader.getString(R.string.share_title));
			share.setOnClickListener(v -> ShareDialog.show(mCoolReader, new ShareDialog.Book(mModel.title, mModel.authors,
					mModel.series, mModel.description, mModel.percent)));
			((ViewGroup) headerTitle.getParent()).addView(share, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
		}

		// cover
		ImageView cover = mRoot.findViewById(R.id.details_cover);
		int cw = ui.dp(124), ch = ui.dp(186);
		ViewGroup.LayoutParams lp = cover.getLayoutParams();
		lp.width = cw * 106 / 100;
		lp.height = ch * 106 / 100;
		cover.setLayoutParams(lp);
		if (mModel.coverItem != null) {
			CoverpageManager cm = Services.getCoverpageManager();
			cover.setTag(new CoverpageManager.ImageItem(mModel.coverItem, cw, ch));
			cover.setImageDrawable(cm.getCoverpageDrawableFor(mCoolReader.getDB(), mModel.coverItem, cw, ch));
			coverListener = files -> CoverpageManager.invalidateChildImages(mRoot, files);
			cm.addCoverpageReadyListener(coverListener);
		}

		setTextOrHide(R.id.details_book_title, mModel.title, ui.ink);
		setTextOrHide(R.id.details_rating, mModel.rating, ui.accent);
		setTextOrHide(R.id.details_authors, mModel.authors, ui.muted);
		setTextOrHide(R.id.details_series, mModel.series, ui.muted);
		setTextOrHide(R.id.details_source, mModel.source, ui.accent);

		// tags
		LinearLayout tags = mRoot.findViewById(R.id.details_tags);
		tags.removeAllViews();
		for (String t : mModel.tags) {
			TextView chip = new TextView(mCoolReader);
			chip.setText(t);
			chip.setTextColor(ui.ink);
			chip.setTextSize(13);
			chip.setSingleLine(true);
			chip.setGravity(android.view.Gravity.CENTER);
			chip.setPadding(ui.dp(12), 0, ui.dp(12), 0);
			chip.setBackground(ui.rounded(ui.surface, 15));
			LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, ui.dp(30));
			clp.setMarginEnd(ui.dp(8));
			chip.setLayoutParams(clp);
			tags.addView(chip);
		}
		tags.setVisibility(mModel.tags.isEmpty() ? View.GONE : View.VISIBLE);

		// progress
		View progressBlock = mRoot.findViewById(R.id.details_progress_block);
		if (mModel.percent >= 0) {
			ProgressBar pb = mRoot.findViewById(R.id.details_progress);
			ui.styleProgress(pb, 6);
			pb.setProgress(mModel.percent);
			setTextOrHide(R.id.details_progress_text, mModel.progressText, ui.muted);
			progressBlock.setVisibility(View.VISIBLE);
		} else {
			progressBlock.setVisibility(View.GONE);
		}

		// Rovka Reader: my marks - reading state and rating, set with one tap
		if (mModel.mine != null) {
			TextView prim = mRoot.findViewById(R.id.details_primary);
			ViewGroup content = (ViewGroup) prim.getParent();
			LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
			mlp.topMargin = ui.dp(18);
			content.addView(mineCard(), content.indexOfChild(prim), mlp);
		}

		// actions
		TextView primary = mRoot.findViewById(R.id.details_primary);
		primary.setText(mModel.primaryLabel);
		primary.setTextColor(ui.onAccent);
		primary.setBackground(ui.clickable(ui.accent, 26));
		primary.setOnClickListener(v -> {
			dismiss();
			if (mModel.primaryAction != null)
				mModel.primaryAction.run();
		});
		TextView secondary = mRoot.findViewById(R.id.details_secondary);
		if (mModel.secondaryLabel != null) {
			secondary.setText(mModel.secondaryLabel);
			secondary.setTextColor(ui.ink);
			secondary.setBackground(ui.outlined(24));
			secondary.setOnClickListener(v -> {
				dismiss();
				if (mModel.secondaryAction != null)
					mModel.secondaryAction.run();
			});
			secondary.setVisibility(View.VISIBLE);
		} else {
			secondary.setVisibility(View.GONE);
		}

		// Rovka Reader: reading history (statistics) of a local book
		if (mModel.statsBook != null) {
			ViewGroup content = (ViewGroup) secondary.getParent();
			mHistory = StatsDialog.bookHistory(mCoolReader, ui, mModel.statsBook);
			content.addView(mHistory, content.indexOfChild(secondary) + 1,
					new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
		}

		// description
		((TextView) mRoot.findViewById(R.id.details_description_label)).setTextColor(ui.ink);
		final TextView desc = mRoot.findViewById(R.id.details_description);
		final TextView more = mRoot.findViewById(R.id.details_more);
		more.setTextColor(ui.accent);
		if (mModel.description != null) {
			desc.setText(mModel.description);
			desc.setTextColor(ui.ink);
			more.setVisibility(View.GONE);
			// show "More" only when the text is really cut
			desc.post(() -> {
				if (desc.getLayout() != null && desc.getLineCount() > 0
						&& desc.getLayout().getEllipsisCount(desc.getLineCount() - 1) > 0)
					more.setVisibility(View.VISIBLE);
			});
			more.setOnClickListener(v -> {
				expanded = !expanded;
				desc.setMaxLines(expanded ? Integer.MAX_VALUE : 6);
				more.setText(expanded ? R.string.details_less : R.string.details_more);
			});
		} else {
			desc.setText(R.string.details_no_description);
			desc.setTextColor(ui.muted);
			more.setVisibility(View.GONE);
		}

		// details
		((TextView) mRoot.findViewById(R.id.details_rows_label)).setTextColor(ui.ink);
		LinearLayout rows = mRoot.findViewById(R.id.details_rows);
		rows.removeAllViews();
		for (String[] r : mModel.rows) {
			LinearLayout row = new LinearLayout(mCoolReader);
			row.setOrientation(LinearLayout.HORIZONTAL);
			row.setPadding(0, ui.dp(11), 0, ui.dp(11));
			TextView k = new TextView(mCoolReader);
			k.setText(r[0]);
			k.setTextColor(ui.muted);
			k.setTextSize(14);
			TextView val = new TextView(mCoolReader);
			val.setText(r[1]);
			val.setTextColor(ui.ink);
			val.setTextSize(14);
			val.setGravity(android.view.Gravity.END);
			LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
			vlp.setMarginStart(ui.dp(16));
			val.setLayoutParams(vlp);
			row.addView(k);
			row.addView(val);
			rows.addView(row);
			View divider = new View(mCoolReader);
			divider.setBackgroundColor(ui.line);
			rows.addView(divider, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, ui.dp(1) / 2 + 1)));
		}
		mRoot.findViewById(R.id.details_rows_label).setVisibility(mModel.rows.isEmpty() ? View.GONE : View.VISIBLE);
	}

	// ===== my marks =====

	private static final int[] STATES = { FileInfo.STATE_NEW, FileInfo.STATE_TO_READ, FileInfo.STATE_READING, FileInfo.STATE_FINISHED };
	private static final int[] STATE_LABELS = { R.string.details_state_none, R.string.be_state_toread, R.string.be_state_reading, R.string.be_state_finished };
	private static final int[] STATE_ICONS = { R.drawable.rovka_ic_circle, R.drawable.rovka_lib_later, R.drawable.rovka_lib_open, R.drawable.rovka_rm_check };

	private TextView caps(int res) {
		TextView t = new TextView(mCoolReader);
		t.setText(mCoolReader.getString(res).toUpperCase());
		t.setTextSize(12);
		t.setLetterSpacing(0.04f);
		t.setTextColor(ui.muted);
		t.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
		return t;
	}

	private View mineCard() {
		LinearLayout card = new LinearLayout(mCoolReader);
		card.setOrientation(LinearLayout.VERTICAL);
		card.setPadding(ui.dp(14), ui.dp(14), ui.dp(14), ui.dp(10));
		card.setBackground(ui.rounded(ui.surface, 18));

		card.addView(caps(R.string.details_mine_state));
		mStateRow = new LinearLayout(mCoolReader);
		mStateRow.setOrientation(LinearLayout.HORIZONTAL);
		LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
		slp.topMargin = ui.dp(8);
		card.addView(mStateRow, slp);

		View sep = new View(mCoolReader);
		sep.setBackgroundColor(ui.line);
		LinearLayout.LayoutParams sep_lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, ui.dp(1) / 2 + 1));
		sep_lp.topMargin = ui.dp(14);
		sep_lp.bottomMargin = ui.dp(6);
		card.addView(sep, sep_lp);

		LinearLayout rateRow = new LinearLayout(mCoolReader);
		rateRow.setOrientation(LinearLayout.HORIZONTAL);
		rateRow.setGravity(android.view.Gravity.CENTER_VERTICAL);
		LinearLayout rateLabels = new LinearLayout(mCoolReader);
		rateLabels.setOrientation(LinearLayout.VERTICAL);
		rateLabels.addView(caps(R.string.details_mine_rating));
		mRatingText = new TextView(mCoolReader);
		mRatingText.setTextSize(13);
		mRatingText.setTextColor(ui.muted);
		mRatingText.setPadding(0, ui.dp(3), 0, 0);
		rateLabels.addView(mRatingText);
		rateRow.addView(rateLabels, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
		mStarRow = new LinearLayout(mCoolReader);
		mStarRow.setOrientation(LinearLayout.HORIZONTAL);
		rateRow.addView(mStarRow);
		card.addView(rateRow);

		drawMine();
		return card;
	}

	private void drawMine() {
		FileInfo fi = mModel.mine;
		if (fi == null)
			return;
		if (mHeart != null) {
			boolean fav = fi.isFavorite();
			mHeart.setImageResource(fav ? R.drawable.rovka_lib_heart_filled : R.drawable.rovka_ic_heart);
			mHeart.setColorFilter(fav ? (ui.isDark() ? 0xFFF08A6E : 0xFFC8462B) : ui.ink);
			mHeart.setContentDescription(mCoolReader.getString(fav ? R.string.details_fav_remove : R.string.details_fav_add));
		}
		if (mStateRow != null) {
			mStateRow.removeAllViews();
			int cur = fi.getReadingState();
			for (int i = 0; i < STATES.length; i++) {
				final int st = STATES[i];
				final String label = mCoolReader.getString(STATE_LABELS[i]);
				boolean on = cur == st;
				LinearLayout b = new LinearLayout(mCoolReader);
				b.setOrientation(LinearLayout.VERTICAL);
				b.setGravity(android.view.Gravity.CENTER);
				b.setBackground(on ? ui.clickable(ui.accent, 14) : ui.outlined(14));
				b.setClickable(true);
				b.setFocusable(true);
				b.setSelected(on);
				b.setContentDescription(label);
				ImageView ic = new ImageView(mCoolReader);
				ic.setImageResource(STATE_ICONS[i]);
				ic.setColorFilter(on ? ui.onAccent : ui.ink);
				b.addView(ic, new LinearLayout.LayoutParams(ui.dp(20), ui.dp(20)));
				TextView t = new TextView(mCoolReader);
				t.setText(label);
				t.setTextSize(12);
				t.setSingleLine(true);
				t.setEllipsize(android.text.TextUtils.TruncateAt.END);
				t.setTextColor(on ? ui.onAccent : ui.ink);
				t.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
				t.setPadding(ui.dp(2), ui.dp(4), ui.dp(2), 0);
				t.setGravity(android.view.Gravity.CENTER_HORIZONTAL);
				t.setIncludeFontPadding(false);
				b.addView(t, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
				b.setOnClickListener(v -> {
					if (mModel.mine.getReadingState() == st)
						return;
					String msg = st == FileInfo.STATE_NEW ? mCoolReader.getString(R.string.details_moved_none)
							: st == FileInfo.STATE_FINISHED ? mCoolReader.getString(R.string.details_moved_finished, label)
							: mCoolReader.getString(R.string.details_moved_to, label);
					change(f -> f.setReadingState(st), msg);
				});
				LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, ui.dp(60), 1f);
				if (i > 0)
					blp.setMarginStart(ui.dp(6));
				mStateRow.addView(b, blp);
			}
		}
		if (mStarRow != null) {
			mStarRow.removeAllViews();
			int rate = Math.max(0, Math.min(5, fi.getRate()));
			int gold = ui.isDark() ? 0xFFF3D27A : 0xFFC99A1E;
			for (int i = 1; i <= 5; i++) {
				final int n = i;
				ImageView s = new ImageView(mCoolReader);
				s.setImageResource(i <= rate ? R.drawable.rovka_as_star_filled : R.drawable.rovka_as_star);
				s.setColorFilter(i <= rate ? gold : ui.muted);
				s.setPadding(ui.dp(7), ui.dp(9), ui.dp(7), ui.dp(9));
				s.setBackground(ui.clickable(android.graphics.Color.TRANSPARENT, 20));
				s.setContentDescription(mCoolReader.getString(R.string.details_star, i));
				s.setOnClickListener(v -> {
					int r = Math.max(0, Math.min(5, mModel.mine.getRate())) == n ? 0 : n;	// the same star again clears
					change(f -> f.setRate(r), r > 0 ? mCoolReader.getString(R.string.details_rated, r)
							: mCoolReader.getString(R.string.details_rating_cleared));
				});
				mStarRow.addView(s, new LinearLayout.LayoutParams(ui.dp(40), ui.dp(44)));
			}
			mRatingText.setText(rate > 0 ? mCoolReader.getString(R.string.details_rating_value, rate)
					: mCoolReader.getString(R.string.details_rating_none));
		}
	}

	/** A change of the marks: saved at once, with a message and undo. */
	private void change(CoolReader.BookChange c, String message) {
		final FileInfo fi = mModel.mine;
		final int oldState = fi.getReadingState(), oldRate = fi.getRate();
		final boolean oldFav = fi.isFavorite();
		mCoolReader.updateBookMarks(fi, c);
		drawMine();
		refreshHistory(oldState);
		showToast(message, () -> {
			final int st = fi.getReadingState();
			mCoolReader.updateBookMarks(fi, f -> {
				f.setReadingState(oldState);
				f.setRate(oldRate);
				f.setFavorite(oldFav);
			});
			drawMine();
			refreshHistory(st);
		});
	}

	/** The read state went to / from "finished": the reading history follows (the statistics are saved in the background). */
	private void refreshHistory(int oldState) {
		boolean was = oldState == FileInfo.STATE_FINISHED, now = mModel.mine.getReadingState() == FileInfo.STATE_FINISHED;
		if (mHistory == null || was == now)
			return;
		mHistory.postDelayed(() -> StatsDialog.refreshBookHistory(mCoolReader, ui, mModel.statsBook, mHistory), 600);
	}

	private void showToast(String text, Runnable undo) {
		if (mFrame == null)
			return;
		if (mToast != null)
			mFrame.removeView(mToast);
		LinearLayout bar = new LinearLayout(mCoolReader);
		bar.setGravity(android.view.Gravity.CENTER_VERTICAL);
		bar.setMinimumHeight(ui.dp(52));
		bar.setPadding(ui.dp(16), ui.dp(6), ui.dp(6), ui.dp(6));
		bar.setBackground(ui.rounded(ui.isDark() ? 0xFFF0EBE4 : 0xFF2A2623, 14));
		bar.setElevation(ui.dp(8));
		bar.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
		TextView t = new TextView(mCoolReader);
		t.setText(text);
		t.setTextSize(14);
		t.setMaxLines(2);
		t.setTextColor(ui.isDark() ? 0xFF24211E : 0xFFF0EBE4);
		bar.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		TextView act = new TextView(mCoolReader);
		act.setText(R.string.stats_undo);
		act.setTextSize(14);
		act.setTextColor(ui.isDark() ? 0xFF1F6B63 : 0xFF8DD3C9);
		act.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
		act.setGravity(android.view.Gravity.CENTER);
		act.setPadding(ui.dp(12), 0, ui.dp(12), 0);
		act.setBackground(ui.clickable(android.graphics.Color.TRANSPARENT, 10));
		final View[] self = { bar };
		act.setOnClickListener(v -> {
			mFrame.removeView(self[0]);
			if (mToast == self[0])
				mToast = null;
			undo.run();
		});
		bar.addView(act, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(40)));
		int navBottom = 0;
		androidx.core.view.WindowInsetsCompat insets = androidx.core.view.ViewCompat.getRootWindowInsets(mFrame);
		if (insets != null)
			navBottom = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars()).bottom;
		android.widget.FrameLayout.LayoutParams lp = new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
				ViewGroup.LayoutParams.WRAP_CONTENT, android.view.Gravity.BOTTOM);
		lp.setMargins(ui.dp(16), 0, ui.dp(16), ui.dp(20) + navBottom);
		mFrame.addView(bar, lp);
		mToast = bar;
		bar.postDelayed(() -> {
			if (mToast == self[0]) {
				mFrame.removeView(self[0]);
				mToast = null;
			}
		}, 5000);
	}

	@Override
	protected void onClose() {
		if (coverListener != null) {
			Services.getCoverpageManager().removeCoverpageReadyListener(coverListener);
			coverListener = null;
		}
		super.onClose();
	}
}
