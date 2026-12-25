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

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.Interpolator;
import android.view.animation.LinearInterpolator;
import android.view.animation.PathInterpolator;

import androidx.core.graphics.PathParser;

/**
 * Rovka Reader: a bouquet of three Székely folk tulips next to the "Rovka" title on the home screen.
 * It opens once when the app starts (if switched on in the settings): the stems grow, the leaves
 * unfold, the buds appear and open. A tap plays it again; a long press shows where the name comes from.
 * Drawn in the 96 x 70 units of the design (x -6..90, y -2..68).
 */
public class TulipView extends View {

	private static final float VB_X = -6f, VB_Y = -2f, VB_W = 96f, VB_H = 70f;
	private static final long DURATION = 1900;

	/** the startup animation runs once per app run */
	private static boolean sPlayedThisRun;

	// --- shapes (design units) ---
	private static final String HEAD = "M20 23 C23 28.5 32 28.5 32 20 C32 14 30 9.5 33.5 4.5 C29 6.5 26 9 24.8 12.5 C24.2 7.5 22.5 3.5 20 0.5 C17.5 3.5 15.8 7.5 15.2 12.5 C14 9 11 6.5 6.5 4.5 C10 9.5 8 14 8 20 C8 28.5 17 28.5 20 23 Z";
	private static final String HEAD_LINES = "M15.2 12.5 C14.8 18 16.5 21 20 23 M24.8 12.5 C25.2 18 23.5 21 20 23";
	private static final String[] STEMS = {
			"M41 66 C40 53 35 43 22.5 38",		// left
			"M43 66 C44 53 49 43 61.5 38",		// right
			"M42 66 C38.5 50 45.5 37 42 25" };	// middle
	private static final float[] STEM_WIDTH = { 2.2f, 2.2f, 2.4f };
	private static final float[] STEM_DELAY = { 0.12f, 0.12f, 0f };
	private static final String[] LEAVES = {
			"M36.5 50 C30 53.5 23.5 52.5 19 47 C26 45.5 32 46.5 36.5 50 Z",
			"M47.5 50 C54 53.5 60.5 52.5 65 47 C58 45.5 52 46.5 47.5 50 Z",
			"M41 47 C35 45 31.5 40 31 33 C36.5 36 40 40.5 41 47 Z",
			"M43.3 38 C49 35.5 52 30.5 52.5 24.5 C47.5 27.5 44.2 32 43.3 38 Z" };
	/** the point each leaf grows from */
	private static final float[][] LEAF_PIVOT = { { 36.5f, 50f }, { 47.5f, 50f }, { 41f, 47f }, { 43.3f, 38f } };
	private static final float[] LEAF_DELAY = { 0.45f, 0.45f, 0.35f, 0.4f };
	/** heads: translate x, y, rotation (around 20,24), bud delay */
	private static final float[][] HEADS = { { 2f, 13f, -16f, 0.75f }, { 42f, 13f, 16f, 0.75f }, { 22f, 0f, 0f, 0.6f } };
	private static final String RIBBON = "M36.5 59 C39.5 61.5 44.5 61.5 47.5 59";

	private final Path mHead, mHeadLines, mRibbon;
	private final Path[] mStems = new Path[3];
	private final PathMeasure[] mStemMeasure = new PathMeasure[3];
	private final Path[] mLeaves = new Path[4];
	private final Path mTmp = new Path();
	private final Matrix mMatrix = new Matrix();
	private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint mStroke = new Paint(Paint.ANTI_ALIAS_FLAG);

	private final Interpolator mGrow = new PathInterpolator(0.3f, 0.7f, 0.3f, 1f);
	private final Interpolator mBudIn = new PathInterpolator(0f, 0f, 0.58f, 1f);
	private final Interpolator mOpen = new PathInterpolator(0.2f, 1.4f, 0.4f, 1f);

	private int cRed, cRed2, cGreen, cLeaf;
	private ValueAnimator mAnim;
	/** the startup opening waits until the home screen is really on screen */
	private boolean mPending;
	/** animation time in seconds; DURATION / 1000 = the open bouquet */
	private float mTime = DURATION / 1000f;

	public TulipView(Context context) {
		this(context, null);
	}

	public TulipView(Context context, AttributeSet attrs) {
		super(context, attrs);
		mHead = PathParser.createPathFromPathData(HEAD);
		mHeadLines = PathParser.createPathFromPathData(HEAD_LINES);
		mRibbon = PathParser.createPathFromPathData(RIBBON);
		for (int i = 0; i < 3; i++) {
			mStems[i] = PathParser.createPathFromPathData(STEMS[i]);
			mStemMeasure[i] = new PathMeasure(mStems[i], false);
		}
		for (int i = 0; i < 4; i++)
			mLeaves[i] = PathParser.createPathFromPathData(LEAVES[i]);
		mFill.setStyle(Paint.Style.FILL);
		mStroke.setStyle(Paint.Style.STROKE);
		mStroke.setStrokeCap(Paint.Cap.ROUND);
		setDark(false);
		setClickable(true);
		setOnClickListener(v -> play());
		setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
	}

	/** Colors for the light / dark look. */
	public void setDark(boolean dark) {
		if (dark) {
			cRed = 0xFFE8574A; cRed2 = 0xFFA8302A; cGreen = 0xFF6FA865; cLeaf = 0xFF7DB872;
		} else {
			cRed = 0xFFD63A2A; cRed2 = 0xFF9C2318; cGreen = 0xFF3F7A3A; cLeaf = 0xFF4E8A44;
		}
		invalidate();
	}

	/**
	 * Home screen shown: the first time in this app run (and if switched on) the bouquet opens,
	 * otherwise it is simply there, open.
	 */
	public void onHomeShown(boolean animationOn) {
		if (!sPlayedThisRun && animationOn && animationsEnabled()) {
			// not yet: the app may still be starting (splash, window not shown, or a book opened
			// first) - it opens when this view is really on screen and the window has the focus
			mPending = true;
			mTime = 0f;		// nothing drawn until then
			invalidate();
			tryStartPending();
		} else {
			sPlayedThisRun = true;
			mPending = false;
			showOpen();
		}
	}

	private void tryStartPending() {
		if (!mPending || !isAttachedToWindow() || !hasWindowFocus() || !isShown())
			return;
		mPending = false;
		sPlayedThisRun = true;
		// a moment for the start-up transition to finish, so the opening is seen
		postDelayed(this::play, 350);
	}

	@Override
	public void onWindowFocusChanged(boolean hasWindowFocus) {
		super.onWindowFocusChanged(hasWindowFocus);
		if (hasWindowFocus)
			tryStartPending();
	}

	@Override
	protected void onAttachedToWindow() {
		super.onAttachedToWindow();
		post(this::tryStartPending);
	}

	@Override
	protected void onVisibilityChanged(View changedView, int visibility) {
		super.onVisibilityChanged(changedView, visibility);
		if (visibility == VISIBLE)
			post(this::tryStartPending);
	}

	public void showOpen() {
		if (mAnim != null)
			mAnim.cancel();
		mTime = DURATION / 1000f;
		invalidate();
	}

	/** Plays the opening (a tap; the system's "remove animations" setting is respected). */
	public void play() {
		mPending = false;
		if (!animationsEnabled()) {
			showOpen();
			return;
		}
		if (mAnim != null)
			mAnim.cancel();
		mAnim = ValueAnimator.ofFloat(0f, DURATION / 1000f);
		mAnim.setDuration(DURATION);
		mAnim.setInterpolator(new LinearInterpolator());
		mAnim.addUpdateListener(a -> {
			mTime = (Float) a.getAnimatedValue();
			invalidate();
		});
		mAnim.start();
	}

	private boolean animationsEnabled() {
		try {
			float scale = android.provider.Settings.Global.getFloat(getContext().getContentResolver(),
					android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
			return scale > 0f;
		} catch (Exception e) {
			return true;
		}
	}

	@Override
	protected void onDetachedFromWindow() {
		if (mAnim != null)
			mAnim.cancel();
		if (!mPending)
			mTime = DURATION / 1000f;
		super.onDetachedFromWindow();
	}

	/** 0..1 progress of a step starting at delay, lasting dur seconds */
	private float step(float delay, float dur) {
		float p = (mTime - delay) / dur;
		return p <= 0f ? 0f : (p >= 1f ? 1f : p);
	}

	@Override
	protected void onDraw(Canvas canvas) {
		super.onDraw(canvas);
		float w = getWidth() - getPaddingLeft() - getPaddingRight();
		float h = getHeight() - getPaddingTop() - getPaddingBottom();
		if (w <= 0 || h <= 0)
			return;
		float s = Math.min(w / VB_W, h / VB_H);
		canvas.save();
		canvas.translate(getPaddingLeft() + (w - VB_W * s) / 2f, getPaddingTop() + (h - VB_H * s));
		canvas.scale(s, s);
		canvas.translate(-VB_X, -VB_Y);

		// stems grow from the bottom
		mStroke.setColor(cGreen);
		for (int i = 0; i < 3; i++) {
			float p = mGrow.getInterpolation(step(STEM_DELAY[i], 0.7f));
			if (p <= 0f)
				continue;
			mStroke.setStrokeWidth(STEM_WIDTH[i]);
			if (p >= 1f) {
				canvas.drawPath(mStems[i], mStroke);
			} else {
				mTmp.reset();
				mStemMeasure[i].getSegment(0, mStemMeasure[i].getLength() * p, mTmp, true);
				canvas.drawPath(mTmp, mStroke);
			}
		}
		// leaves unfold from where they sit on the stem
		mFill.setColor(cLeaf);
		for (int i = 0; i < 4; i++) {
			float p = mGrow.getInterpolation(step(LEAF_DELAY[i], 0.45f));
			if (p <= 0f)
				continue;
			canvas.save();
			canvas.scale(p, p, LEAF_PIVOT[i][0], LEAF_PIVOT[i][1]);
			mFill.setAlpha(Math.round(255 * p));
			canvas.drawPath(mLeaves[i], mFill);
			canvas.restore();
		}
		mFill.setAlpha(255);
		// heads: a bud first, then it opens (with a little spring)
		for (float[] hd : HEADS) {
			float delay = hd[3];
			float bud = mBudIn.getInterpolation(step(delay, 0.35f));
			if (bud <= 0f)
				continue;
			float open = mOpen.getInterpolation(step(delay + 0.45f, 0.6f));
			float sx, sy;
			if (open > 0f) {
				sx = 0.42f + (1f - 0.42f) * open;
				sy = 0.72f + (1f - 0.72f) * open;
			} else {
				sx = 0.42f * bud;
				sy = 0.72f * bud;
			}
			canvas.save();
			canvas.translate(hd[0], hd[1]);
			canvas.rotate(hd[2], 20f, 24f);
			canvas.scale(sx, sy, 20f, 27.6f);	// grows from the bottom of the head
			canvas.scale(0.88f, 0.88f, 20f, 25f);
			mFill.setColor(cRed);
			mFill.setAlpha(Math.round(255 * Math.min(1f, bud)));
			canvas.drawPath(mHead, mFill);
			mStroke.setColor(cRed2);
			mStroke.setStrokeWidth(0.9f);
			mStroke.setAlpha(Math.round(255 * Math.min(1f, bud)));
			canvas.drawPath(mHeadLines, mStroke);
			mStroke.setAlpha(255);
			canvas.restore();
		}
		mFill.setAlpha(255);
		// the ribbon ties them together at the end
		float r = step(1.5f, 0.4f);
		if (r > 0f) {
			mStroke.setColor(cRed);
			mStroke.setStrokeWidth(2.4f);
			mStroke.setAlpha(Math.round(255 * r));
			canvas.drawPath(mRibbon, mStroke);
			mStroke.setAlpha(255);
		}
		canvas.restore();
	}
}
