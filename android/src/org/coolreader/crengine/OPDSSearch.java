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
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.coolreader.CoolReader;
import org.coolreader.R;

import java.util.ArrayList;

/**
 * Rovka Reader: online catalog search - text and/or tag, results ten at a time with a count.
 * SearchDialog -> (TagPicker) -> ResultsDialog.
 */
public class OPDSSearch {

	/** A catalog tag: name and the feed of its books. */
	public static class Tag {
		public final String name;
		public final String url;
		public Tag(String name, String url) { this.name = name; this.url = url; }
	}

	/** What the file browser provides: catalog context and how to open a found book. */
	public interface Host {
		FileInfo getCatalog();
		/** Category index feed of the catalog, or null when it has none. */
		String getTagIndexUrl();
		/** Search URL template ({searchTerms}); may block (network): called off the GUI thread. */
		String resolveSearchTemplate();
		/** Opens the details of a found book; beforeAction runs before download/open starts. */
		void openBook(FileInfo item, Runnable beforeAction);
	}

	private static final int PAGE_SIZE = 10;
	private static final int MAX_RESULTS = 500;
	/** Rovka Reader: at most this many feed pages per query (a safety limit for looping "next" links). */
	private static final int MAX_PAGES = 40;
	private static final int MAX_TAG_REQUESTS = 60;

	// ----- small view helpers -----

	private static TextView text(Context c, String s, int sp, int color, boolean medium) {
		TextView t = new TextView(c);
		t.setText(s);
		t.setTextSize(sp);
		t.setTextColor(color);
		if (medium)
			t.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
		return t;
	}

	private static LinearLayout box(Context c, boolean vertical) {
		LinearLayout l = new LinearLayout(c);
		l.setOrientation(vertical ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
		return l;
	}

	private static ImageButton iconButton(Context c, RovkaUi ui, int icon, int descId) {
		ImageButton b = new ImageButton(c);
		b.setImageResource(icon);
		b.setColorFilter(ui.ink);
		b.setBackground(ui.clickable(android.graphics.Color.TRANSPARENT, 24));
		b.setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12));
		b.setScaleType(ImageView.ScaleType.FIT_CENTER);
		b.setContentDescription(c.getString(descId));
		b.setLayoutParams(new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
		return b;
	}

	private static TextView pillButton(Context c, RovkaUi ui, String label, boolean primary) {
		TextView b = text(c, label, 16, primary ? ui.onAccent : ui.ink, true);
		b.setGravity(Gravity.CENTER);
		b.setClickable(true);
		b.setFocusable(true);
		b.setBackground(primary ? ui.clickable(ui.accent, 26) : ui.outlined(26));
		return b;
	}

	private static LinearLayout header(Context c, RovkaUi ui, int icon, int iconDesc, String title, String subtitle, View.OnClickListener onIcon) {
		LinearLayout h = box(c, false);
		h.setGravity(Gravity.CENTER_VERTICAL);
		h.setPadding(ui.dp(4), ui.dp(8), ui.dp(16), ui.dp(4));
		ImageButton b = iconButton(c, ui, icon, iconDesc);
		b.setOnClickListener(onIcon);
		h.addView(b);
		LinearLayout titles = box(c, true);
		titles.setPadding(ui.dp(4), 0, 0, 0);
		titles.addView(text(c, title, 16, ui.ink, true));
		if (subtitle != null)
			titles.addView(text(c, subtitle, 13, ui.muted, false));
		h.addView(titles, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		return h;
	}

	/** Full screen dialog without the old title bar; onClosed runs when it goes away. */
	private static class PlainDialog extends BaseDialog {
		Runnable onClosed;
		PlainDialog(CoolReader a) {
			super(a, null, false, true, a.isNightMode(), false);
		}
		@Override
		protected void onClose() {
			if (onClosed != null)
				onClosed.run();
			super.onClose();
		}
	}

	private static PlainDialog plainDialog(CoolReader a) {
		return new PlainDialog(a);
	}

	private static String clean(String s) {
		return s == null ? "" : s.trim();
	}

	// ===================== search dialog =====================

	public static void showSearchDialog(final CoolReader a, final Host host, final String query, final Tag tag) {
		final RovkaUi ui = RovkaUi.of(a);
		final PlainDialog dlg = plainDialog(a);
		final Tag[] selected = { tag };

		LinearLayout root = box(a, true);
		root.setBackgroundColor(ui.bg);
		root.addView(header(a, ui, R.drawable.rovka_ic_close, R.string.details_back,
				a.getString(R.string.opds_search_title), host.getCatalog().getFileNameToDisplay(), v -> dlg.dismiss()));

		LinearLayout body = box(a, true);
		body.setPadding(ui.dp(20), ui.dp(20), ui.dp(20), 0);

		body.addView(text(a, a.getString(R.string.home_search_hint), 13, ui.muted, true));
		final EditText edit = new EditText(a);
		edit.setText(query != null ? query : "");
		edit.setSingleLine(true);
		edit.setInputType(InputType.TYPE_CLASS_TEXT);
		edit.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
		edit.setTextColor(ui.ink);
		edit.setHintTextColor(ui.muted);
		edit.setHint(R.string.home_search_hint);
		edit.setTextSize(16);
		edit.setPadding(ui.dp(18), 0, ui.dp(18), 0);
		edit.setBackground(ui.rounded(ui.surface, 26));
		LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(52));
		elp.topMargin = ui.dp(8);
		body.addView(edit, elp);

		final String tagIndexUrl = host.getTagIndexUrl();
		final TextView tagLabel = text(a, "", 16, ui.ink, false);
		if (tagIndexUrl != null) {
			TextView l = text(a, a.getString(R.string.opds_search_tag_optional), 13, ui.muted, true);
			l.setPadding(0, ui.dp(20), 0, 0);
			body.addView(l);
			LinearLayout row = box(a, false);
			row.setGravity(Gravity.CENTER_VERTICAL);
			LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(52));
			rlp.topMargin = ui.dp(8);
			body.addView(row, rlp);

			LinearLayout picker = box(a, false);
			picker.setGravity(Gravity.CENTER_VERTICAL);
			picker.setPadding(ui.dp(16), 0, ui.dp(16), 0);
			picker.setBackground(ui.clickable(ui.surface, 26));
			ImageView ic = new ImageView(a);
			ic.setImageResource(R.drawable.rovka_ic_tag);
			ic.setColorFilter(ui.accent);
			picker.addView(ic, new LinearLayout.LayoutParams(ui.dp(18), ui.dp(18)));
			tagLabel.setPadding(ui.dp(10), 0, ui.dp(10), 0);
			tagLabel.setSingleLine(true);
			tagLabel.setEllipsize(TextUtils.TruncateAt.END);
			picker.addView(tagLabel, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
			ImageView chevron = new ImageView(a);
			chevron.setImageResource(R.drawable.rovka_ic_forward);
			chevron.setColorFilter(ui.muted);
			picker.addView(chevron, new LinearLayout.LayoutParams(ui.dp(18), ui.dp(18)));
			row.addView(picker, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

			final ImageButton clear = iconButton(a, ui, R.drawable.rovka_ic_close, R.string.opds_search_tag_clear);
			clear.setBackground(ui.clickable(ui.track, 22));
			LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ui.dp(44), ui.dp(44));
			clp.setMarginStart(ui.dp(10));
			row.addView(clear, clp);

			final Runnable refreshTag = () -> {
				tagLabel.setText(selected[0] != null ? selected[0].name : a.getString(R.string.opds_search_tag_none));
				tagLabel.setTextColor(selected[0] != null ? ui.ink : ui.muted);
				clear.setVisibility(selected[0] != null ? View.VISIBLE : View.GONE);
			};
			refreshTag.run();
			clear.setOnClickListener(v -> { selected[0] = null; refreshTag.run(); });
			picker.setOnClickListener(v -> showTagPicker(a, host, tagIndexUrl, selected[0], t -> {
				selected[0] = t;
				refreshTag.run();
			}));
		}

		// Rovka Reader: language (catalogs that know it, e.g. Project Gutenberg)
		final boolean withLang = supportsLanguage(host);
		final String[] lang = { withLang ? savedLanguage(a) : "" };
		if (withLang) {
			LinearLayout lh = box(a, false);
			lh.setGravity(Gravity.BOTTOM);
			lh.setPadding(0, ui.dp(20), 0, 0);
			lh.addView(text(a, a.getString(R.string.opds_lang_title), 13, ui.muted, true),
					new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
			final TextView langNote = text(a, "", 12, ui.muted, false);
			lh.addView(langNote);
			body.addView(lh);
			// Rovka Reader: the chips wrap to new rows; in a scrolling row the ones past the
			// edge were cut off and did not look scrollable
			final ChipFlow chips = new ChipFlow(a, ui.dp(8), ui.dp(8));
			chips.setPadding(0, ui.dp(8), 0, 0);
			body.addView(chips, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
			final Runnable[] rebuild = new Runnable[1];
			rebuild[0] = () -> {
				chips.removeAllViews();
				ArrayList<String> quick = new ArrayList<>(java.util.Arrays.asList(QUICK_LANGS));
				if (!quick.contains(lang[0]))
					quick.add(1, lang[0]);
				for (final String code : quick) {
					boolean on = code.equals(lang[0]);
					TextView c = langChip(a, ui, (on ? "\u2713  " : "") + languageName(a, code), on, false);
					c.setOnClickListener(v -> { lang[0] = code; rebuild[0].run(); });
					chips.addView(c, flowLp(ui));
				}
				TextView more = langChip(a, ui, "+  " + a.getString(R.string.opds_lang_more), false, true);
				more.setOnClickListener(v -> {
					ArrayList<ActionSheet.Item> items = new ArrayList<>();
					for (final String code : ALL_LANGS) {
						String name = languageName(a, code);
						String own = code.length() > 0 ? nativeName(code) : "";
						String label = own.length() > 0 && !own.equalsIgnoreCase(name) ? name + "  \u00b7  " + own : name;
						items.add(ActionSheet.Item.choice(label, code.equals(lang[0]), () -> { lang[0] = code; rebuild[0].run(); }));
					}
					ActionSheet.showItems(a, a.getString(R.string.opds_lang_title), null, items);
				});
				chips.addView(more, flowLp(ui));
				langNote.setText(lang[0].length() == 0 ? a.getString(R.string.opds_lang_any_note)
						: a.getString(R.string.opds_lang_only, inSentence(a, languageName(a, lang[0]))));
			};
			rebuild[0].run();
		}

		TextView hint = text(a, a.getString(withLang ? R.string.opds_search_hint_lang
				: tagIndexUrl != null ? R.string.opds_search_hint_tags : R.string.opds_search_hint), 13, ui.muted, false);
		hint.setPadding(0, ui.dp(20), 0, 0);
		hint.setLineSpacing(0, 1.3f);
		body.addView(hint);
		root.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

		LinearLayout buttons = box(a, false);
		buttons.setPadding(ui.dp(20), ui.dp(16), ui.dp(20), ui.dp(24));
		TextView cancel = pillButton(a, ui, a.getString(R.string.dlg_button_cancel), false);
		TextView search = pillButton(a, ui, a.getString(R.string.opds_search_go), true);
		LinearLayout.LayoutParams b1 = new LinearLayout.LayoutParams(0, ui.dp(52), 1f);
		b1.setMarginEnd(ui.dp(5));
		LinearLayout.LayoutParams b2 = new LinearLayout.LayoutParams(0, ui.dp(52), 1f);
		b2.setMarginStart(ui.dp(5));
		buttons.addView(cancel, b1);
		buttons.addView(search, b2);
		root.addView(buttons);

		cancel.setOnClickListener(v -> dlg.dismiss());
		final Runnable go = () -> {
			String q = clean(edit.getText().toString());
			if (q.length() == 0 && selected[0] == null && lang[0].length() == 0)
				return;
			if (withLang)
				saveLanguage(a, lang[0]);
			dlg.dismiss();
			showResults(a, host, q, selected[0], lang[0]);
		};
		search.setOnClickListener(v -> go.run());
		edit.setOnEditorActionListener((v, actionId, event) -> {
			if (actionId == EditorInfo.IME_ACTION_SEARCH) {
				go.run();
				return true;
			}
			return false;
		});

		dlg.setView(root);
		dlg.show();
	}

	// ===================== tag picker =====================

	public interface TagCallback { void onTag(Tag tag); }

	private static boolean isLetterGroup(OPDSUtil.EntryInfo e) {
		String t = clean(e.title);
		return t.length() > 0 && t.length() <= 2 && e.link != null;
	}

	/** Loads all tags of a catalog (letter groups are opened). Network: off the GUI thread. */
	private static ArrayList<Tag> loadTags(String indexUrl, String user, String pass, boolean[] cancelled) {
		ArrayList<Tag> tags = new ArrayList<>();
		ArrayList<String> queue = new ArrayList<>();
		queue.add(indexUrl);
		int requests = 0;
		while (!queue.isEmpty() && requests < MAX_TAG_REQUESTS && !cancelled[0]) {
			String url = queue.remove(0);
			while (url != null && requests < MAX_TAG_REQUESTS && !cancelled[0]) {
				requests++;
				OPDSUtil.FeedPage page;
				try {
					page = OPDSUtil.fetchFeedPage(url, user, pass);
				} catch (Exception e) {
					L.e("tag list: " + url, e);
					page = null;
				}
				if (page == null)
					break;
				for (OPDSUtil.EntryInfo e : page.entries) {
					if (e.link == null || e.link.href == null || e.getBestAcquisitionLink() != null)
						continue;
					if (isLetterGroup(e))
						queue.add(e.link.href);
					else
						tags.add(new Tag(clean(e.title), e.link.href));
				}
				url = page.nextUrl;
			}
		}
		return tags;
	}

	// ===================== Project Gutenberg topics =====================

	public interface TopicCallback { void onTopic(GutenbergTopics.Topic topic, String name, String groupName); }

	/**
	 * Rovka Reader: Project Gutenberg's main categories, groups that open one at a time;
	 * the filter shows the matching topics of every group.
	 */
	public static void showGutenbergTopics(final CoolReader a, final TopicCallback cb) {
		final RovkaUi ui = RovkaUi.of(a);
		final PlainDialog dlg = plainDialog(a);
		final boolean hu = GutenbergTopics.hungarian(a);
		final int[] open = { 0 };

		LinearLayout root = box(a, true);
		root.setBackgroundColor(ui.bg);
		root.addView(header(a, ui, R.drawable.rovka_ic_back, R.string.details_back,
				a.getString(R.string.opds_gutenberg_topics_title), "Project Gutenberg", v -> dlg.dismiss()));

		final EditText filter = new EditText(a);
		filter.setSingleLine(true);
		filter.setInputType(InputType.TYPE_CLASS_TEXT);
		filter.setHint(R.string.opds_gutenberg_topics_filter);
		filter.setHintTextColor(ui.muted);
		filter.setTextColor(ui.ink);
		filter.setTextSize(15);
		filter.setPadding(ui.dp(18), 0, ui.dp(18), 0);
		filter.setBackground(ui.rounded(ui.surface, 24));
		LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(48));
		flp.setMargins(ui.dp(20), ui.dp(8), ui.dp(20), ui.dp(4));
		root.addView(filter, flp);

		TextView note = text(a, a.getString(R.string.opds_gutenberg_topics_note), 13, ui.muted, false);
		note.setPadding(ui.dp(24), ui.dp(4), ui.dp(24), ui.dp(10));
		note.setLineSpacing(0, 1.2f);
		root.addView(note);

		ScrollView scroll = new ScrollView(a);
		final LinearLayout list = box(a, true);
		list.setPadding(ui.dp(16), 0, ui.dp(16), ui.dp(24));
		scroll.addView(list);
		root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

		final Runnable[] render = new Runnable[1];
		render[0] = () -> {
			list.removeAllViews();
			String[] words = Utils.searchWords(filter.getText().toString());
			boolean any = false;
			for (int gi = 0; gi < GutenbergTopics.GROUPS.length; gi++) {
				final GutenbergTopics.Group g = GutenbergTopics.GROUPS[gi];
				final String groupName = g.name(hu);
				ArrayList<GutenbergTopics.Topic> rows = new ArrayList<>();
				for (GutenbergTopics.Topic t : g.topics) {
					if (words.length > 0) {
						// both names count, so "novels" finds "Regények" too
						String f = Utils.foldForSearch(t.hu + " " + t.en);
						boolean ok = true;
						for (String w : words)
							if (!f.contains(w)) { ok = false; break; }
						if (!ok)
							continue;
					}
					rows.add(t);
				}
				if (words.length > 0 && rows.isEmpty())
					continue;
				any = true;
				final boolean expanded = words.length > 0 || open[0] == gi;

				LinearLayout card = box(a, true);
				card.setBackground(ui.rounded(ui.surface, 18));
				LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
				clp.setMargins(0, 0, 0, ui.dp(10));

				LinearLayout head = box(a, false);
				head.setGravity(Gravity.CENTER_VERTICAL);
				head.setMinimumHeight(ui.dp(56));
				head.setPadding(ui.dp(16), ui.dp(8), ui.dp(12), ui.dp(8));
				head.setBackground(ui.clickable(android.graphics.Color.TRANSPARENT, 18));
				head.addView(text(a, groupName, 16, ui.ink, true),
						new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
				head.addView(text(a, a.getResources().getQuantityString(R.plurals.opds_gutenberg_topic_count, rows.size(), rows.size()), 13, ui.muted, false));
				ImageView arrow = new ImageView(a);
				arrow.setImageResource(R.drawable.rovka_ic_forward);
				arrow.setColorFilter(ui.muted);
				arrow.setRotation(expanded ? -90 : 90);
				LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(ui.dp(18), ui.dp(18));
				alp.setMarginStart(ui.dp(10));
				head.addView(arrow, alp);
				head.setContentDescription(groupName);
				final int index = gi;
				head.setOnClickListener(v -> {
					if (filter.getText().length() > 0)
						return;
					open[0] = open[0] == index ? -1 : index;
					render[0].run();
				});
				card.addView(head);

				if (expanded) {
					for (final GutenbergTopics.Topic t : rows) {
						View line = new View(a);
						line.setBackgroundColor(ui.line);
						card.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));
						LinearLayout row = box(a, false);
						row.setGravity(Gravity.CENTER_VERTICAL);
						row.setMinimumHeight(ui.dp(48));
						row.setPadding(ui.dp(16), ui.dp(6), ui.dp(12), ui.dp(6));
						row.setBackground(ui.clickable(android.graphics.Color.TRANSPARENT, 0));
						final String name = t.name(hu);
						row.addView(text(a, name, 15, ui.ink, false),
								new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
						ImageView chev = new ImageView(a);
						chev.setImageResource(R.drawable.rovka_ic_forward);
						chev.setColorFilter(ui.muted);
						row.addView(chev, new LinearLayout.LayoutParams(ui.dp(16), ui.dp(16)));
						row.setOnClickListener(v -> {
							dlg.dismiss();
							cb.onTopic(t, name, groupName);
						});
						card.addView(row);
					}
				}
				list.addView(card, clp);
			}
			if (!any) {
				TextView none = text(a, a.getString(R.string.opds_gutenberg_topics_none), 15, ui.muted, false);
				none.setPadding(ui.dp(8), ui.dp(16), ui.dp(8), 0);
				list.addView(none);
			}
		};
		filter.addTextChangedListener(new TextWatcher() {
			public void beforeTextChanged(CharSequence s, int st, int c, int af) { }
			public void onTextChanged(CharSequence s, int st, int b, int c) { }
			public void afterTextChanged(Editable s) { render[0].run(); }
		});
		render[0].run();

		dlg.setView(root);
		dlg.show();
	}

	public static void showTagPicker(final CoolReader a, final Host host, final String indexUrl, final Tag current, final TagCallback cb) {
		final RovkaUi ui = RovkaUi.of(a);
		final PlainDialog dlg = plainDialog(a);
		final boolean[] cancelled = { false };
		final ArrayList<Tag> all = new ArrayList<>();

		LinearLayout root = box(a, true);
		root.setBackgroundColor(ui.bg);
		root.addView(header(a, ui, R.drawable.rovka_ic_back, R.string.details_back,
				a.getString(R.string.opds_search_tag_title), null, v -> dlg.dismiss()));

		final EditText filter = new EditText(a);
		filter.setSingleLine(true);
		filter.setInputType(InputType.TYPE_CLASS_TEXT);
		filter.setHint(R.string.opds_search_tag_filter);
		filter.setHintTextColor(ui.muted);
		filter.setTextColor(ui.ink);
		filter.setTextSize(15);
		filter.setPadding(ui.dp(18), 0, ui.dp(18), 0);
		filter.setBackground(ui.rounded(ui.surface, 24));
		LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(48));
		flp.setMargins(ui.dp(20), ui.dp(8), ui.dp(20), ui.dp(8));
		root.addView(filter, flp);

		final TextView status = text(a, a.getString(R.string.opds_search_tags_loading), 13, ui.muted, false);
		status.setPadding(ui.dp(20), 0, ui.dp(20), ui.dp(6));
		root.addView(status);

		ScrollView scroll = new ScrollView(a);
		final LinearLayout list = box(a, true);
		list.setPadding(ui.dp(12), 0, ui.dp(12), ui.dp(24));
		scroll.addView(list);
		root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

		final int maxShown = 300;
		final Runnable render = () -> {
			list.removeAllViews();
			String[] words = Utils.searchWords(filter.getText().toString());
			int matches = 0;
			for (final Tag t : all) {
				if (words.length > 0) {
					String f = Utils.foldForSearch(t.name);
					boolean ok = true;
					for (String w : words)
						if (!f.contains(w)) { ok = false; break; }
					if (!ok)
						continue;
				}
				matches++;
				if (matches > maxShown)
					continue;
				boolean sel = current != null && current.url.equals(t.url);
				TextView row = text(a, t.name, 16, ui.ink, sel);
				row.setGravity(Gravity.CENTER_VERTICAL);
				row.setMinHeight(ui.dp(52));
				row.setPadding(ui.dp(12), 0, ui.dp(12), 0);
				row.setBackground(ui.clickable(sel ? ui.accentSoft : android.graphics.Color.TRANSPARENT, 14));
				row.setOnClickListener(v -> {
					dlg.dismiss();
					cb.onTag(t);
				});
				list.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
			}
			if (all.isEmpty())
				return;
			status.setText(words.length > 0
					? a.getString(R.string.opds_search_tags_matching, matches, all.size())
					: a.getString(R.string.opds_search_tags_total, all.size()));
		};
		filter.addTextChangedListener(new TextWatcher() {
			public void beforeTextChanged(CharSequence s, int st, int c, int af) { }
			public void onTextChanged(CharSequence s, int st, int b, int c) { }
			public void afterTextChanged(Editable s) { render.run(); }
		});

		final FileInfo catalog = host.getCatalog();
		new Thread(() -> {
			final ArrayList<Tag> tags = loadTags(indexUrl, catalog.username, catalog.password, cancelled);
			java.util.Collections.sort(tags, (x, y) -> Utils.foldForSearch(x.name).compareTo(Utils.foldForSearch(y.name)));
			BackgroundThread.instance().postGUI(() -> {
				if (cancelled[0])
					return;
				all.addAll(tags);
				if (all.isEmpty())
					status.setText(R.string.opds_search_tags_none);
				render.run();
			});
		}, "rovka-tags").start();

		dlg.onClosed = () -> cancelled[0] = true;
		dlg.setView(root);
		dlg.show();
	}

	// ===================== results =====================

	static FileInfo toFileInfo(FileInfo catalog, OPDSUtil.EntryInfo entry) {
		OPDSUtil.LinkInfo acq = entry.getBestAcquisitionLink();
		OPDSUtil.LinkInfo link = acq != null ? acq : entry.getUnsupportedAcquisitionLink();
		if (link == null) {
			// Rovka Reader: Project Gutenberg's search lists only links to the books' own pages
			// (/ebooks/1234.opds); the downloads are looked up when the book is opened
			if (entry.link != null && entry.link.href != null && BOOK_PAGE.matcher(entry.link.href).matches())
				link = entry.link;
			else
				return null;
		}
		if (entry.icon == null || entry.icon.length() == 0 || entry.icon.contains("data:")) {
			// Rovka Reader: Gutenberg's search entries carry only a generic inline icon, no cover;
			// its covers have a fixed address
			java.util.regex.Matcher m = GUTENBERG_BOOK.matcher(link.href);
			if (m.matches())
				entry.icon = "https://www.gutenberg.org/cache/epub/" + m.group(1) + "/pg" + m.group(1) + ".cover.medium.jpg";
		}
		FileInfo f = new FileInfo();
		f.isDirectory = false;
		f.pathname = FileInfo.OPDS_DIR_PREFIX + link.href;
		f.filename = entry.title;
		f.title = entry.title;
		f.format = acq != null ? DocumentFormat.byMimeType(acq.type) : DocumentFormat.NONE;
		f.authors = entry.getAuthorsField();
		f.series = entry.getSeriesName();
		f.seriesNumber = entry.getSeriesNumber();
		f.isListed = true;
		f.isScanned = true;
		f.parent = catalog;
		f.tag = entry;
		f.username = catalog.username;
		f.password = catalog.password;
		return f;
	}

	/** A link to a book's own page (Project Gutenberg: https://www.gutenberg.org/ebooks/1234.opds). */
	private static final java.util.regex.Pattern BOOK_PAGE = java.util.regex.Pattern.compile(".*/ebooks/\\d+(\\.opds)?/?(\\?.*)?$");

	/** A Project Gutenberg book page; group 1 is the book number. */
	private static final java.util.regex.Pattern GUTENBERG_BOOK = java.util.regex.Pattern.compile("https?://(?:[a-z]+\\.)?gutenberg\\.org/ebooks/(\\d+)(?:\\.opds)?/?(?:\\?.*)?$");

	/**
	 * Rovka Reader: a Project Gutenberg feed entry that only links to the book's page
	 * (search results, the start page, a topic) as a book item, with its cover; null for others.
	 */
	public static FileInfo gutenbergBookPage(FileInfo parent, OPDSUtil.EntryInfo entry) {
		if (entry.link == null || entry.link.href == null || !GUTENBERG_BOOK.matcher(entry.link.href).matches())
			return null;
		FileInfo f = toFileInfo(parent, entry);
		if (f != null && (f.authors == null || f.authors.length() == 0) && entry.content != null)
			f.authors = Utils.cleanupHtmlTags(entry.content).trim(); // Gutenberg lists the author as the content
		return f;
	}

	public interface BookCallback { void onBook(FileInfo book); }

	/** Rovka Reader: loads a book page (Gutenberg) and gives the book with its downloads, or shows an error. */
	public static void resolveBookPage(final CoolReader a, final FileInfo item, final BookCallback cb) {
		final OPDSUtil.EntryInfo found = (OPDSUtil.EntryInfo) item.tag;
		final FileInfo catalog = item.parent != null ? item.parent : item;
		a.showToast(a.getString(R.string.opds_search_loading));
		new Thread(() -> {
			FileInfo book = null;
			try {
				OPDSUtil.FeedPage fp = OPDSUtil.fetchFeedPage(found.link.href, item.username, item.password);
				if (fp != null) {
					for (OPDSUtil.EntryInfo e : fp.entries) {
						if (e.getBestAcquisitionLink() == null && e.getUnsupportedAcquisitionLink() == null)
							continue;
						if ((e.icon == null || e.icon.length() == 0) && found.icon != null)
							e.icon = found.icon;
						book = toFileInfo(catalog, e);
						if (book != null) {
							if (book.authors == null || book.authors.length() == 0)
								book.authors = item.authors;
							break;
						}
					}
				}
			} catch (Exception e) {
				L.e("book page: " + found.link.href, e);
			}
			final FileInfo b = book;
			BackgroundThread.instance().postGUI(() -> {
				if (b != null)
					cb.onBook(b);
				else
					a.showToast(a.getString(R.string.opds_search_book_failed));
			});
		}).start();
	}

	/** Opens a found book; a book page (Gutenberg) is loaded by the book details, keeping its cover. */
	private static void openResult(final CoolReader a, final Host host, final FileInfo catalog, final FileInfo item, final PlainDialog dlg) {
		host.openBook(item, dlg::dismiss);
	}

	public static void showResults(final CoolReader a, final Host host, final String query, final Tag tag, final String lang) {
		final RovkaUi ui = RovkaUi.of(a);
		final PlainDialog dlg = plainDialog(a);
		final FileInfo catalog = host.getCatalog();
		final boolean[] cancelled = { false };
		final boolean[] done = { false };
		final boolean[] capped = { false };
		final ArrayList<FileInfo> results = new ArrayList<>();
		final int[] page = { 0 };
		final CoverpageManager cm = Services.getCoverpageManager();

		LinearLayout root = box(a, true);
		root.setBackgroundColor(ui.bg);
		LinearLayout head = header(a, ui, R.drawable.rovka_ic_back, R.string.details_back,
				a.getString(R.string.opds_search_results_title), null, v -> dlg.dismiss());
		ImageButton edit = iconButton(a, ui, R.drawable.rovka_ic_search, R.string.opds_search_edit);
		edit.setOnClickListener(v -> {
			dlg.dismiss();
			showSearchDialog(a, host, query, tag);
		});
		head.addView(edit);
		root.addView(head);

		// what was searched
		HorizontalScrollView chipsScroll = new HorizontalScrollView(a);
		chipsScroll.setHorizontalScrollBarEnabled(false);
		LinearLayout chips = box(a, false);
		chips.setPadding(ui.dp(20), ui.dp(4), ui.dp(20), 0);
		if (query.length() > 0) {
			TextView qc = text(a, "\u201e" + query + "\u201d", 14, ui.ink, true);
			qc.setGravity(Gravity.CENTER_VERTICAL);
			qc.setPadding(ui.dp(12), 0, ui.dp(12), 0);
			qc.setBackground(ui.rounded(ui.surface, 16));
			LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(32));
			lp.setMarginEnd(ui.dp(8));
			chips.addView(qc, lp);
		}
		if (lang != null && lang.length() > 0) {
			TextView lc = text(a, languageName(a, lang), 14, ui.accent, true);
			lc.setGravity(Gravity.CENTER_VERTICAL);
			lc.setPadding(ui.dp(12), 0, ui.dp(12), 0);
			lc.setBackground(ui.rounded(ui.accentSoft, 16));
			LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(32));
			llp.setMarginEnd(ui.dp(8));
			chips.addView(lc, llp);
		}
		if (tag != null) {
			TextView tc = text(a, tag.name, 14, ui.accent, true);
			tc.setGravity(Gravity.CENTER_VERTICAL);
			tc.setPadding(ui.dp(12), 0, ui.dp(12), 0);
			tc.setBackground(ui.rounded(ui.accentSoft, 16));
			chips.addView(tc, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(32)));
		}
		chipsScroll.addView(chips);
		root.addView(chipsScroll);

		LinearLayout countRow = box(a, false);
		countRow.setGravity(Gravity.BOTTOM);
		countRow.setPadding(ui.dp(20), ui.dp(10), ui.dp(20), ui.dp(10));
		final TextView countLabel = text(a, a.getString(R.string.opds_search_loading), 20, ui.ink, true);
		final TextView rangeLabel = text(a, "", 14, ui.muted, false);
		countRow.addView(countLabel, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		countRow.addView(rangeLabel);
		root.addView(countRow);

		final ScrollView scroll = new ScrollView(a);
		final LinearLayout list = box(a, true);
		list.setPadding(ui.dp(16), 0, ui.dp(16), ui.dp(16));
		scroll.addView(list);
		root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

		// pager
		LinearLayout pager = box(a, false);
		pager.setGravity(Gravity.CENTER_VERTICAL);
		pager.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(20));
		pager.setBackgroundColor(ui.surface);
		final TextView prev = pillButton(a, ui, a.getString(R.string.opds_search_prev, PAGE_SIZE), false);
		final TextView pageLabel = text(a, "", 14, ui.muted, true);
		pageLabel.setGravity(Gravity.CENTER);
		final TextView next = pillButton(a, ui, a.getString(R.string.opds_search_next, PAGE_SIZE), true);
		pager.addView(prev, new LinearLayout.LayoutParams(0, ui.dp(48), 1f));
		pager.addView(pageLabel, new LinearLayout.LayoutParams(ui.dp(64), ViewGroup.LayoutParams.WRAP_CONTENT));
		pager.addView(next, new LinearLayout.LayoutParams(0, ui.dp(48), 1f));
		root.addView(pager);

		final int cw = ui.dp(40), ch = ui.dp(60);
		final CoverpageManager.CoverpageReadyListener coverListener = files -> CoverpageManager.invalidateChildImages(list, files);
		cm.addCoverpageReadyListener(coverListener);

		final Runnable render = new Runnable() {
			@Override
			public void run() {
				int total = results.size();
				int pages = Math.max(1, (total + PAGE_SIZE - 1) / PAGE_SIZE);
				if (page[0] > pages - 1 && done[0])
					page[0] = pages - 1;
				int from = page[0] * PAGE_SIZE;
				int to = Math.min(total, from + PAGE_SIZE);

				// count
				if (!done[0])
					countLabel.setText(total == 0 ? a.getString(R.string.opds_search_loading)
							: a.getString(R.string.opds_search_count_loading, total));
				else if (total == 0)
					countLabel.setText(R.string.opds_search_not_found);
				else
					countLabel.setText(capped[0] ? a.getString(R.string.opds_search_count_capped, total)
							: a.getString(R.string.opds_search_count, total));
				rangeLabel.setText(to > from ? a.getString(R.string.opds_search_range, from + 1, to) : "");

				// rows
				list.removeAllViews();
				ArrayList<FileInfo> visible = new ArrayList<>();
				for (int i = from; i < to; i++) {
					final FileInfo item = results.get(i);
					visible.add(item);
					OPDSUtil.EntryInfo entry = (OPDSUtil.EntryInfo) item.tag;
					LinearLayout row = box(a, false);
					row.setGravity(Gravity.CENTER_VERTICAL);
					row.setPadding(ui.dp(8), ui.dp(8), ui.dp(12), ui.dp(8));
					row.setBackground(ui.clickable(ui.surface, 14));
					ImageView cover = new ImageView(a);
					cover.setScaleType(ImageView.ScaleType.FIT_CENTER);
					cover.setTag(new CoverpageManager.ImageItem(item, cw, ch));
					cover.setImageDrawable(cm.getCoverpageDrawableFor(a.getDB(), item, cw, ch));
					row.addView(cover, new LinearLayout.LayoutParams(cw * 106 / 100, ch * 106 / 100));
					LinearLayout col = box(a, true);
					col.setPadding(ui.dp(14), 0, ui.dp(8), 0);
					TextView t = text(a, clean(item.title), 15, ui.ink, true);
					t.setMaxLines(2);
					t.setEllipsize(TextUtils.TruncateAt.END);
					col.addView(t);
					if (item.authors != null)
						col.addView(text(a, Utils.formatAuthors(item.authors), 13, ui.muted, false));
					String stars = entry.getRatingStars();
					String series = Utils.formatSeries(item.series, item.seriesNumber);
					String third = stars != null ? (series != null ? stars + "  \u00b7  " + series : stars) : series;
					if (third != null)
						col.addView(text(a, third, 12, ui.accent, false));
					row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
					row.addView(text(a, (i + 1) + ".", 12, ui.muted, false));
					row.setOnClickListener(v -> openResult(a, host, catalog, item, dlg));
					LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
					rlp.bottomMargin = ui.dp(8);
					list.addView(row, rlp);
				}
				if (to <= from && !done[0]) {
					TextView loading = text(a, a.getString(R.string.opds_search_loading), 14, ui.muted, false);
					loading.setPadding(ui.dp(8), ui.dp(24), ui.dp(8), ui.dp(24));
					list.addView(loading);
				}
				cm.setVisibleItems(visible); // covers only for this page

				// pager
				boolean hasPrev = page[0] > 0;
				boolean hasNext = to < total || (!done[0] && total >= to && to == from + PAGE_SIZE);
				int remaining = total - to;
				prev.setEnabled(hasPrev);
				prev.setAlpha(hasPrev ? 1f : 0.4f);
				next.setEnabled(hasNext);
				next.setAlpha(hasNext ? 1f : 0.4f);
				if (!hasNext)
					next.setText(R.string.opds_search_no_more);
				else if (done[0] && remaining < PAGE_SIZE)
					next.setText(a.getString(R.string.opds_search_last, remaining));
				else
					next.setText(a.getString(R.string.opds_search_next, PAGE_SIZE));
				pageLabel.setText(done[0] ? (page[0] + 1) + " / " + pages : String.valueOf(page[0] + 1));
			}
		};
		prev.setOnClickListener(v -> {
			if (page[0] > 0) { page[0]--; render.run(); scroll.scrollTo(0, 0); }
		});
		next.setOnClickListener(v -> {
			page[0]++; render.run(); scroll.scrollTo(0, 0);
		});

		// ----- loading in the background -----
		new Thread(() -> {
			String user = catalog.username, pass = catalog.password;
			int count = 0;
			final String[] words = Utils.searchWords(query);
			ArrayList<String> startUrls = new ArrayList<>();
			OPDSUtil.SearchState state = null;
			if (tag != null) {
				startUrls.add(tag.url);
			} else {
				String template = host.resolveSearchTemplate();
				// Rovka Reader: the language as Project Gutenberg's "l.<code>" search term
				String langTerm = lang != null && lang.length() > 0 ? "l." + lang : "";
				if (template != null) {
					if (query.length() == 0) {
						if (langTerm.length() > 0)
							startUrls.add(OPDSUtil.buildSearchUrl(template, langTerm));
					} else {
						state = new OPDSUtil.SearchState(query, template);
						for (String v : state.variants)
							startUrls.add(OPDSUtil.buildSearchUrl(template, langTerm.length() > 0 ? v + " " + langTerm : v));
					}
				}
			}
			// Rovka Reader: entries the client-side filter dropped from the broad text variants - shown
			// when nothing else is found (the filter can be too strict, e.g. no author data in the feed)
			final ArrayList<FileInfo> rejected = new ArrayList<>();
			boolean anyFound = false;
			for (int vi = 0; vi < startUrls.size() && !cancelled[0]; vi++) {
				// with a tag the query filters on the client; broad text variants are filtered too
				final boolean filter = (tag != null && words.length > 0) || (state != null && isBroad(state, vi));
				String url = startUrls.get(vi);
				boolean any = false;
				// Rovka Reader: some servers (e.g. MEK) answer an empty result with a "next" link to the
				// same page - without this guard the search never ended ("Keresés..." forever)
				java.util.HashSet<String> visited = new java.util.HashSet<>();
				while (url != null && !cancelled[0] && count < MAX_RESULTS && visited.add(url) && visited.size() <= MAX_PAGES) {
					OPDSUtil.FeedPage fp;
					try {
						fp = OPDSUtil.fetchFeedPage(url, user, pass);
					} catch (Exception e) {
						L.e("search: " + url, e);
						fp = null;
					}
					if (fp == null) {
						L.d("search: variant " + vi + " failed: " + url);
						break;
					}
					final ArrayList<FileInfo> batch = new ArrayList<>();
					for (OPDSUtil.EntryInfo e : fp.entries) {
						if (filter && !matchesAll(e, words)) {
							if (tag == null && rejected.size() < MAX_RESULTS) {
								FileInfo r = toFileInfo(catalog, e);
								if (r != null)
									rejected.add(r);
							}
							continue;
						}
						FileInfo f = toFileInfo(catalog, e);
						if (f != null)
							batch.add(f);
					}
					if (!batch.isEmpty()) {
						any = true;
						BackgroundThread.instance().postGUI(() -> {
							if (cancelled[0])
								return;
							for (FileInfo f : batch)
								if (results.size() < MAX_RESULTS)
									results.add(f);
							// refresh only when the shown page changes or the count does
							render.run();
						});
					}
					L.d("search: variant " + vi + " " + url + " entries=" + fp.entries.size() + " kept=" + batch.size()
							+ " filter=" + filter + " words=" + TextUtils.join(",", words));
					if (filter && batch.isEmpty() && !fp.entries.isEmpty()) {
						String t = searchText(fp.entries.get(0));
						L.d("search: first entry text: " + (t.length() > 300 ? t.substring(0, 300) : t));
					}
					count += batch.size();
					url = fp.entries.isEmpty() ? null : fp.nextUrl;	// an empty page: no more results
					if (count >= MAX_RESULTS && url != null)
						capped[0] = true;
				}
				if (any)
					anyFound = true;
				if (any || tag != null)
					break; // a variant gave results (or the tag feed is the only source)
			}
			if (!anyFound && !rejected.isEmpty() && !cancelled[0]) {
				BackgroundThread.instance().postGUI(() -> {
					if (cancelled[0])
						return;
					for (FileInfo f : rejected)
						if (results.size() < MAX_RESULTS)
							results.add(f);
					render.run();
				});
			}
			BackgroundThread.instance().postGUI(() -> {
				done[0] = true;
				if (!cancelled[0])
					render.run();
			});
		}, "rovka-search").start();

		dlg.onClosed = () -> {
			cancelled[0] = true;
			cm.removeCoverpageReadyListener(coverListener);
			cm.clearVisibleItems();
		};
		dlg.setView(root);
		render.run();
		dlg.show();
	}

	// ===================== language (Rovka Reader) =====================

	private static final String[] QUICK_LANGS = { "", "hu", "en", "de", "fr", "ro" };
	private static final String[] ALL_LANGS = { "", "hu", "en", "de", "fr", "ro", "it", "es", "nl", "fi", "pt", "la",
			"sv", "da", "no", "pl", "cs", "el", "eo", "ru", "ca", "zh", "ja", "tl" };

	/** Catalogs whose search knows the "l.<language>" term: Project Gutenberg. */
	static boolean supportsLanguage(Host host) {
		FileInfo c = host.getCatalog();
		String url = c != null ? c.getOPDSUrl() : null;
		return url != null && url.toLowerCase().contains("gutenberg.org");
	}

	private static String savedLanguage(Context c) {
		return c.getSharedPreferences("rovka_opds", Context.MODE_PRIVATE).getString("search_lang", "");
	}

	private static void saveLanguage(Context c, String code) {
		c.getSharedPreferences("rovka_opds", Context.MODE_PRIVATE).edit().putString("search_lang", code != null ? code : "").apply();
	}

	/** The language's name in the app's language ("" = any language). */
	static String languageName(Context c, String code) {
		if (code == null || code.length() == 0)
			return c.getString(R.string.opds_lang_any);
		java.util.Locale ui = c.getResources().getConfiguration().getLocales().get(0);
		String n = new java.util.Locale(code).getDisplayLanguage(ui);
		if (n == null || n.length() == 0)
			return code;
		return n.substring(0, 1).toUpperCase(ui) + n.substring(1);
	}

	/** Hungarian writes language names in lower case inside a sentence, English does not. */
	private static String inSentence(Context c, String name) {
		java.util.Locale ui = c.getResources().getConfiguration().getLocales().get(0);
		return "en".equals(ui.getLanguage()) ? name : name.toLowerCase(ui);
	}

	/** The language's own name ("Deutsch", "français"). */
	private static String nativeName(String code) {
		java.util.Locale l = new java.util.Locale(code);
		String n = l.getDisplayLanguage(l);
		return n != null ? n : "";
	}

	private static TextView langChip(Context c, RovkaUi ui, String label, boolean on, boolean dashed) {
		TextView t = text(c, label, 14, on ? ui.onAccent : ui.ink, on);
		t.setGravity(Gravity.CENTER);
		t.setPadding(ui.dp(16), 0, ui.dp(16), 0);
		t.setClickable(true);
		t.setFocusable(true);
		t.setBackground(on ? ui.clickable(ui.accent, 20) : ui.outlined(20));
		if (dashed)
			t.setTextColor(ui.muted);
		return t;
	}

	private static ViewGroup.LayoutParams flowLp(RovkaUi ui) {
		return new ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(40));
	}

	/** Lays its children out left to right and wraps them to a new row when the row is full. */
	private static class ChipFlow extends ViewGroup {
		private final int hGap, vGap;

		ChipFlow(Context c, int hGap, int vGap) {
			super(c);
			this.hGap = hGap;
			this.vGap = vGap;
		}

		@Override
		protected void onMeasure(int widthSpec, int heightSpec) {
			int maxW = MeasureSpec.getSize(widthSpec) - getPaddingLeft() - getPaddingRight();
			int x = 0, y = 0, rowH = 0;
			for (int i = 0; i < getChildCount(); i++) {
				View ch = getChildAt(i);
				if (ch.getVisibility() == GONE)
					continue;
				ViewGroup.LayoutParams lp = ch.getLayoutParams();
				int cw = lp.width >= 0 ? MeasureSpec.makeMeasureSpec(lp.width, MeasureSpec.EXACTLY)
						: MeasureSpec.makeMeasureSpec(maxW, MeasureSpec.AT_MOST);
				int chh = lp.height >= 0 ? MeasureSpec.makeMeasureSpec(lp.height, MeasureSpec.EXACTLY)
						: MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
				ch.measure(cw, chh);
				int w = ch.getMeasuredWidth();
				if (x > 0 && x + w > maxW) {
					x = 0;
					y += rowH + vGap;
					rowH = 0;
				}
				x += w + hGap;
				rowH = Math.max(rowH, ch.getMeasuredHeight());
			}
			int h = y + rowH + getPaddingTop() + getPaddingBottom();
			setMeasuredDimension(MeasureSpec.getSize(widthSpec), resolveSize(h, heightSpec));
		}

		@Override
		protected void onLayout(boolean changed, int l, int t, int r, int b) {
			int maxW = r - l - getPaddingLeft() - getPaddingRight();
			boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
			int x = 0, y = getPaddingTop(), rowH = 0;
			for (int i = 0; i < getChildCount(); i++) {
				View ch = getChildAt(i);
				if (ch.getVisibility() == GONE)
					continue;
				int w = ch.getMeasuredWidth(), h = ch.getMeasuredHeight();
				if (x > 0 && x + w > maxW) {
					x = 0;
					y += rowH + vGap;
					rowH = 0;
				}
				int left = rtl ? r - l - getPaddingRight() - x - w : getPaddingLeft() + x;
				ch.layout(left, y, left + w, y + h);
				x += w + hGap;
				rowH = Math.max(rowH, h);
			}
		}
	}

	private static boolean isBroad(OPDSUtil.SearchState state, int index) {
		state.index = index;
		return state.needsFilter();
	}

	/** The folded text of an entry the search words are looked for in. */
	private static String searchText(OPDSUtil.EntryInfo e) {
		return Utils.foldForSearch(clean(e.title) + " " + clean(e.getAuthors()) + " "
				+ clean(e.getSeriesName()) + " " + TextUtils.join(" ", e.getTags()) + " "
				+ Utils.htmlText(clean(e.content)) + " " + Utils.htmlText(clean(e.summary)));
	}

	private static boolean matchesAll(OPDSUtil.EntryInfo e, String[] words) {
		// Rovka Reader: the summary too - some catalogs (e.g. MEK) put the authors only there
		String text = searchText(e);
		for (String w : words)
			if (w.length() >= 2 && !text.contains(w))
				return false;
		return true;
	}
}
