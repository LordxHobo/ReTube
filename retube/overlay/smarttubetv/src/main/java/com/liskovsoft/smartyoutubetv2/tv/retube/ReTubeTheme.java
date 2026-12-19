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

    /** ReTube style: the focused video's title is bold (no glow). Other styles: nothing changes. */
    public static void styleCardTitle(android.widget.TextView title, boolean selected) {
        Context context = title.getContext();

        if (intAttr(context, R.attr.retubeNav, 0) != 3) {
            return;
        }

        title.setTypeface(ReTubeSidebar.font(context,
                selected ? R.font.retube_saira_extrabold : R.font.retube_saira_semibold,
                selected ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL));
        title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 10f); // 20 px

        android.view.View parent = (android.view.View) title.getParent();
        android.view.View content = parent != null ? parent.findViewById(R.id.content_text) : null;
        if (content instanceof android.widget.TextView) {
            ((android.widget.TextView) content).setTextSize(TypedValue.COMPLEX_UNIT_DIP, 7.5f); // 15 px
            ((android.widget.TextView) content).setTypeface(ReTubeSidebar.font(context,
                    R.font.retube_saira_regular, android.graphics.Typeface.NORMAL));
        }

        // Focused thumbnail grows to 345 x 193 px (x1.215) from its bottom centre
        android.view.View card = title;
        while (card != null && !(card instanceof androidx.leanback.widget.ImageCardView)) {
            card = card.getParent() instanceof android.view.View ? (android.view.View) card.getParent() : null;
        }
        if (card != null) {
            final android.widget.ImageView image = ((androidx.leanback.widget.ImageCardView) card).getMainImageView();
            if (image != null) {
                float scale = selected ? 1.215f : 1f;
                image.setPivotX(image.getWidth() / 2f);
                image.setPivotY(image.getHeight());
                image.animate().scaleX(scale).scaleY(scale).setDuration(150).start();
            }
        }
    }

    /** ReTube style: cards are 284 x 159 px (PSD), whatever SmartTube's card size setting says */
    public static android.util.Pair<Integer, Integer> getCardDimens(Context context) {
        if (intAttr(context, R.attr.retubeNav, 0) != 3) {
            return null;
        }
        return new android.util.Pair<>(ReTubeSidebar.dp(context, 142f), ReTubeSidebar.dp(context, 79.5f));
    }
}
