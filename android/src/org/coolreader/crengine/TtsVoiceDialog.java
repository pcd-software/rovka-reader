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
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.speech.tts.TextToSpeech;
import android.speech.tts.Voice;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import org.coolreader.CoolReader;
import org.coolreader.R;
import org.coolreader.tts.TTSControlBinder;
import org.coolreader.tts.TTSControlService;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import static org.coolreader.crengine.SupportDialog.box;
import static org.coolreader.crengine.SupportDialog.header;
import static org.coolreader.crengine.SupportDialog.text;

/**
 * Rovka Reader: read-aloud voice selection - "read in the book's language", the voices of the language
 * with offline / internet and quality tags and a preview, automatic choice, more voices, engine options.
 */
public class TtsVoiceDialog extends BaseDialog {

	public static final String SHERPA_PACKAGE = "org.woheller69.ttsengine";

	private static final Logger log = L.create("ttsvoice");

	private final CoolReader mActivity;
	private final RovkaUi ui;
	private final TTSControlBinder mBinder;
	private final String mLanguage;
	private final Runnable mOpenOptions;
	private String mPicked;			// "" = automatic
	private final String mInUse;
	private final LinearLayout mList;
	private final ArrayList<Voice> mVoices = new ArrayList<>();
	private TextToSpeech mPreview;
	private boolean mPreviewReady;
	private Voice mPendingPreview;

	public TtsVoiceDialog(CoolReader activity, TTSControlBinder binder, String language, boolean useDocLang,
						  String pickedVoice, String voiceInUse, Runnable openOptions) {
		super(activity, null, false, true, activity.isNightMode(), false);
		mActivity = activity;
		ui = RovkaUi.of(activity);
		mBinder = binder;
		mLanguage = language;
		mOpenOptions = openOptions;
		mPicked = pickedVoice != null ? pickedVoice : "";
		mInUse = voiceInUse;

		LinearLayout root = box(activity, true);
		root.setBackgroundColor(ui.bg);
		root.addView(header(activity, ui, R.drawable.rovka_ic_back, R.string.details_back,
				activity.getString(R.string.tts_voice_title), v -> dismiss()));
		ScrollView scroll = new ScrollView(activity);
		LinearLayout body = box(activity, true);
		body.setPadding(ui.dp(20), ui.dp(8), ui.dp(20), ui.dp(24));
		scroll.addView(body);
		root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

		// "read in the book's language"
		LinearLayout docLang = box(activity, false);
		docLang.setGravity(Gravity.CENTER_VERTICAL);
		docLang.setPadding(ui.dp(16), ui.dp(14), ui.dp(12), ui.dp(14));
		docLang.setBackground(ui.rounded(ui.surface, 18));
		LinearLayout dl = box(activity, true);
		dl.addView(text(activity, activity.getString(R.string.tts_voice_doc_lang), 15, ui.ink, true));
		dl.addView(text(activity, activity.getString(R.string.tts_voice_doc_lang_sub), 13, ui.muted, false));
		docLang.addView(dl, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		Switch sw = new Switch(activity);
		sw.setChecked(useDocLang);
		sw.setThumbTintList(ColorStateList.valueOf(Color.WHITE));
		sw.setTrackTintList(new ColorStateList(new int[][] { { android.R.attr.state_checked }, {} },
				new int[] { ui.accent, ui.line }));
		sw.setOnCheckedChangeListener((b, on) -> mActivity.setSetting(Settings.PROP_APP_TTS_USE_DOC_LANG, on ? "1" : "0", true));
		docLang.addView(sw);
		body.addView(docLang);

		// SherpaTTS: one voice at a time, speed in its own app
		if (SHERPA_PACKAGE.equals(currentEnginePackage(activity))) {
			LinearLayout sherpa = box(activity, true);
			sherpa.setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(14));
			sherpa.setBackground(ui.rounded(ui.accentSoft, 18));
			TextView st = text(activity, activity.getString(R.string.tts_sherpa_note), 14, ui.ink, false);
			st.setLineSpacing(0, 1.15f);
			sherpa.addView(st);
			TextView open = text(activity, activity.getString(R.string.tts_sherpa_open), 14, ui.accent, true);
			open.setPadding(0, ui.dp(10), 0, 0);
			open.setOnClickListener(v -> openSherpa(activity));
			sherpa.addView(open);
			LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
			slp.topMargin = ui.dp(12);
			body.addView(sherpa, slp);
		}

		// voices of the language
		String langName = new Locale(language).getDisplayLanguage();
		if (langName.length() > 0)
			langName = langName.substring(0, 1).toUpperCase(Locale.getDefault()) + langName.substring(1);
		TextView sec = text(activity, activity.getString(R.string.tts_voice_section, langName).toUpperCase(Locale.getDefault()), 13, ui.muted, true);
		sec.setPadding(ui.dp(4), ui.dp(20), 0, ui.dp(8));
		body.addView(sec);
		mList = box(activity, true);
		mList.setBackground(ui.rounded(ui.surface, 18));
		mList.setClipToOutline(true);
		body.addView(mList);

		// more voices, engine options
		body.addView(actionRow(R.drawable.rovka_ic_plus, R.string.tts_voice_more, R.string.tts_voice_more_sub, v -> installVoices()), topMargin(16));
		body.addView(actionRow(R.drawable.rovka_ic_tune, R.string.tts_voice_engine, R.string.tts_voice_engine_sub, v -> {
			dismiss();
			if (mOpenOptions != null)
				mOpenOptions.run();
		}), topMargin(10));

		TextView foot = text(activity, activity.getString(R.string.tts_voice_footer), 12, ui.muted, false);
		foot.setGravity(Gravity.CENTER_HORIZONTAL);
		foot.setPadding(ui.dp(8), ui.dp(18), ui.dp(8), 0);
		body.addView(foot);

		setView(root);
		rebuildList();
		loadVoices();
	}

	@Override
	protected void onClose() {
		if (mPreview != null) {
			try {
				mPreview.stop();
				mPreview.shutdown();
			} catch (Exception ignored) {
			}
			mPreview = null;
		}
		super.onClose();
	}

	/** The engine in use: the one chosen in the options, otherwise the system default. */
	public static String currentEnginePackage(BaseActivity activity) {
		String pkg = activity.settings().getProperty(Settings.PROP_APP_TTS_ENGINE, "");
		if (pkg == null || pkg.isEmpty()) {
			try {
				pkg = android.provider.Settings.Secure.getString(activity.getContentResolver(), "tts_default_synth");
			} catch (Exception ignored) {
				pkg = null;
			}
		}
		return pkg != null ? pkg : "";
	}

	public static void openSherpa(Context c) {
		try {
			Intent i = c.getPackageManager().getLaunchIntentForPackage(SHERPA_PACKAGE);
			if (i != null) {
				i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
				c.startActivity(i);
			}
		} catch (Exception e) {
			log.e("cannot open SherpaTTS", e);
		}
	}

	private LinearLayout.LayoutParams topMargin(int dp) {
		LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
		lp.topMargin = ui.dp(dp);
		return lp;
	}

	private View actionRow(int icon, int title, int sub, View.OnClickListener onClick) {
		LinearLayout row = box(mActivity, false);
		row.setGravity(Gravity.CENTER_VERTICAL);
		row.setMinimumHeight(ui.dp(56));
		row.setPadding(ui.dp(14), ui.dp(8), ui.dp(14), ui.dp(8));
		GradientDrawable d = ui.rounded(Color.TRANSPARENT, 18);
		d.setStroke(ui.dp(1) + ui.dp(1) / 2, ui.line);
		row.setBackground(d);
		row.setClickable(true);
		row.setFocusable(true);
		row.setOnClickListener(onClick);
		ImageView iv = new ImageView(mActivity);
		iv.setImageResource(icon);
		iv.setColorFilter(ui.accent);
		row.addView(iv, new LinearLayout.LayoutParams(ui.dp(20), ui.dp(20)));
		LinearLayout t = box(mActivity, true);
		t.setPadding(ui.dp(12), 0, 0, 0);
		t.addView(text(mActivity, mActivity.getString(title), 15, ui.ink, true));
		t.addView(text(mActivity, mActivity.getString(sub), 13, ui.muted, false));
		row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		return row;
	}

	// ===== voices =====

	private void loadVoices() {
		mBinder.retrieveAvailableLocales(locales -> {
			if (locales == null)
				return;
			for (Locale l : locales) {
				if (!mLanguage.equals(TTSControlService.normalizeLanguage(l.getLanguage())))
					continue;
				mBinder.retrieveAvailableVoices(l, voices -> BackgroundThread.instance().postGUI(() -> {
					if (voices == null)
						return;
					for (Voice v : voices) {
						boolean dup = false;
						for (Voice o : mVoices)
							if (o.getName().equals(v.getName())) { dup = true; break; }
						if (!dup)
							mVoices.add(v);
					}
					Collections.sort(mVoices, (a, b) -> {
						int c = Boolean.compare(a.isNetworkConnectionRequired(), b.isNetworkConnectionRequired());
						if (c != 0) return c;
						c = Integer.compare(b.getQuality(), a.getQuality());
						return c != 0 ? c : a.getName().compareTo(b.getName());
					});
					rebuildList();
				}));
			}
		});
	}

	private static boolean notInstalled(Voice v) {
		return v.getFeatures() != null && v.getFeatures().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED);
	}

	private String voiceName(Voice v) {
		String name = v.getName();
		int x = name.indexOf("-x-");
		if (x >= 0) {
			name = name.substring(x + 3);
			int dash = name.indexOf('-');
			if (dash > 0)
				name = name.substring(0, dash);
		}
		if (name.equals(mInUse) || v.getName().equals(mInUse))
			return name + " " + mActivity.getString(R.string.tts_voice_in_use);
		return name;
	}

	private void rebuildList() {
		mList.removeAllViews();
		List<String> autoTags = new ArrayList<>();
		autoTags.add("+" + mActivity.getString(R.string.tts_voice_best_installed));
		addVoiceRow(null, mActivity.getString(R.string.tts_voice_auto), autoTags, mPicked.isEmpty());
		for (Voice v : mVoices) {
			List<String> tags = new ArrayList<>();
			if (notInstalled(v)) {
				tags.add(mActivity.getString(R.string.tts_voice_not_installed));
			} else {
				tags.add(v.isNetworkConnectionRequired() ? mActivity.getString(R.string.tts_voice_online)
						: "+" + mActivity.getString(R.string.tts_voice_offline));
				int q = v.getQuality();
				tags.add(q >= Voice.QUALITY_HIGH ? "+" + mActivity.getString(R.string.tts_voice_q_high)
						: q >= Voice.QUALITY_NORMAL ? mActivity.getString(R.string.tts_voice_q_normal)
						: mActivity.getString(R.string.tts_voice_q_low));
			}
			addVoiceRow(v, voiceName(v), tags, v.getName().equals(mPicked));
		}
	}

	/** tags starting with "+" are highlighted (good property). */
	private void addVoiceRow(final Voice voice, String name, List<String> tags, boolean checked) {
		if (mList.getChildCount() > 0) {
			View line = new View(mActivity);
			line.setBackgroundColor(ui.line);
			mList.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, ui.dp(1))));
		}
		final boolean usable = voice == null || !notInstalled(voice);
		LinearLayout row = box(mActivity, false);
		row.setGravity(Gravity.CENTER_VERTICAL);
		row.setMinimumHeight(ui.dp(64));
		row.setPadding(ui.dp(14), ui.dp(8), ui.dp(8), ui.dp(8));
		row.setAlpha(usable ? 1f : 0.5f);
		if (usable) {
			row.setBackground(ui.clickable(Color.TRANSPARENT, 0));
			row.setClickable(true);
			row.setOnClickListener(v -> pick(voice));
		}
		// radio
		View radio = new View(mActivity);
		GradientDrawable ring = new GradientDrawable();
		ring.setShape(GradientDrawable.OVAL);
		ring.setStroke(ui.dp(2), checked ? ui.accent : ui.muted);
		ring.setColor(Color.TRANSPARENT);
		radio.setBackground(ring);
		android.widget.FrameLayout rf = new android.widget.FrameLayout(mActivity);
		rf.addView(radio, new android.widget.FrameLayout.LayoutParams(ui.dp(22), ui.dp(22)));
		if (checked) {
			View dot = new View(mActivity);
			GradientDrawable dd = new GradientDrawable();
			dd.setShape(GradientDrawable.OVAL);
			dd.setColor(ui.accent);
			dot.setBackground(dd);
			rf.addView(dot, new android.widget.FrameLayout.LayoutParams(ui.dp(10), ui.dp(10), Gravity.CENTER));
		}
		row.addView(rf, new LinearLayout.LayoutParams(ui.dp(22), ui.dp(22)));
		row.setContentDescription(name);

		LinearLayout titles = box(mActivity, true);
		titles.setPadding(ui.dp(12), 0, ui.dp(8), 0);
		titles.addView(text(mActivity, name, 15, ui.ink, true));
		LinearLayout chips = box(mActivity, false);
		chips.setPadding(0, ui.dp(4), 0, 0);
		for (String tag : tags) {
			boolean good = tag.startsWith("+");
			TextView chip = text(mActivity, good ? tag.substring(1) : tag, 12, good ? ui.accent : ui.muted, true);
			chip.setGravity(Gravity.CENTER);
			chip.setPadding(ui.dp(8), 0, ui.dp(8), 0);
			chip.setBackground(ui.rounded(good ? ui.accentSoft : ui.track, 11));
			LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(22));
			clp.rightMargin = ui.dp(6);
			chips.addView(chip, clp);
		}
		titles.addView(chips);
		row.addView(titles, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

		if (voice != null && usable) {
			ImageButton play = new ImageButton(mActivity);
			play.setImageResource(R.drawable.rovka_ic_play);
			play.setColorFilter(ui.accent);
			play.setScaleType(ImageView.ScaleType.FIT_CENTER);
			int pad = ui.dp(13);
			play.setPadding(pad, pad, pad, pad);
			play.setBackground(ui.clickable(ui.accentSoft, 22));
			play.setContentDescription(mActivity.getString(R.string.tts_voice_preview));
			play.setOnClickListener(v -> preview(voice));
			row.addView(play, new LinearLayout.LayoutParams(ui.dp(44), ui.dp(44)));
		}
		mList.addView(row);
	}

	private void pick(Voice voice) {
		mPicked = voice != null ? voice.getName() : "";
		mActivity.setSetting(Settings.PROP_APP_TTS_VOICE, mPicked, true);
		rebuildList();
	}

	private void preview(Voice voice) {
		if (mPreview == null) {
			mPendingPreview = voice;
			String engine = currentEnginePackage(mActivity);
			TextToSpeech.OnInitListener onInit = status -> BackgroundThread.instance().postGUI(() -> {
				mPreviewReady = status == TextToSpeech.SUCCESS;
				if (mPreviewReady && mPendingPreview != null) {
					Voice v = mPendingPreview;
					mPendingPreview = null;
					speakSample(v);
				}
			});
			mPreview = engine.isEmpty() ? new TextToSpeech(mActivity, onInit) : new TextToSpeech(mActivity, onInit, engine);
			return;
		}
		if (mPreviewReady)
			speakSample(voice);
		else
			mPendingPreview = voice;
	}

	private void speakSample(Voice voice) {
		try {
			mPreview.stop();
			mPreview.setVoice(voice);
			mPreview.speak(mActivity.getString(R.string.tts_voice_sample), TextToSpeech.QUEUE_FLUSH, null, "rovka_preview");
		} catch (Exception e) {
			log.e("voice preview failed", e);
		}
	}

	private void installVoices() {
		try {
			Intent intent = new Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA);
			intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
			String engine = currentEnginePackage(mActivity);
			if (!engine.isEmpty())
				intent.setPackage(engine);
			mActivity.startActivity(intent);
		} catch (Exception e) {
			try {
				Intent intent = new Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA);
				intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
				mActivity.startActivity(intent);
			} catch (Exception e2) {
				log.e("cannot open TTS voice install", e2);
				mActivity.showToast(R.string.tts_failed);
			}
		}
	}
}
