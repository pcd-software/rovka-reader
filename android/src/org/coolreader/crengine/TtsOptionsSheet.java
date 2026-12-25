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
import android.speech.tts.TextToSpeech;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

import org.coolreader.CoolReader;
import org.coolreader.R;
import org.coolreader.tts.TTSControlBinder;

import java.util.ArrayList;
import java.util.List;

import static org.coolreader.crengine.SupportDialog.box;
import static org.coolreader.crengine.SupportDialog.text;

/**
 * Rovka Reader: the few read aloud settings that are not on the read aloud bar -
 * text-to-speech engine, follow the book's language, stop when the phone does not move.
 * Voice, speed and volume are set on the bar itself.
 */
public class TtsOptionsSheet implements Settings {

	private static final int[] TIMEOUTS = { 0, 5, 10, 15, 30 };

	private final CoolReader mActivity;
	private final TTSControlBinder mBinder;
	private final RovkaUi ui;
	private Dialog mDialog;
	private final List<TextToSpeech.EngineInfo> mEngines = new ArrayList<>();

	public static void show(CoolReader activity, TTSControlBinder binder) {
		new TtsOptionsSheet(activity, binder).open();
	}

	private TtsOptionsSheet(CoolReader activity, TTSControlBinder binder) {
		mActivity = activity;
		mBinder = binder;
		ui = RovkaUi.of(activity);
	}

	private void open() {
		Dialog d = new Dialog(mActivity);
		d.requestWindowFeature(Window.FEATURE_NO_TITLE);
		mDialog = d;
		d.setContentView(build());
		d.setCanceledOnTouchOutside(true);
		ReaderMenuSheet.showBottom(mActivity, d, 0.25f);
		if (mBinder != null) {
			mBinder.retrieveAvailableEngines(list -> BackgroundThread.instance().executeGUI(() -> {
				mEngines.clear();
				if (list != null)
					mEngines.addAll(list);
				rebuild();
			}));
		}
	}

	private void rebuild() {
		if (mDialog != null && mDialog.isShowing())
			mDialog.setContentView(build());
	}

	private Properties settings() {
		return mActivity.settings();
	}

	private View build() {
		Properties s = settings();
		LinearLayout sheet = box(mActivity, true);
		sheet.setPadding(ui.dp(20), ui.dp(10), ui.dp(20), ui.dp(22));
		sheet.setBackground(ReaderMenuSheet.topRounded(ui, ui.surface));
		sheet.addView(ReaderMenuSheet.handle(mActivity, ui), ReaderMenuSheet.handleParams(ui));

		TextView title = text(mActivity, mActivity.getString(R.string.tts_opt_title), 18, ui.ink, true);
		title.setPadding(0, ui.dp(12), 0, ui.dp(4));
		sheet.addView(title);
		TextView note = text(mActivity, mActivity.getString(R.string.tts_opt_note), 13, ui.muted, false);
		note.setPadding(0, 0, 0, ui.dp(10));
		sheet.addView(note);

		// engine
		String engine = s.getProperty(PROP_APP_TTS_ENGINE, "");
		String engineLabel = mActivity.getString(R.string.tts_opt_engine_default);
		for (TextToSpeech.EngineInfo e : mEngines)
			if (e.name.equals(engine))
				engineLabel = e.label;
		LinearLayout er = box(mActivity, false);
		er.setGravity(Gravity.CENTER_VERTICAL);
		er.setMinimumHeight(ui.dp(60));
		er.setPadding(0, ui.dp(8), 0, ui.dp(8));
		er.setBackground(ui.clickable(Color.TRANSPARENT, 12));
		er.setClickable(true);
		er.setFocusable(true);
		LinearLayout et = box(mActivity, true);
		et.addView(text(mActivity, mActivity.getString(R.string.tts_opt_engine), 15, ui.ink, false));
		et.addView(text(mActivity, engineLabel, 13, ui.accent, true));
		er.addView(et, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		ImageView chev = new ImageView(mActivity);
		chev.setImageResource(R.drawable.rovka_rm_chev_right);
		chev.setColorFilter(ui.muted);
		er.addView(chev, new LinearLayout.LayoutParams(ui.dp(18), ui.dp(18)));
		er.setOnClickListener(v -> pickEngine());
		er.setEnabled(mEngines.size() > 1);
		er.setAlpha(mEngines.size() > 1 ? 1f : 0.6f);
		sheet.addView(er);
		sheet.addView(divider());

		// follow the book's language
		boolean docLang = s.getBool(PROP_APP_TTS_USE_DOC_LANG, true);
		LinearLayout lr = box(mActivity, false);
		lr.setGravity(Gravity.CENTER_VERTICAL);
		lr.setMinimumHeight(ui.dp(64));
		lr.setBackground(ui.clickable(Color.TRANSPARENT, 12));
		lr.setClickable(true);
		lr.setFocusable(true);
		LinearLayout lt = box(mActivity, true);
		lt.addView(text(mActivity, mActivity.getString(R.string.tts_opt_doc_lang), 15, ui.ink, false));
		lt.addView(text(mActivity, mActivity.getString(R.string.tts_opt_doc_lang_note), 13, ui.muted, false));
		lr.addView(lt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		Switch sw = new Switch(mActivity);
		sw.setChecked(docLang);
		sw.setClickable(false);
		sw.setFocusable(false);
		sw.setThumbTintList(new ColorStateList(new int[][] { { android.R.attr.state_checked }, {} }, new int[] { ui.accent, 0xFFF5F5F5 }));
		sw.setTrackTintList(new ColorStateList(new int[][] { { android.R.attr.state_checked }, {} }, new int[] { (ui.accent & 0x00FFFFFF) | 0x80000000, ui.line }));
		lr.addView(sw);
		lr.setContentDescription(mActivity.getString(R.string.tts_opt_doc_lang));
		lr.setOnClickListener(v -> {
			mActivity.setSetting(PROP_APP_TTS_USE_DOC_LANG, docLang ? "0" : "1", true);
			rebuild();
		});
		sheet.addView(lr);
		sheet.addView(divider());

		// stop when the phone does not move
		TextView tl = text(mActivity, mActivity.getString(R.string.tts_opt_motion), 15, ui.ink, false);
		tl.setPadding(0, ui.dp(12), 0, 0);
		sheet.addView(tl);
		TextView tn = text(mActivity, mActivity.getString(R.string.tts_opt_motion_note), 13, ui.muted, false);
		tn.setPadding(0, ui.dp(2), 0, ui.dp(10));
		sheet.addView(tn);
		int timeout = s.getInt(PROP_APP_MOTION_TIMEOUT, 0);
		LinearLayout seg = box(mActivity, false);
		seg.setPadding(ui.dp(3), ui.dp(3), ui.dp(3), ui.dp(3));
		seg.setBackground(ui.rounded(ui.bg, 22));
		for (int t : TIMEOUTS) {
			boolean on = t == timeout;
			String label = t == 0 ? mActivity.getString(R.string.motion_timeout_off) : mActivity.getString(R.string.tts_opt_minutes, t);
			TextView b = text(mActivity, label, 13, on ? ui.onAccent : ui.ink, true);
			b.setGravity(Gravity.CENTER);
			b.setSingleLine(true);
			b.setBackground(ui.clickable(on ? ui.accent : Color.TRANSPARENT, 19));
			b.setClickable(true);
			b.setFocusable(true);
			b.setSelected(on);
			b.setOnClickListener(x -> {
				mActivity.setSetting(PROP_APP_MOTION_TIMEOUT, String.valueOf(t), true);
				rebuild();
			});
			seg.addView(b, new LinearLayout.LayoutParams(0, ui.dp(38), 1f));
		}
		sheet.addView(seg, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
		return sheet;
	}

	private View divider() {
		View v = new View(mActivity);
		v.setBackgroundColor(ui.line);
		v.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, ui.dp(1))));
		return v;
	}

	private void pickEngine() {
		if (mEngines.isEmpty())
			return;
		String cur = settings().getProperty(PROP_APP_TTS_ENGINE, "");
		Dialog pd = new Dialog(mActivity);
		pd.requestWindowFeature(Window.FEATURE_NO_TITLE);
		LinearLayout box = box(mActivity, true);
		box.setPadding(ui.dp(8), ui.dp(10), ui.dp(8), ui.dp(16));
		box.setBackground(ReaderMenuSheet.topRounded(ui, ui.surface));
		box.addView(ReaderMenuSheet.handle(mActivity, ui), ReaderMenuSheet.handleParams(ui));
		TextView t = text(mActivity, mActivity.getString(R.string.tts_opt_engine), 17, ui.ink, true);
		t.setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(8));
		box.addView(t);
		for (TextToSpeech.EngineInfo e : mEngines) {
			boolean on = e.name.equals(cur);
			LinearLayout row = box(mActivity, false);
			row.setGravity(Gravity.CENTER_VERTICAL);
			row.setPadding(ui.dp(16), 0, ui.dp(16), 0);
			row.setBackground(ui.clickable(on ? ui.accentSoft : Color.TRANSPARENT, 14));
			row.setClickable(true);
			row.setFocusable(true);
			row.addView(text(mActivity, e.label, 16, ui.ink, on), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
			if (on) {
				ImageView ok = new ImageView(mActivity);
				ok.setImageResource(R.drawable.rovka_rm_check);
				ok.setColorFilter(ui.accent);
				row.addView(ok, new LinearLayout.LayoutParams(ui.dp(20), ui.dp(20)));
			}
			row.setOnClickListener(v -> {
				pd.dismiss();
				if (!on) {
					// the read aloud bar re-creates the engine when this setting changes
					mActivity.setSetting(PROP_APP_TTS_ENGINE, e.name, true);
					rebuild();
				}
			});
			box.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(56)));
		}
		pd.setContentView(box);
		pd.setCanceledOnTouchOutside(true);
		ReaderMenuSheet.showBottom(mActivity, pd, 0.32f);
	}
}
