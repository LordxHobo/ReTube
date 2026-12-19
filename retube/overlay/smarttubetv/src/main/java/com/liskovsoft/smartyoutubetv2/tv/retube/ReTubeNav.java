package com.liskovsoft.smartyoutubetv2.tv.retube;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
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
import androidx.core.content.res.ResourcesCompat;
import androidx.leanback.app.BrowseSupportFragment;
import androidx.leanback.app.HeadersSupportFragment;
import androidx.leanback.widget.ArrayObjectAdapter;
import androidx.leanback.widget.BrowseFrameLayout;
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
 *     <li>Modern: a slim icon-only rail on the left that stays visible while browsing videos.
 *     Pressing Left focuses the rail itself (SmartTube's sidebar, restyled to the same icons).</li>
 *     <li>ReTube: the sidebar from the PSD (see {@link ReTubeSidebar}), always visible.</li>
 *     <li>Drift: a pill bar in the top bar. Press Up to reach it, Left/Right to move,
 *     OK to switch section. Pressing Left from the videos still opens the sidebar.</li>
 * </ul>
 * SmartTube's own colour schemes set no nav style, so nothing changes for them.
 */
public final class ReTubeNav {
    public static final int NAV_NONE = 0;
    public static final int NAV_RAIL = 1;
    public static final int NAV_PILLS = 2;
    public static final int NAV_SIDEBAR = 3;

    private static final int RAIL_WIDTH_DP = 64;
    private static final int RAIL_ITEM_DP = 44;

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

    private ReTubeHero mHero;
    private ViewGroup mRail;
    private LinearLayout mRailItems;
    private FrameLayout mSideItems;
    private ReTubeSidebar mSidebar;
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

        // The sidebar is always on screen, so opening it shouldn't slide or fade anything
        fragment.setHeadersTransitionInstant(true);

        if (style == NAV_SIDEBAR) {
            // The ReTube sidebar is its own set of buttons: SmartTube's sidebar stays closed, so the
            // videos never shift or dim when you move between them and the sidebar
            fragment.setHeadersState(BrowseSupportFragment.HEADERS_HIDDEN);
            fragment.setHeadersTransitionOnBackEnabled(false);
        }

        ReTubeNav nav = new ReTubeNav(fragment, root, sections, style);
        nav.init();
        return nav;
    }

    private void init() {
        if (mStyle == NAV_SIDEBAR) {
            ReTubeSidebar.setUpSectionsOnce(mContext);
            mSidebar = new ReTubeSidebar(mFragment, mRoot);
            mSidebar.createChrome();
            createSideRail();
            mSidebar.setFirstSection(() -> getSideButton(0));
            ReTubeBackdrop.attach(mRoot);
            hookSidebarKeys();
        } else if (mStyle == NAV_RAIL) {
            createRail();
        } else if (mStyle == NAV_PILLS) {
            createPills();
        }

        mHero = ReTubeHero.attach(mFragment, mRoot);

        mSections.registerObserver(new ObjectAdapter.DataObserver() {
            @Override
            public void onChanged() {
                refresh(true);
            }
        });

        mFragment.setBrowseTransitionListener(new BrowseSupportFragment.BrowseTransitionListener() {
            @Override
            public void onHeadersTransitionStart(boolean withHeaders) {
                if (withHeaders && mSidebar != null) {
                    // ReTube sidebar: SmartTube's own sidebar should never open; go to our buttons instead
                    mRoot.post(() -> {
                        if (mFragment.isShowingHeaders() && !mFragment.isInHeadersTransition()) {
                            mFragment.startHeadersTransition(false);
                        }
                        View target = getCurrentSideButton();
                        if (target != null) {
                            target.requestFocus();
                        }
                    });
                    return;
                }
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
        ScrollView rail = new ScrollView(mContext);
        rail.setVerticalScrollBarEnabled(false);
        mRail = rail;
        mRail.setId(R.id.retube_rail);
        mRail.setFocusable(false);
        mRail.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);

        mRailItems = new LinearLayout(mContext);
        mRailItems.setOrientation(LinearLayout.VERTICAL);
        mRailItems.setGravity(Gravity.CENTER_HORIZONTAL);
        mRailItems.setPadding(0, railTop(), 0, dp(480));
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
            FrameLayout item = new FrameLayout(mContext);
            item.setContentDescription(header.getName());

            if (isSelected) {
                item.setBackground(rounded(mSelectedBackground, dp(12)));
            }

            ImageView icon = new ImageView(mContext);
            setIcon(icon, header, isSelected ? mSelectedTextColor : mTextColor);
            if (!isSelected) {
                icon.setAlpha(0.7f);
            }
            item.addView(icon, new FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER));

            LinearLayout.LayoutParams itemParams = new LinearLayout.LayoutParams(dp(RAIL_ITEM_DP), dp(RAIL_ITEM_DP));
            itemParams.bottomMargin = dp(10);
            mRailItems.addView(item, itemParams);
        }

        final View selectedItem = selected >= 0 && selected < mRailItems.getChildCount() ? mRailItems.getChildAt(selected) : null;

        if (selectedItem != null) {
            final ScrollView rail = (ScrollView) mRail;
            rail.post(() -> rail.smoothScrollTo(0, Math.max(0, selectedItem.getTop() - railTop())));
        }
    }

    // ---------------------------------------------------------------- sidebar (ReTube)

    /**
     * The section buttons: focusable, at the PSD positions. Moving up/down only moves the focus,
     * OK opens the section (long press: SmartTube's section menu), Right goes back to the videos.
     */
    private void createSideRail() {
        mSideItems = new FrameLayout(mContext);
        mRail = mSideItems;
        mRail.setId(R.id.retube_rail);
        mRail.setFocusable(false);
        mRail.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        // Above the sidebar background, below everything else
        mRoot.addView(mRail, 1, new FrameLayout.LayoutParams(dpf(ReTubeSidebar.WIDTH_DP), ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void rebuildSideRail(int selected) {
        int focusedIndex = -1;
        for (int i = 0; i < mSideItems.getChildCount(); i++) {
            if (mSideItems.getChildAt(i).hasFocus()) {
                focusedIndex = i;
            }
        }

        mSideItems.removeAllViews();
        int size = dpf(ReTubeSidebar.BUTTON_DP);
        int left = (dpf(ReTubeSidebar.WIDTH_DP) - size) / 2;

        for (int i = 0; i < mSections.size(); i++) {
            HeaderItem header = getHeader(i);

            if (header == null) {
                continue;
            }

            final int position = i;
            final long sectionId = header.getId();
            final FrameLayout item = new FrameLayout(mContext);
            item.setContentDescription(header.getName());
            item.setFocusable(true);
            item.setFocusableInTouchMode(true);
            item.setTag(position);

            ImageView icon = new ImageView(mContext);
            icon.setId(R.id.header_icon);
            icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            boolean remoteIcon = header instanceof SectionHeaderItem && ((SectionHeaderItem) header).getIconUrl() != null;
            int res = remoteIcon ? 0 : ReTubeSidebar.getIcon(sectionId);
            if (res != 0) {
                icon.setImageDrawable(ContextCompat.getDrawable(mContext, res));
            } else {
                setIcon(icon, header, ReTubeSidebar.WHITE);
            }
            icon.setTag(R.id.retube_rail, remoteIcon); // don't tint channel avatars
            int iconSize = dpf(ReTubeSidebar.ICON_DP);
            item.addView(icon, new FrameLayout.LayoutParams(iconSize, iconSize, Gravity.CENTER));

            item.setOnFocusChangeListener((v, hasFocus) -> ReTubeSidebar.updateHeader(v));
            item.setOnClickListener(v -> mFragment.selectSection(position, true));
            item.setOnLongClickListener(v -> {
                com.liskovsoft.smartyoutubetv2.common.app.presenters.BrowsePresenter.instance(mContext)
                        .onSectionLongPressed((int) sectionId);
                return true;
            });
            item.setOnKeyListener(this::onSideButtonKey);

            FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(size, size);
            params.leftMargin = left;
            params.topMargin = ReTubeSidebar.sectionTop(mContext, i, sectionId);
            mSideItems.addView(item, params);
        }

        styleSideRail(selected);

        if (focusedIndex >= 0) {
            View target = getSideButton(Math.min(focusedIndex, mSideItems.getChildCount() - 1));
            if (target != null) {
                target.requestFocus();
            }
        }
    }

    /** Red outline on the current section (focus colours are handled by each button) */
    private void styleSideRail(int selected) {
        for (int i = 0; i < mSideItems.getChildCount(); i++) {
            View item = mSideItems.getChildAt(i);
            boolean current = Integer.valueOf(selected).equals(item.getTag());
            item.setTag(R.id.retube_current, current);
            ReTubeSidebar.updateHeader(item);
        }
    }

    private View getSideButton(int index) {
        return mSideItems != null && index >= 0 && index < mSideItems.getChildCount() ? mSideItems.getChildAt(index) : null;
    }

    private View getCurrentSideButton() {
        View current = null;
        for (int i = 0; i < mSideItems.getChildCount(); i++) {
            View item = mSideItems.getChildAt(i);
            if (Boolean.TRUE.equals(item.getTag(R.id.retube_current))) {
                current = item;
            }
        }
        return current != null ? current : getSideButton(0);
    }

    private boolean onSideButtonKey(View v, int keyCode, android.view.KeyEvent event) {
        boolean down = event.getAction() == android.view.KeyEvent.ACTION_DOWN;
        int index = mSideItems.indexOfChild(v);

        switch (keyCode) {
            case android.view.KeyEvent.KEYCODE_DPAD_UP:
                if (down) {
                    View target = index > 0 ? getSideButton(index - 1) : mSidebar.getSearchButton();
                    if (target != null) {
                        target.requestFocus();
                    }
                }
                return true;
            case android.view.KeyEvent.KEYCODE_DPAD_DOWN:
                if (down) {
                    View target = getSideButton(index + 1);
                    if (target != null) {
                        target.requestFocus();
                    }
                }
                return true;
            case android.view.KeyEvent.KEYCODE_DPAD_RIGHT:
                if (down) {
                    mSidebar.focusContent();
                }
                return true;
            case android.view.KeyEvent.KEYCODE_DPAD_LEFT:
                return true;
        }

        return false;
    }

    /** Left from the videos lands on the current section; Back from the videos does the same */
    private void hookSidebarKeys() {
        // Leanback's BrowseFrameLayout sits inside the fragment's root view (it isn't the root itself)
        View frameView = mRoot instanceof BrowseFrameLayout ? mRoot : mRoot.findViewById(R.id.browse_frame);

        // Safety net: if focus ever lands in SmartTube's own (hidden) sidebar, move it to ours
        mRoot.getViewTreeObserver().addOnGlobalFocusChangeListener((oldFocus, newFocus) -> {
            if (newFocus != null && isInLeanbackSidebar(newFocus)) {
                if (mFragment.isShowingHeaders() && !mFragment.isInHeadersTransition()) {
                    mFragment.startHeadersTransition(false);
                }
                View target = getCurrentSideButton();
                if (target != null) {
                    target.requestFocus();
                }
            }
        });

        if (!(frameView instanceof BrowseFrameLayout)) {
            return;
        }

        final BrowseFrameLayout frame = (BrowseFrameLayout) frameView;
        final BrowseFrameLayout.OnFocusSearchListener original = frame.getOnFocusSearchListener();

        frame.setOnFocusSearchListener((focused, direction) -> {
            if (direction == View.FOCUS_LEFT && focused != null && !isInSidebar(focused)) {
                View target = getCurrentSideButton();
                if (target != null) {
                    return target;
                }
            }
            return original != null ? original.onFocusSearch(focused, direction) : null;
        });

        frame.setOnDispatchKeyListener(new View.OnKeyListener() {
            private boolean mBackHandled;

            @Override
            public boolean onKey(View v, int keyCode, android.view.KeyEvent event) {
                if (keyCode != android.view.KeyEvent.KEYCODE_BACK) {
                    return false;
                }

                if (event.getAction() == android.view.KeyEvent.ACTION_DOWN) {
                    View focused = mRoot.findFocus();
                    mBackHandled = focused != null && !isInSidebar(focused);
                    if (mBackHandled) {
                        View target = getCurrentSideButton();
                        mBackHandled = target != null && target.requestFocus();
                    }
                    return mBackHandled;
                }

                boolean handled = mBackHandled;
                mBackHandled = false;
                return handled;
            }
        });
    }

    private boolean isInLeanbackSidebar(View view) {
        HeadersSupportFragment headers = mFragment.getHeadersSupportFragment();
        View headersView = headers != null ? headers.getView() : null;
        View parent = view;
        while (parent != null && headersView != null) {
            if (parent == headersView) {
                return true;
            }
            parent = parent.getParent() instanceof View ? (View) parent.getParent() : null;
        }
        return false;
    }

    private boolean isInSidebar(View view) {
        View parent = view;
        while (parent != null) {
            if (parent == mSideItems || (mSidebar != null && mSidebar.isChrome(parent))) {
                return true;
            }
            parent = parent.getParent() instanceof View ? (View) parent.getParent() : null;
        }
        return false;
    }

    private int dpf(float value) {
        return ReTubeSidebar.dp(mContext, value);
    }

    /** Where the current section's icon sits, same spot as in SmartTube's sidebar (browseRowsMarginTop) */
    private int railTop() {
        TypedValue value = new TypedValue();
        if (mContext.getTheme().resolveAttribute(R.attr.browseRowsMarginTop, value, true)
                && value.type == TypedValue.TYPE_DIMENSION) {
            return (int) value.getDimension(mContext.getResources().getDisplayMetrics());
        }
        return mContext.getResources().getDimensionPixelSize(R.dimen.lb_browse_rows_margin_top);
    }

    /** SmartTube's sidebar becomes the rail: same width, icons only (see styleRailHeader) */
    private void fixHeadersWidth() {
        HeadersSupportFragment headers = mFragment.getHeadersSupportFragment();
        View headersView = headers != null ? headers.getView() : null;

        if (headersView == null) {
            return;
        }

        int width = railWidth();
        setWidth(headersView, width);
        setWidth(headersView.findViewById(R.id.browse_headers), width);
    }

    private int railWidth() {
        return mSidebar != null ? dpf(ReTubeSidebar.WIDTH_DP) : dp(RAIL_WIDTH_DP);
    }

    private static void setWidth(View view, int width) {
        if (view == null || view.getLayoutParams() == null || view.getLayoutParams().width == width) {
            return;
        }

        ViewGroup.LayoutParams params = view.getLayoutParams();
        params.width = width;
        view.setLayoutParams(params);
    }

    /** Videos start right of the rail while the full sidebar is closed */
    private void updateRailState() {
        boolean showRail = mSidebar != null || (!mFragment.isShowingHeaders() && !mFragment.isInHeadersTransition());
        mRail.setVisibility(showRail ? View.VISIBLE : View.INVISIBLE);

        View content = mRoot.findViewById(R.id.scale_frame);

        if (content == null || !(content.getLayoutParams() instanceof ViewGroup.MarginLayoutParams)) {
            return;
        }

        ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) content.getLayoutParams();
        int margin = railWidth();
        boolean changed = false;

        if (showRail && params.getMarginStart() != margin) {
            params.setMarginStart(margin);
            changed = true;
        }

        // Leanback measures the videos at full screen width and ignores the margin, so the
        // right end of every row sat under the screen edge (last card cut off). Give them
        // exactly the space next to the sidebar instead.
        View parent = content.getParent() instanceof View ? (View) content.getParent() : null;
        int width = parent != null ? parent.getWidth() - parent.getPaddingLeft() - parent.getPaddingRight() - margin : 0;

        if (width > 0 && params.width != width) {
            params.width = width;
            changed = true;
        }

        if (changed) {
            content.setLayoutParams(params);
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
        pill.setTypeface(getFont(mContext, isSelected || hasFocus));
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
            if (mSideItems != null) {
                if (force || count != mSideItems.getChildCount()) {
                    rebuildSideRail(selected);
                } else {
                    styleSideRail(selected);
                }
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
            fixHeadersWidth();
            updateRailState();
        }

        if (mSidebar != null) {
            mSidebar.hideLeanbackSidebar();
        }

        if (mHero != null) {
            mHero.onHeadersShown(mFragment.isShowingHeaders());
        }
    }

    /** Called by the top bar whenever SmartTube updates it: the ReTube style tidies it up */
    public static void styleTitleView(View titleView) {
        if (titleView != null && isReTubeSidebar(titleView.getContext())) {
            ReTubeSidebar.styleTitleView(titleView);
        }
    }

    /** True when SmartTube's sidebar is restyled to icons (Modern rail or the ReTube sidebar) */
    public static boolean isIconSidebar(Context context) {
        int style = ReTubeTheme.intAttr(context, R.attr.retubeNav, NAV_NONE);
        return style == NAV_RAIL || style == NAV_SIDEBAR;
    }

    private static boolean isReTubeSidebar(Context context) {
        return ReTubeTheme.intAttr(context, R.attr.retubeNav, NAV_NONE) == NAV_SIDEBAR;
    }

    /** Called by IconHeaderItemPresenter when it binds a section (icon-only sidebars) */
    public static void bindRailHeader(View header, long sectionId, boolean hasRemoteIcon) {
        if (isReTubeSidebar(header.getContext())) {
            ReTubeSidebar.bindHeader(header, sectionId, hasRemoteIcon);
        }
    }

    /** Called by IconHeaderItemPresenter in the Modern style: the sidebar item is just its icon */
    public static void styleRailHeader(View header) {
        Context context = header.getContext();

        if (isReTubeSidebar(context)) {
            ReTubeSidebar.styleHeader(header);
            return;
        }
        View label = header.findViewById(R.id.header_label);

        if (label != null) {
            label.setVisibility(View.GONE);
        }

        View icon = header.findViewById(R.id.header_icon);

        if (icon != null && icon.getLayoutParams() != null) {
            int size = dp(context, 24);
            icon.getLayoutParams().width = size;
            icon.getLayoutParams().height = size;
        }

        int padding = dp(context, 10);
        header.setPadding(padding, padding, padding, padding);
        GradientDrawable background = rounded(
                ReTubeTheme.color(context, R.attr.navSelectedBackground, R.color.card_selected_background_white), dp(context, 12));
        background.setAlpha(0);
        header.setBackground(background);
        header.setAlpha(1f);
    }

    /** Modern rail: the focused/selected icon gets the light square, like the rail while browsing */
    public static void onRailHeaderSelectLevel(View header, float level) {
        Context context = header.getContext();

        if (isReTubeSidebar(context)) {
            ReTubeSidebar.updateHeader(header); // focus and current section decide, not the level
            return;
        }
        header.setAlpha(1f);

        if (header.getBackground() != null) {
            header.getBackground().setAlpha((int) (255 * level));
        }

        View icon = header.findViewById(R.id.header_icon);

        if (icon instanceof ImageView && !Boolean.TRUE.equals(icon.getTag(R.id.retube_rail))) {
            int color = level > 0.5f
                    ? ReTubeTheme.color(context, R.attr.navSelectedTextColor, R.color.card_selected_text_grey)
                    : ReTubeTheme.color(context, R.attr.navTextColor, R.color.card_default_text);
            ((ImageView) icon).setColorFilter(color);
            icon.setAlpha(0.7f + 0.3f * level);
        }
    }

    private static int dp(Context context, int value) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, context.getResources().getDisplayMetrics());
    }

    /** Inter (bundled) on Android 8+, system font before */
    static android.graphics.Typeface getFont(Context context, boolean strong) {
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            try {
                android.graphics.Typeface font = ResourcesCompat.getFont(context,
                        strong ? R.font.retube_inter_semibold : R.font.retube_inter_regular);
                if (font != null) {
                    return font;
                }
            } catch (Exception e) {
                // fall back to the system font
            }
        }
        return android.graphics.Typeface.create(strong ? "sans-serif-medium" : "sans-serif", android.graphics.Typeface.NORMAL);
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

    static GradientDrawable rounded(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(radius);
        return drawable;
    }

    private int dp(int value) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, mContext.getResources().getDisplayMetrics());
    }
}
