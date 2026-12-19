package com.liskovsoft.smartyoutubetv2.tv.retube;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.core.content.ContextCompat;
import androidx.core.content.res.ResourcesCompat;
import androidx.core.view.ViewCompat;
import androidx.leanback.app.HeadersSupportFragment;
import androidx.leanback.widget.HeaderItem;
import androidx.leanback.widget.VerticalGridView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.MultiTransformation;
import com.bumptech.glide.load.resource.bitmap.CenterCrop;
import com.bumptech.glide.load.resource.bitmap.RoundedCorners;
import com.bumptech.glide.request.RequestOptions;
import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup;
import com.liskovsoft.mediaserviceinterfaces.oauth.Account;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.BrowsePresenter;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.SearchPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.dialogs.AccountSelectionPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.service.SidebarService;
import com.liskovsoft.smartyoutubetv2.common.misc.MediaServiceManager;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.liskovsoft.smartyoutubetv2.tv.ui.browse.BrowseFragment;

/**
 * The ReTube style's sidebar, rebuilt from the PSD (1920x1080 px = 960x540 dp, so px / 2):
 * profile picture + username at the top, search, the section icons, Settings at the bottom,
 * the ReTube version and a 1px red edge.
 * <p>
 * The section icons are SmartTube's own sidebar, restyled (see {@link #styleHeader}), so
 * switching sections works exactly like before. The profile picture and search are extra
 * buttons above them: Up from the first section reaches search, then the profile picture.
 */
final class ReTubeSidebar {
    static final float WIDTH_DP = 63f;           // 126 px
    static final float BUTTON_DP = 30f;          // 60 px
    static final float STEP_DP = 40f;            // 80 px between icons
    static final float SEARCH_TOP_DP = 137.5f;   // 275 px
    static final float FIRST_TOP_DP = 177.5f;    // 355 px (Home)
    static final float SETTINGS_TOP_DP = 495f;   // 990 px
    static final float ICON_DP = 18f;

    static final int RED = 0xFFFF0000;
    static final int WHITE = 0xFFFFFFFF;
    static final int SIDEBAR_BG = 0xFF161616;
    static final int MUTED = 0xFF5A5A5A;

    private static final String PREFS = "retube";
    private static final String KEY_SECTIONS_SET_UP = "sidebar_sections_v2_";

    /** Sections the ReTube sidebar shows (the others can be switched back on in Settings) */
    private static final int[] KEEP_SECTIONS = {
            MediaGroup.TYPE_HOME,
            MediaGroup.TYPE_SHORTS,
            MediaGroup.TYPE_SUBSCRIPTIONS,
            MediaGroup.TYPE_HISTORY,
            MediaGroup.TYPE_USER_PLAYLISTS,
            MediaGroup.TYPE_SETTINGS
    };

    private final BrowseFragment mFragment;
    private final ViewGroup mRoot;
    private final Context mContext;

    private FrameLayout mChrome;
    private FrameLayout mAvatarFrame;
    private ImageView mAvatar;
    private TextView mUserName;
    private FrameLayout mSearch;
    private ImageView mSearchIcon;
    private String mShownAvatarUrl = "";

    private final MediaServiceManager.AccountChangeListener mAccountListener;

    ReTubeSidebar(BrowseFragment fragment, ViewGroup root) {
        mFragment = fragment;
        mRoot = root;
        mContext = root.getContext();
        mAccountListener = account -> root.post(() -> {
            // Every account keeps its own sidebar, so set up a newly picked one too
            setUpSections(mContext, BrowsePresenter.instance(mContext));
            updateAccount();
        });
    }

    // ---------------------------------------------------------------- setup

    /**
     * First time the ReTube style runs: show only Home, Shorts, Subscriptions, History, Playlists
     * and Settings. Uses SmartTube's own section switches, so Settings > General can turn any of
     * them (Shorts too) back on or off afterwards.
     */
    static void setUpSectionsOnce(Context context) {
        setUpSections(context, null);
    }

    /**
     * SmartTube keeps a sidebar per account, so this runs once for every account
     * (keyed like SmartTube's own profiles). With a presenter, the screen updates right away.
     */
    static void setUpSections(Context context, BrowsePresenter presenter) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String key = KEY_SECTIONS_SET_UP + getProfileName();

        if (prefs.getBoolean(key, false)) {
            return;
        }

        SidebarService sidebar = SidebarService.instance(context);

        if (sidebar == null) {
            return;
        }

        prefs.edit().putBoolean(key, true).apply();

        for (int sectionId : new java.util.ArrayList<>(sidebar.getDefaultSections().values())) {
            boolean keep = isKept(sectionId);

            if (sidebar.isSectionPinned(sectionId) == keep) {
                continue;
            }

            if (presenter != null) {
                presenter.enableSection(sectionId, keep);
            } else {
                sidebar.enableSection(sectionId, keep);
            }
        }
    }

    /** Same name SmartTube gives the account's profile */
    private static String getProfileName() {
        Account account = null;

        try {
            account = MediaServiceManager.instance().getSelectedAccount();
        } catch (Exception e) {
            // not ready yet
        }

        return account != null && account.getName() != null ? account.getName().replace(" ", "_") : "anonymous";
    }

    private static boolean isKept(int sectionId) {
        for (int id : KEEP_SECTIONS) {
            if (id == sectionId) {
                return true;
            }
        }
        return false;
    }

    /** Background, red edge, profile picture, username, search button and version */
    void createChrome() {
        mChrome = new FrameLayout(mContext);
        mChrome.setBackgroundColor(SIDEBAR_BG);
        mChrome.setClipChildren(false);

        // 1px red line between the sidebar and the videos
        View edge = new View(mContext);
        edge.setBackgroundColor(RED);
        mChrome.addView(edge, new FrameLayout.LayoutParams(Math.max(1, dp(0.5f)), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.END));

        // Profile picture: 75 px square at (25, 28), red ring 4 px out when focused
        int ring = dp(3.5f);
        mAvatarFrame = new FrameLayout(mContext);
        mAvatarFrame.setFocusable(true);
        mAvatarFrame.setFocusableInTouchMode(true);
        mAvatarFrame.setPadding(ring, ring, ring, ring);
        mAvatarFrame.setContentDescription(mContext.getString(R.string.retube_account));
        mAvatar = new ImageView(mContext);
        mAvatar.setScaleType(ImageView.ScaleType.CENTER_CROP);
        mAvatarFrame.addView(mAvatar, new FrameLayout.LayoutParams(dp(37.5f), dp(37.5f)));
        FrameLayout.LayoutParams avatarParams = new FrameLayout.LayoutParams(dp(37.5f) + ring * 2, dp(37.5f) + ring * 2);
        avatarParams.leftMargin = dp(12.5f) - ring;
        avatarParams.topMargin = dp(14f) - ring;
        mChrome.addView(mAvatarFrame, avatarParams);

        // Username, 14 px Saira SemiBold, wide letter spacing, at y 104 px
        mUserName = new TextView(mContext);
        mUserName.setGravity(Gravity.CENTER_HORIZONTAL);
        mUserName.setSingleLine(true);
        mUserName.setEllipsize(TextUtils.TruncateAt.END);
        mUserName.setAllCaps(true);
        mUserName.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 7f);
        if (android.os.Build.VERSION.SDK_INT >= 21) {
            mUserName.setLetterSpacing(0.3f);
        }
        mUserName.setIncludeFontPadding(false);
        mUserName.setTypeface(font(mContext, R.font.retube_saira_semibold, Typeface.BOLD));
        mUserName.setPadding(dp(3), 0, dp(3), 0);
        FrameLayout.LayoutParams nameParams = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nameParams.topMargin = dp(52f);
        mChrome.addView(mUserName, nameParams);

        // Search button, same size and spot as the section buttons, one step above Home
        mSearch = new FrameLayout(mContext);
        mSearch.setFocusable(true);
        mSearch.setFocusableInTouchMode(true);
        mSearch.setContentDescription(mContext.getString(R.string.retube_search));
        mSearchIcon = new ImageView(mContext);
        mSearchIcon.setImageResource(R.drawable.retube_ic_search);
        mSearchIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        mSearch.addView(mSearchIcon, new FrameLayout.LayoutParams(dp(ICON_DP), dp(ICON_DP), Gravity.CENTER));
        FrameLayout.LayoutParams searchParams = new FrameLayout.LayoutParams(dp(BUTTON_DP), dp(BUTTON_DP));
        searchParams.leftMargin = (dp(WIDTH_DP) - dp(BUTTON_DP)) / 2;
        searchParams.topMargin = dp(SEARCH_TOP_DP);
        mChrome.addView(mSearch, searchParams);

        // Version, 13 px Saira Light, grey, 8 px from the bottom
        TextView version = new TextView(mContext);
        version.setGravity(Gravity.CENTER_HORIZONTAL);
        version.setSingleLine(true);
        version.setEllipsize(TextUtils.TruncateAt.END);
        version.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 6.5f);
        version.setTextColor(MUTED);
        version.setIncludeFontPadding(false);
        version.setTypeface(font(mContext, R.font.retube_saira_light, Typeface.NORMAL));
        version.setText(getVersion(mContext));
        FrameLayout.LayoutParams versionParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        versionParams.bottomMargin = dp(4f);
        mChrome.addView(version, versionParams);

        mAvatarFrame.setOnFocusChangeListener((v, hasFocus) -> styleAvatar());
        mSearch.setOnFocusChangeListener((v, hasFocus) -> styleSearch());
        mAvatarFrame.setOnClickListener(v -> AccountSelectionPresenter.instance(mContext).show(true));
        mSearch.setOnClickListener(v -> SearchPresenter.instance(mContext).startSearch(null));
        mAvatarFrame.setOnKeyListener(this::onAvatarKey);
        mSearch.setOnKeyListener(this::onSearchKey);

        // Behind everything: SmartTube's sidebar (transparent now) draws the section icons on top of it
        mRoot.addView(mChrome, 0, new FrameLayout.LayoutParams(dp(WIDTH_DP), ViewGroup.LayoutParams.MATCH_PARENT));

        styleAvatar();
        styleSearch();
        updateAccount();

        mRoot.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View v) {
                MediaServiceManager.instance().addAccountListener(mAccountListener);
                updateAccount();
            }

            @Override
            public void onViewDetachedFromWindow(View v) {
                MediaServiceManager.instance().removeAccountListener(mAccountListener);
            }
        });

        if (ViewCompat.isAttachedToWindow(mRoot)) {
            MediaServiceManager.instance().addAccountListener(mAccountListener);
        }
    }

    // ---------------------------------------------------------------- account

    private void updateAccount() {
        Account account = null;

        try {
            account = MediaServiceManager.instance().getSelectedAccount();
        } catch (Exception e) {
            // not ready yet
        }

        String name = null;
        String avatarUrl = null;

        if (account != null && !account.isEmpty()) {
            name = account.getName();
            if (TextUtils.isEmpty(name) && !TextUtils.isEmpty(account.getEmail())) {
                name = account.getEmail().split("@")[0];
            }
            avatarUrl = account.getAvatarImageUrl();
        }

        mUserName.setText(TextUtils.isEmpty(name) ? mContext.getString(R.string.retube_sign_in) : name);

        String key = avatarUrl != null ? avatarUrl : "";

        if (key.equals(mShownAvatarUrl) && mAvatar.getDrawable() != null) {
            return;
        }

        mShownAvatarUrl = key;

        if (TextUtils.isEmpty(avatarUrl)) {
            Glide.with(mContext).clear(mAvatar);
            mAvatar.setScaleType(ImageView.ScaleType.CENTER);
            mAvatar.setBackground(rounded(0xFF2A2A2A, dp(6f)));
            mAvatar.setImageResource(R.drawable.retube_ic_account);
        } else {
            mAvatar.setScaleType(ImageView.ScaleType.CENTER_CROP);
            mAvatar.setBackground(null);
            Glide.with(mContext)
                    .load(avatarUrl)
                    .apply(RequestOptions.bitmapTransform(new MultiTransformation<>(new CenterCrop(), new RoundedCorners(dp(6f))))
                            .error(R.drawable.retube_ic_account))
                    .into(mAvatar);
        }
    }

    // ---------------------------------------------------------------- focus

    private void styleAvatar() {
        boolean focused = mAvatarFrame.hasFocus();

        if (focused) {
            GradientDrawable ring = new GradientDrawable();
            ring.setColor(Color.TRANSPARENT);
            ring.setStroke(dp(1.5f), RED);
            ring.setCornerRadius(dp(6f) + dp(3.5f));
            mAvatarFrame.setBackground(ring);
        } else {
            mAvatarFrame.setBackground(null);
        }

        mUserName.setTextColor(focused ? RED : WHITE);
    }

    private void styleSearch() {
        mSearchIcon.setColorFilter(mSearch.hasFocus() ? RED : WHITE);
    }

    private boolean onAvatarKey(View v, int keyCode, KeyEvent event) {
        if (event.getAction() != KeyEvent.ACTION_DOWN) {
            return isMoveKey(keyCode);
        }

        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_DOWN:
                mSearch.requestFocus();
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                closeSidebar();
                return true;
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_LEFT:
                return true;
        }

        return false;
    }

    private boolean onSearchKey(View v, int keyCode, KeyEvent event) {
        if (event.getAction() != KeyEvent.ACTION_DOWN) {
            return isMoveKey(keyCode);
        }

        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_UP:
                mAvatarFrame.requestFocus();
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                focusSections();
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                closeSidebar();
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
                return true;
        }

        return false;
    }

    private static boolean isMoveKey(int keyCode) {
        return keyCode == KeyEvent.KEYCODE_DPAD_UP || keyCode == KeyEvent.KEYCODE_DPAD_DOWN
                || keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT;
    }

    boolean hasFocus() {
        return mChrome != null && mChrome.hasFocus();
    }

    /** Up from the first section icon goes to search */
    void hookSections() {
        VerticalGridView grid = getSectionsGrid();

        if (grid == null || grid.getTag(R.id.retube_rail) != null) {
            return;
        }

        grid.setTag(R.id.retube_rail, Boolean.TRUE);
        grid.setOnKeyInterceptListener(event -> {
            if (event.getKeyCode() == KeyEvent.KEYCODE_DPAD_UP && grid.getSelectedPosition() <= 0 && grid.hasFocus()) {
                if (event.getAction() == KeyEvent.ACTION_DOWN) {
                    mSearch.requestFocus();
                }
                return true;
            }
            return false;
        });
    }

    private void focusSections() {
        if (!mFragment.isShowingHeaders()) {
            mFragment.startHeadersTransition(true);
        }

        VerticalGridView grid = getSectionsGrid();

        if (grid != null) {
            grid.requestFocus();
        }
    }

    /** Right from the profile picture or search: back to the videos */
    private void closeSidebar() {
        if (mFragment.isShowingHeaders() && !mFragment.isInHeadersTransition()) {
            mFragment.startHeadersTransition(false);
        } else {
            focusContent();
        }
    }

    /** After the sidebar closes, make sure focus isn't left on the profile picture or search */
    void onSidebarClosed() {
        if (hasFocus()) {
            focusContent();
        }
    }

    private void focusContent() {
        View content = mRoot.findViewById(R.id.scale_frame);

        if (content != null) {
            content.requestFocus();
        }
    }

    VerticalGridView getSectionsGrid() {
        HeadersSupportFragment headers = mFragment.getHeadersSupportFragment();
        return headers != null ? headers.getVerticalGridView() : null;
    }

    // ---------------------------------------------------------------- section icons

    /**
     * Lays SmartTube's sidebar out like the PSD: buttons 30dp, 40dp apart from Home at 177.5dp,
     * Settings pinned to 495dp, nothing scrolls. Called after every layout pass (cheap: only
     * touches views when something is off).
     */
    void layoutSections(int selected) {
        HeadersSupportFragment headers = mFragment.getHeadersSupportFragment();
        View headersView = headers != null ? headers.getView() : null;
        VerticalGridView grid = getSectionsGrid();

        if (headersView == null || grid == null) {
            return;
        }

        View fade = headersView.findViewById(R.id.fade_out_edge);
        if (fade != null && fade.getVisibility() != View.GONE) {
            fade.setVisibility(View.GONE);
        }

        if (grid.getWindowAlignment() != VerticalGridView.WINDOW_ALIGN_BOTH_EDGE) {
            grid.setWindowAlignment(VerticalGridView.WINDOW_ALIGN_BOTH_EDGE);
        }

        int side = (dp(WIDTH_DP) - dp(BUTTON_DP)) / 2;
        int top = dp(FIRST_TOP_DP);

        if (grid.getPaddingTop() != top || grid.getPaddingLeft() != side) {
            grid.setPadding(side, top, side, dp(20f));
            grid.setClipToPadding(false);
        }

        int spacing = dp(STEP_DP) - dp(BUTTON_DP);
        if (grid.getVerticalSpacing() != spacing) {
            grid.setVerticalSpacing(spacing);
        }

        hookSections();

        for (int i = 0; i < grid.getChildCount(); i++) {
            View child = grid.getChildAt(i);
            int position = grid.getChildAdapterPosition(child);
            View header = child instanceof ViewGroup && ((ViewGroup) child).getChildCount() > 0
                    ? ((ViewGroup) child).getChildAt(0) : child;
            long id = getHeaderId(grid, child);

            if (child.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
                ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) child.getLayoutParams();
                int margin = 0;

                if (id == MediaGroup.TYPE_SETTINGS && position >= 0) {
                    margin = Math.max(0, dp(SETTINGS_TOP_DP) - (top + position * dp(STEP_DP)));
                }

                if (params.topMargin != margin || params.width != dp(BUTTON_DP) || params.height != dp(BUTTON_DP)) {
                    params.topMargin = margin;
                    params.width = dp(BUTTON_DP);
                    params.height = dp(BUTTON_DP);
                    child.setLayoutParams(params);
                }
            }

            boolean current = position == selected;
            if (!Boolean.valueOf(current).equals(header.getTag(R.id.retube_current))) {
                header.setTag(R.id.retube_current, current);
                updateHeader(header);
            }
        }
    }

    private static long getHeaderId(VerticalGridView grid, View child) {
        try {
            Object holder = grid.getChildViewHolder(child);
            Object item = holder instanceof androidx.leanback.widget.ItemBridgeAdapter.ViewHolder
                    ? ((androidx.leanback.widget.ItemBridgeAdapter.ViewHolder) holder).getItem() : null;
            HeaderItem header = item instanceof androidx.leanback.widget.Row ? ((androidx.leanback.widget.Row) item).getHeaderItem() : null;
            return header != null ? header.getId() : -1;
        } catch (Exception e) {
            return -1;
        }
    }

    /** Where a section's button sits in the sidebar (same spots as the restyled SmartTube sidebar) */
    static int sectionTop(Context context, int position, long sectionId) {
        int top = dp(context, FIRST_TOP_DP) + position * dp(context, STEP_DP);

        if (sectionId == MediaGroup.TYPE_SETTINGS) {
            top = Math.max(top, dp(context, SETTINGS_TOP_DP));
        }

        return top;
    }

    /** The PSD icon for a section, 0 for sections without one (they keep SmartTube's icon) */
    static int getIcon(long sectionId) {
        if (sectionId == MediaGroup.TYPE_HOME) {
            return R.drawable.retube_ic_home;
        } else if (sectionId == MediaGroup.TYPE_SHORTS) {
            return R.drawable.retube_ic_shorts;
        } else if (sectionId == MediaGroup.TYPE_SUBSCRIPTIONS) {
            return R.drawable.retube_ic_subscriptions;
        } else if (sectionId == MediaGroup.TYPE_HISTORY) {
            return R.drawable.retube_ic_history;
        } else if (sectionId == MediaGroup.TYPE_USER_PLAYLISTS) {
            return R.drawable.retube_ic_playlists;
        } else if (sectionId == MediaGroup.TYPE_SETTINGS) {
            return R.drawable.retube_ic_settings;
        }
        return 0;
    }

    /** Called by IconHeaderItemPresenter when it creates a section button */
    static void styleHeader(View header) {
        Context context = header.getContext();
        View label = header.findViewById(R.id.header_label);

        if (label != null) {
            label.setVisibility(View.GONE);
        }

        View icon = header.findViewById(R.id.header_icon);

        if (icon instanceof ImageView) {
            ViewGroup.LayoutParams params = icon.getLayoutParams();
            if (params != null) {
                params.width = dp(context, ICON_DP);
                params.height = dp(context, ICON_DP);
            }
            ((ImageView) icon).setScaleType(ImageView.ScaleType.FIT_CENTER);
        }

        if (header instanceof android.widget.LinearLayout) {
            ((android.widget.LinearLayout) header).setGravity(Gravity.CENTER);
        }

        header.setPadding(0, 0, 0, 0);
        header.setLayoutParams(new ViewGroup.MarginLayoutParams(dp(context, BUTTON_DP), dp(context, BUTTON_DP)));
        header.setAlpha(1f);
        header.setOnFocusChangeListener((v, hasFocus) -> updateHeader(v));
        updateHeader(header);
    }

    /** Called by IconHeaderItemPresenter when it binds a section button */
    static void bindHeader(View header, long sectionId, boolean hasRemoteIcon) {
        View icon = header.findViewById(R.id.header_icon);

        if (icon instanceof ImageView) {
            icon.setTag(R.id.retube_rail, hasRemoteIcon); // don't tint channel avatars

            int res = hasRemoteIcon ? 0 : getIcon(sectionId);
            if (res != 0) {
                ((ImageView) icon).setImageDrawable(ContextCompat.getDrawable(header.getContext(), res));
            }
        }

        header.setAlpha(1f);
        updateHeader(header);
    }

    /** Focused: red icon. Current section: red 2px outline. */
    static void updateHeader(View header) {
        Context context = header.getContext();
        boolean focused = header.hasFocus();
        boolean current = Boolean.TRUE.equals(header.getTag(R.id.retube_current));

        header.setAlpha(1f);
        header.setBackground(current ? outline(context) : null);

        View icon = header.findViewById(R.id.header_icon);

        if (icon instanceof ImageView) {
            icon.setAlpha(1f);
            if (!Boolean.TRUE.equals(icon.getTag(R.id.retube_rail))) {
                ((ImageView) icon).setColorFilter(focused ? RED : WHITE);
            }
        }
    }

    static GradientDrawable outline(Context context) {
        GradientDrawable outline = new GradientDrawable();
        outline.setColor(Color.TRANSPARENT);
        outline.setStroke(dp(context, 1f), RED);
        outline.setCornerRadius(dp(context, 7f));
        return outline;
    }

    // ---------------------------------------------------------------- top bar

    /**
     * SmartTube's top bar in the ReTube style: no search / account / language buttons (they're in
     * the sidebar), your RETUBE wordmark top right (1711, 50 px in the PSD) and the clock under it.
     */
    static void styleTitleView(View titleView) {
        Context context = titleView.getContext();

        hide(titleView.findViewById(R.id.title_orb));
        hide(titleView.findViewById(R.id.account_orb));
        hide(titleView.findViewById(R.id.language_orb));
        hide(titleView.findViewById(R.id.title_text));

        View badge = titleView.findViewById(R.id.title_badge);

        if (badge instanceof ImageView) {
            ImageView wordmark = (ImageView) badge;
            int height = dp(context, 12.5f); // 25 px
            ViewGroup.LayoutParams params = wordmark.getLayoutParams();

            if (params != null && params.height != height) {
                params.height = height;
                params.width = ViewGroup.LayoutParams.WRAP_CONTENT;
                if (params instanceof ViewGroup.MarginLayoutParams) {
                    ((ViewGroup.MarginLayoutParams) params).setMarginStart(0);
                }
                wordmark.setLayoutParams(params);
            }

            wordmark.setAdjustViewBounds(true);
            wordmark.setMaxWidth(dp(context, 200f));
        }

        // The clock sits next to the logo in SmartTube; put it under the wordmark, right aligned
        View clock = titleView.findViewById(R.id.global_time);
        View clockColumn = clock != null && clock.getParent() instanceof View ? (View) clock.getParent() : null;
        View logoRow = clockColumn != null && clockColumn.getParent() instanceof android.widget.LinearLayout
                ? (View) clockColumn.getParent() : null;

        if (logoRow != null && logoRow.getTag(R.id.retube_current) == null) {
            logoRow.setTag(R.id.retube_current, Boolean.TRUE);
            android.widget.LinearLayout row = (android.widget.LinearLayout) logoRow;
            row.setOrientation(android.widget.LinearLayout.VERTICAL);
            row.setGravity(Gravity.END);
            row.removeView(clockColumn);
            android.widget.LinearLayout.LayoutParams columnParams = new android.widget.LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            columnParams.gravity = Gravity.END;
            columnParams.topMargin = dp(context, 3f);
            row.addView(clockColumn, columnParams);

            if (clockColumn instanceof android.widget.LinearLayout) {
                ((android.widget.LinearLayout) clockColumn).setGravity(Gravity.END);
            }

            styleClock(clock);
            styleClock(titleView.findViewById(R.id.global_date));
        }
    }

    private static void styleClock(View view) {
        if (!(view instanceof TextView)) {
            return;
        }

        TextView text = (TextView) view;
        text.setShadowLayer(0, 0, 0, 0);
        text.setTextColor(0xB3FFFFFF);
        text.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 9f);
        text.setIncludeFontPadding(false);
        text.setTypeface(font(text.getContext(), R.font.retube_saira_semibold, Typeface.BOLD));
    }

    private static void hide(View view) {
        if (view != null && view.getVisibility() != View.GONE) {
            view.setVisibility(View.GONE);
        }
    }

    // ---------------------------------------------------------------- helpers

    static String getVersion(Context context) {
        try {
            PackageInfo info = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            return info.versionName != null ? "v" + info.versionName : "";
        } catch (Exception e) {
            return "";
        }
    }

    /** Saira on Android 8+, the system font before */
    static Typeface font(Context context, int fontRes, int fallbackStyle) {
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            try {
                Typeface font = ResourcesCompat.getFont(context, fontRes);
                if (font != null) {
                    return font;
                }
            } catch (Exception e) {
                // fall back to the system font
            }
        }
        return Typeface.create("sans-serif-condensed", fallbackStyle);
    }

    private static GradientDrawable rounded(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(radius);
        return drawable;
    }

    private int dp(float value) {
        return dp(mContext, value);
    }

    static int dp(Context context, float value) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, context.getResources().getDisplayMetrics()));
    }
}
