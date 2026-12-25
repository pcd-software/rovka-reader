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
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.coolreader.R;

import static org.coolreader.crengine.SupportDialog.box;
import static org.coolreader.crengine.SupportDialog.text;

/**
 * Rovka Reader: the app's own question and message window in place of the grey system dialogs -
 * an icon, the question, an optional explanation, and two pill buttons (red for deleting).
 * Also the button helpers the small sheets share.
 */
public final class RovkaDialog {

	public static final int DANGER_LIGHT = 0xFFB3261E, DANGER_DARK = 0xFFF2A39A;

	private RovkaDialog() {
	}

	/** A question with two buttons. title may be null (then the question is the title). */
	public static void confirm(BaseActivity a, String title, String message, String okLabel, String cancelLabel,
							   boolean danger, Runnable ok, Runnable cancel) {
		show(a, title, message, okLabel, cancelLabel, danger, danger ? R.drawable.rovka_rm_delete : R.drawable.rovka_rd_question, true, ok, cancel);
	}

	/** Something went wrong (e.g. a book cannot be opened): a red "!" and one OK button; closed runs after. */
	public static void error(BaseActivity a, String title, String message, Runnable closed) {
		show(a, title, message, a.getString(R.string.rd_ok), null, true, R.drawable.rovka_rd_error, true, closed, closed);
	}

	/**
	 * A notice that needs an answer: two buttons, not closed by tapping outside or Back
	 * (e.g. settings that would leave no way to the reader menu).
	 */
	public static void notice(BaseActivity a, String title, String message, String okLabel, String otherLabel,
							  Runnable ok, Runnable other) {
		show(a, title, message, okLabel, otherLabel, false, R.drawable.rovka_rd_info, false, ok, other);
	}

	private static void show(BaseActivity a, String title, String message, String okLabel, String cancelLabel,
							 boolean danger, int iconRes, boolean cancelable, Runnable ok, Runnable cancel) {
		RovkaUi ui = RovkaUi.of(a);
		Dialog d = new Dialog(a);
		d.requestWindowFeature(Window.FEATURE_NO_TITLE);
		final boolean[] answered = { false };

		LinearLayout card = box(a, true);
		card.setPadding(ui.dp(22), ui.dp(24), ui.dp(22), ui.dp(18));
		card.setBackground(ui.rounded(ui.surface, 26));

		int dangerColor = ui.isDark() ? DANGER_DARK : DANGER_LIGHT;
		LinearLayout circle = box(a, false);
		circle.setGravity(Gravity.CENTER);
		GradientDrawable bg = new GradientDrawable();
		bg.setShape(GradientDrawable.OVAL);
		bg.setColor(danger ? (ui.isDark() ? 0xFF4A2724 : 0xFFFBE3E0) : ui.accentSoft);
		circle.setBackground(bg);
		ImageView icon = new ImageView(a);
		icon.setImageResource(iconRes);
		icon.setColorFilter(danger ? dangerColor : ui.accent);
		circle.addView(icon, new LinearLayout.LayoutParams(ui.dp(24), ui.dp(24)));
		LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48));
		clp.bottomMargin = ui.dp(14);
		card.addView(circle, clp);

		String head = title != null ? title : message;
		String body = title != null ? message : null;
		TextView t = text(a, head, 19, ui.ink, true);
		t.setLineSpacing(0, 1.1f);
		card.addView(t);
		if (body != null && body.length() > 0) {
			TextView m = text(a, body, 14, ui.muted, false);
			m.setLineSpacing(0, 1.25f);
			m.setPadding(0, ui.dp(8), 0, 0);
			card.addView(m);
		}

		LinearLayout buttons = box(a, false);
		buttons.setPadding(0, ui.dp(20), 0, 0);
		if (cancelLabel != null) {
			TextView c = secondaryButton(a, ui, cancelLabel);
			c.setOnClickListener(v -> d.dismiss());
			LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ui.dp(46), 1f);
			lp.rightMargin = ui.dp(10);
			buttons.addView(c, lp);
		}
		TextView o = primaryButton(a, ui, okLabel, danger && cancelLabel != null ? dangerColor : ui.accent);
		o.setOnClickListener(v -> {
			answered[0] = true;
			d.dismiss();
			if (ok != null)
				ok.run();
		});
		buttons.addView(o, new LinearLayout.LayoutParams(0, ui.dp(46), 1f));
		card.addView(buttons);

		d.setContentView(card);
		if (!cancelable) {
			d.setCancelable(false);
			d.setCanceledOnTouchOutside(false);
		}
		d.setOnDismissListener(x -> {
			if (!answered[0] && cancel != null)
				cancel.run();
		});
		Window w = d.getWindow();
		if (w != null) {
			w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
			int width = Math.min(a.getResources().getDisplayMetrics().widthPixels - ui.dp(56), ui.dp(400));
			w.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
		}
		d.show();
	}

	public static void message(BaseActivity a, String title, String message) {
		confirm(a, title, message, a.getString(R.string.rd_ok), null, false, null, null);
	}

	// ===== shared buttons =====

	static TextView primaryButton(BaseActivity a, RovkaUi ui, String label, int color) {
		TextView b = text(a, label, 15, ui.isDark() && color != ui.accent ? 0xFF1C1B19 : ui.onAccent, true);
		b.setGravity(Gravity.CENTER);
		b.setSingleLine(true);
		b.setBackground(ui.clickable(color, 24));
		b.setClickable(true);
		b.setFocusable(true);
		return b;
	}

	static TextView secondaryButton(BaseActivity a, RovkaUi ui, String label) {
		TextView b = text(a, label, 15, ui.ink, true);
		b.setGravity(Gravity.CENTER);
		b.setSingleLine(true);
		b.setBackground(ui.outlined(24));
		b.setForeground(ui.clickable(Color.TRANSPARENT, 24));
		b.setClickable(true);
		b.setFocusable(true);
		return b;
	}
}
