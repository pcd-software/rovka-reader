/*
 * CoolReader for Android
 * Copyright (C) 2010-2014 Vadim Lopatin <coolreader.org@gmail.com>
 * Copyright (C) 2018 S-trace <S-trace@list.ru>
 * Copyright (C) 2020-2022 Aleksey Chernov <valexlin@gmail.com>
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

import android.annotation.SuppressLint;
import android.annotation.TargetApi;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.HandlerThread;
import android.util.Log;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.ImageButton;
import android.widget.PopupWindow;
import android.widget.SeekBar;
import android.widget.SeekBar.OnSeekBarChangeListener;
import android.widget.TextView;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.ViewCompat;
import android.widget.ProgressBar;
import android.widget.LinearLayout;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.Color;

import com.s_trace.motion_watchdog.MotionWatchdogHandler;

import org.coolreader.CoolReader;
import org.coolreader.R;
import org.coolreader.tts.OnTTSStatusListener;
import org.coolreader.tts.TTSControlBinder;
import org.coolreader.tts.TTSControlService;
import org.coolreader.tts.TTSControlServiceAccessor;

import java.util.Locale;
import java.util.Map;

public class TTSToolbarDlg implements Settings {
	public static final Logger log = L.create("ttsdlg");

	public static final int MEDIA_COVER_WIDTH = 300;
	public static final int MEDIA_COVER_HEIGHT = 400;

	private final PopupWindow mWindow;
	private final View mAnchor;
	/** Rovka Reader: the panel was closed by the system when the app went to the background - reading aloud goes on. */
	private boolean mHiddenInBackground;
	private final CoolReader mCoolReader;
	private final ReaderView mReaderView;
	private final TTSControlServiceAccessor mTTSControl;
	private final ImageButton mPlayPauseButton;
	private final TextView mVolumeTextView;
	private final TextView mSpeedTextView;
	private final SeekBar mSbSpeed;
	private final SeekBar mSbVolume;
	private HandlerThread mMotionWatchdog;
	private boolean changedPageMode;
	private Runnable mOnCloseListener;
	private boolean mClosed;
	private Selection mCurrentSelection;
	private boolean isSpeaking;
	private int mMotionTimeout;
	private boolean mAutoSetDocLang = true;	// Rovka Reader: same default as in the options (the key may be unset)
	private String mBookAuthors;
	private String mBookTitle;
	private Bitmap mBookCover;
	private String mBookLanguage;
	private String mForcedLanguage;
	private String mForcedVoice;
	private String mCurrentLanguage;
	private String mCurrentVoiceName;
	private boolean mGoogleTTSAbbreviationWorkaround;
	private int mTTSSpeedPercent = 50;		// 50% (normal)


	static public TTSToolbarDlg showDialog( CoolReader coolReader, ReaderView readerView, TTSControlServiceAccessor ttsacc) {
		TTSToolbarDlg dlg = new TTSToolbarDlg(coolReader, readerView, ttsacc);
		log.d("popup: " + dlg.mWindow.getWidth() + "x" + dlg.mWindow.getHeight());
		return dlg;
	}

	/** Rovka Reader: back in the app - the panel closed by the system on leaving is shown again. */
	public void onActivityResumed() {
		if (mClosed || !mHiddenInBackground)
			return;
		BackgroundThread.instance().postGUI(() -> {
			if (mClosed || !mHiddenInBackground || mWindow.isShowing())
				return;
			mHiddenInBackground = false;
			try {
				mWindow.showAtLocation(mAnchor, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL, 0, 0);
			} catch (Exception e) {
				log.e("cannot show the read aloud panel again", e);
			}
		}, 300);
	}

	public void setOnCloseListener(Runnable handler) {
		mOnCloseListener = handler;
	}

	public void stopAndClose() {
		if (mClosed)
			return;
		isSpeaking = false;
		mClosed = true;
		ReadingStats.get(mCoolReader).setListening(false);
		mTTSControl.bind(ttsbinder -> {
			ttsbinder.stop(result -> {
				BackgroundThread.instance().postGUI(() -> {
					if (null != mTTSControl)
						mTTSControl.unbind();
					Intent intent = new Intent(mCoolReader, TTSControlService.class);
					mCoolReader.stopService(intent);
					restoreReaderMode();
					mReaderView.clearSelection();
					if (mOnCloseListener != null)
						mOnCloseListener.run();
					if ( mWindow.isShowing() )
						mWindow.dismiss();
					mReaderView.save();
				});
			});
		});
	}

	public void pause() {
		mTTSControl.bind(ttsbinder -> {
			ttsbinder.pause(null);
		});
	}

	private void setReaderMode() {
		String oldViewSetting = mReaderView.getSetting( ReaderView.PROP_PAGE_VIEW_MODE );
		if ( "1".equals(oldViewSetting) ) {
			changedPageMode = true;
			mReaderView.setViewModeNonPermanent(ViewMode.SCROLL);
		}
		moveSelection(ReaderCommand.DCMD_SELECT_FIRST_SENTENCE, null);
	}

	private void restoreReaderMode() {
		if ( changedPageMode ) {
			mReaderView.setViewModeNonPermanent(ViewMode.PAGES);
		}
	}

	/**
	 * Select next or previous sentence. ONLY the selection changes and the specified callback is called!
	 * Not affected to speech synthesis process.
	 * @param cmd move command. DCMD_SELECT_NEXT_SENTENCE, DCMD_SELECT_PREV_SENTENCE, DCMD_SELECT_FIRST_SENTENCE.
	 * @param callback optional completion callback
	 */
	private void moveSelection( ReaderCommand cmd, ReaderView.MoveSelectionCallback callback )
	{
		mReaderView.moveSelection(cmd, 0, new ReaderView.MoveSelectionCallback() {

			@Override
			public void onNewSelection(Selection selection) {
				log.d("onNewSelection: " + selection.text);
				mCurrentSelection = selection;
				if (null != callback)
					callback.onNewSelection(mCurrentSelection);
			}

			@Override
			public void onFail() {
				log.e("fail()");
				if (isSpeaking) {
					mTTSControl.bind(ttsbinder ->
							ttsbinder.stop(result ->
									log.e("speech synthesis process stopped!")));
				}
				if (null != callback)
					callback.onFail();
			}
		});
	}

	private String preprocessUtterance(String utterance) {
		String newUtterance = utterance;
		if (mGoogleTTSAbbreviationWorkaround) {
			// Add space before last char if it's dot.
			int len = newUtterance.length();
			if (len > 1) {
				if (newUtterance.charAt(len - 1) == '.') {
					newUtterance = newUtterance.substring(0, len - 1);
					newUtterance += " .";
				}
			}
		}
		return newUtterance;
	}

	@TargetApi(Build.VERSION_CODES.ECLAIR)
	private void startMotionWatchdog(){
		String TAG = "MotionWatchdog";
		log.d("startMotionWatchdog() enter");

		if (mMotionTimeout == 0) {
			Log.d(TAG, "startMotionWatchdog() early exit - timeout is 0");
			return;
		}

		mMotionWatchdog = new HandlerThread("MotionWatchdog");
		mMotionWatchdog.start();
		new MotionWatchdogHandler(this, mCoolReader, mMotionWatchdog, mMotionTimeout);
		Log.d(TAG, "startMotionWatchdog() exit");
	}

	/**
	 * Convert speech speed percentage to speech rate value.
	 * @param percent speech rate percentage
	 * @return speech rate value
	 *
	 * 0%  - 0.30
	 * 10% - 0.44
	 * 20% - 0.58
	 * 30% - 0.72
	 * 40% - 0.86
	 * 50% - 1.00
	 * 60% - 1.50
	 * 70% - 2.00
	 * 80% - 2.50
	 * 90% - 3.00
	 * 100%- 3.50
	 */
	private float speechRateFromPercent(int percent) {
		float rate;
		if ( percent < 50 )
			rate = 0.3f + 0.7f * percent / 50f;
		else
			rate = 1.0f + 2.5f * (percent - 50) / 50f;
		return rate;
	}

	public void setAppSettings(Properties newSettings, Properties oldSettings) {
		log.v("setAppSettings()");
		BackgroundThread.ensureGUI();
		if (oldSettings == null)
			oldSettings = new Properties();
		int oldTTSSpeed = mTTSSpeedPercent;
		Properties changedSettings = newSettings.diff(oldSettings);
		for (Map.Entry<Object, Object> entry : changedSettings.entrySet()) {
			String key = (String) entry.getKey();
			String value = (String) entry.getValue();
			processAppSetting(key, value);
		}
		// Apply settings
		setupTTSVoice();
		if (oldTTSSpeed != mTTSSpeedPercent) {
			mTTSControl.bind(ttsbinder -> {
				ttsbinder.setSpeechRate(speechRateFromPercent(mTTSSpeedPercent), result -> {
					if (result) {
						BackgroundThread.instance().postGUI(() -> mSbSpeed.setProgress(mTTSSpeedPercent));
						// Rovka Reader: heard at once, not only from the next sentence
						ttsbinder.restartCurrentUtterance();
					}
				});
			});
		}
	}

	private void processAppSetting(String key, String value) {
		boolean flg = "1".equals(value);
		switch (key) {
			case PROP_APP_MOTION_TIMEOUT:
				mMotionTimeout = Utils.parseInt(value, 0, 0, 100);
				mMotionTimeout = mMotionTimeout * 60 * 1000; // Convert minutes to msecs
				break;
			case PROP_APP_TTS_SPEED:
				mTTSSpeedPercent = Utils.parseInt(value, 50, 0, 100);
				break;
			case PROP_APP_TTS_ENGINE:
				// handled in CoolReader
				mCurrentLanguage = null;	// Rovka Reader: choose the voice again for the new engine
				break;
			case PROP_APP_TTS_USE_DOC_LANG:
				mAutoSetDocLang = flg;
				break;
			case PROP_APP_TTS_FORCE_LANGUAGE:
				mForcedLanguage = value;
				break;
			case PROP_APP_TTS_VOICE:
				mForcedVoice = value;
				break;
			case PROP_APP_TTS_GOOGLE_END_OF_SENTENCE_ABBR:
				mGoogleTTSAbbreviationWorkaround = flg;
		}
	}

	// ===== Rovka Reader: panel helpers =====

	/** Speed steps (percent values of PROP_APP_TTS_SPEED) and their labels: 0.6x .. 2.0x. */
	private static final int[] SPEED_STEPS = { 21, 29, 36, 43, 50, 54, 58, 62, 66, 70 };
	private static final float[] SPEED_RATES = { 0.6f, 0.7f, 0.8f, 0.9f, 1.0f, 1.2f, 1.4f, 1.6f, 1.8f, 2.0f };

	private TextView mTitleView;
	private TextView mVoiceView;
	private ProgressBar mSpeedBar;

	private static int nearestSpeedStep(int percent) {
		int best = 0;
		for (int i = 1; i < SPEED_STEPS.length; i++)
			if (Math.abs(SPEED_STEPS[i] - percent) < Math.abs(SPEED_STEPS[best] - percent))
				best = i;
		return best;
	}

	private void updateSpeedViews(int percent) {
		int step = nearestSpeedStep(percent);
		if (mSpeedBar != null)
			mSpeedBar.setProgress(step);
		if (mSpeedTextView != null)
			mSpeedTextView.setText(String.format(Locale.getDefault(), "%.1f×", SPEED_RATES[step]));
	}

	private void stepSpeed(int delta) {
		int step = nearestSpeedStep(mSbSpeed.getProgress()) + delta;
		step = Math.max(0, Math.min(SPEED_STEPS.length - 1, step));
		mSbSpeed.setProgress(SPEED_STEPS[step]);
		mCoolReader.setSetting(PROP_APP_TTS_SPEED, String.valueOf(SPEED_STEPS[step]), true);
	}

	private void openVoiceDialog() {
		mTTSControl.bind(ttsbinder -> new TtsVoiceDialog(mCoolReader, ttsbinder, targetLanguage(), mAutoSetDocLang,
				mForcedVoice, mCurrentVoiceName, this::openTtsOptions).show());
	}

	private void openTtsOptions() {
		// Rovka Reader: a small sheet with what the bar itself does not have (engine, book language, stop timer)
		mTTSControl.bind(ttsbinder -> BackgroundThread.instance().executeGUI(() -> TtsOptionsSheet.show(mCoolReader, ttsbinder)));
	}

	/** "Magyar · kfl · offline" from the voice in use. */
	private void updateVoiceLabel() {
		mTTSControl.bind(ttsbinder -> ttsbinder.retrieveVoice(voice -> BackgroundThread.instance().postGUI(() -> {
			if (mVoiceView == null)
				return;
			if (voice == null) {
				mVoiceView.setText(R.string.tts_voice_default);
				return;
			}
			Locale vl = voice.getLocale();
			String lang = vl != null ? vl.getDisplayLanguage() : "";
			if (lang.length() > 0)
				lang = lang.substring(0, 1).toUpperCase(Locale.getDefault()) + lang.substring(1);
			String name = voice.getName();
			int x = name.indexOf("-x-");
			if (x >= 0) {
				name = name.substring(x + 3);
				int dash = name.indexOf('-');
				if (dash > 0)
					name = name.substring(0, dash);
			}
			String where = mCoolReader.getString(voice.isNetworkConnectionRequired() ? R.string.tts_voice_online : R.string.tts_voice_offline);
			mVoiceView.setText(lang + " · " + name + " · " + where);
		})));
	}

	private static ImageButton iconButton(Context c, RovkaUi ui, int icon, int desc, int sizeDp, int iconDp, int bg, int tint) {
		ImageButton b = new ImageButton(c);
		b.setImageResource(icon);
		b.setColorFilter(tint);
		b.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
		int pad = (ui.dp(sizeDp) - ui.dp(iconDp)) / 2;
		b.setPadding(pad, pad, pad, pad);
		b.setBackground(ui.clickable(bg, sizeDp / 2));
		b.setContentDescription(c.getString(desc));
		b.setFocusable(false);
		return b;
	}

	private static TextView roundTextButton(Context c, RovkaUi ui, String label, int desc) {
		TextView t = new TextView(c);
		t.setText(label);
		t.setTextSize(20);
		t.setTextColor(ui.ink);
		t.setGravity(Gravity.CENTER);
		t.setBackground(ui.outlined(20));
		t.setClickable(true);
		t.setContentDescription(c.getString(desc));
		return t;
	}

	private boolean mNoVoiceWarned;

	/**
	 * Rovka Reader: voice selection.
	 * The language: the book's ("read in the book's language", default) or the forced one; if none,
	 * the app language. For it the voice picked in the voice list is used if it fits that language,
	 * otherwise the best installed voice (offline, high quality); if there is none, an install is offered.
	 */
	private void setupTTSVoice() {
		final String target = targetLanguage();
		final String preferred = mForcedVoice != null ? mForcedVoice : "";
		if (target.isEmpty() || (target.equals(mCurrentLanguage) && preferred.equals(mCurrentPreferredVoice)))
			return;
		log.d("selecting TTS voice for \"" + target + "\" (book language: " + mBookLanguage + ", preferred: " + preferred + ")");
		mTTSControl.bind(ttsbinder -> ttsbinder.selectBestVoice(target, preferred, voice -> {
			if (voice != null) {
				mCurrentLanguage = target;
				mCurrentPreferredVoice = preferred;
				boolean changed = mCurrentVoiceName != null && !mCurrentVoiceName.equals(voice.getName());
				mCurrentVoiceName = voice.getName();
				updateVoiceLabel();
				if (changed)
					ttsbinder.restartCurrentUtterance();
				return;
			}
			// no installed voice: the engine may still speak the language some way
			ttsbinder.setLanguage(target, result -> {
				log.w("no installed TTS voice for \"" + target + "\", setLanguage: " + result);
				if (result) {
					mCurrentLanguage = target;
					mCurrentPreferredVoice = preferred;
				}
				updateVoiceLabel();
				// offer the install only if the engine is up (it lists some languages) and has none for this one
				ttsbinder.retrieveAvailableLocales(list -> {
					if (list != null && !list.isEmpty())
						BackgroundThread.instance().postGUI(() -> offerVoiceInstall(target));
				});
			});
		}));
	}

	private String mCurrentPreferredVoice;

	/** The language the book is read in (two-letter code). */
	String targetLanguage() {
		String lang = mAutoSetDocLang ? TTSControlService.normalizeLanguage(mBookLanguage)
				: TTSControlService.normalizeLanguage(mForcedLanguage);
		if (lang.isEmpty())
			lang = TTSControlService.normalizeLanguage(mCoolReader.getCurrentLanguage());
		if (lang.isEmpty())
			lang = TTSControlService.normalizeLanguage(Locale.getDefault().getLanguage());
		return lang;
	}

	private void offerVoiceInstall(String language) {
		if (mNoVoiceWarned || mClosed)
			return;
		mNoVoiceWarned = true;
		String name = new Locale(language).getDisplayLanguage();
		mCoolReader.askConfirmation(mCoolReader.getString(R.string.tts_no_voice_title),
				mCoolReader.getString(R.string.tts_no_voice_text, name),
				() -> {
					try {
						Intent intent = new Intent(android.speech.tts.TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA);
						intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
						mCoolReader.startActivity(intent);
					} catch (Exception e) {
						log.e("cannot open TTS voice install", e);
						mCoolReader.showToast(R.string.tts_failed);
					}
				}, null);
	}

	private void setupSpeechStatusHandler() {
		mTTSControl.bind(ttsbinder -> {
			ttsbinder.setStatusListener(new OnTTSStatusListener() {
				@Override
				public void onUtteranceStart() {
					isSpeaking = true;
				}

				@Override
				public void onUtteranceDone() {
				}

				@Override
				public void onError(int errorCode) {
					BackgroundThread.instance().postGUI(() -> mCoolReader.showToast(R.string.tts_failed));
				}

				@Override
				public void onStateChanged(TTSControlService.State state) {
					switch (state) {
						case PLAYING:
							isSpeaking = true;
							BackgroundThread.instance().postGUI(() -> ReadingStats.get(mCoolReader).setListening(true));
							BackgroundThread.instance().postGUI(() -> { mPlayPauseButton.setImageResource(R.drawable.rovka_ic_pause); updateVoiceLabel(); });
							if (mMotionTimeout > 0)
								startMotionWatchdog();
							break;
						case PAUSED:
						case STOPPED:
							isSpeaking = false;
							BackgroundThread.instance().postGUI(() -> ReadingStats.get(mCoolReader).setListening(false));
							BackgroundThread.instance().postGUI(() -> mPlayPauseButton.setImageResource(R.drawable.rovka_ic_play));
							if (mMotionWatchdog != null)
								mMotionWatchdog.interrupt();
							break;
					}
				}

				@Override
				public void onVolumeChanged(int currentVolume, int maxVolume) {
					BackgroundThread.instance().postGUI(() -> {
						mSbVolume.setMax(maxVolume);
						mSbVolume.setProgress(currentVolume);
					});
				}

				@Override
				public void onAudioFocusLost() {
				}

				@Override
				public void onAudioFocusRestored() {
				}

				@Override
				public void onCurrentSentenceRequested(TTSControlBinder ttsbinder) {
					if (null != mCurrentSelection) {
						ttsbinder.say(preprocessUtterance(mCurrentSelection.text), null);
					}
				}

				@Override
				public void onNextSentenceRequested(TTSControlBinder ttsbinder) {
					if (isSpeaking) {
						moveSelection(ReaderCommand.DCMD_SELECT_NEXT_SENTENCE, new ReaderView.MoveSelectionCallback() {
							@Override
							public void onNewSelection(Selection selection) {
								ttsbinder.say(preprocessUtterance(selection.text), null);
							}

							@Override
							public void onFail() {
							}
						});
					} else {
						moveSelection(ReaderCommand.DCMD_SELECT_NEXT_SENTENCE, null);
					}
				}

				@Override
				public void onPreviousSentenceRequested(TTSControlBinder ttsbinder) {
					if (isSpeaking) {
						moveSelection(ReaderCommand.DCMD_SELECT_PREV_SENTENCE, new ReaderView.MoveSelectionCallback() {
							@Override
							public void onNewSelection(Selection selection) {
								ttsbinder.say(preprocessUtterance(selection.text), null);
							}

							@Override
							public void onFail() {
							}
						});
					} else {
						moveSelection(ReaderCommand.DCMD_SELECT_PREV_SENTENCE, null);
					}
				}

				@Override
				public void onStopRequested(TTSControlBinder ttsbinder) {
					stopAndClose();
				}
			});
		});
	}

	@SuppressLint("ClickableViewAccessibility")
	public TTSToolbarDlg(CoolReader coolReader, ReaderView readerView, TTSControlServiceAccessor ttsacc) {
		mCoolReader = coolReader;
		mReaderView = readerView;
		mTTSControl = ttsacc;
		View anchor = readerView.getSurface();
		mAnchor = anchor;

		//Context context = mCoolReader.getApplicationContext();
		Context context = anchor.getContext();
		// Rovka Reader: the control panel in the new look (bottom sheet), built in code
		final RovkaUi ui = RovkaUi.of(mCoolReader);
		LinearLayout panel = new LinearLayout(context);
		panel.setOrientation(LinearLayout.VERTICAL);
		panel.setClickable(true);
		GradientDrawable sheet = new GradientDrawable();
		float r = ui.dp(28);
		sheet.setCornerRadii(new float[] { r, r, r, r, 0, 0, 0, 0 });
		sheet.setColor(ui.surface);
		panel.setBackground(sheet);
		panel.setElevation(ui.dp(12));
		int navBottom = 0;
		WindowInsetsCompat rootInsets = ViewCompat.getRootWindowInsets(anchor);
		if (rootInsets != null)
			navBottom = rootInsets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom;
		panel.setPadding(ui.dp(20), ui.dp(10), ui.dp(20), ui.dp(20) + navBottom);

		View handle = new View(context);
		handle.setBackground(ui.rounded(ui.line, 2));
		LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(ui.dp(36), ui.dp(4));
		hlp.gravity = Gravity.CENTER_HORIZONTAL;
		hlp.bottomMargin = ui.dp(10);
		panel.addView(handle, hlp);

		// title, voice, settings, close
		LinearLayout top = new LinearLayout(context);
		top.setGravity(Gravity.CENTER_VERTICAL);
		LinearLayout titles = new LinearLayout(context);
		titles.setOrientation(LinearLayout.VERTICAL);
		mTitleView = new TextView(context);
		mTitleView.setTextSize(15);
		mTitleView.setTextColor(ui.ink);
		mTitleView.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
		mTitleView.setSingleLine(true);
		mTitleView.setEllipsize(android.text.TextUtils.TruncateAt.END);
		titles.addView(mTitleView);
		mVoiceView = new TextView(context);
		mVoiceView.setTextSize(13);
		mVoiceView.setTextColor(ui.muted);
		mVoiceView.setSingleLine(true);
		mVoiceView.setEllipsize(android.text.TextUtils.TruncateAt.END);
		mVoiceView.setCompoundDrawablePadding(ui.dp(6));
		android.graphics.drawable.Drawable mic = context.getDrawable(R.drawable.rovka_ic_mic);
		if (mic != null) {
			mic = mic.mutate();
			mic.setTint(ui.muted);
			mic.setBounds(0, 0, ui.dp(14), ui.dp(14));
			mVoiceView.setCompoundDrawables(mic, null, null, null);
		}
		mVoiceView.setPadding(0, ui.dp(2), 0, ui.dp(2));
		mVoiceView.setBackground(ui.clickable(Color.TRANSPARENT, 8));
		mVoiceView.setOnClickListener(v -> openVoiceDialog());
		titles.addView(mVoiceView);
		top.addView(titles, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		ImageButton optionsButton = iconButton(context, ui, R.drawable.rovka_ic_tune, R.string.tts_options, 44, 20, Color.TRANSPARENT, ui.ink);
		optionsButton.setOnClickListener(v -> openTtsOptions());
		top.addView(optionsButton);
		ImageButton stopButton = iconButton(context, ui, R.drawable.rovka_ic_close, R.string.tts_stop, 44, 18, ui.track, ui.ink);
		stopButton.setOnClickListener(v -> stopAndClose());
		LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ui.dp(44), ui.dp(44));
		slp.leftMargin = ui.dp(4);
		top.addView(stopButton, slp);
		panel.addView(top);

		// prev / play-pause / next
		LinearLayout controls = new LinearLayout(context);
		controls.setGravity(Gravity.CENTER);
		ImageButton backButton = iconButton(context, ui, R.drawable.rovka_ic_skip_prev, R.string.tts_back, 56, 28, Color.TRANSPARENT, ui.ink);
		mPlayPauseButton = iconButton(context, ui, R.drawable.rovka_ic_play, R.string.tts_play, 72, 32, ui.accent, ui.onAccent);
		ImageButton forwardButton = iconButton(context, ui, R.drawable.rovka_ic_skip_next, R.string.tts_forward, 56, 28, Color.TRANSPARENT, ui.ink);
		LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(ui.dp(72), ui.dp(72));
		plp.leftMargin = plp.rightMargin = ui.dp(28);
		controls.addView(backButton, new LinearLayout.LayoutParams(ui.dp(56), ui.dp(56)));
		controls.addView(mPlayPauseButton, plp);
		controls.addView(forwardButton, new LinearLayout.LayoutParams(ui.dp(56), ui.dp(56)));
		LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
		clp.topMargin = clp.bottomMargin = ui.dp(14);
		panel.addView(controls, clp);

		// speed: - [bar] + 1,0x
		LinearLayout speed = new LinearLayout(context);
		speed.setGravity(Gravity.CENTER_VERTICAL);
		TextView speedLabel = new TextView(context);
		speedLabel.setText(R.string.tts_rate);
		speedLabel.setTextSize(13);
		speedLabel.setTextColor(ui.muted);
		speed.addView(speedLabel, new LinearLayout.LayoutParams(ui.dp(76), ViewGroup.LayoutParams.WRAP_CONTENT));
		TextView slower = roundTextButton(context, ui, "−", R.string.tts_slower);
		speed.addView(slower, new LinearLayout.LayoutParams(ui.dp(40), ui.dp(40)));
		mSpeedBar = new ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal);
		ui.styleProgress(mSpeedBar, 6);
		mSpeedBar.setMax(SPEED_STEPS.length - 1);
		LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, ui.dp(6), 1f);
		blp.leftMargin = blp.rightMargin = ui.dp(10);
		speed.addView(mSpeedBar, blp);
		TextView faster = roundTextButton(context, ui, "+", R.string.tts_faster);
		speed.addView(faster, new LinearLayout.LayoutParams(ui.dp(40), ui.dp(40)));
		mSpeedTextView = new TextView(context);
		mSpeedTextView.setTextSize(15);
		mSpeedTextView.setTextColor(ui.ink);
		mSpeedTextView.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
		mSpeedTextView.setGravity(Gravity.END);
		speed.addView(mSpeedTextView, new LinearLayout.LayoutParams(ui.dp(48), ViewGroup.LayoutParams.WRAP_CONTENT));
		panel.addView(speed);
		if (TtsVoiceDialog.SHERPA_PACKAGE.equals(TtsVoiceDialog.currentEnginePackage(mCoolReader))) {
			// SherpaTTS ignores the speech rate of the apps: its own setting applies
			TextView note = new TextView(context);
			note.setText(R.string.tts_sherpa_speed_note);
			note.setTextSize(12);
			note.setTextColor(ui.accent);
			note.setPadding(0, ui.dp(8), 0, 0);
			note.setOnClickListener(v -> TtsVoiceDialog.openSherpa(mCoolReader));
			panel.addView(note);
		}

		mWindow = new PopupWindow( context );
		mWindow.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
		mPlayPauseButton.setOnClickListener(
				v -> mCoolReader.sendBroadcast(new Intent(TTSControlService.TTS_CONTROL_ACTION_PLAY_PAUSE).setPackage(mCoolReader.getPackageName())));
		backButton.setOnClickListener(
				v -> mCoolReader.sendBroadcast(new Intent(TTSControlService.TTS_CONTROL_ACTION_PREV).setPackage(mCoolReader.getPackageName())));
		forwardButton.setOnClickListener(
				v -> mCoolReader.sendBroadcast(new Intent(TTSControlService.TTS_CONTROL_ACTION_NEXT).setPackage(mCoolReader.getPackageName())));

		// the speed is still stored as the old 0..100 percent setting; the panel moves in fixed steps
		mSbSpeed = new SeekBar(context);
		mSbSpeed.setMax(100);
		mSbSpeed.setOnSeekBarChangeListener(new OnSeekBarChangeListener() {
			@Override
			public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
				updateSpeedViews(progress);
			}
			@Override
			public void onStartTrackingTouch(SeekBar seekBar) { }
			@Override
			public void onStopTrackingTouch(SeekBar seekBar) { }
		});
		mSbSpeed.setProgress(mTTSSpeedPercent);
		updateSpeedViews(mTTSSpeedPercent);
		slower.setOnClickListener(v -> stepSpeed(-1));
		faster.setOnClickListener(v -> stepSpeed(1));

		// volume: no slider any more (the device volume keys work), kept as a model for the keys
		mVolumeTextView = new TextView(context);
		mSbVolume = new SeekBar(context);
		mSbVolume.setMax(100);
		mSbVolume.setProgress(0);

		panel.measure(ViewGroup.LayoutParams.FILL_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
		panel.setFocusable(true);
		panel.setEnabled(true);
		panel.setOnKeyListener((v, keyCode, event) -> {
			if ( event.getAction()==KeyEvent.ACTION_UP ) {
				switch ( keyCode ) {
				case KeyEvent.KEYCODE_VOLUME_DOWN:
				case KeyEvent.KEYCODE_VOLUME_UP:
					return true;
				case KeyEvent.KEYCODE_BACK:
					stopAndClose();
					return true;
//					case KeyEvent.KEYCODE_DPAD_LEFT:
//					case KeyEvent.KEYCODE_DPAD_UP:
//						//mReaderView.findNext(pattern, true, caseInsensitive);
//						return true;
//					case KeyEvent.KEYCODE_DPAD_RIGHT:
//					case KeyEvent.KEYCODE_DPAD_DOWN:
//						//mReaderView.findNext(pattern, false, caseInsensitive);
//						return true;
				}
			} else if ( event.getAction()==KeyEvent.ACTION_DOWN ) {
				switch ( keyCode ) {
				case KeyEvent.KEYCODE_VOLUME_DOWN: {
					int p = mSbVolume.getProgress() - 1;
					if ( p<0 )
						p = 0;
					mSbVolume.setProgress(p);
					return true;
				}
				case KeyEvent.KEYCODE_VOLUME_UP:
					int p = mSbVolume.getProgress() + 1;
					if ( p > mSbVolume.getMax() )
						p = mSbVolume.getMax();
					mSbVolume.setProgress(p);
					return true;
				}
				if ( keyCode == KeyEvent.KEYCODE_BACK) {
					return true;
				}
			}
			return false;
		});

		// Rovka Reader: the home / app switch gesture also dismisses this popup - then reading aloud goes on in
		// the background (foreground service) and the panel comes back on return; only a real close
		// (Stop, Back, tap outside while the app is open) stops it. A moment's wait: the gesture dismisses
		// the popup just before onPause().
		mWindow.setOnDismissListener(() -> {
			if (mClosed)
				return;
			BackgroundThread.instance().postGUI(() -> {
				if (mClosed)
					return;
				if (mCoolReader.isActivityPaused())
					mHiddenInBackground = true;
				else
					stopAndClose();
			}, 500);
		});

		mWindow.setWidth(WindowManager.LayoutParams.FILL_PARENT);
		mWindow.setHeight(WindowManager.LayoutParams.WRAP_CONTENT);
		mWindow.setFocusable(true);
		mWindow.setTouchable(true);
		mWindow.setOutsideTouchable(true);
		mWindow.setContentView(panel);

		mWindow.setAnimationStyle(android.R.style.Animation_InputMethod);
		mWindow.showAtLocation(anchor, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL, 0, 0);

		setReaderMode();

		if (null == mBookTitle)
			mBookTitle = "";
		if (null == mBookAuthors)
			mBookAuthors = "";
		if (null == mBookLanguage) {
			log.e("Failed to detect book's language!");
		}

		// Start the foreground service to make this app also foreground,
		// even if the main activity is in the background.
		// https://developer.android.com/about/versions/oreo/background#services
		Intent intent = new Intent(TTSControlService.TTS_CONTROL_ACTION_PREPARE, Uri.EMPTY, coolReader, TTSControlService.class);
		Bundle data = new Bundle();
		data.putString("bookAuthors", mBookAuthors);
		data.putString("bookTitle", mBookTitle);
		intent.putExtras(data);
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
			coolReader.startForegroundService(intent);
		else
			coolReader.startService(intent);

		panel.requestFocus();

		// All tasks bellow after service start
		// Fetch book's metadata
		BookInfo bookInfo = mReaderView.getBookInfo();
		if (null != bookInfo) {
			FileInfo fileInfo = bookInfo.getFileInfo();
			if (null != fileInfo) {
				mBookAuthors = fileInfo.authors;
				mBookTitle = fileInfo.title;
				mBookLanguage = fileInfo.language;
				if (mTitleView != null)
					mTitleView.setText(!Utils.empty(mBookTitle) ? mBookTitle : fileInfo.getFileNameToDisplay());
				mBookCover = Bitmap.createBitmap(MEDIA_COVER_WIDTH, MEDIA_COVER_HEIGHT, Bitmap.Config.RGB_565);
				Services.getCoverpageManager().drawCoverpageFor(mCoolReader.getDB(), fileInfo, mBookCover, true,
						(file, bitmap) -> mTTSControl.bind(ttsbinder -> ttsbinder.setMediaItemInfo(mBookAuthors, mBookTitle, bitmap)));
			}
		}
		updateVoiceLabel();
		// Show volume
		mTTSControl.bind(ttsbinder -> ttsbinder.retrieveVolume((current, max) -> {
			mSbVolume.setMax(max);
			mSbVolume.setProgress(current);
		}));
		mSbVolume.setOnSeekBarChangeListener(new OnSeekBarChangeListener() {
			@Override
			public void onProgressChanged(SeekBar seekBar, int progress,
										  boolean fromUser) {
				if (mSbVolume.getMax() < 1)
					return;
				mTTSControl.bind(ttsbinder -> ttsbinder.setVolume(progress));
				mVolumeTextView.setText(String.format(Locale.getDefault(), "%s (%d%%)", context.getString(R.string.tts_volume), 100*progress/seekBar.getMax()));
			}

			@Override
			public void onStartTrackingTouch(SeekBar seekBar) {
			}

			@Override
			public void onStopTrackingTouch(SeekBar seekBar) {
			}
		});
		// And finally, setup status change handler
		setupSpeechStatusHandler();
	}
}
