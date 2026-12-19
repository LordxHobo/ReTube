package com.liskovsoft.smartyoutubetv2.tv.retube;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.TextView;
import androidx.leanback.widget.VerticalGridView;
import com.liskovsoft.smartyoutubetv2.tv.R;

/**
 * ReTube style side panels (comments, More, quality, speed, settings...):
 * #161616 panel, Saira title with a red underline, focused row #262626 with a red edge and red text.
 */
public final class ReTubeDialogs {
    private static final int PANEL = 0xFF161616;
    private static final int FOCUS = 0xFF262626;

    private ReTubeDialogs() {
    }

    /** Call on a dialog fragment's view before SmartTube's transparent mode (which wins when it's on) */
    public static void style(View root) {
        if (root == null || !ReTubePlayer.isOn(root.getContext())) {
            return;
        }
        Context context = root.getContext();

        View frame = root.findViewById(R.id.main_frame);
        if (frame != null) {
            frame.setBackgroundColor(PANEL);
        }

        View titleBox = root.findViewById(R.id.decor_title_container);
        if (titleBox != null) {
            titleBox.setBackground(underline(context));
        }
        View title = root.findViewById(R.id.decor_title);
        if (title instanceof TextView) {
            TextView text = (TextView) title;
            text.setTypeface(ReTubeSidebar.font(context, R.font.retube_saira_extrabold, Typeface.BOLD));
            text.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 20);
            text.setTextColor(Color.WHITE);
        }

        View list = root.findViewById(R.id.list);
        if (!(list instanceof VerticalGridView)) {
            list = root.findViewById(android.R.id.list);
        }
        if (list instanceof VerticalGridView) {
            ((VerticalGridView) list).setOnChildLaidOutListener((parent, view, position, id) -> styleItem(view));
        }
    }

    private static Drawable underline(Context context) {
        LayerDrawable layers = new LayerDrawable(new Drawable[] {new ColorDrawable(ReTubePlayer.RED), new ColorDrawable(PANEL)});
        layers.setLayerInset(1, 0, 0, 0, ReTubePlayer.dp(context, 1));
        return layers;
    }

    private static void styleItem(View item) {
        if (item == null || Boolean.TRUE.equals(item.getTag(R.id.retube_player_title))) {
            return;
        }
        item.setTag(R.id.retube_player_title, true);
        Context context = item.getContext();

        StateListDrawable states = new StateListDrawable();
        LayerDrawable focused = new LayerDrawable(new Drawable[] {new ColorDrawable(ReTubePlayer.RED), new ColorDrawable(FOCUS)});
        focused.setLayerInset(1, ReTubePlayer.dp(context, 2), 0, 0, 0);
        states.addState(new int[] {android.R.attr.state_focused}, focused);
        states.addState(new int[] {android.R.attr.state_activated}, new ColorDrawable(FOCUS));
        states.addState(new int[] {}, new ColorDrawable(Color.TRANSPARENT));
        item.setBackground(states);

        TextView title = item.findViewById(android.R.id.title);
        if (title == null) {
            title = item.findViewById(R.id.title);
        }
        if (title != null) {
            followFocus(title, item);
            title.setTypeface(ReTubeSidebar.font(context, R.font.retube_saira_semibold, Typeface.BOLD));
            title.setTextColor(new ColorStateList(
                    new int[][] {new int[] {android.R.attr.state_focused}, new int[] {}},
                    new int[] {ReTubePlayer.RED, Color.WHITE}));
        }
        TextView summary = item.findViewById(android.R.id.summary);
        if (summary != null) {
            summary.setTypeface(ReTubeSidebar.font(context, R.font.retube_saira_regular, Typeface.NORMAL));
            summary.setTextColor(0xFFAAAAAA);
        }
    }

    /** The row is what gets focus: let the title (and the layouts around it) share its state */
    private static void followFocus(View view, View item) {
        for (View v = view; v != null && v != item; ) {
            v.setDuplicateParentStateEnabled(true);
            ViewParent parent = v.getParent();
            v = parent instanceof View ? (View) parent : null;
        }
        if (view.getParent() instanceof ViewGroup) {
            view.refreshDrawableState();
        }
    }
}
