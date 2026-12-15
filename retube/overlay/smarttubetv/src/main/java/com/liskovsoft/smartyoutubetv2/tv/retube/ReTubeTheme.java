package com.liskovsoft.smartyoutubetv2.tv.retube;

import android.content.Context;

import androidx.core.content.ContextCompat;

import com.liskovsoft.sharedutils.helpers.Helpers;

/**
 * Reads ReTube's extra card colours from the current colour scheme.
 * SmartTube's own schemes don't define them, so they fall back to SmartTube's colours.
 */
public final class ReTubeTheme {
    private ReTubeTheme() {
    }

    public static int color(Context context, int attr, int fallbackColorRes) {
        int resId = Helpers.getThemeAttr(context, attr);
        return ContextCompat.getColor(context, resId != 0 ? resId : fallbackColorRes);
    }
}
