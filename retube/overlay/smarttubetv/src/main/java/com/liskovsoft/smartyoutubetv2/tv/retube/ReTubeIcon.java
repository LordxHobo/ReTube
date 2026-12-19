package com.liskovsoft.smartyoutubetv2.tv.retube;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import com.liskovsoft.smartyoutubetv2.tv.R;

/**
 * Player button icons from the design, drawn as paths so they stay sharp and take any colour.
 * Round buttons get their dark (or red, when focused) circle drawn here too.
 */
final class ReTubeIcon extends Drawable {
    static final int OTHER = 0;
    static final int PLAY = 1;
    static final int PAUSE = 2;
    static final int REWIND = 3;
    static final int FORWARD = 4;
    static final int CC = 5;
    static final int ADD = 6;
    static final int COMMENTS = 7;
    static final int LIKE = 8;
    static final int DISLIKE = 9;
    static final int MORE = 10;

    private final int mKind;
    private final int mColor;
    private final int mBackground;
    private final Drawable mFallback;
    private final Typeface mFont;
    private final int mWidth;
    private final int mHeight;
    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mPath = new Path();
    private final RectF mRect = new RectF();

    /**
     * @param extra the SmartTube icon to show for buttons without a design icon (Drawable), or a Context for CC's font
     */
    ReTubeIcon(int kind, int color, int background, Object extra, int width, int height) {
        mKind = kind;
        mColor = color;
        mBackground = background;
        Drawable fallback = null;
        if (extra instanceof Drawable && ((Drawable) extra).getConstantState() != null) {
            fallback = ((Drawable) extra).getConstantState().newDrawable().mutate();
            fallback.setColorFilter(new PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN));
        }
        mFallback = fallback;
        mFont = extra instanceof Context
                ? ReTubeSidebar.font((Context) extra, R.font.retube_saira_extrabold, Typeface.BOLD) : Typeface.DEFAULT_BOLD;
        mWidth = width;
        mHeight = height;
    }

    @Override
    public int getIntrinsicWidth() {
        return mWidth;
    }

    @Override
    public int getIntrinsicHeight() {
        return mHeight;
    }

    @Override
    public void draw(Canvas canvas) {
        Rect b = getBounds();
        float w = b.width();
        float h = b.height();
        canvas.save();
        canvas.translate(b.left, b.top);

        if (mKind == CC) {
            drawCc(canvas, w, h);
            canvas.restore();
            return;
        }

        boolean round = mKind != PLAY && mKind != PAUSE && mKind != REWIND && mKind != FORWARD;
        if (round && mBackground != 0) {
            mPaint.setStyle(Paint.Style.FILL);
            mPaint.setColor(mBackground);
            canvas.drawCircle(w / 2, h / 2, Math.min(w, h) / 2, mPaint);
        }

        if (mKind == OTHER) {
            if (mFallback != null) {
                int inset = (int) (Math.min(w, h) * 0.2f);
                mFallback.setBounds(inset, inset, (int) w - inset, (int) h - inset);
                mFallback.draw(canvas);
            }
            canvas.restore();
            return;
        }

        // Each icon is drawn in its own viewport, then scaled to fit
        float vw;
        float vh;
        float size;
        switch (mKind) {
            case REWIND:
            case FORWARD:
                vw = 38; vh = 26; size = 0.95f;
                break;
            case PLAY:
            case PAUSE:
                vw = 30; vh = 32; size = 0.8f;
                break;
            default:
                vw = 20; vh = 20; size = 0.58f; // inside the 17 dp circle
                break;
        }
        float scale = Math.min(w / vw, h / vh) * size;
        canvas.translate((w - vw * scale) / 2, (h - vh * scale) / 2);
        canvas.scale(scale, scale);

        mPaint.setColor(mColor);
        mPaint.setStrokeJoin(Paint.Join.ROUND);
        mPaint.setStrokeCap(Paint.Cap.ROUND);
        mPath.reset();

        switch (mKind) {
            case PLAY:
                mPath.moveTo(5, 3);
                mPath.lineTo(27, 16);
                mPath.lineTo(5, 29);
                mPath.close();
                mPaint.setStyle(Paint.Style.FILL_AND_STROKE);
                mPaint.setStrokeWidth(3);
                canvas.drawPath(mPath, mPaint);
                break;
            case PAUSE:
                mPaint.setStyle(Paint.Style.FILL);
                mRect.set(5, 3, 12, 29);
                canvas.drawRoundRect(mRect, 1.5f, 1.5f, mPaint);
                mRect.set(18, 3, 25, 29);
                canvas.drawRoundRect(mRect, 1.5f, 1.5f, mPaint);
                break;
            case REWIND:
                mPath.moveTo(18, 3); mPath.lineTo(4, 13); mPath.lineTo(18, 23); mPath.close();
                mPath.moveTo(34, 3); mPath.lineTo(20, 13); mPath.lineTo(34, 23); mPath.close();
                mPaint.setStyle(Paint.Style.STROKE);
                mPaint.setStrokeWidth(3);
                canvas.drawPath(mPath, mPaint);
                break;
            case FORWARD:
                mPath.moveTo(4, 3); mPath.lineTo(18, 13); mPath.lineTo(4, 23); mPath.close();
                mPath.moveTo(20, 3); mPath.lineTo(34, 13); mPath.lineTo(20, 23); mPath.close();
                mPaint.setStyle(Paint.Style.STROKE);
                mPaint.setStrokeWidth(3);
                canvas.drawPath(mPath, mPaint);
                break;
            case ADD:
                mPaint.setStyle(Paint.Style.STROKE);
                mPaint.setStrokeWidth(3.6f);
                canvas.drawLine(10, 2.5f, 10, 17.5f, mPaint);
                canvas.drawLine(2.5f, 10, 17.5f, 10, mPaint);
                break;
            case COMMENTS:
                mPaint.setStyle(Paint.Style.FILL);
                mRect.set(1.5f, 3, 18.5f, 14.5f);
                canvas.drawRoundRect(mRect, 2, 2, mPaint);
                mPath.moveTo(5, 14);
                mPath.lineTo(5, 18.5f);
                mPath.lineTo(10, 14);
                mPath.close();
                canvas.drawPath(mPath, mPaint);
                // Text lines cut out in the button colour
                mPaint.setColor(mBackground != 0 ? opaque(mBackground) : Color.BLACK);
                mPaint.setStyle(Paint.Style.STROKE);
                mPaint.setStrokeWidth(1.6f);
                canvas.drawLine(5, 7.2f, 15, 7.2f, mPaint);
                canvas.drawLine(5, 10.4f, 12, 10.4f, mPaint);
                break;
            case LIKE:
            case DISLIKE:
                if (mKind == DISLIKE) {
                    canvas.scale(1, -1, 10, 10);
                }
                mPaint.setStyle(Paint.Style.FILL);
                mRect.set(2, 9, 5.5f, 18);
                canvas.drawRoundRect(mRect, 0.8f, 0.8f, mPaint);
                mPath.moveTo(7, 9);
                mPath.lineTo(10.7f, 2.5f);
                mPath.quadTo(12.9f, 2.6f, 12.6f, 4.7f);
                mPath.lineTo(12, 8);
                mPath.lineTo(15.8f, 8);
                mPath.quadTo(18.2f, 8.2f, 17.8f, 10.4f);
                mPath.lineTo(16.5f, 16.4f);
                mPath.quadTo(16.1f, 18, 14.5f, 18);
                mPath.lineTo(7, 18);
                mPath.close();
                canvas.drawPath(mPath, mPaint);
                break;
            case MORE:
                mPaint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(4, 10, 2.2f, mPaint);
                canvas.drawCircle(10, 10, 2.2f, mPaint);
                canvas.drawCircle(16, 10, 2.2f, mPaint);
                break;
            default:
                break;
        }
        canvas.restore();
    }

    /** CC: a small pill with the letters, like the quality and speed pills */
    private void drawCc(Canvas canvas, float w, float h) {
        if (mBackground != 0) {
            mPaint.setStyle(Paint.Style.FILL);
            mPaint.setColor(mBackground);
            mRect.set(0, 0, w, h);
            canvas.drawRoundRect(mRect, h / 2, h / 2, mPaint);
        }
        mPaint.setStyle(Paint.Style.FILL);
        mPaint.setColor(mColor);
        mPaint.setTypeface(mFont);
        mPaint.setTextAlign(Paint.Align.CENTER);
        mPaint.setTextSize(h * 0.68f);
        Paint.FontMetrics metrics = mPaint.getFontMetrics();
        float baseline = h / 2 - (metrics.ascent + metrics.descent) / 2;
        canvas.drawText("CC", w / 2, baseline, mPaint);
    }

    private static int opaque(int color) {
        // The dark circle is see-through: the cut-out lines use a solid dark grey instead
        return Color.alpha(color) == 255 ? color : 0xFF2B2B2B;
    }

    @Override
    public void setAlpha(int alpha) {
        mPaint.setAlpha(alpha);
    }

    @Override
    public void setColorFilter(ColorFilter colorFilter) {
        mPaint.setColorFilter(colorFilter);
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
