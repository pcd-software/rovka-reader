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

import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import org.coolreader.CoolReader;
import org.coolreader.R;
import org.coolreader.Dictionaries;

import java.util.ArrayList;
import java.util.Locale;

import static org.coolreader.crengine.SupportDialog.box;
import static org.coolreader.crengine.SupportDialog.text;

/**
 * Rovka Reader: the settings as one full screen - a home page with categories and a search,
 * and a page per category with switches, segmented choices, steppers and pickers.
 * The quick ones (font size, spacing, background, margins...) are also on the Aa panel of the reader menu;
 * read aloud settings live on the read aloud bar. Every row writes the same settings keys as before.
 */
public class SettingsScreen implements Settings {

	private static final String HOME = "home", TEXT = "text", PAGE = "page", MARGINS = "margins", COLORS = "colors",
			HEADER = "header", TOUCH = "touch", TAPZONES = "tapzones", FORMAT = "format", APP = "app";

	private final CoolReader mActivity;
	private final RovkaUi ui;
	private final boolean mDark;
	private final int card, soft, page;

	/** a over b, a's share = f */
	private static int blend(int a, int b, float f) {
		int r = Math.round(Color.red(a) * f + Color.red(b) * (1 - f));
		int g = Math.round(Color.green(a) * f + Color.green(b) * (1 - f));
		int bl = Math.round(Color.blue(a) * f + Color.blue(b) * (1 - f));
		return Color.rgb(r, g, bl);
	}
	private Dialog mDialog;
	private TextView mTitle;
	private ScrollView mScroll;
	private LinearLayout mPage;
	private final ArrayList<String> mStack = new ArrayList<>();
	private String[] mFontFaces;

	// search
	private EditText mSearch;
	private String mQuery = "";
	/** while non-null, the row helpers only collect their titles (for the search index) */
	private ArrayList<String> mCollect;

	public static void show(CoolReader activity) {
		show(activity, HOME);
	}

	public static void show(CoolReader activity, String page) {
		new SettingsScreen(activity).open(page);
	}

	private SettingsScreen(CoolReader activity) {
		this(activity, null);
	}

	/** dark: the colors of the screen (null: as the reader is now). */
	private SettingsScreen(CoolReader activity, Boolean dark) {
		mActivity = activity;
		ReaderView rv = activity.getReaderView();
		mDark = dark != null ? dark : (rv != null ? rv.isNightMode() : activity.settings().getBool(PROP_NIGHT_MODE, false));
		ui = RovkaUi.of(activity, mDark);
		// Rovka Reader: light: the app color as the page, white cards (like the home screen)
		card = mDark ? 0xFF332F2B : ui.surface;
		soft = mDark ? 0xFF2F4A45 : blend(ui.accent, ui.surface, 0.12f);
		page = mDark ? ui.surface : ui.bg;
	}

	private Properties s() {
		return mActivity.settings();
	}

	private ReaderView reader() {
		return mActivity.getReaderView();
	}

	private String str(int id) {
		return mActivity.getString(id);
	}

	// ===================== frame and navigation =====================

	private void open(String page) {
		Dialog d = new Dialog(mActivity);
		d.requestWindowFeature(Window.FEATURE_NO_TITLE);
		mDialog = d;
		LinearLayout root = box(mActivity, true);
		root.setBackgroundColor(this.page);

		LinearLayout head = box(mActivity, false);
		head.setGravity(Gravity.CENTER_VERTICAL);
		head.setPadding(ui.dp(6), ui.dp(10), ui.dp(12), ui.dp(8));
		ImageButton back = new ImageButton(mActivity);
		back.setImageResource(R.drawable.rovka_rm_back_arrow);
		back.setColorFilter(ui.ink);
		back.setBackground(ui.clickable(Color.TRANSPARENT, 22));
		back.setScaleType(ImageView.ScaleType.FIT_CENTER);
		back.setPadding(ui.dp(11), ui.dp(11), ui.dp(11), ui.dp(11));
		back.setContentDescription(str(R.string.search_back));
		back.setOnClickListener(v -> goBack());
		head.addView(back, new LinearLayout.LayoutParams(ui.dp(44), ui.dp(44)));
		mTitle = text(mActivity, "", 20, ui.ink, true);
		mTitle.setSingleLine(true);
		mTitle.setEllipsize(TextUtils.TruncateAt.END);
		mTitle.setPadding(ui.dp(4), 0, 0, 0);
		head.addView(mTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		root.addView(head);

		mScroll = new ScrollView(mActivity);
		mScroll.setFillViewport(true);
		root.addView(mScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

		d.setContentView(root);
		d.setOnKeyListener((dlg, keyCode, event) -> {
			if (keyCode == KeyEvent.KEYCODE_BACK && event.getAction() == KeyEvent.ACTION_UP) {
				goBack();
				return true;
			}
			return keyCode == KeyEvent.KEYCODE_BACK;
		});
		Window w = d.getWindow();
		if (w != null) {
			w.setBackgroundDrawable(new ColorDrawable(this.page));
			w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
			w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
		}
		if (mStack.isEmpty()) {
			if (!HOME.equals(page))
				mStack.add(HOME);
			mStack.add(page);
		}
		render(true);
		if (mReopenScroll > 0) {
			final int y = mReopenScroll;
			mScroll.post(() -> mScroll.scrollTo(0, y));
		}
		if (mReopenScroll >= 0 && w != null)
			w.setWindowAnimations(0);	// built again in the new colors: no slide-in
		d.show();
		// the font list comes from the engine (in the background)
		BackgroundThread.instance().postBackground(() -> {
			String[] faces = Engine.getFontFaceList();
			BackgroundThread.instance().executeGUI(() -> mFontFaces = faces);
		});
	}

	private int mReopenScroll = -1;

	/**
	 * Rovka Reader: the theme was switched (light / dark): the screen is built again at once in the
	 * new colors - same page, same position - so the switch is seen without leaving the settings.
	 */
	private void applyTheme(boolean night) {
		applyTheme(night, false);
	}

	/** force: built again even if light / dark stayed (the app color changed). */
	private void applyTheme(boolean night, boolean force) {
		if (night == mDark && !force) {
			refresh();
			return;
		}
		SettingsScreen n = new SettingsScreen(mActivity, night);
		n.mStack.addAll(mStack);
		n.mReopenScroll = Math.max(0, mScroll.getScrollY());
		n.open(current());
		Window w = mDialog.getWindow();
		if (w != null)
			w.setWindowAnimations(0);
		mDialog.dismiss();
	}

	private String current() {
		return mStack.get(mStack.size() - 1);
	}

	private void go(String page) {
		mStack.add(page);
		render(true);
	}

	private void goBack() {
		if (mSearch != null && mQuery.length() > 0 && HOME.equals(current())) {
			mSearch.setText("");
			return;
		}
		if (mStack.size() <= 1) {
			mDialog.dismiss();
			return;
		}
		mStack.remove(mStack.size() - 1);
		render(true);
	}

	/** Builds the current page again (after a change: values and summaries). */
	private void refresh() {
		render(false);
	}

	private void render(boolean toTop) {
		int scrollY = mScroll.getScrollY();
		String page = current();
		mTitle.setText(pageTitle(page));
		mPage = box(mActivity, true);
		mPage.setPadding(ui.dp(12), 0, ui.dp(12), ui.dp(28));
		buildPage(page, mPage);
		mScroll.removeAllViews();
		mScroll.addView(mPage);
		if (toTop)
			mScroll.scrollTo(0, 0);
		else
			mScroll.post(() -> mScroll.scrollTo(0, scrollY));
	}

	private String pageTitle(String page) {
		switch (page) {
			case TEXT: return str(R.string.st_cat_text);
			case PAGE: return str(R.string.st_cat_page);
			case MARGINS: return str(R.string.st_custom_margins);
			case COLORS: return str(R.string.st_colors);
			case HEADER: return str(R.string.st_cat_header);
			case TOUCH: return str(R.string.st_cat_touch);
			case TAPZONES: return str(R.string.st_tapzones);
			case FORMAT: return str(R.string.st_cat_format);
			case APP: return str(R.string.st_cat_app);
			default: return str(R.string.st_title);
		}
	}

	private void buildPage(String page, LinearLayout p) {
		switch (page) {
			case TEXT: buildText(p); break;
			case PAGE: buildPageLayout(p); break;
			case MARGINS: buildMargins(p); break;
			case COLORS: buildColors(p); break;
			case HEADER: buildHeader(p); break;
			case TOUCH: buildTouch(p); break;
			case TAPZONES: buildTapZones(p); break;
			case FORMAT: buildFormat(p); break;
			case APP: buildApp(p); break;
			default: buildHome(p); break;
		}
	}

	// ===================== home =====================

	private static final String[] CATS = { TEXT, COLORS, PAGE, HEADER, TOUCH, FORMAT, APP };

	private void buildHome(LinearLayout p) {
		if (mCollect != null)
			return;
		// search field
		LinearLayout field = box(mActivity, false);
		field.setGravity(Gravity.CENTER_VERTICAL);
		field.setPadding(ui.dp(16), 0, ui.dp(6), 0);
		field.setBackground(ui.rounded(mDark ? 0xFF3A3632 : 0xFFF1EDE6, 23));
		ImageView glass = new ImageView(mActivity);
		glass.setImageResource(R.drawable.rovka_rm_search);
		glass.setColorFilter(ui.muted);
		LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(ui.dp(18), ui.dp(18));
		glp.rightMargin = ui.dp(10);
		field.addView(glass, glp);
		if (mSearch == null) {
			mSearch = new EditText(mActivity);
			mSearch.setBackground(null);
			mSearch.setSingleLine(true);
			mSearch.setTextSize(15);
			mSearch.setTextColor(ui.ink);
			mSearch.setHintTextColor(ui.muted);
			mSearch.setHint(R.string.st_search_hint);
			mSearch.setPadding(0, 0, 0, 0);
			mSearch.addTextChangedListener(new TextWatcher() {
				@Override public void beforeTextChanged(CharSequence c, int a, int b, int d) { }
				@Override public void onTextChanged(CharSequence c, int a, int b, int d) { }
				@Override public void afterTextChanged(Editable e) {
					mQuery = e.toString().trim();
					showHomeBody();
				}
			});
		} else if (mSearch.getParent() != null) {
			((ViewGroup) mSearch.getParent()).removeView(mSearch);
		}
		field.addView(mSearch, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(46));
		flp.topMargin = ui.dp(2);
		flp.bottomMargin = ui.dp(10);
		flp.leftMargin = ui.dp(4);
		flp.rightMargin = ui.dp(4);
		p.addView(field, flp);
		LinearLayout body = box(mActivity, true);
		body.setTag("homeBody");
		p.addView(body);
		fillHomeBody(body);
	}

	private void showHomeBody() {
		if (mPage == null)
			return;
		View body = mPage.findViewWithTag("homeBody");
		if (body instanceof LinearLayout) {
			((LinearLayout) body).removeAllViews();
			fillHomeBody((LinearLayout) body);
		}
	}

	private void fillHomeBody(LinearLayout body) {
		if (mQuery.length() > 0) {
			fillSearchResults(body);
			return;
		}
		body.addView(section(R.string.st_group_reading));
		LinearLayout c1 = card(body);
		catRow(c1, TEXT, R.drawable.rovka_st_text, true, textSummary());
		// Rovka Reader: colors and themes right on the first page - often set at the start
		catRow(c1, COLORS, R.drawable.rovka_st_colors, true, colorsSummary());
		catRow(c1, PAGE, R.drawable.rovka_st_page, true, str(R.string.st_sum_page));
		catRow(c1, HEADER, R.drawable.rovka_st_header, true, str(R.string.st_sum_header));
		body.addView(section(R.string.st_group_controls));
		LinearLayout c2 = card(body);
		catRow(c2, TOUCH, R.drawable.rovka_st_touch, false, str(R.string.st_sum_touch));
		body.addView(section(R.string.st_group_app));
		LinearLayout c3 = card(body);
		catRow(c3, FORMAT, R.drawable.rovka_st_format, false, str(R.string.st_sum_format));
		catRow(c3, APP, R.drawable.rovka_st_app, false, str(R.string.st_sum_app));
		navRowIcon(c3, R.drawable.rovka_st_backup, false, str(R.string.backup_title), str(R.string.st_sum_backup), () -> {
			mDialog.dismiss();
			mActivity.showBackupDialog();
		});
		// Rovka Reader: the help
		navRowIcon(c3, R.drawable.rovka_rd_question, false, str(R.string.help_title), str(R.string.help_sub), () -> {
			mDialog.dismiss();
			HelpScreen.show(mActivity);
		});
	}

	private String textSummary() {
		String face = s().getProperty(PROP_FONT_FACE, "");
		return face + ", " + s().getInt(PROP_FONT_SIZE, 22) + " · " + str(R.string.st_weight_spacing_hyph);
	}

	/** "Light · Paper" - the theme mode and the color scheme in use. */
	private String colorsSummary() {
		int mode = s().getInt(PROP_APP_THEME_MODE, 0);
		int[] modes = { R.string.options_theme_mode_system, R.string.options_theme_mode_light, R.string.options_theme_mode_dark };
		String res = str(modes[Math.max(0, Math.min(2, mode))]);
		boolean night = mode == 2 || (mode == 0 && (mActivity.getResources().getConfiguration().uiMode
				& android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES);
		String[] ids = night ? ReaderColors.NIGHT_SCHEMES : ReaderColors.DAY_SCHEMES;
		int[] titles = night ? ReaderColors.NIGHT_SCHEME_TITLES : ReaderColors.DAY_SCHEME_TITLES;
		String cur = s().getProperty(night ? PROP_APP_COLOR_SCHEME_NIGHT : PROP_APP_COLOR_SCHEME_DAY, ids[0]);
		for (int i = 0; i < ids.length && i < titles.length; i++)
			if (ids[i].equals(cur))
				return res + " · " + str(titles[i]);
		return res;
	}

	private void catRow(LinearLayout c, String page, int icon, boolean accent, String sum) {
		navRowIcon(c, icon, accent, pageTitle(page), sum, () -> go(page));
	}

	private void navRowIcon(LinearLayout c, int icon, boolean accent, String title, String sum, Runnable r) {
		LinearLayout row = rowBase(c);
		row.setMinimumHeight(ui.dp(64));
		LinearLayout circle = box(mActivity, false);
		circle.setGravity(Gravity.CENTER);
		GradientDrawable bg = new GradientDrawable();
		bg.setShape(GradientDrawable.OVAL);
		bg.setColor(accent ? (mDark ? 0xFF2F4A45 : 0xFFDCEBE7) : (mDark ? 0xFF3A3632 : 0xFFF1EDE6));
		circle.setBackground(bg);
		ImageView iv = new ImageView(mActivity);
		iv.setImageResource(icon);
		iv.setColorFilter(accent ? ui.accent : ui.ink);
		circle.addView(iv, new LinearLayout.LayoutParams(ui.dp(20), ui.dp(20)));
		LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ui.dp(40), ui.dp(40));
		clp.rightMargin = ui.dp(14);
		row.addView(circle, clp);
		LinearLayout t = box(mActivity, true);
		t.addView(text(mActivity, title, 15, ui.ink, true));
		TextView st = text(mActivity, sum, 13, ui.muted, false);
		st.setSingleLine(true);
		st.setEllipsize(TextUtils.TruncateAt.END);
		t.addView(st);
		row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		row.addView(chevron());
		row.setContentDescription(title + ", " + sum);
		row.setOnClickListener(v -> r.run());
	}

	private void fillSearchResults(LinearLayout body) {
		String q = fold(mQuery);
		LinearLayout c = null;
		int found = 0;
		for (String cat : CATS) {
			ArrayList<String> titles = new ArrayList<>();
			mCollect = titles;
			try {
				buildPage(cat, new LinearLayout(mActivity));
			} finally {
				mCollect = null;
			}
			for (String t : titles) {
				if (!fold(t).contains(q))
					continue;
				if (c == null)
					c = card(body);
				found++;
				final String target = cat;
				LinearLayout row = rowBase(c);
				LinearLayout tt = box(mActivity, true);
				tt.addView(text(mActivity, t, 15, ui.ink, false));
				tt.addView(text(mActivity, pageTitle(cat), 13, ui.muted, false));
				row.addView(tt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
				row.addView(chevron());
				row.setOnClickListener(v -> go(target));
			}
		}
		if (found == 0) {
			TextView none = text(mActivity, mActivity.getString(R.string.st_no_results, mQuery), 14, ui.muted, false);
			none.setGravity(Gravity.CENTER);
			none.setPadding(ui.dp(16), ui.dp(40), ui.dp(16), 0);
			body.addView(none);
		}
	}

	private static String fold(String s) {
		String n = java.text.Normalizer.normalize(s.toLowerCase(Locale.ROOT), java.text.Normalizer.Form.NFD);
		return n.replaceAll("\\p{M}+", "");
	}

	// ===================== text and fonts =====================

	private static final int[] WEIGHTS = { 400, 500, 600 };
	private static final int[] WEIGHT_LABELS = { R.string.st_weight_normal, R.string.st_weight_medium, R.string.st_weight_bold };
	private static final int[] INTERLINE = { 80, 85, 90, 95, 100, 105, 110, 115, 120, 125, 130, 140, 150, 160, 180, 200 };

	private void buildText(LinearLayout p) {
		Properties s = s();
		if (mCollect == null) {
			TextView prev = text(mActivity, str(R.string.st_preview_text), 15, mDark ? 0xFFE2D4B8 : 0xFF4A3B2C, false);
			int size = s.getInt(PROP_FONT_SIZE, 22);
			prev.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size);
			prev.setTypeface(Typeface.create(typefaceFor(s.getProperty(PROP_FONT_FACE, "")), s.getInt(PROP_FONT_BASE_WEIGHT, 400) >= 600 ? Typeface.BOLD : Typeface.NORMAL));
			prev.setLineSpacing(0, Math.max(0.8f, s.getInt(PROP_INTERLINE_SPACE, 100) / 100f * 1.15f));
			if (android.os.Build.VERSION.SDK_INT >= 26)
				prev.setJustificationMode(android.text.Layout.JUSTIFICATION_MODE_INTER_WORD);
			if (android.os.Build.VERSION.SDK_INT >= 23)
				prev.setHyphenationFrequency(s.getBool(PROP_TEXTLANG_HYPHENATION_ENABLED, true) ? android.text.Layout.HYPHENATION_FREQUENCY_FULL : android.text.Layout.HYPHENATION_FREQUENCY_NONE);
			prev.setPadding(ui.dp(18), ui.dp(14), ui.dp(18), ui.dp(16));
			prev.setBackground(ui.rounded(s.getColor(PROP_BACKGROUND_COLOR, 0xF1E6D2) | 0xFF000000, 18));
			prev.setTextColor(s.getColor(PROP_FONT_COLOR, 0x4A3B2C) | 0xFF000000);
			prev.setMaxLines(5);
			prev.setEllipsize(TextUtils.TruncateAt.END);
			LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
			lp.leftMargin = ui.dp(4);
			lp.rightMargin = ui.dp(4);
			lp.bottomMargin = ui.dp(14);
			p.addView(prev, lp);
		}
		LinearLayout c = card(p);
		fontRow(c, str(R.string.st_font_face), PROP_FONT_FACE);
		stepperRow(c, str(R.string.st_font_size), PROP_FONT_SIZE, 22, mActivity.getMinFontSize(), mActivity.getMaxFontSize());
		segRow(c, str(R.string.st_font_weight), WEIGHT_LABELS, WEIGHTS, PROP_FONT_BASE_WEIGHT, 400);
		String[] il = new String[INTERLINE.length], ilv = new String[INTERLINE.length];
		for (int i = 0; i < INTERLINE.length; i++) {
			ilv[i] = String.valueOf(INTERLINE[i]);
			il[i] = INTERLINE[i] + "%";
		}
		choiceRow(c, str(R.string.st_line_spacing), PROP_INTERLINE_SPACE, "100", ilv, il, null);
		switchRow(c, str(R.string.st_hyphenation), str(R.string.st_hyphenation_note), PROP_TEXTLANG_HYPHENATION_ENABLED, true, null);
	}

	// ===================== page and layout =====================

	private void buildPageLayout(LinearLayout p) {
		Properties s = s();
		LinearLayout c = card(p);
		// margins: presets + custom
		int[][] presets = AaPanel.marginPresets(mActivity);
		int left = s.getInt(PROP_PAGE_MARGIN_LEFT, -1), right = s.getInt(PROP_PAGE_MARGIN_RIGHT, -1);
		int sel = 3;
		for (int i = 0; i < presets.length; i++)
			if (presets[i][0] == left && presets[i][0] == right && presets[i][1] == s.getInt(PROP_PAGE_MARGIN_TOP, -1))
				sel = i;
		segRaw(c, str(R.string.aa_margins), new int[] { R.string.aa_margin_narrow, R.string.aa_margin_medium, R.string.aa_margin_wide, R.string.st_custom }, sel, i -> {
			if (i == 3) {
				go(MARGINS);
				return;
			}
			Properties np = new Properties(s());
			np.setInt(PROP_PAGE_MARGIN_LEFT, presets[i][0]);
			np.setInt(PROP_PAGE_MARGIN_RIGHT, presets[i][0]);
			np.setInt(PROP_PAGE_MARGIN_TOP, presets[i][1]);
			np.setInt(PROP_PAGE_MARGIN_BOTTOM, presets[i][1]);
			mActivity.setSettings(np, 60000, true);
			refresh();
		});
		int viewMode = s.getInt(PROP_PAGE_VIEW_MODE, 1);
		segRow(c, str(R.string.aa_paging), new int[] { R.string.aa_mode_pages, R.string.aa_mode_scroll }, new int[] { 1, 0 }, PROP_PAGE_VIEW_MODE, 1);
		if (!DeviceInfo.EINK_SCREEN)
			choiceRow(c, str(R.string.st_animation), PROP_PAGE_ANIMATION, "1",
					ints(ReaderView.PAGE_ANIMATION_NONE, ReaderView.PAGE_ANIMATION_SLIDE, ReaderView.PAGE_ANIMATION_SLIDE2, ReaderView.PAGE_ANIMATION_PAPER),
					strs(R.string.options_page_animation_none, R.string.options_page_animation_slide, R.string.options_page_animation_slide_2_pages, R.string.options_page_animation_paperbook), null);
		choiceRow(c, str(R.string.st_orientation), PROP_APP_SCREEN_ORIENTATION, "0", ints(0, 1, 2, 3, 4, 5),
				strs(R.string.options_page_orientation_0, R.string.options_page_orientation_90, R.string.options_page_orientation_180, R.string.options_page_orientation_270,
						R.string.options_page_orientation_sensor, R.string.options_page_orientation_system), null);
		choiceRow(c, str(R.string.st_landscape_pages), PROP_LANDSCAPE_PAGES, "1", ints(1, 2),
				strs(R.string.options_page_landscape_pages_one, R.string.options_page_landscape_pages_two), null);
		View fn = switchRow(c, str(R.string.st_footnotes), viewMode == 1 ? null : str(R.string.st_footnotes_note), PROP_FOOTNOTES, true, null);
		if (fn != null && viewMode != 1) {
			fn.setEnabled(false);
			fn.setAlpha(0.5f);
		}
		switchRow(c, str(R.string.st_fullscreen), null, PROP_APP_FULLSCREEN, false, null);
		choiceRow(c, str(R.string.st_toolbar), PROP_TOOLBAR_LOCATION, "1",
				ints(VIEWER_TOOLBAR_NONE, VIEWER_TOOLBAR_TOP, VIEWER_TOOLBAR_BOTTOM, VIEWER_TOOLBAR_LEFT, VIEWER_TOOLBAR_RIGHT, VIEWER_TOOLBAR_SHORT_SIDE, VIEWER_TOOLBAR_LONG_SIDE),
				strs(R.string.options_view_toolbar_position_none, R.string.options_view_toolbar_position_top, R.string.options_view_toolbar_position_bottom,
						R.string.options_view_toolbar_position_left, R.string.options_view_toolbar_position_right, R.string.options_view_toolbar_position_short_side,
						R.string.options_view_toolbar_position_long_side), null);
		// Rovka Reader: colors and themes moved to the settings' first page
	}

	private static final String[] MARGIN_VALUES;
	static {
		int[] m = { 0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 15, 20, 25, 30, 40, 50, 60, 80, 100, 130, 150, 200, 300 };
		MARGIN_VALUES = new String[m.length];
		for (int i = 0; i < m.length; i++)
			MARGIN_VALUES[i] = String.valueOf(m[i]);
	}

	private void buildMargins(LinearLayout p) {
		LinearLayout c = card(p);
		choiceRow(c, str(R.string.st_margin_left), PROP_PAGE_MARGIN_LEFT, "5", MARGIN_VALUES, MARGIN_VALUES, null);
		choiceRow(c, str(R.string.st_margin_right), PROP_PAGE_MARGIN_RIGHT, "5", MARGIN_VALUES, MARGIN_VALUES, null);
		choiceRow(c, str(R.string.st_margin_top), PROP_PAGE_MARGIN_TOP, "5", MARGIN_VALUES, MARGIN_VALUES, null);
		choiceRow(c, str(R.string.st_margin_bottom), PROP_PAGE_MARGIN_BOTTOM, "5", MARGIN_VALUES, MARGIN_VALUES, null);
	}

	private void buildColors(LinearLayout p) {
		LinearLayout c = card(p);
		int mode = s().getInt(PROP_APP_THEME_MODE, 0);
		segRaw(c, str(R.string.options_theme_mode), new int[] { R.string.options_theme_mode_system, R.string.options_theme_mode_light, R.string.options_theme_mode_dark },
				mode, i -> {
					Properties np = new Properties(s());
					np.setInt(PROP_APP_THEME_MODE, i);
					boolean systemNight = (mActivity.getResources().getConfiguration().uiMode
							& android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES;
					ReaderColors.applyThemeMode(np, systemNight);
					mActivity.setSettings(np, 60000, true);
					applyTheme(np.getBool(PROP_NIGHT_MODE, false));
				});
		paletteRow(c);
		switchRow(c, str(R.string.st_tulip_anim), str(R.string.st_tulip_anim_note), PROP_APP_TULIP_ANIM, true, null);
		schemeRow(c, false);
		schemeRow(c, true);
		colorRow(c, str(R.string.st_text_color), PROP_FONT_COLOR, 0x000000);
		colorRow(c, str(R.string.st_background_color), PROP_BACKGROUND_COLOR, 0xFFFFFF);
	}

	private static final int[] PALETTE_NAMES = { R.string.st_palette_paper, R.string.st_palette_rose, R.string.st_palette_sage, R.string.st_palette_lavender };

	/** Rovka Reader: the app's color in the light theme - four swatches, a tap switches at once. */
	private void paletteRow(LinearLayout c) {
		String title = str(R.string.st_palette);
		if (collecting(title))
			return;
		int cur = RovkaUi.paletteIndex();
		LinearLayout row = rowBase(c);
		row.setClickable(false);
		String sub = str(PALETTE_NAMES[cur]) + (mDark ? " · " + str(R.string.st_palette_light_only) : "");
		row.addView(titleBox(title, sub, ui.accent, true), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		for (int i = 0; i < RovkaUi.PALETTES.length; i++) {
			final int idx = i;
			android.widget.FrameLayout sw = new android.widget.FrameLayout(mActivity);
			GradientDrawable g = new GradientDrawable();
			g.setShape(GradientDrawable.OVAL);
			g.setColor(RovkaUi.paletteBg(i));
			g.setStroke(ui.dp(i == cur ? 3 : 1), i == cur ? RovkaUi.paletteAccent(i) : ui.line);
			sw.setBackground(g);
			View dot = new View(mActivity);
			GradientDrawable dg = new GradientDrawable();
			dg.setShape(GradientDrawable.OVAL);
			dg.setColor(RovkaUi.paletteAccent(i));
			dot.setBackground(dg);
			sw.addView(dot, new android.widget.FrameLayout.LayoutParams(ui.dp(12), ui.dp(12), Gravity.CENTER));
			sw.setClickable(true);
			sw.setFocusable(true);
			sw.setSelected(i == cur);
			sw.setContentDescription(str(PALETTE_NAMES[i]) + (i == cur ? ", " + str(R.string.st_palette_selected) : ""));
			sw.setOnClickListener(v -> {
				if (idx == RovkaUi.paletteIndex())
					return;
				mActivity.setSetting(PROP_APP_UI_PALETTE, RovkaUi.PALETTES[idx], true);
				// the setting's handler may come later: whichever is first redraws the screens (once)
				if (RovkaUi.setPalette(RovkaUi.PALETTES[idx]))
					mActivity.onUiPaletteChanged();
				applyTheme(mDark, true);
			});
			LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ui.dp(36), ui.dp(36));
			lp.setMarginStart(ui.dp(8));
			row.addView(sw, lp);
		}
	}

	private void schemeRow(LinearLayout c, boolean night) {
		String prop = night ? PROP_APP_COLOR_SCHEME_NIGHT : PROP_APP_COLOR_SCHEME_DAY;
		String[] ids = night ? ReaderColors.NIGHT_SCHEMES : ReaderColors.DAY_SCHEMES;
		int[] titles = night ? ReaderColors.NIGHT_SCHEME_TITLES : ReaderColors.DAY_SCHEME_TITLES;
		String[] labels = new String[titles.length];
		for (int i = 0; i < titles.length; i++)
			labels[i] = str(titles[i]);
		choiceRow(c, str(night ? R.string.options_scheme_night : R.string.options_scheme_day), prop, ids[0], ids, labels, v -> {
			Properties np = new Properties(s());
			ReaderColors.applyColorScheme(np, night, v);
			mActivity.setSettings(np, 60000, true);
		});
	}

	// ===================== header / status line =====================

	private static final int[] STATUS_FONT_SIZES = { 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 20, 22, 24, 26, 28, 30, 32, 34, 36, 40, 44, 48, 52, 56, 60, 64, 72 };

	private void buildHeader(LinearLayout p) {
		Properties s = s();
		int loc = s.getInt(PROP_STATUS_LOCATION, VIEWER_STATUS_PAGE_HEADER);
		if (mCollect == null && loc != VIEWER_STATUS_NONE) {
			// preview of the line
			LinearLayout pv = box(mActivity, false);
			pv.setGravity(Gravity.CENTER_VERTICAL);
			pv.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12));
			pv.setBackground(ui.rounded(s.getColor(PROP_BACKGROUND_COLOR, 0xF1E6D2) | 0xFF000000, 14));
			int ink = s.getColor(PROP_STATUS_FONT_COLOR, s.getColor(PROP_FONT_COLOR, 0x4A3B2C)) | 0xFF000000;
			String title = "";
			ReaderView rv = reader();
			if (rv != null && rv.getBookInfo() != null && rv.getBookInfo().getFileInfo() != null)
				title = rv.getBookInfo().getFileInfo().title;
			if (Utils.empty(title))
				title = str(R.string.st_preview_book);
			TextView t = text(mActivity, s.getBool(PROP_SHOW_TITLE, true) ? title : "", 12, ink, false);
			t.setSingleLine(true);
			t.setEllipsize(TextUtils.TruncateAt.END);
			pv.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
			StringBuilder right = new StringBuilder();
			if (s.getBool(PROP_SHOW_TIME, true))
				right.append("14:20  ");
			if (s.getBool(PROP_SHOW_PAGE_NUMBER, true))
				right.append(s.getBool(PROP_SHOW_PAGE_COUNT, true) ? "212 / 1240" : "212");
			else if (s.getBool(PROP_SHOW_PAGE_COUNT, true))
				right.append("1240");
			if (s.getBool(PROP_SHOW_POS_PERCENT, false))
				right.append("  17%");
			if (s.getBool(PROP_SHOW_BATTERY, true))
				right.append(s.getBool(PROP_SHOW_BATTERY_PERCENT, true) ? "  [85%]" : "  [▮]");
			TextView r = text(mActivity, right.toString().trim(), 12, ink, false);
			r.setPadding(ui.dp(16), 0, 0, 0);
			pv.addView(r);
			LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
			lp.leftMargin = ui.dp(4);
			lp.rightMargin = ui.dp(4);
			lp.bottomMargin = ui.dp(14);
			p.addView(pv, lp);
		}
		LinearLayout c = card(p);
		segRow(c, str(R.string.st_status_location), new int[] { R.string.st_status_none, R.string.st_status_top, R.string.st_status_bottom },
				new int[] { VIEWER_STATUS_NONE, VIEWER_STATUS_PAGE_HEADER, VIEWER_STATUS_PAGE_FOOTER }, PROP_STATUS_LOCATION, VIEWER_STATUS_PAGE_HEADER);
		if (loc == VIEWER_STATUS_NONE && mCollect == null)
			return;
		p.addView(section(R.string.st_status_shows));
		LinearLayout c2 = card(p);
		switchRow(c2, str(R.string.st_status_title), null, PROP_SHOW_TITLE, true, null);
		switchRow(c2, str(R.string.st_status_clock), null, PROP_SHOW_TIME, true, null);
		switchRow(c2, str(R.string.st_status_page), null, PROP_SHOW_PAGE_NUMBER, true, null);
		switchRow(c2, str(R.string.st_status_pages), null, PROP_SHOW_PAGE_COUNT, true, null);
		switchRow(c2, str(R.string.st_status_percent), null, PROP_SHOW_POS_PERCENT, false, null);
		switchRow(c2, str(R.string.st_status_chapters), str(R.string.st_status_chapters_note), PROP_STATUS_CHAPTER_MARKS, true, null);
		switchRow(c2, str(R.string.st_status_battery), null, PROP_SHOW_BATTERY_PERCENT, true, null);
		p.addView(section(R.string.st_status_look));
		LinearLayout c3 = card(p);
		String[] fs = new String[STATUS_FONT_SIZES.length];
		for (int i = 0; i < fs.length; i++)
			fs[i] = String.valueOf(STATUS_FONT_SIZES[i]);
		choiceRow(c3, str(R.string.st_status_font_size), PROP_STATUS_FONT_SIZE, "18", fs, fs, null);
		colorRow(c3, str(R.string.st_status_color), PROP_STATUS_FONT_COLOR, 0x000000);
	}

	// ===================== touch and keys =====================

	private void buildTouch(LinearLayout p) {
		LinearLayout c = card(p);
		navRow(c, str(R.string.st_tapzones), str(R.string.st_tapzones_note), () -> go(TAPZONES));
		navRow(c, str(R.string.st_tapzones_show), str(R.string.st_tapzones_show_note), () -> {
			mDialog.dismiss();
			ReaderView rv = reader();
			if (rv != null && rv.isBookLoaded())
				rv.onAction(ReaderAction.TAP_ZONE_HELP);
		});
		if (!DeviceInfo.EINK_SCREEN)
			switchRow(c, str(R.string.st_volume_keys), str(R.string.st_volume_keys_note), PROP_CONTROLS_ENABLE_VOLUME_KEYS, true, null);
		if (!DeviceInfo.EINK_SCREEN || DeviceInfo.EINK_HAVE_FRONTLIGHT)
			choiceRow(c, str(R.string.st_flick_brightness), PROP_APP_FLICK_BACKLIGHT_CONTROL, "1", ints(0, 1, 2),
					strs(R.string.options_controls_flick_brightness_none, R.string.options_controls_flick_brightness_left, R.string.options_controls_flick_brightness_right), null);
		choiceRow(c, str(R.string.st_selection_action), PROP_APP_SELECTION_ACTION, "0",
				ints(ReaderView.SELECTION_ACTION_TOOLBAR, ReaderView.SELECTION_ACTION_COPY, ReaderView.SELECTION_ACTION_DICTIONARY, ReaderView.SELECTION_ACTION_BOOKMARK, ReaderView.SELECTION_ACTION_FIND),
				strs(R.string.st_selection_card, R.string.options_selection_action_copy, R.string.options_selection_action_dictionary,
						R.string.options_selection_action_bookmark, R.string.mi_search), null);
	}

	/** The 3x3 tap zones: a tap and a long press action for each. */
	private void buildTapZones(LinearLayout p) {
		if (mCollect != null)
			return;
		TextView hint = text(mActivity, str(R.string.st_tapzones_hint), 13, ui.muted, false);
		hint.setPadding(ui.dp(8), 0, ui.dp(8), ui.dp(12));
		p.addView(hint);
		Properties s = s();
		LinearLayout grid = box(mActivity, true);
		for (int r = 0; r < 3; r++) {
			LinearLayout row = box(mActivity, false);
			for (int col = 0; col < 3; col++) {
				final int zone = r * 3 + col + 1;
				final String tapProp = PROP_APP_TAP_ZONE_ACTIONS_TAP + "." + zone;
				final String longProp = PROP_APP_TAP_ZONE_ACTIONS_TAP + ".long." + zone;
				ReaderAction tap = ReaderAction.findById(s.getProperty(tapProp));
				ReaderAction lng = ReaderAction.findById(s.getProperty(longProp));
				LinearLayout cell = box(mActivity, true);
				cell.setGravity(Gravity.CENTER);
				cell.setPadding(ui.dp(6), ui.dp(10), ui.dp(6), ui.dp(10));
				cell.setMinimumHeight(ui.dp(112));
				cell.setBackground(ui.clickable(card, 14));
				cell.setClickable(true);
				cell.setFocusable(true);
				TextView a = text(mActivity, str(tap.nameId), 13, tap.isNone() ? ui.muted : ui.ink, true);
				a.setGravity(Gravity.CENTER);
				a.setMaxLines(3);
				cell.addView(a);
				TextView b = text(mActivity, str(R.string.st_long_press) + ": " + str(lng.nameId), 11, ui.muted, false);
				b.setGravity(Gravity.CENTER);
				b.setMaxLines(3);
				b.setPadding(0, ui.dp(6), 0, 0);
				cell.addView(b);
				cell.setContentDescription(str(tap.nameId) + ", " + str(R.string.st_long_press) + ": " + str(lng.nameId));
				cell.setOnClickListener(v -> pickAction(tapProp, false));
				cell.setOnLongClickListener(v -> {
					pickAction(longProp, true);
					return true;
				});
				LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
				lp.setMargins(ui.dp(3), ui.dp(3), ui.dp(3), ui.dp(3));
				row.addView(cell, lp);
			}
			grid.addView(row);
		}
		p.addView(grid);
		TextView reset = text(mActivity, str(R.string.st_tapzones_reset), 14, ui.accent, true);
		reset.setGravity(Gravity.CENTER);
		reset.setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(14));
		reset.setBackground(ui.clickable(Color.TRANSPARENT, 20));
		reset.setClickable(true);
		reset.setOnClickListener(v -> {
			Properties np = new Properties(s());
			BaseActivity.applyDefaultTapZones(np);
			mActivity.setSettings(np, 60000, true);
			refresh();
		});
		LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
		rlp.gravity = Gravity.CENTER_HORIZONTAL;
		rlp.topMargin = ui.dp(8);
		p.addView(reset, rlp);
	}

	private void pickAction(String prop, boolean longPress) {
		ArrayList<String> ids = new ArrayList<>(), labels = new ArrayList<>();
		for (ReaderAction a : ReaderAction.AVAILABLE_ACTIONS) {
			if (!a.mayAssignOnTap())
				continue;
			ids.add(a.id);
			labels.add(str(a.nameId));
		}
		String cur = s().getProperty(prop, ReaderAction.NONE.id);
		picker(str(longPress ? R.string.st_long_press_action : R.string.st_tap_action), ids.toArray(new String[0]), labels.toArray(new String[0]), cur, false, v -> {
			mActivity.setSetting(prop, v, true);
			refresh();
		});
	}

	// ===================== book formatting =====================

	private void buildFormat(LinearLayout p) {
		ReaderView rv = reader();
		boolean loaded = rv != null && rv.isBookLoaded();
		boolean styled = loaded && rv.isFormatWithEmbeddedStyles();
		boolean fonts = loaded && rv.isFormatWithEmbeddedFonts();
		boolean txt = loaded && rv.isTextFormat();
		boolean stylesOn = s().getBool(PROP_EMBEDDED_STYLES, true);
		if (mCollect == null && loaded) {
			TextView note = text(mActivity, str(R.string.st_format_note), 13, ui.muted, false);
			note.setPadding(ui.dp(8), 0, ui.dp(8), ui.dp(12));
			p.addView(note);
		}
		LinearLayout c = card(p);
		switchRow(c, str(R.string.st_book_styles), str(R.string.st_book_styles_note), PROP_EMBEDDED_STYLES, true, () -> {
			ReaderView r = reader();
			if (r != null && r.isBookLoaded() && s().getBool(PROP_EMBEDDED_STYLES, true) != r.getDocumentStylesEnabled())
				r.toggleDocumentStyles();
		});
		View ef = switchRow(c, str(R.string.st_book_fonts), null, PROP_EMBEDDED_FONTS, true, () -> {
			ReaderView r = reader();
			if (r != null && r.isBookLoaded() && s().getBool(PROP_EMBEDDED_FONTS, true) != r.getDocumentFontsEnabled())
				r.toggleEmbeddedFonts();
		});
		dim(ef, loaded && !(fonts && stylesOn));
		View im = styleSwitchRow(c, str(R.string.st_ignore_margins), "styles.body.margin", "margin: 0em !important");
		dim(im, loaded && !(styled && stylesOn));
		if (txt || mCollect != null)
			switchRow(c, str(R.string.st_text_autoformat), str(R.string.st_text_autoformat_note), PROP_TXT_OPTION_PREFORMATTED, true, () -> {
				ReaderView r = reader();
				if (r != null && r.isBookLoaded() && s().getBool(PROP_TXT_OPTION_PREFORMATTED, true) != r.isTextAutoformatEnabled())
					r.toggleTextFormat();
			});
	}

	private void dim(View v, boolean dim) {
		if (v == null || !dim)
			return;
		v.setEnabled(false);
		v.setAlpha(0.5f);
	}

	// ===================== application =====================

	private void buildApp(LinearLayout p) {
		LinearLayout c = card(p);
		ArrayList<String> lv = new ArrayList<>(), ll = new ArrayList<>();
		for (Lang lang : Lang.values()) {
			if (!lang.isEnabled())
				continue;
			lv.add(lang.code);
			ll.add(str(lang.nameId));
		}
		choiceRow(c, str(R.string.st_language), PROP_APP_LOCALE, Lang.DEFAULT.code, lv.toArray(new String[0]), ll.toArray(new String[0]), null);
		if (!DeviceInfo.EINK_SCREEN)
			choiceRow(c, str(R.string.st_backlight_timeout), PROP_APP_SCREEN_BACKLIGHT_LOCK, "3", ints(0, 2, 3, 4, 5, 6),
					strs(R.string.options_app_backlight_timeout_0, R.string.options_app_backlight_timeout_2, R.string.options_app_backlight_timeout_3,
							R.string.options_app_backlight_timeout_4, R.string.options_app_backlight_timeout_5, R.string.options_app_backlight_timeout_6), null);
		Dictionaries.DictInfo[] dicts = Dictionaries.getDictList();
		String[] dv = new String[dicts.length], dl = new String[dicts.length];
		for (int i = 0; i < dicts.length; i++) {
			Dictionaries.DictInfo d = dicts[i];
			boolean installed = mActivity.isPackageInstalled(d.packageName);
			dv[i] = d.id;
			dl[i] = d.name + (installed ? "" : " " + str(R.string.options_app_dictionary_not_installed));
		}
		choiceRow(c, str(R.string.st_dictionary), PROP_APP_DICTIONARY, dicts.length > 0 ? dicts[0].id : "", dv, dl, null);
		switchRow(c, str(R.string.st_show_covers), null, PROP_APP_SHOW_COVERPAGES, true, null);
		FileInfo.SortOrder[] orders = { FileInfo.SortOrder.TITLE_AUTHOR, FileInfo.SortOrder.TITLE_AUTHOR_DESC, FileInfo.SortOrder.AUTHOR_TITLE,
				FileInfo.SortOrder.AUTHOR_TITLE_DESC, FileInfo.SortOrder.FILENAME, FileInfo.SortOrder.FILENAME_DESC, FileInfo.SortOrder.TIMESTAMP, FileInfo.SortOrder.TIMESTAMP_DESC };
		String[] ov = new String[orders.length], ol = new String[orders.length];
		for (int i = 0; i < orders.length; i++) {
			ov[i] = orders[i].name();
			ol[i] = str(orders[i].resourceId);
		}
		choiceRow(c, str(R.string.st_sort_order), PROP_APP_BOOK_SORT_ORDER, FileInfo.SortOrder.TITLE_AUTHOR.name(), ov, ol, null);
		// Rovka Reader: no "earlier settings" row any more - the old settings window is removed
	}

	// ===================== row helpers =====================

	private TextView section(int res) {
		TextView t = text(mActivity, str(res), 13, ui.muted, true);
		t.setPadding(ui.dp(8), ui.dp(16), ui.dp(8), ui.dp(8));
		return t;
	}

	private LinearLayout card(LinearLayout parent) {
		LinearLayout c = box(mActivity, true);
		c.setBackground(ui.rounded(card, 18));
		c.setClipToOutline(true);
		parent.addView(c, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
		return c;
	}

	/** A clickable row with a divider above it (except the first in a card). */
	private LinearLayout rowBase(LinearLayout c) {
		if (c.getChildCount() > 0) {
			View d = new View(mActivity);
			d.setBackgroundColor(mDark ? 0xFF46413B : 0xFFE9E4DC);
			LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, ui.dp(1)));
			dl.leftMargin = ui.dp(16);
			c.addView(d, dl);
		}
		LinearLayout row = box(mActivity, false);
		row.setGravity(Gravity.CENTER_VERTICAL);
		row.setMinimumHeight(ui.dp(58));
		row.setPadding(ui.dp(16), ui.dp(8), ui.dp(12), ui.dp(8));
		row.setBackground(ui.clickable(Color.TRANSPARENT, 0));
		row.setClickable(true);
		row.setFocusable(true);
		c.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
		return row;
	}

	private LinearLayout titleBox(String title, String sub, int subColor, boolean subBold) {
		LinearLayout t = box(mActivity, true);
		t.addView(text(mActivity, title, 15, ui.ink, false));
		if (!Utils.empty(sub)) {
			TextView st = text(mActivity, sub, 13, subColor, subBold);
			st.setPadding(0, ui.dp(1), 0, 0);
			t.addView(st);
		}
		return t;
	}

	private ImageView chevron() {
		ImageView iv = new ImageView(mActivity);
		iv.setImageResource(R.drawable.rovka_rm_chev_right);
		iv.setColorFilter(ui.muted);
		iv.setLayoutParams(new LinearLayout.LayoutParams(ui.dp(18), ui.dp(18)));
		return iv;
	}

	private boolean collecting(String title) {
		if (mCollect != null) {
			mCollect.add(title);
			return true;
		}
		return false;
	}

	private void navRow(LinearLayout c, String title, String sub, Runnable r) {
		if (collecting(title))
			return;
		LinearLayout row = rowBase(c);
		row.addView(titleBox(title, sub, ui.muted, false), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		row.addView(chevron());
		row.setOnClickListener(v -> r.run());
	}

	private interface Done {
		void run();
	}

	private View switchRow(LinearLayout c, String title, String sub, String prop, boolean def, Done after) {
		if (collecting(title))
			return null;
		boolean on = s().getBool(prop, def);
		LinearLayout row = rowBase(c);
		row.addView(titleBox(title, sub, ui.muted, false), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		row.addView(makeSwitch(on));
		row.setContentDescription(title);
		row.setOnClickListener(v -> {
			mActivity.setSetting(prop, on ? "0" : "1", true);
			if (after != null)
				after.run();
			refresh();
		});
		return row;
	}

	/** On/off for a CSS snippet stored in a style property (like "ignore the book's margins"). */
	private View styleSwitchRow(LinearLayout c, String title, String prop, String onValue) {
		if (collecting(title))
			return null;
		boolean on = onValue.equals(s().getProperty(prop, ""));
		LinearLayout row = rowBase(c);
		row.addView(titleBox(title, null, ui.muted, false), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		row.addView(makeSwitch(on));
		row.setContentDescription(title);
		row.setOnClickListener(v -> {
			mActivity.setSetting(prop, on ? "" : onValue, true);
			refresh();
		});
		return row;
	}

	private Switch makeSwitch(boolean on) {
		Switch sw = new Switch(mActivity);
		sw.setChecked(on);
		sw.setClickable(false);
		sw.setFocusable(false);
		sw.setThumbTintList(new ColorStateList(new int[][] { { android.R.attr.state_checked }, {} }, new int[] { ui.accent, 0xFFF5F5F5 }));
		sw.setTrackTintList(new ColorStateList(new int[][] { { android.R.attr.state_checked }, {} }, new int[] { (ui.accent & 0x00FFFFFF) | 0x80000000, ui.line }));
		return sw;
	}

	private interface IntPick {
		void pick(int index);
	}

	private interface StrPick {
		void pick(String value);
	}

	/** Segmented choice for an int property. */
	private void segRow(LinearLayout c, String title, int[] labels, int[] values, String prop, int def) {
		int cur = s().getInt(prop, def), sel = -1;
		for (int i = 0; i < values.length; i++)
			if (values[i] == cur)
				sel = i;
		segRaw(c, title, labels, sel, i -> {
			mActivity.setSetting(prop, String.valueOf(values[i]), true);
			refresh();
		});
	}

	private void segRaw(LinearLayout c, String title, int[] labels, int selected, IntPick pick) {
		if (collecting(title))
			return;
		if (c.getChildCount() > 0) {
			View d = new View(mActivity);
			d.setBackgroundColor(mDark ? 0xFF46413B : 0xFFE9E4DC);
			LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, ui.dp(1)));
			dl.leftMargin = ui.dp(16);
			c.addView(d, dl);
		}
		LinearLayout box = box(mActivity, true);
		box.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(14));
		TextView t = text(mActivity, title, 15, ui.ink, false);
		t.setPadding(0, 0, 0, ui.dp(10));
		box.addView(t);
		LinearLayout seg = box(mActivity, false);
		seg.setPadding(ui.dp(3), ui.dp(3), ui.dp(3), ui.dp(3));
		seg.setBackground(ui.rounded(mDark ? ui.surface : ui.bg, 22));
		for (int i = 0; i < labels.length; i++) {
			final int idx = i;
			boolean on = i == selected;
			TextView b = text(mActivity, str(labels[i]), 13, on ? ui.onAccent : ui.ink, true);
			b.setGravity(Gravity.CENTER);
			b.setSingleLine(true);
			b.setEllipsize(TextUtils.TruncateAt.END);
			b.setBackground(ui.clickable(on ? ui.accent : Color.TRANSPARENT, 19));
			b.setClickable(true);
			b.setFocusable(true);
			b.setSelected(on);
			b.setOnClickListener(v -> pick.pick(idx));
			seg.addView(b, new LinearLayout.LayoutParams(0, ui.dp(38), 1f));
		}
		box.addView(seg);
		c.addView(box, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
	}

	private void stepperRow(LinearLayout c, String title, String prop, int def, int min, int max) {
		if (collecting(title))
			return;
		int v = s().getInt(prop, def);
		LinearLayout row = rowBase(c);
		row.setClickable(false);
		row.setBackground(null);
		row.addView(titleBox(title, null, ui.muted, false), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		TextView minus = stepButton("−", str(R.string.aa_smaller), () -> {
			if (v > min) {
				mActivity.setSetting(prop, String.valueOf(v - 1), true);
				refresh();
			}
		});
		TextView val = text(mActivity, String.valueOf(v), 15, ui.ink, true);
		val.setGravity(Gravity.CENTER);
		TextView plus = stepButton("+", str(R.string.aa_larger), () -> {
			if (v < max) {
				mActivity.setSetting(prop, String.valueOf(v + 1), true);
				refresh();
			}
		});
		row.addView(minus, new LinearLayout.LayoutParams(ui.dp(44), ui.dp(40)));
		row.addView(val, new LinearLayout.LayoutParams(ui.dp(44), ui.dp(40)));
		row.addView(plus, new LinearLayout.LayoutParams(ui.dp(44), ui.dp(40)));
	}

	private TextView stepButton(String label, String desc, Runnable r) {
		TextView b = text(mActivity, label, 18, ui.ink, false);
		b.setGravity(Gravity.CENTER);
		b.setBackground(ui.outlined(20));
		b.setClickable(true);
		b.setFocusable(true);
		b.setContentDescription(desc);
		b.setOnClickListener(v -> r.run());
		return b;
	}

	/** A row showing the current value; a tap opens a picker sheet. */
	private void choiceRow(LinearLayout c, String title, String prop, String def, String[] values, String[] labels, StrPick custom) {
		if (collecting(title))
			return;
		String cur = s().getProperty(prop, def);
		String label = cur;
		for (int i = 0; i < values.length; i++)
			if (values[i].equals(cur))
				label = labels[i];
		LinearLayout row = rowBase(c);
		row.addView(titleBox(title, label, ui.accent, true), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		row.addView(chevron());
		row.setContentDescription(title + ": " + label);
		row.setOnClickListener(v -> picker(title, values, labels, cur, false, val -> {
			if (custom != null)
				custom.pick(val);
			else
				mActivity.setSetting(prop, val, true);
			refresh();
		}));
	}

	private void fontRow(LinearLayout c, String title, String prop) {
		if (collecting(title))
			return;
		String cur = s().getProperty(prop, "");
		LinearLayout row = rowBase(c);
		LinearLayout t = box(mActivity, true);
		t.addView(text(mActivity, title, 15, ui.ink, false));
		TextView v = text(mActivity, cur, 15, ui.accent, true);
		v.setTypeface(typefaceFor(cur), Typeface.BOLD);
		t.addView(v);
		row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		row.addView(chevron());
		row.setContentDescription(title + ": " + cur);
		row.setOnClickListener(x -> {
			String[] faces = mFontFaces;
			if (faces == null || faces.length == 0)
				return;
			picker(title, faces, faces, cur, true, val -> {
				mActivity.setSetting(prop, val, true);
				refresh();
			});
		});
	}

	private void colorRow(LinearLayout c, String title, String prop, int def) {
		if (collecting(title))
			return;
		int color = s().getColor(prop, def) & 0xFFFFFF;
		LinearLayout row = rowBase(c);
		row.addView(titleBox(title, String.format("#%06X", color), ui.muted, false), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		View sw = new View(mActivity);
		GradientDrawable g = new GradientDrawable();
		g.setShape(GradientDrawable.OVAL);
		g.setColor(0xFF000000 | color);
		g.setStroke(Math.max(1, ui.dp(1)), ui.line);
		sw.setBackground(g);
		row.addView(sw, new LinearLayout.LayoutParams(ui.dp(28), ui.dp(28)));
		row.setContentDescription(title);
		// Rovka Reader: the new color sheet; its preview shows the text on the page color
		boolean isBackground = PROP_BACKGROUND_COLOR.equals(prop);
		int other = isBackground ? s().getColor(PROP_FONT_COLOR, 0x000000) : s().getColor(PROP_BACKGROUND_COLOR, 0xFFFFFF);
		row.setOnClickListener(v -> ColorSheet.show(mActivity, title, color, isBackground, other & 0xFFFFFF, newColor -> {
			Properties np = new Properties(s());
			np.setColor(prop, newColor);
			// the colors chosen here are remembered for the current light / dark mode
			ReaderColors.saveColor(np, np.getBool(PROP_NIGHT_MODE, false));
			mActivity.setSettings(np, 60000, true);
			refresh();
		}));
	}

	/** A bottom sheet list with a check mark at the current value. */
	private void picker(String title, String[] values, String[] labels, String cur, boolean fontPreview, StrPick pick) {
		Dialog pd = new Dialog(mActivity);
		pd.requestWindowFeature(Window.FEATURE_NO_TITLE);
		LinearLayout box = box(mActivity, true);
		box.setPadding(ui.dp(8), ui.dp(10), ui.dp(8), ui.dp(12));
		box.setBackground(ReaderMenuSheet.topRounded(ui, ui.surface));
		box.addView(ReaderMenuSheet.handle(mActivity, ui), ReaderMenuSheet.handleParams(ui));
		TextView t = text(mActivity, title, 17, ui.ink, true);
		t.setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(8));
		box.addView(t);
		ListView list = new ListView(mActivity);
		list.setDivider(null);
		list.setSelector(new ColorDrawable(Color.TRANSPARENT));
		list.setAdapter(new BaseAdapter() {
			@Override public int getCount() { return values.length; }
			@Override public Object getItem(int i) { return values[i]; }
			@Override public long getItemId(int i) { return i; }
			@Override
			public View getView(int i, View convertView, ViewGroup parent) {
				LinearLayout row;
				TextView tv;
				ImageView ok;
				if (convertView instanceof LinearLayout) {
					row = (LinearLayout) convertView;
					tv = (TextView) row.getChildAt(0);
					ok = (ImageView) row.getChildAt(1);
				} else {
					row = box(mActivity, false);
					row.setGravity(Gravity.CENTER_VERTICAL);
					row.setPadding(ui.dp(16), 0, ui.dp(16), 0);
					row.setMinimumHeight(ui.dp(52));
					tv = text(mActivity, "", fontPreview ? 18 : 15, ui.ink, false);
					row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
					ok = new ImageView(mActivity);
					ok.setImageResource(R.drawable.rovka_rm_check);
					ok.setColorFilter(ui.accent);
					row.addView(ok, new LinearLayout.LayoutParams(ui.dp(20), ui.dp(20)));
				}
				boolean on = values[i].equals(cur);
				tv.setText(labels[i]);
				if (fontPreview)
					tv.setTypeface(typefaceFor(values[i]));
				tv.setTypeface(tv.getTypeface(), on ? Typeface.BOLD : Typeface.NORMAL);
				ok.setVisibility(on ? View.VISIBLE : View.INVISIBLE);
				row.setBackground(ui.clickable(on ? soft : Color.TRANSPARENT, 14));
				return row;
			}
		});
		list.setOnItemClickListener((parent, view, i, id) -> {
			pd.dismiss();
			if (!values[i].equals(cur))
				pick.pick(values[i]);
		});
		int maxH = mActivity.getResources().getDisplayMetrics().heightPixels * 6 / 10;
		box.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.min(maxH, values.length * ui.dp(52) + ui.dp(8))));
		pd.setContentView(box);
		pd.setCanceledOnTouchOutside(true);
		ReaderMenuSheet.showBottom(mActivity, pd, 0.32f);
		for (int i = 0; i < values.length; i++)
			if (values[i].equals(cur)) {
				final int at = i;
				list.post(() -> list.setSelectionFromTop(at, ui.dp(52)));
				break;
			}
	}

	private static Typeface typefaceFor(String face) {
		if (face == null || face.length() == 0)
			return Typeface.DEFAULT;
		Typeface tf = Typeface.create(face, Typeface.NORMAL);
		return tf != null ? tf : Typeface.DEFAULT;
	}

	private static String[] ints(int... v) {
		String[] r = new String[v.length];
		for (int i = 0; i < v.length; i++)
			r[i] = String.valueOf(v[i]);
		return r;
	}

	private String[] strs(int... ids) {
		String[] r = new String[ids.length];
		for (int i = 0; i < ids.length; i++)
			r[i] = str(ids[i]);
		return r;
	}
}
