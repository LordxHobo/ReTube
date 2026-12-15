package com.liskovsoft.smartyoutubetv2.tv.retube;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.content.ContextCompat;
import androidx.leanback.app.BrowseSupportFragment;
import androidx.leanback.widget.ArrayObjectAdapter;
import androidx.leanback.widget.HeaderItem;
import androidx.leanback.widget.ObjectAdapter;
import androidx.leanback.widget.PageRow;

import com.bumptech.glide.Glide;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.liskovsoft.smartyoutubetv2.tv.ui.browse.BrowseFragment;
import com.liskovsoft.smartyoutubetv2.tv.ui.browse.SectionHeaderItem;

/**
 * ReTube navigation on the home screen, picked by the style:
 * <ul>
 *     <li>Modern: a slim icon rail on the left that stays visible while browsing videos.
 *     Pressing Left still opens the full sidebar.</li>
 *     <li>Drift: a pill bar in the top bar. Press Up to reach it, Left/Right to move,
 *     OK to switch section. Pressing Left from the videos still opens the sidebar.</li>
 * </ul>
 * SmartTube's own colour schemes set no nav style, so nothing changes for them.
 */
public final class ReTubeNav {
    public static final int NAV_NONE = 0;
    public static final int NAV_RAIL = 1;
    public static final int NAV_PILLS = 2;

    private static final int RAIL_WIDTH_DP = 76;

    private final BrowseFragment mFragment;
    private final ViewGroup mRoot;
    private final ArrayObjectAdapter mSections;
    private final Context mContext;
    private final int mStyle;
    private final int mTextColor;
    private final int mSelectedTextColor;
    private final int mSelectedBackground;
    private final int mBarBackground;
    private final int mFocusBackground;
    private final int mFocusTextColor;

    private ScrollView mRail;
    private LinearLayout mRailItems;
    private PillBar mPills;
    private int mShownPosition = -2;
    private int mShownCount = -1;

    private ReTubeNav(BrowseFragment fragment, ViewGroup root, ArrayObjectAdapter sections, int style) {
        mFragment = fragment;
        mRoot = root;
        mSections = sections;
        mContext = root.getContext();
        mStyle = style;
        mTextColor = ReTubeTheme.color(mContext, R.attr.navTextColor, R.color.card_default_text);
        mSelectedTextColor = ReTubeTheme.color(mContext, R.attr.navSelectedTextColor, R.color.card_selected_text_grey);
        mSelectedBackground = ReTubeTheme.color(mContext, R.attr.navSelectedBackground, R.color.card_selected_background_white);
        mBarBackground = ReTubeTheme.color(mContext, R.attr.navBarBackground, R.color.card_selected_background_grey);
        mFocusBackground = ReTubeTheme.color(mContext, R.attr.navFocusBackground, R.color.red);
        mFocusTextColor = ReTubeTheme.color(mContext, R.attr.navFocusTextColor, R.color.card_selected_text_black);
    }

    /** Called from BrowseFragment.onCreateView. Returns null when the current scheme has no ReTube nav. */
    public static ReTubeNav attach(BrowseFragment fragment, ViewGroup root, ArrayObjectAdapter sections) {
        if (fragment == null || root == null || sections == null) {
            return null;
        }

        int style = ReTubeTheme.intAttr(root.getContext(), R.attr.retubeNav, NAV_NONE);

        if (style == NAV_NONE) {
            return null;
        }

        ReTubeNav nav = new ReTubeNav(fragment, root, sections, style);
        nav.init();
        return nav;
    }

    private void init() {
        if (mStyle == NAV_RAIL) {
            createRail();
        } else if (mStyle == NAV_PILLS) {
            createPills();
        }

        mSections.registerObserver(new ObjectAdapter.DataObserver() {
            @Override
            public void onChanged() {
                refresh(true);
            }
        });

        mFragment.setBrowseTransitionListener(new BrowseSupportFragment.BrowseTransitionListener() {
            @Override
            public void onHeadersTransitionStart(boolean withHeaders) {
                if (withHeaders && mRail != null) {
                    mRail.setVisibility(View.INVISIBLE);
                }
            }

            @Override
            public void onHeadersTransitionStop(boolean withHeaders) {
                refresh(false);
            }
        });

        // Cheap check after every layout pass: keeps the selection and the rail state in sync
        mRoot.getViewTreeObserver().addOnGlobalLayoutListener(new ViewTreeObserver.OnGlobalLayoutListener() {
            @Override
            public void onGlobalLayout() {
                refresh(false);
            }
        });

        refresh(true);
    }

    // ---------------------------------------------------------------- rail (Modern)

    private void createRail() {
        mRail = new ScrollView(mContext);
        mRail.setId(R.id.retube_rail);
        mRail.setVerticalScrollBarEnabled(false);
        mRail.setFocusable(false);
        mRail.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);

        mRailItems = new LinearLayout(mContext);
        mRailItems.setOrientation(LinearLayout.VERTICAL);
        mRailItems.setGravity(Gravity.CENTER_HORIZONTAL);
        mRailItems.setPadding(0, dp(96), 0, dp(24));
        mRail.addView(mRailItems, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Behind everything else: the videos are moved right so they don't sit under it
        mRoot.addView(mRail, 0, new FrameLayout.LayoutParams(dp(RAIL_WIDTH_DP), ViewGroup.LayoutParams.MATCH_PARENT));
        mRail.setVisibility(View.INVISIBLE);
    }

    private void rebuildRail(int selected) {
        mRailItems.removeAllViews();

        for (int i = 0; i < mSections.size(); i++) {
            HeaderItem header = getHeader(i);

            if (header == null) {
                continue;
            }

            boolean isSelected = i == selected;
            LinearLayout item = new LinearLayout(mContext);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER);
            item.setPadding(dp(4), dp(8), dp(4), dp(7));

            if (isSelected) {
                item.setBackground(rounded(mSelectedBackground, dp(12)));
            }

            int color = isSelected ? mSelectedTextColor : mTextColor;

            ImageView icon = new ImageView(mContext);
            setIcon(icon, header, color);
            item.addView(icon, new LinearLayout.LayoutParams(dp(24), dp(24)));

            TextView label = new TextView(mContext);
            label.setText(header.getName());
            label.setTextColor(color);
            label.setAlpha(isSelected ? 1f : 0.75f);
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
            label.setSingleLine(true);
            label.setEllipsize(TextUtils.TruncateAt.END);
            label.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            labelParams.topMargin = dp(4);
            item.addView(label, labelParams);

            LinearLayout.LayoutParams itemParams = new LinearLayout.LayoutParams(dp(RAIL_WIDTH_DP - 16), ViewGroup.LayoutParams.WRAP_CONTENT);
            itemParams.bottomMargin = dp(6);
            mRailItems.addView(item, itemParams);
        }

        final View selectedItem = selected >= 0 && selected < mRailItems.getChildCount() ? mRailItems.getChildAt(selected) : null;

        if (selectedItem != null) {
            mRail.post(() -> mRail.smoothScrollTo(0, Math.max(0, selectedItem.getTop() - dp(120))));
        }
    }

    /** Videos start right of the rail while the full sidebar is closed */
    private void updateRailState() {
        boolean showRail = !mFragment.isShowingHeaders() && !mFragment.isInHeadersTransition();
        mRail.setVisibility(showRail ? View.VISIBLE : View.INVISIBLE);

        if (!showRail) {
            return;
        }

        View content = mRoot.findViewById(R.id.scale_frame);

        if (content != null && content.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) content.getLayoutParams();
            int margin = dp(RAIL_WIDTH_DP);

            if (params.getMarginStart() != margin) {
                params.setMarginStart(margin);
                content.setLayoutParams(params);
            }
        }
    }

    // ---------------------------------------------------------------- pills (Drift)

    private void createPills() {
        View titleView = mFragment.getTitleView();

        if (!(titleView instanceof FrameLayout)) {
            return;
        }

        mPills = new PillBar(mContext);
        mPills.setId(R.id.retube_pill_nav);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        ((FrameLayout) titleView).addView(mPills, params);
    }

    private void rebuildPills(int selected) {
        mPills.mItems.removeAllViews();

        for (int i = 0; i < mSections.size(); i++) {
            HeaderItem header = getHeader(i);

            if (header == null) {
                continue;
            }

            final int position = i;
            final boolean isSelected = i == selected;
            final TextView pill = new TextView(mContext);
            pill.setText(header.getName());
            pill.setSingleLine(true);
            pill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            pill.setPadding(dp(18), dp(8), dp(18), dp(8));
            pill.setFocusable(true);
            pill.setFocusableInTouchMode(true);
            pill.setTag(isSelected);
            stylePill(pill, isSelected, false);
            pill.setOnFocusChangeListener((v, hasFocus) -> stylePill(pill, isSelected, hasFocus));
            pill.setOnClickListener(v -> mFragment.selectSection(position, true));

            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) {
                params.setMarginStart(dp(4));
            }
            mPills.mItems.addView(pill, params);
        }

        mPills.mSelected = selected;
    }

    private void stylePill(TextView pill, boolean isSelected, boolean hasFocus) {
        if (hasFocus) {
            pill.setBackground(rounded(mFocusBackground, dp(999)));
            pill.setTextColor(mFocusTextColor);
        } else if (isSelected) {
            pill.setBackground(rounded(mSelectedBackground, dp(999)));
            pill.setTextColor(mSelectedTextColor);
        } else {
            pill.setBackground(null);
            pill.setTextColor(mTextColor);
        }
        pill.setTypeface(android.graphics.Typeface.create(
                isSelected || hasFocus ? "sans-serif-medium" : "sans-serif", android.graphics.Typeface.NORMAL));
    }

    /**
     * The pill bar: Left/Right move between pills, Left from the first pill goes back
     * to the search button, Down goes to the videos (handled by the browse screen).
     */
    private final class PillBar extends HorizontalScrollView {
        final LinearLayout mItems;
        int mSelected;

        PillBar(Context context) {
            super(context);
            setHorizontalScrollBarEnabled(false);
            setPadding(dp(5), dp(5), dp(5), dp(5));
            setBackground(rounded(mBarBackground, dp(999)));
            setDescendantFocusability(FOCUS_AFTER_DESCENDANTS);
            mItems = new LinearLayout(context);
            mItems.setOrientation(LinearLayout.HORIZONTAL);
            addView(mItems, new HorizontalScrollView.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        View getEntry() {
            if (mItems.getChildCount() == 0) {
                return null;
            }
            return mSelected >= 0 && mSelected < mItems.getChildCount() ? mItems.getChildAt(mSelected) : mItems.getChildAt(0);
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            // Leave room for the buttons on the left and the logo on the right
            int maxWidth = (int) (getResources().getDisplayMetrics().widthPixels * 0.55f);
            int mode = MeasureSpec.getMode(widthMeasureSpec);
            int size = MeasureSpec.getSize(widthMeasureSpec);
            int width = mode == MeasureSpec.UNSPECIFIED ? maxWidth : Math.min(size, maxWidth);
            super.onMeasure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.AT_MOST), heightMeasureSpec);
        }

        @Override
        protected boolean onRequestFocusInDescendants(int direction, android.graphics.Rect previouslyFocusedRect) {
            View target = getEntry();
            if (target != null && target.requestFocus()) {
                return true;
            }
            return super.onRequestFocusInDescendants(direction, previouslyFocusedRect);
        }

        @Override
        public View focusSearch(View focused, int direction) {
            int index = mItems.indexOfChild(focused);

            if (index >= 0) {
                if (direction == View.FOCUS_RIGHT) {
                    return index + 1 < mItems.getChildCount() ? mItems.getChildAt(index + 1) : focused;
                }
                if (direction == View.FOCUS_LEFT) {
                    if (index > 0) {
                        return mItems.getChildAt(index - 1);
                    }
                    View search = getRootView().findViewById(R.id.title_orb);
                    return search != null && search.getVisibility() == View.VISIBLE ? search : focused;
                }
                if (direction == View.FOCUS_UP) {
                    return focused;
                }
            }

            return super.focusSearch(focused, direction);
        }
    }

    /** Used by the top bar: Right from its last button moves into the pills (returns null if there are none) */
    public static View getPillEntry(View titleView, View focused) {
        if (titleView == null) {
            return null;
        }

        View pills = titleView.findViewById(R.id.retube_pill_nav);

        if (!(pills instanceof ViewGroup) || pills.getVisibility() != View.VISIBLE) {
            return null;
        }

        View parent = focused;
        while (parent != null) {
            if (parent == pills) {
                return null; // already inside
            }
            parent = parent.getParent() instanceof View ? (View) parent.getParent() : null;
        }

        return pills instanceof PillBar ? ((PillBar) pills).getEntry() : null;
    }

    // ---------------------------------------------------------------- shared

    private void refresh(boolean force) {
        int selected = mFragment.getSelectedPosition();
        int count = mSections.size();

        if (force || selected != mShownPosition || count != mShownCount) {
            mShownPosition = selected;
            mShownCount = count;

            if (mRailItems != null) {
                rebuildRail(selected);
            }
            if (mPills != null) {
                boolean hadFocus = mPills.hasFocus();
                rebuildPills(selected);
                if (hadFocus) {
                    mPills.requestFocus();
                }
            }
        }

        if (mRail != null) {
            updateRailState();
        }
    }

    private HeaderItem getHeader(int index) {
        Object item = mSections.get(index);
        return item instanceof PageRow ? ((PageRow) item).getHeaderItem() : null;
    }

    private void setIcon(ImageView icon, HeaderItem header, int tint) {
        if (header instanceof SectionHeaderItem) {
            SectionHeaderItem section = (SectionHeaderItem) header;

            if (section.getIconUrl() != null) {
                Glide.with(mContext).load(section.getIconUrl()).circleCrop().into(icon);
                return;
            }

            if (section.getResId() > 0) {
                icon.setImageDrawable(ContextCompat.getDrawable(mContext, section.getResId()));
                icon.setColorFilter(tint);
                return;
            }
        }

        icon.setImageDrawable(rounded(tint, dp(6)));
        icon.setAlpha(0.4f);
    }

    private static GradientDrawable rounded(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(radius);
        return drawable;
    }

    private int dp(int value) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, mContext.getResources().getDisplayMetrics());
    }
}
