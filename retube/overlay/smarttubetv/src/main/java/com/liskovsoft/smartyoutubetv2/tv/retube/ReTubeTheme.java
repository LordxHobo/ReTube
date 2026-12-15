package com.liskovsoft.smartyoutubetv2.tv.retube;

import android.content.Context;

import androidx.core.content.ContextCompat;

import com.liskovsoft.sharedutils.helpers.Helpers;

/**
 * Reads ReTube's extra colours from the current colour scheme.
 * SmartTube's own schemes don't define them, so they fall back to SmartTube's colours.
 */
public final class ReTubeTheme {
    private ReTubeTheme() {
    }

    /** Colour for the attr, or the fallback colour resource if the scheme doesn't set it. */
    public static int color(Context context, int attr, int fallbackColorRes) {
        int resId = Helpers.getThemeAttr(context, attr);
        return ContextCompat.getColor(context, resId != 0 ? resId : fallbackColorRes);
    }

    /** Colour for the attr, or null if the scheme doesn't set it (keep SmartTube's look). */
    public static Integer optColor(Context context, int attr) {
        int resId = Helpers.getThemeAttr(context, attr);
        return resId != 0 ? ContextCompat.getColor(context, resId) : null;
    }

    /** Drawable resource for the attr, or 0 if the scheme doesn't set it. */
    public static int drawableRes(Context context, int attr) {
        return Helpers.getThemeAttr(context, attr);
    }
}
