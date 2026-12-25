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
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.coolreader.CoolReader;
import org.coolreader.R;

import static org.coolreader.crengine.SupportDialog.box;
import static org.coolreader.crengine.SupportDialog.text;

/**
 * A one-time, friendly question about voluntary support: shown once in the app's life, a little
 * after the first book read to the end, at least a week after installing, never to supporters,
 * never again after it was shown (whatever the answer). "I support" opens the support screen.
 */
public final class SupportNudge {

	private static final String PREFS = "rovka_support";
	private static final String SHOWN = "nudge_shown";
	private static final long MIN_AGE_MS = 7L * 24 * 60 * 60 * 1000;
	/** after the "Read" snackbar (with its undo) is gone */
	private static final long DELAY_MS = 6000;

	private static final Logger log = L.create("nudge");

	private SupportNudge() {
	}

	/** A book was read to the end: maybe ask (once). */
	public static void onBookFinished(CoolReader a) {
		if (a == null)
			return;
		log.i("support nudge: a book was finished");
		if (!due(a))
			return;
		BackgroundThread.instance().postGUI(() -> {
			if (a.isFinishing() || !due(a))
				return;
			if (!a.isReaderShown()) {
				log.i("support nudge: the reader is not on screen");
				return;
			}
			log.i("support nudge: shown");
			show(a);
		}, DELAY_MS);
	}

	private static SharedPreferences prefs(Context c) {
		return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
	}

	private static boolean due(CoolReader a) {
		if (prefs(a).getBoolean(SHOWN, false)) {
			log.i("support nudge: already shown");
			return false;
		}
		if (a.settings().getBool(Settings.PROP_APP_SUPPORTER, false)) {
			log.i("support nudge: supporter");
			return false;
		}
		// a debug build (Android Studio) does not wait the week - so it can be tried
		boolean debug = (a.getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0;
		try {
			long installed = a.getPackageManager().getPackageInfo(a.getPackageName(), 0).firstInstallTime;
			long age = System.currentTimeMillis() - installed;
			if (age < MIN_AGE_MS && !debug) {
				log.i("support nudge: installed " + (age / 3600000) + " h ago, waits a week");
				return false;
			}
			return true;
		} catch (Exception e) {
			log.e("support nudge: install time", e);
			return debug;
		}
	}

	private static void show(CoolReader a) {
		prefs(a).edit().putBoolean(SHOWN, true).apply();	// once, whatever happens next
		RovkaUi ui = RovkaUi.of(a);
		Dialog d = new Dialog(a);
		d.requestWindowFeature(Window.FEATURE_NO_TITLE);

		LinearLayout sheet = box(a, true);
		sheet.setPadding(ui.dp(24), ui.dp(10), ui.dp(24), ui.dp(24));
		sheet.addView(ReaderMenuSheet.handle(a, ui), ReaderMenuSheet.handleParams(ui));

		LinearLayout circle = box(a, false);
		circle.setGravity(Gravity.CENTER);
		circle.setBackground(ui.rounded(ui.accentSoft, 28));
		ImageView book = new ImageView(a);
		book.setImageResource(R.drawable.rovka_lib_open);
		book.setColorFilter(ui.accent);
		circle.addView(book, new LinearLayout.LayoutParams(ui.dp(28), ui.dp(28)));
		LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ui.dp(56), ui.dp(56));
		clp.topMargin = ui.dp(22);
		clp.bottomMargin = ui.dp(16);
		sheet.addView(circle, clp);

		TextView title = text(a, a.getString(R.string.support_nudge_title), 24, ui.ink, false);
		title.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD));
		title.setLineSpacing(0, 1.1f);
		androidx.core.view.ViewCompat.setAccessibilityHeading(title, true);
		sheet.addView(title);

		TextView body = text(a, a.getString(R.string.support_nudge_body), 15, ui.muted, false);
		body.setLineSpacing(0, 1.25f);
		body.setPadding(0, ui.dp(10), 0, 0);
		sheet.addView(body);

		TextView note = text(a, a.getString(R.string.support_nudge_note), 13, ui.muted, false);
		note.setLineSpacing(0, 1.2f);
		note.setPadding(0, ui.dp(10), 0, ui.dp(22));
		sheet.addView(note);

		TextView yes = SupportDialog.pillButton(a, ui, a.getString(R.string.support_nudge_yes), true);
		android.graphics.drawable.Drawable heart = a.getDrawable(R.drawable.rovka_lib_heart_filled);
		if (heart != null) {
			heart = heart.mutate();
			heart.setTint(ui.onAccent);
			heart.setBounds(0, 0, ui.dp(20), ui.dp(20));
			yes.setCompoundDrawables(heart, null, null, null);
			yes.setCompoundDrawablePadding(ui.dp(10));
		}
		yes.setOnClickListener(v -> {
			d.dismiss();
			new SupportDialog(a).show();
		});
		sheet.addView(yes, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(54)));

		TextView no = text(a, a.getString(R.string.support_nudge_no), 15, ui.ink, true);
		no.setGravity(Gravity.CENTER);
		no.setClickable(true);
		no.setFocusable(true);
		no.setBackground(ui.clickable(android.graphics.Color.TRANSPARENT, 25));
		no.setOnClickListener(v -> {
			d.dismiss();
			RovkaSnackbar.show(a, a.getString(R.string.support_nudge_later), null, null);
		});
		LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(50));
		nlp.topMargin = ui.dp(8);
		sheet.addView(no, nlp);

		ScrollView scroll = new ScrollView(a);
		scroll.setBackground(ReaderMenuSheet.topRounded(ui, ui.surface));
		scroll.addView(sheet);
		d.setContentView(scroll);
		d.setCanceledOnTouchOutside(true);
		ReaderMenuSheet.showBottom(a, d, 0.42f);
	}
}
