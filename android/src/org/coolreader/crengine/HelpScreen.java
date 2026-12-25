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
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.text.Editable;
import android.text.InputType;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.style.ImageSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.coolreader.CoolReader;
import org.coolreader.R;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;

import static org.coolreader.crengine.SupportDialog.box;
import static org.coolreader.crengine.SupportDialog.text;

/**
 * Rovka Reader: the help - topics on one page, short step-by-step answers that open in place,
 * and a search over all answers (accents do not matter). Replaces the old FB2 user manual.
 * The texts are in res/raw/rovka_help.txt (English) and res/raw-hu/rovka_help.txt (Hungarian).
 */
public class HelpScreen {

	// --- content ---

	static class Question {
		String q;
		final ArrayList<String> steps = new ArrayList<>();
		String action, actionLabel;
		Topic topic;
		String key;	// folded text for the search
	}

	static class Topic {
		String id, title, sub;
		final ArrayList<Question> questions = new ArrayList<>();
	}

	private static final HashMap<String, Integer> TOPIC_ICONS = new HashMap<>();
	static {
		TOPIC_ICONS.put("start", R.drawable.rovka_rm_plus);
		TOPIC_ICONS.put("read", R.drawable.rovka_lib_open);
		TOPIC_ICONS.put("look", R.drawable.rovka_st_text);
		TOPIC_ICONS.put("notes", R.drawable.rovka_rm_toc);
		TOPIC_ICONS.put("find", R.drawable.rovka_rm_search);
		TOPIC_ICONS.put("tts", R.drawable.rovka_rm_tts);
		TOPIC_ICONS.put("library", R.drawable.rovka_lib_books);
		TOPIC_ICONS.put("catalogs", R.drawable.rovka_ic_globe);
		TOPIC_ICONS.put("settings", R.drawable.rovka_rm_settings);
		TOPIC_ICONS.put("faq", R.drawable.rovka_rd_question);
	}

	/** {key} in the texts: a button of the app, shown with its icon and its label from the app. */
	private static final Object[][] CHIPS = {
			{ "aa", R.drawable.rovka_st_text, R.string.rmenu_appearance },
			{ "night", R.drawable.rovka_rm_night, R.string.rmenu_night },
			{ "toc", R.drawable.rovka_rm_toc, R.string.rmenu_toc },
			{ "bookmarks", R.drawable.rovka_rm_bookmarks, R.string.rmenu_bookmarks },
			{ "search", R.drawable.rovka_rm_search, R.string.rmenu_search },
			{ "tts", R.drawable.rovka_rm_tts, R.string.rmenu_tts },
			{ "tapzones", R.drawable.rovka_rm_tapzones, R.string.rmenu_tapzones },
			{ "settings", R.drawable.rovka_rm_settings, R.string.nav_settings },
			{ "library", R.drawable.rovka_lib_books, R.string.nav_library },
			{ "catalogs", R.drawable.rovka_ic_globe, R.string.nav_catalogs },
	};

	private final CoolReader mActivity;
	private final RovkaUi ui;
	private final ArrayList<Topic> mTopics = new ArrayList<>();
	private Dialog mDialog;
	private TextView mTitle;
	private LinearLayout mSearchBar, mBody;
	private ScrollView mScroll;
	private EditText mEdit;
	private View mClear;
	private Topic mOpenTopic;

	public static void show(CoolReader activity) {
		new HelpScreen(activity).open();
	}

	private HelpScreen(CoolReader activity) {
		mActivity = activity;
		ui = RovkaUi.of(activity);
		load();
	}

	private void load() {
		Topic t = null;
		Question q = null;
		try (BufferedReader r = new BufferedReader(new InputStreamReader(
				mActivity.getResources().openRawResource(R.raw.rovka_help), StandardCharsets.UTF_8))) {
			String line;
			while ((line = r.readLine()) != null) {
				line = line.trim();
				if (line.isEmpty() || line.startsWith("#"))
					continue;
				char c = line.charAt(0);
				String rest = line.substring(1).trim();
				if (c == '@') {
					String[] p = rest.split("\\|", -1);
					t = new Topic();
					t.id = p[0];
					t.title = p.length > 1 ? p[1] : p[0];
					t.sub = p.length > 2 ? p[2] : "";
					mTopics.add(t);
					q = null;
				} else if (c == '?' && t != null) {
					q = new Question();
					q.q = rest;
					q.topic = t;
					t.questions.add(q);
				} else if (c == '-' && q != null) {
					q.steps.add(rest);
				} else if (c == '>' && q != null) {
					String[] p = rest.split("\\|", -1);
					q.action = p[0];
					q.actionLabel = p.length > 1 ? p[1] : p[0];
				}
			}
		} catch (Exception e) {
			L.e("help: cannot read", e);
		}
		for (Topic tp : mTopics)
			for (Question qu : tp.questions)
				qu.key = LibrarySearchScreen.fold(tp.title + " " + qu.q + " " + plain(TextUtils.join(" ", qu.steps)));
	}

	// --- screen ---

	private void open() {
		Dialog d = new Dialog(mActivity);
		d.requestWindowFeature(Window.FEATURE_NO_TITLE);
		mDialog = d;

		LinearLayout root = box(mActivity, true);
		root.setBackgroundColor(ui.bg);

		LinearLayout bar = box(mActivity, false);
		bar.setGravity(Gravity.CENTER_VERTICAL);
		bar.setPadding(ui.dp(6), ui.dp(10), ui.dp(12), ui.dp(4));
		ImageButton back = iconButton(R.drawable.rovka_rm_back_arrow, R.string.search_back);
		back.setOnClickListener(v -> goBack());
		bar.addView(back, new LinearLayout.LayoutParams(ui.dp(44), ui.dp(44)));
		mTitle = text(mActivity, mActivity.getString(R.string.help_title), 20, ui.ink, true);
		mTitle.setSingleLine(true);
		mTitle.setEllipsize(TextUtils.TruncateAt.END);
		mTitle.setPadding(ui.dp(4), 0, 0, 0);
		bar.addView(mTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		root.addView(bar);

		// search field (only on the topics page)
		mSearchBar = box(mActivity, false);
		mSearchBar.setGravity(Gravity.CENTER_VERTICAL);
		mSearchBar.setPadding(ui.dp(16), 0, ui.dp(4), 0);
		mSearchBar.setBackground(ui.rounded(ui.surface, 24));
		ImageView glass = new ImageView(mActivity);
		glass.setImageResource(R.drawable.rovka_rm_search);
		glass.setColorFilter(ui.muted);
		LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(ui.dp(18), ui.dp(18));
		glp.rightMargin = ui.dp(10);
		mSearchBar.addView(glass, glp);
		mEdit = new EditText(mActivity);
		mEdit.setBackground(null);
		mEdit.setSingleLine(true);
		mEdit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
		mEdit.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
		mEdit.setTextSize(16);
		mEdit.setTextColor(ui.ink);
		mEdit.setHintTextColor(ui.muted);
		mEdit.setHint(R.string.help_search_hint);
		mEdit.setPadding(0, 0, 0, 0);
		mEdit.setOnEditorActionListener((v, id, ev) -> {
			hideKeyboard();
			return true;
		});
		mEdit.addTextChangedListener(new TextWatcher() {
			@Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
			@Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
			@Override public void afterTextChanged(Editable s) {
				showHome();
			}
		});
		mSearchBar.addView(mEdit, new LinearLayout.LayoutParams(0, ui.dp(48), 1f));
		ImageButton clear = iconButton(R.drawable.rovka_rm_close, R.string.lsearch_clear);
		clear.setOnClickListener(v -> mEdit.setText(""));
		mClear = clear;
		mSearchBar.addView(clear, new LinearLayout.LayoutParams(ui.dp(40), ui.dp(40)));
		LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(48));
		sp.setMargins(ui.dp(20), ui.dp(6), ui.dp(20), ui.dp(6));
		root.addView(mSearchBar, sp);

		mScroll = new ScrollView(mActivity);
		mBody = box(mActivity, true);
		mBody.setPadding(ui.dp(20), ui.dp(8), ui.dp(20), ui.dp(28));
		mScroll.addView(mBody);
		mScroll.setOnTouchListener((v, e) -> {
			hideKeyboard();
			return false;
		});
		root.addView(mScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

		d.setContentView(root);
		d.setOnKeyListener((dlg, keyCode, event) -> {
			if (keyCode == KeyEvent.KEYCODE_BACK && event.getAction() == KeyEvent.ACTION_UP && mOpenTopic != null) {
				showHome();
				return true;
			}
			return false;
		});
		Window w = d.getWindow();
		if (w != null) {
			w.setBackgroundDrawable(new ColorDrawable(ui.bg));
			w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
			w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
					| WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
			if (android.os.Build.VERSION.SDK_INT >= 30) {
				w.setDecorFitsSystemWindows(false);
				root.setOnApplyWindowInsetsListener((v, insets) -> {
					android.graphics.Insets top = insets.getInsets(android.view.WindowInsets.Type.statusBars());
					android.graphics.Insets bottom = insets.getInsets(android.view.WindowInsets.Type.ime() | android.view.WindowInsets.Type.navigationBars());
					v.setPadding(0, top.top, 0, bottom.bottom);
					return insets;
				});
			}
		}
		showHome();
		d.show();
	}

	private void goBack() {
		if (mOpenTopic != null)
			showHome();
		else
			mDialog.dismiss();
	}

	/** The topics, or the answers that match the search. */
	private void showHome() {
		mOpenTopic = null;
		mTitle.setText(R.string.help_title);
		mSearchBar.setVisibility(View.VISIBLE);
		mBody.removeAllViews();
		String q = mEdit.getText().toString().trim();
		mClear.setVisibility(q.isEmpty() ? View.INVISIBLE : View.VISIBLE);
		if (q.length() < 2) {
			LinearLayout card = card();
			boolean first = true;
			for (Topic t : mTopics) {
				addTopicRow(card, t, first);
				first = false;
			}
			mBody.addView(card);
			mScroll.scrollTo(0, 0);
			return;
		}
		String[] words = LibrarySearchScreen.fold(q).split("\\s+");
		ArrayList<Question> hits = new ArrayList<>();
		for (Topic t : mTopics)
			for (Question qu : t.questions) {
				boolean all = true;
				for (String wd : words)
					if (!wd.isEmpty() && !qu.key.contains(wd)) {
						all = false;
						break;
					}
				if (all)
					hits.add(qu);
			}
		if (hits.isEmpty()) {
			TextView none = text(mActivity, mActivity.getString(R.string.help_none), 15, ui.muted, false);
			none.setGravity(Gravity.CENTER);
			none.setLineSpacing(0, 1.2f);
			none.setPadding(ui.dp(16), ui.dp(32), ui.dp(16), 0);
			mBody.addView(none);
			return;
		}
		TextView count = text(mActivity, mActivity.getResources().getQuantityString(R.plurals.lsearch_count, hits.size(), hits.size()).toUpperCase(), 13, ui.muted, true);
		count.setLetterSpacing(0.03f);
		count.setPadding(ui.dp(4), ui.dp(6), 0, ui.dp(8));
		mBody.addView(count);
		for (Question qu : hits) {
			LinearLayout c = box(mActivity, true);
			c.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(12));
			c.setBackground(ui.clickable(ui.surface, 16));
			c.setClickable(true);
			TextView tp = text(mActivity, qu.topic.title.toUpperCase(), 12, ui.accent, true);
			tp.setLetterSpacing(0.03f);
			c.addView(tp);
			TextView qq = text(mActivity, qu.q, 15, ui.ink, true);
			qq.setPadding(0, ui.dp(3), 0, 0);
			c.addView(qq);
			if (!qu.steps.isEmpty()) {
				TextView a = text(mActivity, plain(qu.steps.get(0)), 13, ui.muted, false);
				a.setMaxLines(2);
				a.setEllipsize(TextUtils.TruncateAt.END);
				a.setPadding(0, ui.dp(3), 0, 0);
				c.addView(a);
			}
			c.setOnClickListener(v -> {
				hideKeyboard();
				showTopic(qu.topic, qu);
			});
			LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
			lp.bottomMargin = ui.dp(8);
			mBody.addView(c, lp);
		}
	}

	private void addTopicRow(LinearLayout card, Topic t, boolean first) {
		if (!first) {
			View line = new View(mActivity);
			line.setBackgroundColor(ui.line);
			card.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, ui.dp(1) / 2 + 1)));
		}
		LinearLayout r = box(mActivity, false);
		r.setGravity(Gravity.CENTER_VERTICAL);
		r.setPadding(ui.dp(14), ui.dp(10), ui.dp(14), ui.dp(10));
		r.setMinimumHeight(ui.dp(60));
		r.setBackground(ui.clickable(Color.TRANSPARENT, 0));
		r.setClickable(true);
		r.setFocusable(true);
		ImageView ic = new ImageView(mActivity);
		Integer res = TOPIC_ICONS.get(t.id);
		ic.setImageResource(res != null ? res : R.drawable.rovka_rd_question);
		ic.setColorFilter(ui.accent);
		ic.setPadding(ui.dp(9), ui.dp(9), ui.dp(9), ui.dp(9));
		ic.setBackground(ui.rounded(ui.accentSoft, 18));
		LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(ui.dp(36), ui.dp(36));
		ilp.setMarginEnd(ui.dp(14));
		r.addView(ic, ilp);
		LinearLayout texts = box(mActivity, true);
		texts.addView(text(mActivity, t.title, 15, ui.ink, true));
		TextView sub = text(mActivity, t.sub, 12, ui.muted, false);
		sub.setSingleLine(true);
		sub.setEllipsize(TextUtils.TruncateAt.END);
		texts.addView(sub);
		r.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		ImageView chev = new ImageView(mActivity);
		chev.setImageResource(R.drawable.rovka_rm_chev_right);
		chev.setColorFilter(ui.muted);
		r.addView(chev, new LinearLayout.LayoutParams(ui.dp(18), ui.dp(18)));
		r.setOnClickListener(v -> showTopic(t, null));
		card.addView(r, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
	}

	/** A topic: its questions as cards that open; "open" is opened (or the first one). */
	private void showTopic(Topic t, Question open) {
		mOpenTopic = t;
		mTitle.setText(t.title);
		mSearchBar.setVisibility(View.GONE);
		mBody.removeAllViews();
		View target = null;
		for (Question qu : t.questions) {
			boolean expanded = open != null ? qu == open : qu == t.questions.get(0);
			View card = questionCard(qu, expanded);
			if (qu == open)
				target = card;
			LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
			lp.bottomMargin = ui.dp(10);
			mBody.addView(card, lp);
		}
		final View scrollTo = target;
		mScroll.post(() -> mScroll.scrollTo(0, scrollTo != null ? Math.max(0, scrollTo.getTop() - ui.dp(8)) : 0));
	}

	private View questionCard(Question qu, boolean expanded) {
		LinearLayout c = box(mActivity, true);
		c.setBackground(ui.rounded(ui.surface, 16));

		LinearLayout head = box(mActivity, false);
		head.setGravity(Gravity.CENTER_VERTICAL);
		head.setPadding(ui.dp(16), ui.dp(12), ui.dp(12), ui.dp(12));
		head.setMinimumHeight(ui.dp(52));
		head.setBackground(ui.clickable(Color.TRANSPARENT, 16));
		head.setClickable(true);
		head.addView(text(mActivity, qu.q, 15, ui.ink, true), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		ImageView chev = new ImageView(mActivity);
		chev.setImageResource(R.drawable.rovka_rm_chev_down);
		chev.setColorFilter(ui.muted);
		head.addView(chev, new LinearLayout.LayoutParams(ui.dp(18), ui.dp(18)));
		c.addView(head);

		LinearLayout body = box(mActivity, true);
		body.setPadding(ui.dp(16), 0, ui.dp(16), ui.dp(14));
		int n = 1;
		for (String s : qu.steps) {
			LinearLayout row = box(mActivity, false);
			TextView num = text(mActivity, String.valueOf(n++), 12, ui.accent, true);
			num.setGravity(Gravity.CENTER);
			num.setBackground(ui.rounded(ui.accentSoft, 12));
			LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(ui.dp(24), ui.dp(24));
			np.setMarginEnd(ui.dp(12));
			row.addView(num, np);
			TextView st = text(mActivity, "", 15, ui.ink, false);
			st.setText(rich(s, st.getTextSize()));
			st.setLineSpacing(0, 1.25f);
			st.setPadding(0, ui.dp(2), 0, 0);
			row.addView(st, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
			LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
			rp.bottomMargin = ui.dp(10);
			body.addView(row, rp);
		}
		if (qu.action != null) {
			TextView go = SupportDialog.pillButton(mActivity, ui, qu.actionLabel, true);
			go.setOnClickListener(v -> runAction(qu.action));
			LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(44));
			gp.topMargin = ui.dp(2);
			body.addView(go, gp);
		}
		body.setVisibility(expanded ? View.VISIBLE : View.GONE);
		chev.setRotation(expanded ? 180 : 0);
		c.addView(body);
		head.setOnClickListener(v -> {
			boolean show = body.getVisibility() != View.VISIBLE;
			body.setVisibility(show ? View.VISIBLE : View.GONE);
			chev.setRotation(show ? 180 : 0);
		});
		return c;
	}

	private void runAction(String action) {
		mDialog.dismiss();
		switch (action) {
			case "settings":
				SettingsScreen.show(mActivity);
				break;
			case "add_book":
				LibraryImport.pick(mActivity);
				break;
			case "library":
				mActivity.showLibrary();
				break;
			case "catalogs":
				mActivity.showOnlineCatalogs();
				break;
			case "backup":
				mActivity.showBackupDialog();
				break;
			default:
				break;
		}
	}

	// --- text ---

	/** The step text with {key} shown as the app's button: its icon and bold label. */
	private CharSequence rich(String s, float textSizePx) {
		SpannableStringBuilder sb = new SpannableStringBuilder();
		int i = 0;
		while (i < s.length()) {
			int a = s.indexOf('{', i);
			int b = a >= 0 ? s.indexOf('}', a) : -1;
			if (a < 0 || b < 0) {
				sb.append(s.substring(i));
				break;
			}
			sb.append(s, i, a);
			Object[] chip = chip(s.substring(a + 1, b));
			if (chip != null) {
				Drawable d = androidx.core.content.ContextCompat.getDrawable(mActivity, (Integer) chip[1]);
				if (d != null) {
					d = d.mutate();
					d.setTint(ui.accent);
					int size = Math.round(textSizePx * 1.05f);
					d.setBounds(0, 0, size, size);
					int start = sb.length();
					sb.append(' ');
					sb.setSpan(new ImageSpan(d, ImageSpan.ALIGN_BOTTOM), start, start + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
					sb.append(' ');
				}
				int ls = sb.length();
				sb.append(mActivity.getString((Integer) chip[2]).replace("­", ""));
				sb.setSpan(new StyleSpan(android.graphics.Typeface.BOLD), ls, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
			} else {
				sb.append(s, a, b + 1);
			}
			i = b + 1;
		}
		return sb;
	}

	/** The step text for the search and the hit preview: {key} -> the button's label. */
	private String plain(String s) {
		StringBuilder sb = new StringBuilder();
		int i = 0;
		while (i < s.length()) {
			int a = s.indexOf('{', i);
			int b = a >= 0 ? s.indexOf('}', a) : -1;
			if (a < 0 || b < 0) {
				sb.append(s.substring(i));
				break;
			}
			sb.append(s, i, a);
			Object[] chip = chip(s.substring(a + 1, b));
			sb.append(chip != null ? mActivity.getString((Integer) chip[2]).replace("­", "") : s.substring(a, b + 1));
			i = b + 1;
		}
		return sb.toString();
	}

	private static Object[] chip(String key) {
		for (Object[] c : CHIPS)
			if (c[0].equals(key))
				return c;
		return null;
	}

	private LinearLayout card() {
		LinearLayout c = box(mActivity, true);
		c.setBackground(ui.rounded(ui.surface, 18));
		c.setClipToOutline(true);
		return c;
	}

	private ImageButton iconButton(int res, int desc) {
		ImageButton b = new ImageButton(mActivity);
		b.setImageResource(res);
		b.setColorFilter(ui.ink);
		b.setBackground(ui.clickable(Color.TRANSPARENT, 22));
		b.setContentDescription(mActivity.getString(desc));
		b.setScaleType(ImageView.ScaleType.CENTER);
		return b;
	}

	private void hideKeyboard() {
		InputMethodManager imm = (InputMethodManager) mActivity.getSystemService(android.content.Context.INPUT_METHOD_SERVICE);
		if (imm != null && mEdit != null)
			imm.hideSoftInputFromWindow(mEdit.getWindowToken(), 0);
	}
}
