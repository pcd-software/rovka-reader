/*
 * Rovka Reader
 * Copyright (C) 2026 pcd
 *
 * This program is free software: you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package org.coolreader.crengine;

import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;

import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import org.coolreader.R;

/**
 * Rovka Reader: the floating "Back to reading" button shown after jumping to a footnote or to the notes
 * page of the book. It stays until it is tapped, the back key is used, or the reader is left.
 */
public class LinkBackPill {

	private static PopupWindow sCurrent;

	public static void show(BaseActivity a, Runnable onBack) {
		try {
			if (a == null || a.isFinishing())
				return;
			View anchor = a.getWindow().getDecorView();
			if (anchor.getWindowToken() == null)
				return;
			hide();
			RovkaUi ui = RovkaUi.of(a);
			LinearLayout pill = new LinearLayout(a);
			pill.setGravity(Gravity.CENTER_VERTICAL);
			pill.setPadding(ui.dp(18), 0, ui.dp(22), 0);
			pill.setMinimumHeight(ui.dp(48));
			pill.setBackground(ui.clickable(ui.accent, 24));
			pill.setElevation(ui.dp(6));
			pill.setClickable(true);
			pill.setFocusable(true);
			ImageView icon = new ImageView(a);
			icon.setImageResource(R.drawable.rovka_rm_back);
			icon.setColorFilter(ui.onAccent);
			pill.addView(icon, new LinearLayout.LayoutParams(ui.dp(18), ui.dp(18)));
			TextView t = new TextView(a);
			t.setText(R.string.fn_back);
			t.setTextSize(15);
			t.setTextColor(ui.onAccent);
			t.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
			t.setPadding(ui.dp(10), 0, 0, 0);
			pill.addView(t);
			pill.setContentDescription(a.getString(R.string.fn_back));

			int navBottom = 0;
			WindowInsetsCompat insets = ViewCompat.getRootWindowInsets(anchor);
			if (insets != null)
				navBottom = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom;
			FrameLayout holder = new FrameLayout(a);
			holder.setPadding(ui.dp(16), ui.dp(8), ui.dp(16), ui.dp(28) + navBottom);
			FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
			plp.gravity = Gravity.CENTER_HORIZONTAL;
			holder.addView(pill, plp);

			final PopupWindow w = new PopupWindow(a);
			pill.setOnClickListener(v -> {
				hide();
				if (onBack != null)
					onBack.run();
			});
			w.setContentView(holder);
			w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
			w.setWidth(ViewGroup.LayoutParams.WRAP_CONTENT);
			w.setHeight(ViewGroup.LayoutParams.WRAP_CONTENT);
			w.setFocusable(false);
			w.setOutsideTouchable(false);
			w.setAnimationStyle(android.R.style.Animation_Toast);
			w.showAtLocation(anchor, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL, 0, 0);
			sCurrent = w;
		} catch (Exception e) {
			L.e("link back pill", e);
		}
	}

	public static boolean isShown() {
		return sCurrent != null;
	}

	public static void hide() {
		PopupWindow w = sCurrent;
		sCurrent = null;
		if (w != null) {
			try {
				w.dismiss();
			} catch (Exception e) {
				// the window may be gone already
			}
		}
	}
}
