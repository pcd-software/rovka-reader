/*
 * CoolReader for Android
 * Copyright (C) 2011,2012 Vadim Lopatin <coolreader.org@gmail.com>
 * Copyright (C) 2018 Yuri Plotnikov <plotnikovya@gmail.com>
 * Copyright (C) 2018,2021 Aleksey Chernov <valexlin@gmail.com>
 * Copyright (C) 2026 pcd (Rovka Reader)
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

import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.text.util.Linkify;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.coolreader.CoolReader;
import org.coolreader.R;

import java.util.ArrayList;

import static org.coolreader.crengine.SupportDialog.box;
import static org.coolreader.crengine.SupportDialog.header;
import static org.coolreader.crengine.SupportDialog.iconCircle;
import static org.coolreader.crengine.SupportDialog.pillButton;
import static org.coolreader.crengine.SupportDialog.text;

/**
 * Rovka Reader: About screen in the new look - app info, voluntary support card,
 * source code, license, credits (and the data folders in developer mode).
 */
public class AboutDialog extends BaseDialog {
	final CoolReader mCoolReader;
	private final RovkaUi ui;
	private int mVersionTapCount = 0;

	public AboutDialog(CoolReader activity) {
		super(activity, null, false, true, activity.isNightMode(), false);
		mCoolReader = activity;
		ui = RovkaUi.of(activity);
		setView(build());
	}

	private View build() {
		final CoolReader a = mCoolReader;
		LinearLayout root = box(a, true);
		root.setBackgroundColor(ui.bg);
		root.addView(header(a, ui, R.drawable.rovka_ic_back, R.string.details_back,
				a.getString(R.string.about_title), v -> dismiss()));

		ScrollView scroll = new ScrollView(a);
		LinearLayout body = box(a, true);
		body.setPadding(ui.dp(20), 0, ui.dp(20), ui.dp(24));
		scroll.addView(body);
		root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

		// --- app block
		LinearLayout app = box(a, true);
		app.setGravity(Gravity.CENTER_HORIZONTAL);
		app.setPadding(ui.dp(4), ui.dp(16), ui.dp(4), ui.dp(8));
		ImageView icon = new ImageView(a);
		try {
			Drawable d = a.getApplicationInfo().loadIcon(a.getPackageManager());
			icon.setImageDrawable(d);
		} catch (Exception ignored) { }
		app.addView(icon, new LinearLayout.LayoutParams(ui.dp(72), ui.dp(72)));
		TextView name = text(a, a.getString(R.string.app_name), 24, ui.ink, false);
		name.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD));
		name.setPadding(0, ui.dp(10), 0, 0);
		app.addView(name);
		TextView ver = text(a, a.getString(R.string.about_version, a.getVersion()), 14, ui.muted, false);
		ver.setPadding(ui.dp(12), ui.dp(4), ui.dp(12), ui.dp(4));
		// tapping the version 7 times toggles the hidden developer mode
		ver.setOnClickListener(v -> {
			mVersionTapCount++;
			if (mVersionTapCount >= 7) {
				mVersionTapCount = 0;
				boolean enable = !a.isDeveloperMode();
				a.setSetting(Settings.PROP_APP_DEVELOPER_MODE, enable ? "1" : "0", true);
				a.showToast(a.getString(enable ? R.string.developer_mode_on : R.string.developer_mode_off));
			}
		});
		app.addView(ver);
		TextView tagline = text(a, a.getString(R.string.about_tagline), 14, ui.muted, false);
		tagline.setGravity(Gravity.CENTER_HORIZONTAL);
		tagline.setLineSpacing(0, 1.2f);
		tagline.setPadding(0, ui.dp(6), 0, 0);
		app.addView(tagline);
		if (isSupporter()) {
			LinearLayout badge = SupportDialog.supporterBadge(a, ui);
			((LinearLayout.LayoutParams) badge.getLayoutParams()).topMargin = ui.dp(12);
			app.addView(badge);
		} else {
			// Rovka Reader: after a reinstall the badge comes back from the support kept on Google Play
			final LinearLayout appBlock = app;
			SupportBilling.restore(a, () -> {
				if (!isShowing())
					return;
				LinearLayout badge = SupportDialog.supporterBadge(a, ui);
				((LinearLayout.LayoutParams) badge.getLayoutParams()).topMargin = ui.dp(12);
				appBlock.addView(badge);
			});
		}
		body.addView(app);

		// --- support card
		LinearLayout card = box(a, true);
		card.setPadding(ui.dp(18), ui.dp(18), ui.dp(18), ui.dp(18));
		card.setBackground(ui.rounded(ui.accentSoft, 20));
		LinearLayout cardTitle = box(a, false);
		cardTitle.setGravity(Gravity.CENTER_VERTICAL);
		android.widget.FrameLayout heart = iconCircle(a, ui, R.drawable.rovka_ic_heart, 40, 20);
		((android.graphics.drawable.GradientDrawable) heart.getBackground()).setColor(ui.surface);
		cardTitle.addView(heart);
		TextView ct = text(a, a.getString(R.string.about_support_title), 16, ui.ink, true);
		ct.setPadding(ui.dp(12), 0, 0, 0);
		cardTitle.addView(ct);
		card.addView(cardTitle);
		TextView cb = text(a, a.getString(R.string.about_support_body), 14, ui.ink, false);
		cb.setLineSpacing(0, 1.2f);
		cb.setPadding(0, ui.dp(12), 0, ui.dp(12));
		card.addView(cb);
		TextView supportBtn = pillButton(a, ui, a.getString(R.string.support_title), true);
		supportBtn.setTextSize(15);
		supportBtn.setOnClickListener(v -> new SupportDialog(a).show());
		card.addView(supportBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(44)));
		LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
		clp.topMargin = ui.dp(16);
		body.addView(card, clp);

		// --- rows
		LinearLayout rows = box(a, true);
		rows.setBackground(ui.rounded(ui.surface, 18));
		rows.setClipToOutline(true);
		addRow(rows, R.drawable.rovka_ic_code, R.string.about_source, R.string.about_source_sub, v -> openSource());
		addRow(rows, R.drawable.rovka_ic_license, R.string.about_license, R.string.about_license_sub,
				v -> showTextPage(a.getString(R.string.about_license),
						Engine.getInstance(a).loadResourceUtf8(R.raw.license)));
		addRow(rows, R.drawable.rovka_ic_info, R.string.about_credits, R.string.about_credits_sub,
				v -> showTextPage(a.getString(R.string.about_credits), creditsText()));
		if (a.isDeveloperMode())
			addRow(rows, R.drawable.rovka_ic_folder, R.string.about_dirs, R.string.about_dirs_sub,
					v -> showTextPage(a.getString(R.string.about_dirs), dirsText()));
		LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
		rlp.topMargin = ui.dp(16);
		body.addView(rows, rlp);

		TextView footer = text(a, a.getString(R.string.rovka_about_copyright) + " · " + a.getString(R.string.rovka_about_based_on), 12, ui.muted, false);
		footer.setGravity(Gravity.CENTER_HORIZONTAL);
		footer.setPadding(ui.dp(8), ui.dp(20), ui.dp(8), 0);
		body.addView(footer);
		return root;
	}

	private boolean isSupporter() {
		try {
			return mCoolReader.settings().getBool(Settings.PROP_APP_SUPPORTER, false);
		} catch (Exception e) {
			return false;
		}
	}

	private void addRow(LinearLayout rows, int icon, int title, int sub, View.OnClickListener onClick) {
		final CoolReader a = mCoolReader;
		if (rows.getChildCount() > 0) {
			View line = new View(a);
			line.setBackgroundColor(ui.line);
			LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, ui.dp(1)));
			llp.leftMargin = ui.dp(48);
			rows.addView(line, llp);
		}
		LinearLayout row = box(a, false);
		row.setGravity(Gravity.CENTER_VERTICAL);
		row.setMinimumHeight(ui.dp(60));
		row.setPadding(ui.dp(14), ui.dp(8), ui.dp(14), ui.dp(8));
		row.setBackground(ui.clickable(Color.TRANSPARENT, 0));
		row.setClickable(true);
		row.setFocusable(true);
		row.setOnClickListener(onClick);
		ImageView iv = new ImageView(a);
		iv.setImageResource(icon);
		iv.setColorFilter(ui.accent);
		row.addView(iv, new LinearLayout.LayoutParams(ui.dp(20), ui.dp(20)));
		LinearLayout titles = box(a, true);
		titles.setPadding(ui.dp(14), 0, ui.dp(8), 0);
		titles.addView(text(a, a.getString(title), 15, ui.ink, true));
		titles.addView(text(a, a.getString(sub), 13, ui.muted, false));
		row.addView(titles, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		ImageView chevron = new ImageView(a);
		chevron.setImageResource(R.drawable.rovka_ic_forward);
		chevron.setColorFilter(ui.muted);
		row.addView(chevron, new LinearLayout.LayoutParams(ui.dp(18), ui.dp(18)));
		rows.addView(row);
	}

	private void openSource() {
		String url = mCoolReader.getString(R.string.rovka_source_url);
		if (url.startsWith("http")) {
			try {
				mCoolReader.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
				return;
			} catch (Exception e) {
				L.e("open source url", e);
			}
		}
		mCoolReader.showToast(url);
	}

	private String creditsText() {
		final CoolReader a = mCoolReader;
		int[] ids = {
				R.string.rovka_about_based_on,
				R.string.third_party_components_used,
				R.string.third_party_hyphenations1_used,
				R.string.third_party_hyphenations2_used,
				R.string.fontconfig_language_orthography_database,
				R.string.third_party_farm_fresh_icon_set,
				R.string.third_party_tango_mod_icon_set,
		};
		StringBuilder sb = new StringBuilder();
		for (int id : ids)
			sb.append(a.getString(id)).append("\n\n");
		sb.append(a.getString(R.string.rovka_about_original_source)).append("\nhttps://github.com/buggins/coolreader/\n\n");
		sb.append("CoffeeCatch: https://github.com/xroche/coffeecatch");
		return sb.toString();
	}

	private static void appendDirs(StringBuilder sb, String title, ArrayList<String> dirs) {
		sb.append(title).append('\n');
		for (String d : dirs)
			sb.append(d).append('\n');
		sb.append('\n');
	}

	private String dirsText() {
		StringBuilder sb = new StringBuilder();
		appendDirs(sb, "Fonts", Engine.getFontsDirs());
		appendDirs(sb, "Textures", Engine.getDataDirs(Engine.DataDirType.TexturesDirs));
		appendDirs(sb, "Backgrounds", Engine.getDataDirs(Engine.DataDirType.BackgroundsDirs));
		appendDirs(sb, "Hyphenation", Engine.getDataDirs(Engine.DataDirType.HyphsDirs));
		return sb.toString().trim();
	}

	/** A simple scrolling text page (license, credits) in the same look. */
	private void showTextPage(String title, String content) {
		final CoolReader a = mCoolReader;
		final BaseDialog dlg = new BaseDialog(a, null, false, true, a.isNightMode(), false);
		LinearLayout root = box(a, true);
		root.setBackgroundColor(ui.bg);
		root.addView(header(a, ui, R.drawable.rovka_ic_back, R.string.details_back, title, v -> dlg.dismiss()));
		ScrollView scroll = new ScrollView(a);
		TextView tv = text(a, content != null ? content : "", 14, ui.ink, false);
		tv.setLineSpacing(0, 1.2f);
		tv.setTextIsSelectable(true);
		tv.setLinkTextColor(ui.accent);
		Linkify.addLinks(tv, Linkify.WEB_URLS);
		tv.setPadding(ui.dp(20), ui.dp(8), ui.dp(20), ui.dp(24));
		scroll.addView(tv);
		root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
		dlg.setView(root);
		dlg.show();
	}
}
