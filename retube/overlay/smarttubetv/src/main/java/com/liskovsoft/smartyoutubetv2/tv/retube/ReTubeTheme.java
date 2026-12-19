package com.liskovsoft.smartyoutubetv2.tv.retube;

import android.content.Context;
import android.util.TypedValue;

import androidx.core.content.ContextCompat;

import com.liskovsoft.sharedutils.helpers.Helpers;
import com.liskovsoft.smartyoutubetv2.tv.R;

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

    /** Integer attr from the scheme, or the default if the scheme doesn't set it. */
    public static int intAttr(Context context, int attr, int defaultValue) {
        TypedValue value = new TypedValue();
        if (context.getTheme().resolveAttribute(attr, value, true)
                && value.type >= TypedValue.TYPE_FIRST_INT && value.type <= TypedValue.TYPE_LAST_INT) {
            return value.data;
        }
        return defaultValue;
    }

    /** Drawable resource for the attr, or 0 if the scheme doesn't set it. */
    public static int drawableRes(Context context, int attr) {
        return Helpers.getThemeAttr(context, attr);
    }

    /**
     * ReTube style: the focused video's title is bold with a soft white glow
     * (text-shadow 0 0 10px rgba(255,255,255,0.35) in the design). Other styles: nothing changes.
     */
    public static void styleCardTitle(android.widget.TextView title, boolean selected) {
        Context context = title.getContext();

        if (intAttr(context, R.attr.retubeNav, 0) != 3) {
            return;
        }

        if (selected) {
            float radius = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 5, context.getResources().getDisplayMetrics());
            title.setShadowLayer(radius, 0, 0, 0x59FFFFFF);
        } else {
            title.setShadowLayer(0, 0, 0, 0);
        }

        title.setTypeface(ReTubeSidebar.font(context,
                selected ? R.font.retube_saira_extrabold : R.font.retube_saira_semibold,
                selected ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL));
    }
}
