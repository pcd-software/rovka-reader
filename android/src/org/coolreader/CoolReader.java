/*
 * CoolReader for Android
 * Copyright (C) 2010-2015,2020,2021 Vadim Lopatin <coolreader.org@gmail.com>
 * Copyright (C) 2012 Michael Berganovsky <mike0berg@gmail.com>
 * Copyright (C) 2012 klush
 * Copyright (C) 2012 Jeff Doozan <jeff@doozan.com>
 * Copyright (C) 2018,2020 Yuri Plotnikov <plotnikovya@gmail.com>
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

// Main Class
package org.coolreader;

import android.Manifest;
import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Debug;
import android.view.LayoutInflater;
import android.view.Surface;
import android.view.View;
import android.view.ViewGroup;

import org.coolreader.Dictionaries.DictionaryException;
import org.coolreader.crengine.AboutDialog;
import org.coolreader.crengine.SupportBilling;
import org.coolreader.crengine.RovkaSnackbar;
import org.coolreader.crengine.SupportNudge;
import org.coolreader.crengine.LinkBackPill;
import org.coolreader.crengine.BackupDialog;
import org.coolreader.crengine.BackupManager;
import org.coolreader.crengine.ReadingStats;
import org.coolreader.crengine.BackgroundThread;
import org.coolreader.crengine.BaseActivity;
import org.coolreader.crengine.BookInfo;
import org.coolreader.crengine.Bookmark;
import org.coolreader.crengine.BookmarksScreen;
import org.coolreader.crengine.LibrarySheets;
import org.coolreader.crengine.SettingsScreen;
import org.coolreader.crengine.BrowserViewLayout;
import org.coolreader.crengine.CRRootView;
import org.coolreader.crengine.CRToolBar;
import org.coolreader.crengine.DeviceInfo;
import org.coolreader.crengine.DocumentsContractWrapper;
import org.coolreader.crengine.Engine;
import org.coolreader.crengine.FileBrowser;
import org.coolreader.crengine.FileInfo;
import org.coolreader.crengine.HelpScreen;
import org.coolreader.crengine.FileInfoOperationListener;
import org.coolreader.crengine.InterfaceTheme;
import org.coolreader.crengine.L;
import org.coolreader.crengine.LogcatSaver;
import org.coolreader.crengine.Logger;
import org.coolreader.crengine.PositionProperties;
import org.coolreader.crengine.Properties;
import org.coolreader.crengine.ReaderAction;
import org.coolreader.crengine.ReaderCommand;
import org.coolreader.crengine.ReaderView;
import org.coolreader.crengine.ReaderViewLayout;
import org.coolreader.crengine.RovkaBottomNav;
import org.coolreader.crengine.Services;
import org.coolreader.crengine.Utils;
import org.coolreader.tts.OnTTSCreatedListener;
import org.coolreader.tts.TTSControlServiceAccessor;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;
import java.util.Map;

public class CoolReader extends BaseActivity {
	public static final Logger log = L.create("cr");

	private ReaderView mReaderView;
	private ReaderViewLayout mReaderFrame;
	private FileBrowser mBrowser;
	private View mBrowserTitleBar;
	private CRToolBar mBrowserToolBar;
	private BrowserViewLayout mBrowserFrame;
	private CRRootView mHomeFrame;
	private Engine mEngine;
	//View startupView;
	//CRDB mDB;
	private ViewGroup mCurrentFrame;
	private ViewGroup mPreviousFrame;


	private String mOptionAppearance = "0";

	private String mFileToOpenFromExt = null;

	private int mOpenDocumentTreeCommand = ODT_CMD_NO_SPEC;
	private FileInfo mOpenDocumentTreeArg = null;

	private int initialBatteryState = ReaderView.BATTERY_STATE_NO_BATTERY;
	private int initialBatteryChargeConn = ReaderView.BATTERY_CHARGER_NO;
	private int initialBatteryLevel = 0;

	private boolean isFirstStart = true;
	private boolean justCreated = false;
	private boolean activityIsRunning = false;
	private boolean isInterfaceCreated = false;

	private boolean dataDirIsRemoved = false;

	private String ttsEnginePackage = "";
	private TTSControlServiceAccessor ttsControlServiceAccessor = null;

	private static final int REQUEST_CODE_OPEN_DOCUMENT_TREE = 11;
	private static final int REQUEST_CODE_BACKUP_CREATE = 21;
	private static final int REQUEST_CODE_BACKUP_OPEN = 22;

	// open document tree activity commands
	private static final int ODT_CMD_NO_SPEC = -1;
	private static final int ODT_CMD_SAVE_LOGCAT = 3;

	private final BroadcastReceiver batteryChangeReceiver = new BroadcastReceiver() {
		@Override
		public void onReceive(Context context, Intent intent) {
			// TODO: When minSDK increases to 5 or higher replace string constants:
			//  "status" -> BatteryManager.EXTRA_STATUS
			//  "plugged" -> BatteryManager.EXTRA_PLUGGED
			//  "level" -> BatteryManager.EXTRA_LEVEL
			int status = intent.getIntExtra("status", 0);
			int plugged = intent.getIntExtra("plugged", 0);
			int level = intent.getIntExtra("level", 0);
			// Translate android values to cr3 values
			switch (plugged) {
				case BatteryManager.BATTERY_PLUGGED_AC:
					plugged = ReaderView.BATTERY_CHARGER_AC;
					break;
				case BatteryManager.BATTERY_PLUGGED_USB:
					plugged = ReaderView.BATTERY_CHARGER_USB;
					break;
				case BatteryManager.BATTERY_PLUGGED_WIRELESS:
					plugged = ReaderView.BATTERY_CHARGER_WIRELESS;
					break;
				default:
					plugged = ReaderView.BATTERY_CHARGER_NO;
			}
			switch (status) {
				case BatteryManager.BATTERY_STATUS_CHARGING:
					status = ReaderView.BATTERY_STATE_CHARGING;
					break;
				case BatteryManager.BATTERY_STATUS_DISCHARGING:
				default:
					status = ReaderView.BATTERY_STATE_DISCHARGING;
					break;
			}
			if (mReaderView != null)
				mReaderView.setBatteryState(status, plugged, level);
			else {
				initialBatteryState = status;
				initialBatteryChargeConn = plugged;
				initialBatteryLevel = level;
			}
		}
	};
	private BroadcastReceiver timeTickReceiver = new BroadcastReceiver() {
		@Override
		public void onReceive(Context context, Intent intent) {
			if (activityIsRunning && null != mReaderView) {
				mReaderView.onTimeTickReceived();
			}
		}
	};

	/**
	 * Called when the activity is first created.
	 */
	@Override
	protected void onCreate(Bundle savedInstanceState) {
		startServices();

		log.i("CoolReader.onCreate() entered");
		super.onCreate(savedInstanceState);

		isFirstStart = true;
		justCreated = true;
		activityIsRunning = false;
		isInterfaceCreated = false;

		// Rovka Reader: no storage permission - books are added with the system file picker
		// (LibraryImport) and kept in the app's own folder

		// apply settings
		onSettingsChanged(settings(), null);

		mEngine = Engine.getInstance(this);

		// Rovka Reader: a book reached 95% -> "Read: ..." with an undo
		BackupManager.init(this);
		ReadingStats.get(this).setFinishedListener((title, readingId) -> {
			RovkaSnackbar.show(this, getString(R.string.stats_finished_toast, title), getString(R.string.stats_undo),
					() -> ReadingStats.get(this).undoFinish(readingId));
			SupportNudge.onBookFinished(this);	// Rovka Reader: once, a friendly question about support
		});
		// Rovka Reader: the "Finished" shelf follows the statistics (read to the end, marked read)
		ReadingStats.get(this).setStateListener((path, finished) -> syncFinishedState(java.util.Collections.singletonList(path), finished, null));
		if (!getPrefs().getBoolean(PREF_FINISHED_SYNCED, false))
			ReadingStats.get(this).finishedPaths(paths -> syncFinishedState(paths,
					true, () -> getPrefs().edit().putBoolean(PREF_FINISHED_SYNCED, true).apply()));

		//requestWindowFeature(Window.FEATURE_NO_TITLE);

		// Get battery level
		// ACTION_BATTERY_CHANGED is a sticky broadcast & we pass null instead of receiver, then
		// no receiver is registered -- the function simply returns the sticky Intent that matches filter.
		Intent intent = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
		if (null != intent) {
			// and process this Intent: save received values
			batteryChangeReceiver.onReceive(null, intent);
		}

		// For TTS volume control
		//  See TTSControlService
		setVolumeControlStream(AudioManager.STREAM_MUSIC);

		//==========================================

		showRootWindow();

		if (null != Engine.getExternalSettingsDirName()) {
			// if external data directory created or already exist.
			if (!Engine.DATADIR_IS_EXIST_AT_START && getExtDataDirCreateTime() > 0) {
				dataDirIsRemoved = true;
				log.e("DataDir removed by other application!");
			}
		}

		log.i("CoolReader.onCreate() exiting");
	}

	public final static boolean CLOSE_BOOK_ON_STOP = false;

	boolean mDestroyed = false;

	@Override
	protected void onDestroy() {

		log.i("CoolReader.onDestroy() entered");
		if (!CLOSE_BOOK_ON_STOP && mReaderView != null)
			mReaderView.close();

		// Shutdown TTS service if running
		if (null != ttsControlServiceAccessor) {
			ttsControlServiceAccessor.unbind();
			ttsControlServiceAccessor = null;
		}


		if (mHomeFrame != null)
			mHomeFrame.onClose();
		mDestroyed = true;

		//if ( mReaderView!=null )
		//	mReaderView.close();

		//if ( mHistory!=null && mDB!=null ) {
		//history.saveToDB();
		//}


//		if ( BackgroundThread.instance()!=null ) {
//			BackgroundThread.instance().quit();
//		}

		//mEngine = null;

		if (mReaderView != null) {
			mReaderView.destroy();
		}
		mReaderView = null;

		log.i("CoolReader.onDestroy() exiting");
		super.onDestroy();

		Services.stopServices();
	}

	public ReaderView getReaderView() {
		return mReaderView;
	}

	// Absolute screen rotation
	int screenRotation = Surface.ROTATION_0;

	@Override
	protected void onScreenRotationChanged(int rotation) {
		screenRotation = rotation;
		if (null != mReaderView) {
			mReaderView.doEngineCommand(ReaderCommand.DCMD_SET_ROTATION_INFO_FOR_AA, rotation);
		}
	}

	@Override
	public void applyAppSetting(String key, String value) {
		super.applyAppSetting(key, value);
		boolean flg = "1".equals(value);
		if (key.equals(PROP_APP_DICTIONARY)) {
			setDict(value);
		} else if (key.equals(PROP_APP_DICTIONARY_2)) {
			setDict2(value);
		} else if (key.equals(PROP_TOOLBAR_APPEARANCE)) {
			setToolbarAppearance(value);
		} else if (key.equals(PROP_APP_BOOK_SORT_ORDER)) {
			if (mBrowser != null)
				mBrowser.setSortOrder(value);
		} else if (key.equals(PROP_APP_SHOW_COVERPAGES)) {
			if (mBrowser != null)
				mBrowser.setCoverPagesEnabled(flg);
		} else if (key.equals(PROP_APP_BOOK_PROPERTY_SCAN_ENABLED)) {
			Services.getScanner().setDirScanEnabled(flg);
		} else if (key.equals(PROP_FONT_FACE)) {
			if (mBrowser != null)
				mBrowser.setCoverPageFontFace(value);
		} else if (key.equals(PROP_APP_COVERPAGE_SIZE)) {
			if (mBrowser != null)
				mBrowser.setCoverPageSizeOption(Utils.parseInt(value, 0, 0, 2));
		} else if (key.equals(PROP_APP_FILE_BROWSER_SIMPLE_MODE)) {
			if (mBrowser != null)
				mBrowser.setSimpleViewMode(flg);
		}
		else if (key.equals(PROP_APP_FILE_BROWSER_HIDE_EMPTY_FOLDERS)) {
			// already in super method:
			// Services.getScanner().setHideEmptyDirs(flg);
			// Here only refresh the file browser
			if (null != mBrowser) {
				mBrowser.showLastDirectory();
			}
		} else if (key.equals(PROP_APP_FILE_BROWSER_HIDE_EMPTY_GENRES)) {
			if (null != mBrowser) {
				mBrowser.setHideEmptyGenres(flg);
			}
		} else if (key.equals(PROP_APP_TTS_ENGINE)) {
			ttsEnginePackage = value;
			if (null != mReaderView && mReaderView.isTTSActive()) {
				// Set new TTS engine if running
				initTTS(null);
			}
		}
		//
	}


	private BookInfo getCurrentBookInfo() {
		BookInfo bookInfo = null;
		if (mReaderView != null) {
			bookInfo = mReaderView.getBookInfo();
			if (null != bookInfo && null == bookInfo.getFileInfo()) {
				// nullify if fileInfo is null
				bookInfo = null;
			}
		}
		return bookInfo;
	}

	@Override
	public void setFullscreen(boolean fullscreen) {
		super.setFullscreen(fullscreen);
		if (mReaderFrame != null)
			mReaderFrame.updateFullscreen(fullscreen);
	}

	@Override
	protected void onNewIntent(Intent intent) {
		log.i("onNewIntent : " + intent);
		if (mDestroyed) {
			log.e("engine is already destroyed");
			return;
		}
		processIntent(intent);
	}

	private boolean processIntent(Intent intent) {
		log.d("intent=" + intent);
		if (intent == null)
			return false;
		String fileToOpen = null;
		mFileToOpenFromExt = null;
		Uri uri = null;
		if (Intent.ACTION_VIEW.equals(intent.getAction())) {
			uri = intent.getData();
			intent.setData(null);
			if (uri != null && "content".equals(uri.getScheme())) {
				// Rovka Reader: no storage permission - keep a copy in the library and open that
				importAndOpen(uri);
				return true;
			}
			if (uri != null) {
				fileToOpen = filePathFromUri(uri);
			}
		}
		if (fileToOpen == null && intent.getExtras() != null) {
			log.d("extras=" + intent.getExtras());
			fileToOpen = intent.getExtras().getString(OPEN_FILE_PARAM);
		}
		if (fileToOpen != null) {
			mFileToOpenFromExt = fileToOpen;
			log.d("FILE_TO_OPEN = " + fileToOpen);
			final String finalFileToOpen = fileToOpen;
			loadDocument(fileToOpen, null, () -> BackgroundThread.instance().postGUI(() -> {
				// if document not loaded show error & then root window
				// Rovka Reader: the app's own error window
				showOpenError(finalFileToOpen);
			}, 500), true);
			return true;
		} else if (null != uri) {
			log.d("URI_TO_OPEN = " + uri);
			final String uriString = uri.toString();
			mFileToOpenFromExt = uriString;
			loadDocumentFromUri(uri, null, () -> BackgroundThread.instance().postGUI(() -> {
				// if document not loaded show error & then root window
				// Rovka Reader: the app's own error window
				showOpenError(uriString);
			}, 500));
			return true;
		} else {
			log.d("No file to open");
			return false;
		}
	}

	private String filePathFromUri(Uri uri) {
		if (null == uri)
			return null;
		String filePath = null;
		String scheme = uri.getScheme();
		String host = uri.getHost();
		if ("file".equals(scheme)) {
			filePath = uri.getPath();
			// patch for opening of books from ReLaunch (under Nook Simple Touch)
			if (null != filePath) {
				if (filePath.contains("%2F"))
					filePath = filePath.replace("%2F", "/");
			}
		} else if ("content".equals(scheme)) {
			if (uri.getEncodedPath().contains("%00"))
				filePath = uri.getEncodedPath();
			else
				filePath = uri.getPath();
			if (null != filePath) {
				// parse uri from system filemanager
				if (filePath.contains("%00")) {
					// splitter between archive file name and inner file.
					filePath = filePath.replace("%00", "@/");
					filePath = Uri.decode(filePath);
				}
				if ("com.android.externalstorage.documents".equals(host)) {
					// application "Files" by Google, package="com.android.externalstorage.documents"
					if (filePath.matches("^/document/.*:.*$")) {
						// decode special uri form: /document/primary:<somebody>
						//                          /document/XXXX-XXXX:<somebody>
						String shortcut = filePath.replaceFirst("^/document/(.*):.*$", "$1");
						String mountRoot = Engine.getMountRootByShortcut(shortcut);
						if (mountRoot != null) {
							filePath = filePath.replaceFirst("^/document/.*:(.*)$", mountRoot + "/$1");
						}
					}
				} else if ("com.google.android.apps.nbu.files.provider".equals(host)) {
					// application "Files" by Google, package="com.google.android.apps.nbu.files"
					if (filePath.startsWith("/1////")) {
						// skip "/1///"
						filePath = filePath.substring(5);
						filePath = Uri.decode(filePath);
					} else if (filePath.startsWith("/1/file:///")) {
						// skip "/1/file://"
						filePath = filePath.substring(10);
						filePath = Uri.decode(filePath);
					}
				} else {
					// Try some common conversions...
					if (filePath.startsWith("/file%3A%2F%2F")) {
						filePath = filePath.substring(14);
						filePath = Uri.decode(filePath);
						if (filePath.contains("%20")) {
							filePath = filePath.replace("%20", " ");
						}
					}
				}
			}
		}
		if (null != filePath) {
			File file;
			int pos = filePath.indexOf("@/");
			if (pos > 0)
				file = new File(filePath.substring(0, pos));
			else
				file = new File(filePath);
			if (!file.exists())
				filePath = null;
		}
		return filePath;
	}

	@Override
	protected void onPause() {
		activityIsRunning = false;
		ReadingStats.get(this).onPause();
		if (mReaderView != null) {
			mReaderView.onAppPause();
		}
		if (mBrowser != null) {
			mBrowser.stopCurrentScan();
		}
		try {
			unregisterReceiver(batteryChangeReceiver);
		} catch (IllegalArgumentException e) {
			log.e("Failed to unregister receiver: " + e.toString());
		}
		try {
			unregisterReceiver(timeTickReceiver);
		} catch (IllegalArgumentException e) {
			log.e("Failed to unregister receiver: " + e.toString());
		}
		Services.getCoverpageManager().removeCoverpageReadyListener(mHomeFrame);
		super.onPause();
	}

	@Override
	protected void onPostCreate(Bundle savedInstanceState) {
		log.i("CoolReader.onPostCreate()");
		super.onPostCreate(savedInstanceState);
	}

	@Override
	protected void onPostResume() {
		log.i("CoolReader.onPostResume()");
		super.onPostResume();
	}

	//	private boolean restarted = false;
	@Override
	protected void onRestart() {
		log.i("CoolReader.onRestart()");
		//restarted = true;
		super.onRestart();
	}

	@Override
	protected void onRestoreInstanceState(Bundle savedInstanceState) {
		log.i("CoolReader.onRestoreInstanceState()");
		super.onRestoreInstanceState(savedInstanceState);
	}

	@Override
	protected void onResume() {
		if (null == mFileToOpenFromExt)
			log.i("CoolReader.onResume()");
		else
			log.i("CoolReader.onResume(), mFileToOpenFromExt=" + mFileToOpenFromExt);
		super.onResume();
		//Properties props = SettingsManager.instance(this).get();

		if (mReaderView != null) {
			mReaderView.onAppResume();
			// Rovka Reader: the read aloud panel closed by the system on leaving comes back
			if (mReaderView.getTTSToolbar() != null)
				mReaderView.getTTSToolbar().onActivityResumed();
		}
		// Rovka: the home frame is unregistered in onPause(), so register it again here,
		// otherwise covers decoded later are never redrawn until the next full redraw.
		if (mHomeFrame != null)
			Services.getCoverpageManager().addCoverpageReadyListener(mHomeFrame);
		if (mCurrentFrame == mReaderFrame)
			ReadingStats.get(this).onResume();
		// ACTION_BATTERY_CHANGED: This is a sticky broadcast containing the charging state, level, and other information about the battery.
		Intent intent = registerReceiver(batteryChangeReceiver, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
		if (null != intent) {
			// process this Intent
			batteryChangeReceiver.onReceive(null, intent);
		}
		// ACTION_TIME_TICK: The current time has changed. Sent every minute.
		registerReceiver(timeTickReceiver, new IntentFilter(Intent.ACTION_TIME_TICK));

		activityIsRunning = true;
	}

	@Override
	protected void onSaveInstanceState(Bundle outState) {
		log.i("CoolReader.onSaveInstanceState()");
		super.onSaveInstanceState(outState);
	}

	static final boolean LOAD_LAST_DOCUMENT_ON_START = true;

	@Override
	protected void onStart() {
		log.i("CoolReader.onStart() version=" + getVersion());
		super.onStart();

		// Rovka Reader: a pending support payment gets acknowledged here; once after installing, the
		// "Supporter" badge comes back from a support kept on the Google account
		SupportBilling.finishPendingIfNeeded(this);

		//		BackgroundThread.instance().postGUI(new Runnable() {
//			public void run() {
//				// fixing font settings
//				Properties settings = mReaderView.getSettings();
//				if (SettingsManager.instance(CoolReader.this).fixFontSettings(settings)) {
//					log.i("Missing font settings were fixed");
//					mBrowser.setCoverPageFontFace(settings.getProperty(ReaderView.PROP_FONT_FACE, DeviceInfo.DEF_FONT_FACE));
//					mReaderView.setSettings(settings, null);
//				}
//			}
//		});

		if (mHomeFrame == null) {
			waitForCRDBService(() -> {
				Services.getHistory().loadFromDB(getDB(), 200);

				mHomeFrame = new CRRootView(CoolReader.this);
				Services.getCoverpageManager().addCoverpageReadyListener(mHomeFrame);
				mHomeFrame.requestFocus();

				showRootWindow();
				setSystemUiVisibility();

				notifySettingsChanged();

				showNotifications();

				isInterfaceCreated = true;
			});
		}

		// Rovka Reader: jump back into the book only if the reader was on screen; the book stays
		// loaded in the background after going back to the home screen, and a screenshot or an
		// app switch (onStop/onStart) must not open it again
		if (isBookOpened() && (mCurrentFrame == null || mCurrentFrame == mReaderFrame)) {
			showOpenedBook();
			return;
		}

		if (!isFirstStart)
			return;
		isFirstStart = false;

		if (justCreated) {
			justCreated = false;
			if (!processIntent(getIntent()))
				showLastLocation();
		}
		if (dataDirIsRemoved) {
			// show message
			org.coolreader.crengine.RovkaDialog.error(this, getString(R.string.error), getString(R.string.datadir_is_removed, Engine.getExternalSettingsDirName()), null);
		}
		if (Engine.getExternalSettingsDirName() != null) {
			setExtDataDirCreateTime(new Date());
		} else {
			setExtDataDirCreateTime(null);
		}
		stopped = false;

		log.i("CoolReader.onStart() exiting");
	}


	private boolean stopped = false;

	@Override
	protected void onStop() {
		log.i("CoolReader.onStop() entering");
		super.onStop();
		stopped = true;
		// will close book at onDestroy()
		if (CLOSE_BOOK_ON_STOP)
			mReaderView.close();

		log.i("CoolReader.onStop() exiting");
	}

	// Rovka Reader: no storage permission is requested any more (see LibraryImport)

	private static Debug.MemoryInfo info = new Debug.MemoryInfo();
	private static Field[] infoFields = Debug.MemoryInfo.class.getFields();

	private static String dumpFields(Field[] fields, Object obj) {
		StringBuilder buf = new StringBuilder();
		try {
			for (Field f : fields) {
				if (buf.length() > 0)
					buf.append(", ");
				buf.append(f.getName());
				buf.append("=");
				buf.append(f.get(obj));
			}
		} catch (Exception e) {

		}
		return buf.toString();
	}

	public static void dumpHeapAllocation() {
		Debug.getMemoryInfo(info);
		log.d("nativeHeapAlloc=" + Debug.getNativeHeapAllocatedSize() + ", nativeHeapSize=" + Debug.getNativeHeapSize() + ", info: " + dumpFields(infoFields, info));
	}


	@Override
	public void onUiPaletteChanged() {
		InterfaceTheme theme = getCurrentTheme();
		applySystemBarColors();
		if (mHomeFrame != null)
			mHomeFrame.onPaletteChange();
		if (mLibraryFrame != null && mCurrentFrame == mLibraryFrame)
			BackgroundThread.instance().postGUI(this::showLibrary);
		if (mBrowser != null)
			mBrowser.onThemeChanged();
		if (mBrowserFrame != null)
			mBrowserFrame.onThemeChanged(theme);
	}

	/**
	 * Rovka Reader: after a language switch the home screen (with the bottom bar and the library
	 * shortcuts) and the library are built again, and the library's lists get their names in the new
	 * language - before, these stayed in the old language until the app was restarted.
	 */
	@Override
	protected void onAppLanguageChanged() {
		BackgroundThread.instance().postGUI(() -> {
			if (Services.getScanner() != null)
				Services.getScanner().relabelRoots();
			if (mHomeFrame != null)
				mHomeFrame.onPaletteChange();
			if (mLibraryFrame != null && mCurrentFrame == mLibraryFrame)
				showLibrary();
		});
	}

	@Override
	public void setCurrentTheme(InterfaceTheme theme) {
		InterfaceTheme oldTheme = getCurrentTheme();
		super.setCurrentTheme(theme);
		applySystemBarColors();
		if (mHomeFrame != null)
			mHomeFrame.onThemeChange(theme);
		// the library is built again in the new colors - only on a real change: setContentView()
		// calls setCurrentTheme() too, so rebuilding every time would never stop
		if (oldTheme != theme && mLibraryFrame != null && mCurrentFrame == mLibraryFrame)
			BackgroundThread.instance().postGUI(this::showLibrary);
		if (mBrowser != null)
			mBrowser.onThemeChanged();
		if (mBrowserFrame != null)
			mBrowserFrame.onThemeChanged(theme);
		//getWindow().setBackgroundDrawable(theme.getActionBarBackgroundDrawableBrowser());
	}

	/**
	 * Rovka Reader: a deleted book disappears at once from the list on screen (the library's
	 * lists come from the database, a folder refresh does not reach them), and from the
	 * home screen and the library counts.
	 */
	/** Rovka Reader: the favorites list and count follow the favorite switch at once. */
	public void onBookFavoriteChanged(FileInfo book) {
		if (mBrowser != null)
			mBrowser.onBookFavoriteChanged(book);
		BackgroundThread.instance().postGUI(() -> {
			if (mLibraryFrame != null)
				mLibraryFrame.refreshCounts();
		}, 500);
	}

	private void onBookFileDeleted(FileInfo book) {
		if (mBrowser != null)
			mBrowser.onBookDeleted(book);
		BackgroundThread.instance().postGUI(() -> {
			if (mHomeFrame != null)
				mHomeFrame.refreshRecentBooks();
			if (mLibraryFrame != null && mCurrentFrame == mLibraryFrame)
				mLibraryFrame.refreshCounts();
		}, 800);
	}

	public void directoryUpdated(FileInfo dir, FileInfo selected) {
		if (dir == null)
			return;
		if (dir.isOPDSRoot())
			mHomeFrame.refreshOnlineCatalogs();
		else if (dir.isRecentDir())
			mHomeFrame.refreshRecentBooks();
		if (mBrowser != null)
			mBrowser.refreshDirectory(dir, selected);
	}

	public void directoryUpdated(FileInfo dir) {
		directoryUpdated(dir, null);
	}

	@Override
	public void onSettingsChanged(Properties props, Properties oldProps) {
		Properties changedProps = oldProps != null ? props.diff(oldProps) : props;
		if (mHomeFrame != null) {
			mHomeFrame.refreshOnlineCatalogs();
		}
		if (mReaderFrame != null) {
			mReaderFrame.updateSettings(props);
			if (mReaderView != null)
				mReaderView.updateSettings(props);
		}
		for (Map.Entry<Object, Object> entry : changedProps.entrySet()) {
			String key = (String) entry.getKey();
			String value = (String) entry.getValue();
			applyAppSetting(key, value);
		}
		// Show/Hide soft navbar after OptionDialog is closed.
		applyFullscreen(getWindow());
		if (!justCreated && isInterfaceCreated) {
			// Only after onStart()!
			validateSettings();
		}
	}

	/** Rovka Reader: the reader is on screen (not home / library / browser). */
	public boolean isReaderShown() {
		return mCurrentFrame != null && mCurrentFrame == mReaderFrame;
	}

	protected boolean allowLowBrightness() {
		// override to force higher brightness in non-reading mode (to avoid black screen on some devices when brightness level set to small value)
		return mCurrentFrame == mReaderFrame;
	}


	public ViewGroup getPreviousFrame() {
		return mPreviousFrame;
	}

	public boolean isPreviousFrameHome() {
		return mPreviousFrame != null && mPreviousFrame == mHomeFrame;
	}

	private void setCurrentFrame(ViewGroup newFrame) {
		if (mCurrentFrame != newFrame) {
			mPreviousFrame = mCurrentFrame;
			log.i("New current frame: " + newFrame.getClass().toString());
			mCurrentFrame = newFrame;
			setContentView(mCurrentFrame);
			mCurrentFrame.requestFocus();
			if (mCurrentFrame != mReaderFrame)
				releaseBacklightControl();
			// Rovka Reader: the "Back to reading" button belongs to the reader only
			if (mCurrentFrame != mReaderFrame)
				LinkBackPill.hide();
			else if (mReaderView != null)
				BackgroundThread.instance().postGUI(mReaderView::showLinkBackPill, 300);
			// Rovka Reader: reading statistics count only while the reader is on screen
			if (mPreviousFrame == mReaderFrame && mCurrentFrame != mReaderFrame)
				ReadingStats.get(this).onPause();
			else if (mCurrentFrame == mReaderFrame)
				ReadingStats.get(this).onResume();
			if (mCurrentFrame == mHomeFrame) {
				// update recent books
				mHomeFrame.refreshRecentBooks();
				setLastLocationRoot();
				mCurrentFrame.invalidate();
			}
			if (mCurrentFrame == mBrowserFrame) {
				// update recent books directory
				mBrowser.refreshDirectory(Services.getScanner().getRecentDir(), null);
			} else {
				if (null != mBrowser)
					mBrowser.stopCurrentScan();
			}
			onUserActivity();
		}
		applySystemBarColors();
	}

	/**
	 * Rovka Reader: status and navigation bar in the colors of the new look (also the strip
	 * behind the status bar on edge-to-edge screens), with dark or light icons as needed.
	 */
	private void applySystemBarColors() {
		try {
			org.coolreader.crengine.RovkaUi ui = org.coolreader.crengine.RovkaUi.of(this);
			boolean light = !org.coolreader.crengine.RovkaUi.isDarkTheme(this);
			android.view.Window w = getWindow();
			w.getDecorView().setBackgroundColor(ui.bg);
			w.setStatusBarColor(ui.bg);
			w.setNavigationBarColor(ui.nav);
			androidx.core.view.WindowInsetsControllerCompat c =
					new androidx.core.view.WindowInsetsControllerCompat(w, w.getDecorView());
			c.setAppearanceLightStatusBars(light);
			c.setAppearanceLightNavigationBars(light);
		} catch (Throwable e) {
			log.w("applySystemBarColors: " + e.getMessage());
		}
	}

	public void showReader() {
		runInReader(() -> {
			// do nothing
		});
	}

	public void showRootWindow() {
		if (null != mBrowser)
			mBrowser.stopCurrentScan();
		setCurrentFrame(mHomeFrame);
		if (isInterfaceCreated) {
		}
	}

	private void runInReader(final Runnable task) {
		if (null != mBrowser)
			mBrowser.stopCurrentScan();
		waitForCRDBService(() -> {
			if (mReaderFrame != null) {
				task.run();
				setCurrentFrame(mReaderFrame);
				if (mReaderView != null && mReaderView.getSurface() != null) {
					mReaderView.getSurface().setFocusable(true);
					mReaderView.getSurface().setFocusableInTouchMode(true);
					mReaderView.getSurface().requestFocus();
				} else {
					log.w("runInReader: mReaderView or mReaderView.getSurface() is null");
				}
			} else {
				mReaderView = new ReaderView(CoolReader.this, mEngine, settings());
				mReaderFrame = new ReaderViewLayout(CoolReader.this, mReaderView);
				mReaderFrame.getToolBar().setOnActionHandler(item -> {
					if (mReaderView != null)
						mReaderView.onAction(item);
					return true;
				});
				task.run();
				setCurrentFrame(mReaderFrame);
				if (mReaderView.getSurface() != null) {
					mReaderView.getSurface().setFocusable(true);
					mReaderView.getSurface().setFocusableInTouchMode(true);
					mReaderView.getSurface().requestFocus();
				}
				mReaderView.setBatteryState(initialBatteryState, initialBatteryChargeConn, initialBatteryLevel);
				mReaderView.doEngineCommand(ReaderCommand.DCMD_SET_ROTATION_INFO_FOR_AA, screenRotation);
			}
		});
	}

	public boolean isBrowserCreated() {
		return mBrowserFrame != null;
	}

	private void runInBrowser(final Runnable task) {
		waitForCRDBService(() -> {
			if (mBrowserFrame == null) {
				mBrowser = new FileBrowser(CoolReader.this, Services.getEngine(), Services.getScanner(), Services.getHistory(), settings().getBool(PROP_APP_FILE_BROWSER_HIDE_EMPTY_GENRES, false));
				mBrowser.setCoverPagesEnabled(settings().getBool(ReaderView.PROP_APP_SHOW_COVERPAGES, true));
				mBrowser.setCoverPageFontFace(settings().getProperty(ReaderView.PROP_FONT_FACE, DeviceInfo.DEF_FONT_FACE));
				mBrowser.setCoverPageSizeOption(settings().getInt(ReaderView.PROP_APP_COVERPAGE_SIZE, 1));
				mBrowser.setSortOrder(settings().getProperty(ReaderView.PROP_APP_BOOK_SORT_ORDER));
				mBrowser.setSimpleViewMode(settings().getBool(ReaderView.PROP_APP_FILE_BROWSER_SIMPLE_MODE, false));
				mBrowser.init();

				LayoutInflater inflater = LayoutInflater.from(CoolReader.this);// activity.getLayoutInflater();

				mBrowserTitleBar = inflater.inflate(R.layout.browser_status_bar, null);
				setBrowserTitle("Cool Reader browser window");

				ArrayList<ReaderAction> browserActions = ReaderAction.createList(
						ReaderAction.FILE_BROWSER_UP,
						ReaderAction.CURRENT_BOOK,
						ReaderAction.OPTIONS,
						ReaderAction.RECENT_BOOKS,
						ReaderAction.OPDS_CATALOGS,
						ReaderAction.SEARCH,
						ReaderAction.FILE_BROWSER_SORT_ORDER);
				if (isDeveloperMode())
					browserActions.add(ReaderAction.SAVE_LOGCAT);
				browserActions.add(ReaderAction.EXIT);
				mBrowserToolBar = new CRToolBar(CoolReader.this, browserActions, false);
				mBrowserToolBar.setBackgroundResource(R.drawable.ui_status_background_browser_dark);
				mBrowserToolBar.setOnActionHandler(CoolReader.this::handleBrowserAction);
				// Rovka Reader: new header + bottom navigation instead of the icon toolbar
				mBrowserFrame = new BrowserViewLayout(CoolReader.this, mBrowser, mBrowserToolBar, mBrowserTitleBar,
						createBottomNav(RovkaBottomNav.LIBRARY), CoolReader.this::showBrowserMenu);

				//					if (getIntent() == null)
//						mBrowser.showDirectory(Services.getScanner().getDownloadDirectory(), null);
			}
			task.run();
			setCurrentFrame(mBrowserFrame);
		});

	}

	public void showBrowser() {
		runInBrowser(() -> {
			// do nothing, browser is shown
		});
	}

	/** Rovka Reader: the help screen (in place of the old FB2 user manual). */
	public void showManual() {
		HelpScreen.show(this);
	}

	public static final String OPEN_FILE_PARAM = "FILE_TO_OPEN";

	public void loadDocument(final String item, final Runnable doneCallback, final Runnable errorCallback, final boolean forceSync) {
		runInReader(() -> mReaderView.loadDocument(item, forceSync ? () -> {
			if (null != doneCallback)
				doneCallback.run();
		} : doneCallback, errorCallback));
	}

	public void loadDocumentFromUri(Uri uri, Runnable doneCallback, Runnable errorCallback) {
		runInReader(() -> {
			ContentResolver contentResolver = getContentResolver();
			InputStream inputStream;
			try {
				inputStream = contentResolver.openInputStream(uri);
				// TODO: Fix this
				// Don't save the last opened document from the stream in the cloud, since we still cannot open it later in this program.
				mReaderView.loadDocumentFromStream(inputStream, uri.getPath(), doneCallback, errorCallback);
			} catch (Exception e) {
				errorCallback.run();
			}
		});
	}

	public void loadDocument(FileInfo item, boolean forceSync) {
		loadDocument(item, null, null, forceSync);
	}

	public void loadDocument(FileInfo item, Runnable doneCallback, Runnable errorCallback, boolean forceSync) {
		log.d("Activities.loadDocument(" + item.pathname + ")");
		loadDocument(item.getPathName(), doneCallback, errorCallback, forceSync);
	}

	/**
	 * When current book is opened, switch to previous book.
	 *
	 * @param errorCallback
	 */
	public void loadPreviousDocument(Runnable errorCallback) {
		BookInfo bi = Services.getHistory().getPreviousBook();
		if (bi != null && bi.getFileInfo() != null) {
			log.i("loadPreviousDocument() is called, prevBookName = " + bi.getFileInfo().getPathName());
			loadDocument(bi.getFileInfo(), null, errorCallback, true);
			return;
		}
		errorCallback.run();
	}

	public void showOpenedBook() {
		showReader();
	}

	public static final String OPEN_DIR_PARAM = "DIR_TO_OPEN";

	public void showBrowser(final FileInfo dir) {
		runInBrowser(() -> mBrowser.showDirectory(dir, null));
	}

	public void showBrowser(final String dir) {
		runInBrowser(() -> mBrowser.showDirectory(Services.getScanner().pathToFileInfo(dir), null));
	}

	// ===== Rovka Reader: browser menu and bottom navigation =====
	private boolean handleBrowserAction(ReaderAction item) {
		switch (item.cmd) {
			case DCMD_EXIT:
				//
				finish();
				break;
			case DCMD_FILE_BROWSER_ROOT:
				showRootWindow();
				break;
			case DCMD_FILE_BROWSER_UP:
				mBrowser.showParentDirectory();
				break;
			case DCMD_OPDS_CATALOGS:
				mBrowser.showOPDSRootDirectory();
				break;
			case DCMD_RECENT_BOOKS_LIST:
				mBrowser.showRecentBooks();
				break;
			case DCMD_SEARCH:
				mBrowser.showSearch(); // Rovka Reader: catalog search inside an online catalog
				break;
			case DCMD_CURRENT_BOOK:
				showCurrentBook();
				break;
			case DCMD_CURRENT_BOOK_DIRECTORY: {
				// Rovka Reader: was listed but not handled in the browser
				BookInfo last = Services.getHistory() != null ? Services.getHistory().getLastBook() : null;
				if (last != null && last.getFileInfo() != null)
					showBrowser(last.getFileInfo());
				break;
			}
			case DCMD_OPTIONS_DIALOG:
				showBrowserOptionsDialog();
				break;
			case DCMD_FILE_BROWSER_SORT_ORDER:
				mBrowser.showSortOrderMenu();
				break;
			case DCMD_SAVE_LOGCAT:
				createLogcatFile();
				break;
			default:
				// do nothing
				break;
		}
		return false;
	}

	/** The browser's menu (three dots in the header). */
	private void showBrowserMenu() {
		ArrayList<ReaderAction> actions = ReaderAction.createList(
				ReaderAction.CURRENT_BOOK,
				ReaderAction.RECENT_BOOKS,
				ReaderAction.FILE_BROWSER_SORT_ORDER);
		if (isDeveloperMode())
			actions.add(ReaderAction.SAVE_LOGCAT);
		actions.add(ReaderAction.EXIT);
		showActionsPopupMenu(actions, this::handleBrowserAction);
	}

	public RovkaBottomNav createBottomNav(int selected) {
		return new RovkaBottomNav(this, selected, this::onBottomNavTab);
	}

	private void onBottomNavTab(int tab) {
		switch (tab) {
			case RovkaBottomNav.HOME:
				showRootWindow();
				break;
			case RovkaBottomNav.LIBRARY:
				showLibrary();
				break;
			case RovkaBottomNav.CATALOGS:
				showOnlineCatalogs();
				break;
			case RovkaBottomNav.SETTINGS:
				showBrowserOptionsDialog();
				break;
		}
	}

	/** Library tab: the books added to the app, grouped (no folders - see LibraryImport). */
	public void showLibrary() {
		if (null != mBrowser)
			mBrowser.stopCurrentScan();
		waitForCRDBService(() -> {
			// built again each time: fresh counts and the current theme
			mLibraryFrame = new org.coolreader.crengine.LibraryHome(CoolReader.this);
			setCurrentFrame(mLibraryFrame);
		});
	}

	private org.coolreader.crengine.LibraryHome mLibraryFrame;

	/** Rovka Reader: books picked with "Add book" are copied into the library. */
	private void onBooksPicked(Intent data) {
		java.util.List<Uri> uris = org.coolreader.crengine.LibraryImport.urisOf(data);
		if (uris.isEmpty())
			return;
		org.coolreader.crengine.LibraryImport.importUris(this, uris, (files, added, already, unsupported, failed) -> {
			org.coolreader.crengine.RovkaSnackbar.show(this,
					org.coolreader.crengine.LibraryImport.summary(this, added, already, unsupported, failed), null, null);
			if (added + already > 0) {
				// show the books: the whole list, the new ones among them
				FileInfo all = Services.getScanner() != null ? Services.getScanner().pathToFileInfo(FileInfo.TITLE_TAG) : null;
				if (all != null)
					showDirectory(all);
			} else if (mCurrentFrame == mLibraryFrame && mLibraryFrame != null) {
				mLibraryFrame.refreshCounts();
			}
		});
	}

	/** Rovka Reader: a book opened from another app is copied into the library, then opened. */
	private void importAndOpen(final Uri uri) {
		org.coolreader.crengine.LibraryImport.importUris(this, java.util.Collections.singletonList(uri), (files, added, already, unsupported, failed) -> {
			if (!files.isEmpty()) {
				final String path = files.get(0).getAbsolutePath();
				mFileToOpenFromExt = path;
				loadDocument(path, null, () -> BackgroundThread.instance().postGUI(() -> {
					// Rovka Reader: the app's own error window
					showOpenError(path);
				}, 500), true);
			} else {
				org.coolreader.crengine.RovkaSnackbar.show(this,
						org.coolreader.crengine.LibraryImport.summary(this, added, already, unsupported, failed), null, null);
			}
		});
	}

	public void showRecentBooks() {
		log.d("Activities.showRecentBooks() is called");
		runInBrowser(() -> mBrowser.showRecentBooks());
	}

	public void showOnlineCatalogs() {
		log.d("Activities.showOnlineCatalogs() is called");
		runInBrowser(() -> mBrowser.showOPDSRootDirectory());
	}

	public void showDirectory(FileInfo path) {
		log.d("Activities.showDirectory(" + path + ") is called");
		showBrowser(path);
	}

	public void showCatalog(final FileInfo path) {
		log.d("Activities.showCatalog(" + path + ") is called");
		runInBrowser(() -> mBrowser.showCatalogFromOutside(path));
	}


	public void setBrowserTitle(String title) {
		if (mBrowserFrame != null)
			mBrowserFrame.setBrowserTitle(title);
	}

	public void setBrowserProgressStatus(boolean enable) {
		if (mBrowserFrame != null)
			mBrowserFrame.setBrowserProgressStatus(enable);
	}


	// Dictionary support


	public void findInDictionary(String s) {
		if (s != null && s.length() != 0) {
			int start, end;

			// Skip over non-letter characters at the beginning and end of the search string
			for (start = 0; start < s.length(); start++)
				if (Character.isLetterOrDigit(s.charAt(start)))
					break;
			for (end = s.length() - 1; end >= start; end--)
				if (Character.isLetterOrDigit(s.charAt(end)))
					break;

			if (end > start) {
				final String pattern = s.substring(start, end + 1);

				BackgroundThread.instance().postBackground(() -> BackgroundThread.instance()
						.postGUI(() -> findInDictionaryInternal(pattern), 100));
			}
		}
	}

	private void findInDictionaryInternal(String s) {
		log.d("lookup in dictionary: " + s);
		try {
			mDictionaries.findInDictionary(s);
		} catch (DictionaryException e) {
			showToast(e.getMessage());
		}
	}

	public void showDictionary() {
		findInDictionaryInternal(null);
	}

	@Override
	protected void onActivityResult(int requestCode, int resultCode, Intent intent) {
		try {
			mDictionaries.onActivityResult(requestCode, resultCode, intent);
		} catch (DictionaryException e) {
			showToast(e.getMessage());
		}

		if (requestCode == REQUEST_CODE_OPEN_DOCUMENT_TREE) {
			if (resultCode == Activity.RESULT_OK) {
				switch (mOpenDocumentTreeCommand) {
					case ODT_CMD_SAVE_LOGCAT:
						if (mOpenDocumentTreeArg != null) {
							Uri uri = intent.getData();
							if (null != uri) {
								Uri docFolderUri = DocumentsContractWrapper.buildDocumentUriUsingTree(uri);
								if (null != docFolderUri) {
									Uri fileUri = DocumentsContractWrapper.createFile(this, docFolderUri, "text/x-log", mOpenDocumentTreeArg.filename);
									if (null != fileUri) {
										try {
											OutputStream ostream = getContentResolver().openOutputStream(fileUri);
											if (null != ostream) {
												saveLogcat(mOpenDocumentTreeArg.filename, ostream);
												ostream.close();
											} else {
												log.e("logcat: failed to open stream!");
											}
										} catch (Exception e) {
											log.e("logcat: " + e);
										}
									} else {
										log.e("logcat: can't create file!");
									}
								}
							} else {
								log.d("logcat creation canceled by user");
							}
						}
						break;
				}
				mOpenDocumentTreeArg = null;
			}
		} //if (requestCode == REQUEST_CODE_OPEN_DOCUMENT_TREE)
		if (requestCode == org.coolreader.crengine.LibraryImport.REQUEST_CODE) {
			if (resultCode == Activity.RESULT_OK)
				onBooksPicked(intent);
		}
		if (requestCode == REQUEST_CODE_BACKUP_CREATE || requestCode == REQUEST_CODE_BACKUP_OPEN) {
			BackupManager.Callback<Uri> cb = mBackupFileCallback;
			mBackupFileCallback = null;
			Uri uri = (resultCode == Activity.RESULT_OK && intent != null) ? intent.getData() : null;
			if (cb != null && uri != null)
				cb.onResult(uri);
		}
	}

	// Rovka Reader: backup and restore
	private BackupManager.Callback<Uri> mBackupFileCallback;

	public void showBackupDialog() {
		new BackupDialog(this).show();
	}

	/** Lets the user choose where the backup file goes (phone, SD card, Google Drive...). */
	public void pickBackupTarget(String fileName, BackupManager.Callback<Uri> cb) {
		Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
		intent.addCategory(Intent.CATEGORY_OPENABLE);
		intent.setType("application/octet-stream");
		intent.putExtra(Intent.EXTRA_TITLE, fileName);
		startBackupPicker(intent, REQUEST_CODE_BACKUP_CREATE, cb);
	}

	/** Rovka Reader: lets the user choose where to save a text file (e.g. exported bookmarks). */
	public void pickTextTarget(String fileName, BackupManager.Callback<Uri> cb) {
		Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
		intent.addCategory(Intent.CATEGORY_OPENABLE);
		intent.setType("text/plain");
		intent.putExtra(Intent.EXTRA_TITLE, fileName);
		startBackupPicker(intent, REQUEST_CODE_BACKUP_CREATE, cb);
	}

	/** Lets the user choose a backup file to restore. */
	public void pickBackupSource(BackupManager.Callback<Uri> cb) {
		Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
		intent.addCategory(Intent.CATEGORY_OPENABLE);
		intent.setType("*/*");
		startBackupPicker(intent, REQUEST_CODE_BACKUP_OPEN, cb);
	}

	private void startBackupPicker(Intent intent, int requestCode, BackupManager.Callback<Uri> cb) {
		mBackupFileCallback = cb;
		try {
			startActivityForResult(intent, requestCode);
		} catch (Exception e) {
			mBackupFileCallback = null;
			log.e("no file picker", e);
			showToast(R.string.backup_no_picker);
		}
	}

	/** After a restore: the recent books, catalogs and home screen show the restored data. */
	public void onBackupRestored() {
		Services.getHistory().loadFromDB(getDB(), 200);
		getDB().sync(() -> {
			if (mHomeFrame != null) {
				mHomeFrame.refreshRecentBooks();
				mHomeFrame.refreshOnlineCatalogs();
			}
		});
		refreshOPDSRootDirectory(false);
	}

	public void setDict(String id) {
		mDictionaries.setDict(id);
	}

	public void setDict2(String id) {
		mDictionaries.setDict2(id);
	}

	public void setToolbarAppearance(String id) {
		mOptionAppearance = id;
	}

	public String getToolbarAppearance() {
		return mOptionAppearance;
	}

	public void showAboutDialog() {
		AboutDialog dlg = new AboutDialog(this);
		dlg.show();
	}



	public void initTTS(TTSControlServiceAccessor.Callback callback) {
		// Rovka Reader: no phone state tracking (READ_PHONE_STATE removed).
		// TTS pauses on incoming calls through audio focus (TTSControlService).

		showToast(R.string.tts_initializing);
		if (null == ttsControlServiceAccessor)
			ttsControlServiceAccessor = new TTSControlServiceAccessor(this);
		ttsControlServiceAccessor.bind(ttsbinder -> {
			ttsbinder.initTTS(ttsEnginePackage, new OnTTSCreatedListener() {
				@Override
				public void onCreated() {
					if (null != callback)
						callback.run(ttsControlServiceAccessor);
				}

				@Override
				public void onFailed() {
					BackgroundThread.instance().executeGUI(() -> showToast("Cannot initialize TTS"));
				}

				@Override
				public void onTimedOut() {
					// TTS engine init hangs, remove it from settings
					log.e("TTS engine \"" + ttsEnginePackage + "\" init failure, disabling!");
					BackgroundThread.instance().executeGUI(() -> {
						showToast(R.string.tts_init_failure, ttsEnginePackage);
						setSetting(PROP_APP_TTS_ENGINE, "", false);
						ttsEnginePackage = "";
						try {
							mReaderView.getTTSToolbar().stopAndClose();
						} catch (Exception ignored) {}
					});
				}
			});
		});
	}

	/** Rovka Reader: the settings screen (the old OptionsDialog is removed). */
	public void showOptionsDialog() {
		BackgroundThread.instance().executeGUI(() -> SettingsScreen.show(CoolReader.this));
	}

	public void updateCurrentPositionStatus(FileInfo book, Bookmark position, PositionProperties props) {
		mReaderFrame.getStatusBar().updateCurrentPositionStatus(book, position, props);
	}


	@Override
	protected void setDimmingAlpha(int dimmingAlpha) {
		if (mReaderView != null)
			mReaderView.setDimmingAlpha(dimmingAlpha);
	}

	public void showReaderMenu() {
		//
		if (mReaderFrame != null) {
			mReaderFrame.showMenu();
		}
	}


	public void sendBookFragment(BookInfo bookInfo, String text) {
		final Intent emailIntent = new Intent(android.content.Intent.ACTION_SEND);
		emailIntent.setType("text/plain");
		emailIntent.putExtra(android.content.Intent.EXTRA_SUBJECT, bookInfo.getFileInfo().getAuthors() + " " + bookInfo.getFileInfo().getTitle());
		emailIntent.putExtra(android.content.Intent.EXTRA_TEXT, text);
		startActivity(Intent.createChooser(emailIntent, null));
	}

	public void showBookmarksDialog() {
		BackgroundThread.instance().executeGUI(() -> {
			// Rovka Reader: the new bookmarks screen
			BookmarksScreen.show(CoolReader.this, mReaderView);
		});
	}

	public void openURL(String url) {
		try {
			Intent i = new Intent(Intent.ACTION_VIEW);
			i.setData(Uri.parse(url));
			startActivity(i);
		} catch (Exception e) {
			log.e("Exception " + e + " while trying to open URL " + url);
			showToast("Cannot open URL " + url);
		}
	}


	public boolean isBookOpened() {
		if (mReaderView == null)
			return false;
		return mReaderView.isBookLoaded();
	}

	public void closeBookIfOpened(FileInfo book) {
		if (mReaderView == null)
			return;
		mReaderView.closeIfOpened(book);
	}

	/** Rovka Reader: the name shown in a delete question. */
	private static String itemName(FileInfo item) {
		if (item == null)
			return null;
		if (item.title != null && item.title.trim().length() > 0)
			return "„" + item.title.trim() + "”";
		String n = item.getFileNameToDisplay();
		return n != null ? "„" + n + "”" : null;
	}

	public void askDeleteBook(final FileInfo item) {
		askDeleteConfirmation(R.string.win_title_confirm_book_delete, itemName(item), () -> {
			closeBookIfOpened(item);
			FileInfo file = Services.getScanner().findFileInTree(item);
			if (file == null)
				file = item;
			final FileInfo finalFile = file;
			// Rovka Reader: a book whose file is already gone (e.g. it was in a folder the app can no
			// longer reach) is still taken off the library
			if (file.deleteFile() || !file.exists()) {
				onBookFileDeleted(item);
				waitForCRDBService(() -> {
					Services.getHistory().removeBookInfo(getDB(), finalFile, true, true);
					BackgroundThread.instance().postGUI(() -> directoryUpdated(finalFile.parent, null), 700);
				});
			} else {
				// Rovka Reader: the books are in the app's own folder - no SD card document tree any more
				showToast(R.string.could_not_delete_file, file);
			}
		});
	}

	public void askDeleteRecent(final FileInfo item) {
		askDeleteConfirmation(R.string.win_title_confirm_history_record_delete, itemName(item), () -> waitForCRDBService(() -> {
			Services.getHistory().removeBookInfo(getDB(), item, true, false);
			directoryUpdated(Services.getScanner().createRecentRoot());
		}));
	}

	public void askDeleteCatalog(final FileInfo item) {
		askDeleteConfirmation(R.string.win_title_confirm_catalog_delete, itemName(item), () -> {
			if (item != null && item.isOPDSDir()) {
				waitForCRDBService(() -> {
					getDB().removeOPDSCatalog(item.id);
					directoryUpdated(Services.getScanner().createOPDSRoot());
				});
			}
		});
	}

	public void createLogcatFile() {
		final SimpleDateFormat format = new SimpleDateFormat("'cr3-'yyyy-MM-dd_HH_mm_ss'.log'", Locale.US);
		FileInfo dir = Services.getScanner().getSharedDownloadDirectory();
		if (null == dir) {
			log.d("logcat: no access to download directory, opening document tree...");
			askConfirmation(R.string.confirmation_select_folder_for_log, () -> {
				mOpenDocumentTreeCommand = ODT_CMD_SAVE_LOGCAT;
				mOpenDocumentTreeArg = new FileInfo(format.format(new Date()));
				Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
				startActivityForResult(intent, REQUEST_CODE_OPEN_DOCUMENT_TREE);
			});
		} else {
			try {
				File outputFile = new File(dir.pathname, format.format(new Date()));
				FileOutputStream ostream = new FileOutputStream(outputFile);
				saveLogcat(outputFile.getCanonicalPath(), ostream);
			} catch (Exception e) {
				log.e("createLogcatFile: " + e);
			}
		}
	}

	private void saveLogcat(String fileName, OutputStream ostream) {
		Date since = getLastLogcatDate();
		Date now = new Date();
		if (LogcatSaver.saveLogcat(since, ostream)) {
			setLastLogcatDate(now);
			log.i("logcat saved to file " + fileName);
			//showToast("Logcat saved to " + fileName);
			showMessage(getString(R.string.win_title_log), getString(R.string.notice_log_saved_to_, fileName));
		} else {
			log.e("Failed to save logcat to " + fileName);
			showToast("Failed to save logcat to " + fileName);
		}
	}

	public void saveSetting(String name, String value) {
		if (mReaderView != null)
			mReaderView.saveSetting(name, value);
	}

	public void editBookInfo(final FileInfo currDirectory, final FileInfo item) {
		waitForCRDBService(() -> Services.getHistory().getOrCreateBookInfo(getDB(), item, bookInfo -> {
			if (bookInfo == null)
				bookInfo = new BookInfo(item);
			// Rovka Reader: the book data form as a bottom sheet
			LibrarySheets.editBook(CoolReader.this, currDirectory, bookInfo, currDirectory != null && currDirectory.isRecentDir());
		}));
	}

	public void editOPDSCatalog(FileInfo opds) {
		if (opds == null) {
			opds = new FileInfo();
			opds.isDirectory = true;
			opds.pathname = FileInfo.OPDS_DIR_PREFIX + "http://";
			opds.filename = "New Catalog";
			opds.isListed = true;
			opds.isScanned = true;
			opds.parent = Services.getScanner().getOPDSRoot();
		}
		// Rovka Reader: the catalog form as a bottom sheet
		LibrarySheets.editCatalog(CoolReader.this, opds, () -> refreshOPDSRootDirectory(true));
	}

	public void refreshOPDSRootDirectory(boolean showInBrowser) {
		if (mBrowser != null)
			mBrowser.refreshOPDSRootDirectory(showInBrowser);
		if (mHomeFrame != null)
			mHomeFrame.refreshOnlineCatalogs();
	}


	private SharedPreferences mPreferences;
	private final static String BOOK_LOCATION_PREFIX = "@book:";
	private final static String DIRECTORY_LOCATION_PREFIX = "@dir:";

	/** Rovka Reader: a change of a book's marks (reading state, rating, favorite). */
	public interface BookChange {
		void apply(FileInfo f);
	}

	/**
	 * Rovka Reader: reading state, rating or favorite set on the book details: applied to every copy
	 * in memory (list item, history, the open book - a later save of those would write the old value
	 * back), saved at once, the statistics and the lists follow.
	 */
	public void updateBookMarks(FileInfo book, BookChange change) {
		if (book == null || book.getPathName() == null)
			return;
		final String path = book.getPathName();
		final int oldState = book.getReadingState();
		final boolean oldFav = book.isFavorite();
		change.apply(book);
		BookInfo bi = Services.getHistory() != null ? Services.getHistory().getBookInfo(path) : null;
		if (bi != null && bi.getFileInfo() != null && bi.getFileInfo() != book)
			change.apply(bi.getFileInfo());
		FileInfo open = mReaderView != null && mReaderView.getBookInfo() != null ? mReaderView.getBookInfo().getFileInfo() : null;
		if (open != null && open != book && path.equals(open.getPathName()))
			change.apply(open);
		final int state = book.getReadingState(), rate = book.getRate();
		final boolean fav = book.isFavorite();
		log.i("book marks: " + path + " state=" + state + " rate=" + rate + " fav=" + fav);
		waitForCRDBService(() -> getDB().setBookMarks(path, state, rate, fav));
		if ((state == FileInfo.STATE_FINISHED) != (oldState == FileInfo.STATE_FINISHED))
			ReadingStats.get(this).setFinished(book, state == FileInfo.STATE_FINISHED);
		if (mBrowser != null) {
			if (fav != oldFav)
				mBrowser.onBookFavoriteChanged(book);
			mBrowser.onBookMarksChanged();
		}
		BackgroundThread.instance().postGUI(() -> {
			if (mLibraryFrame != null)
				mLibraryFrame.refreshCounts();
			if (mHomeFrame != null)
				mHomeFrame.refreshRecentBooks();
		}, 500);
	}

	private static final String PREF_FINISHED_SYNCED = "rovka_finished_synced_v1";

	/** Rovka Reader: books finished in the statistics get the "finished" reading state (and lose it when unmarked). */
	private void syncFinishedState(java.util.List<String> paths, boolean finished, Runnable done) {
		if (paths == null || paths.isEmpty()) {
			if (done != null)
				done.run();
			return;
		}
		log.i("sync finished state: " + paths.size() + " book(s) -> " + finished);
		ReaderView rv = getReaderView();
		FileInfo open = rv != null && rv.getBookInfo() != null ? rv.getBookInfo().getFileInfo() : null;
		for (String p : paths) {
			BookInfo bi = Services.getHistory() != null ? Services.getHistory().getBookInfo(p) : null;
			if (bi != null)
				applyFinished(bi.getFileInfo(), finished);
			if (open != null && p.equals(open.getPathName()))
				applyFinished(open, finished);
		}
		waitForCRDBService(() -> getDB().setFinishedState(paths, finished, done));
	}

	private static void applyFinished(FileInfo fi, boolean finished) {
		if (fi == null)
			return;
		if (finished)
			fi.setReadingState(FileInfo.STATE_FINISHED);
		else if (fi.getReadingState() == FileInfo.STATE_FINISHED)
			fi.setReadingState(FileInfo.STATE_READING);
	}

	private SharedPreferences getPrefs() {
		if (mPreferences == null)
			mPreferences = getSharedPreferences(PREF_FILE, 0);
		return mPreferences;
	}

	public void setLastBook(String path) {
		setLastLocation(BOOK_LOCATION_PREFIX + path);
	}

	public void setLastDirectory(String path) {
		setLastLocation(DIRECTORY_LOCATION_PREFIX + path);
	}

	public void setLastLocationRoot() {
		setLastLocation(FileInfo.ROOT_DIR_TAG);
	}

	/**
	 * Store last location - to resume after program restart.
	 *
	 * @param location is file name, directory, or special folder tag
	 */
	public void setLastLocation(String location) {
		try {
			String oldLocation = getPrefs().getString(PREF_LAST_LOCATION, null);
			if (oldLocation != null && oldLocation.equals(location))
				return; // not changed
			SharedPreferences.Editor editor = getPrefs().edit();
			editor.putString(PREF_LAST_LOCATION, location);
			editor.commit();
		} catch (Exception e) {
			// ignore
		}
	}

	private static final int NOTIFICATION_READER_MENU_MASK = 0x01;
	private static final int NOTIFICATION_LOGCAT_MASK = 0x02;
	private static final int NOTIFICATION_MASK_ALL = NOTIFICATION_READER_MENU_MASK |
			NOTIFICATION_LOGCAT_MASK;

	public void setLastNotificationMask(int notificationId) {
		try {
			SharedPreferences.Editor editor = getPrefs().edit();
			editor.putInt(PREF_LAST_NOTIFICATION_MASK, notificationId);
			editor.commit();
		} catch (Exception e) {
			// ignore
		}
	}

	public int getLastNotificationMask() {
		int res = getPrefs().getInt(PREF_LAST_NOTIFICATION_MASK, 0);
		log.i("getLastNotification() = " + res);
		return res;
	}


	/** Rovka Reader: a book could not be opened - the file name only, then the home screen. */
	private void showOpenError(String path) {
		String name = path;
		if (name != null) {
			int slash = name.lastIndexOf('/');
			if (slash >= 0 && slash < name.length() - 1)
				name = name.substring(slash + 1);
		}
		org.coolreader.crengine.RovkaDialog.error(this, getString(R.string.rd_open_failed_title),
				getString(R.string.rd_open_failed_text, name), this::showRootWindow);
	}

	public void showNotifications() {
		// Rovka Reader: the two old first-start notices (Android 3/4 menu key, log saving) are
		// not shown any more - the reader menu is a tap in the middle, log saving is for developers
		setLastNotificationMask(getLastNotificationMask() | NOTIFICATION_MASK_ALL);
		if (true)
			return;
		int lastNoticeMask = getLastNotificationMask();
		if ((lastNoticeMask & NOTIFICATION_MASK_ALL) == NOTIFICATION_MASK_ALL)
			return;
		if ((lastNoticeMask & NOTIFICATION_READER_MENU_MASK) == 0) {
			notification1();
			return;
		}
		if ((lastNoticeMask & NOTIFICATION_LOGCAT_MASK) == 0) {
			notification2();
		}
	}

	public void notification1() {
		if (hasHardwareMenuKey())
			return; // don't show notice if hard key present
		showNotice(R.string.note1_reader_menu,
				R.string.dlg_button_yes, () -> {
					setSetting(PROP_TOOLBAR_LOCATION, String.valueOf(VIEWER_TOOLBAR_SHORT_SIDE), false);
					setLastNotificationMask(getLastNotificationMask() | NOTIFICATION_READER_MENU_MASK);
					showNotifications();
				},
				R.string.dlg_button_no, () -> {
					setSetting(PROP_TOOLBAR_LOCATION, String.valueOf(VIEWER_TOOLBAR_NONE), false);
					setLastNotificationMask(getLastNotificationMask() | NOTIFICATION_READER_MENU_MASK);
					showNotifications();
				}
		);
	}

	public void notification2() {
		showNotice(R.string.note2_logcat,
				() -> {
					setLastNotificationMask(getLastNotificationMask() | NOTIFICATION_LOGCAT_MASK);
					showNotifications();
				}
		);
	}

	/**
	 * Get last stored location.
	 *
	 * @return
	 */
	private String getLastLocation() {
		String res = getPrefs().getString(PREF_LAST_LOCATION, null);
		if (res == null) {
			// import last book value from previous releases
			res = getPrefs().getString(PREF_LAST_BOOK, null);
			if (res != null) {
				res = BOOK_LOCATION_PREFIX + res;
				try {
					getPrefs().edit().remove(PREF_LAST_BOOK).commit();
				} catch (Exception e) {
					// ignore
				}
			}
		}
		log.i("getLastLocation() = " + res);
		return res;
	}

	/**
	 * Open location - book, root view, folder...
	 */
	public void showLastLocation() {
		String location = getLastLocation();
		if (location == null)
			location = FileInfo.ROOT_DIR_TAG;
		if (location.startsWith(BOOK_LOCATION_PREFIX)) {
			location = location.substring(BOOK_LOCATION_PREFIX.length());
			final String bookPath = location;	// final: used in the error callback
			loadDocument(location, null, () -> BackgroundThread.instance().postGUI(() -> {
				// if document not loaded show error & then root window
				// Rovka Reader: the app's own error window
				showOpenError(bookPath);
			}, 1000), false);
			return;
		}
		if (location.startsWith(DIRECTORY_LOCATION_PREFIX)) {
			location = location.substring(DIRECTORY_LOCATION_PREFIX.length());
			showBrowser(location);
			return;
		}
		if (location.equals(FileInfo.RECENT_DIR_TAG)) {
			showBrowser(location);
			return;
		}
		// TODO: support other locations as well
		showRootWindow();
	}

	public void setExtDataDirCreateTime(Date d) {
		try {
			SharedPreferences.Editor editor = getPrefs().edit();
			editor.putLong(PREF_EXT_DATADIR_CREATETIME, (null != d) ? d.getTime() : 0);
			editor.commit();
		} catch (Exception e) {
			// ignore
		}
	}

	public long getExtDataDirCreateTime() {
		long res = getPrefs().getLong(PREF_EXT_DATADIR_CREATETIME, 0);
		log.i("getExtDataDirCreateTime() = " + res);
		return res;
	}

	private Date getLastLogcatDate() {
		long dateMillis = getPrefs().getLong(PREF_LAST_LOGCAT, 0);
		return new Date(dateMillis);
	}

	private void setLastLogcatDate(Date date) {
		SharedPreferences.Editor editor = getPrefs().edit();
		editor.putLong(PREF_LAST_LOGCAT, date.getTime());
		editor.commit();
	}

	public void showCurrentBook() {
		BookInfo bi = Services.getHistory().getLastBook();
		if (bi != null)
			loadDocument(bi.getFileInfo(), false);
	}

}
