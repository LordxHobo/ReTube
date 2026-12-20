package com.liskovsoft.smartyoutubetv2.tv.retube;

import android.content.Context;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.MultiTransformation;
import com.bumptech.glide.load.resource.bitmap.CenterCrop;
import com.bumptech.glide.load.resource.bitmap.RoundedCorners;
import com.bumptech.glide.request.RequestOptions;
import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup;
import com.liskovsoft.mediaserviceinterfaces.oauth.Account;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.BrowsePresenter;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.service.SidebarService;
import com.liskovsoft.smartyoutubetv2.common.misc.MediaServiceManager;
import com.liskovsoft.smartyoutubetv2.tv.R;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The ReTube sidebar on the search screen (design board "Search"): profile picture and name,
 * search (current, red outline), the same sections as Home's sidebar, Settings and the version.
 * Picking a section goes back to the main screen on that section.
 */
final class ReTubeSearchSidebar {
    private static final int[] SECTIONS = {
            MediaGroup.TYPE_HOME,
            MediaGroup.TYPE_SHORTS,
            MediaGroup.TYPE_SUBSCRIPTIONS,
            MediaGroup.TYPE_HISTORY,
            MediaGroup.TYPE_USER_PLAYLISTS,
            MediaGroup.TYPE_SETTINGS
    };

    private ReTubeSearchSidebar() {
    }

    /** Adds the sidebar on the left of the search screen and moves the rest over */
    static void attach(final ViewGroup root) {
        final Context context = root.getContext();
        if (root.findViewById(R.id.retube_search_sidebar) != null) {
            return;
        }

        int width = dp(context, ReTubeSidebar.WIDTH_DP);

        // Everything else moves right by the sidebar's width; the sidebar sits in that space
        root.setPadding(root.getPaddingLeft() + width, root.getPaddingTop(), root.getPaddingRight(), root.getPaddingBottom());
        root.setClipToPadding(false);

        FrameLayout chrome = new FrameLayout(context);
        chrome.setId(R.id.retube_search_sidebar);
        chrome.setBackgroundColor(ReTubeSidebar.SIDEBAR_BG);
        chrome.setClipChildren(false);

        View edge = new View(context);
        edge.setBackgroundColor(ReTubeSidebar.RED);
        chrome.addView(edge, new FrameLayout.LayoutParams(Math.max(1, dp(context, 0.5f)), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.END));

        // Profile picture (opens ReTube's account menu) and name
        final int ring = dp(context, 3.5f);
        final FrameLayout avatarFrame = new FrameLayout(context);
        avatarFrame.setFocusable(true);
        avatarFrame.setFocusableInTouchMode(true);
        avatarFrame.setPadding(ring, ring, ring, ring);
        avatarFrame.setContentDescription(context.getString(R.string.retube_account));
        ImageView avatar = new ImageView(context);
        avatar.setScaleType(ImageView.ScaleType.CENTER_CROP);
        avatarFrame.addView(avatar, new FrameLayout.LayoutParams(dp(context, 37.5f), dp(context, 37.5f)));
        FrameLayout.LayoutParams avatarParams = new FrameLayout.LayoutParams(dp(context, 37.5f) + ring * 2, dp(context, 37.5f) + ring * 2);
        avatarParams.leftMargin = dp(context, 12.5f) - ring;
        avatarParams.topMargin = dp(context, 14f) - ring;
        chrome.addView(avatarFrame, avatarParams);
        avatarFrame.setOnFocusChangeListener((v, hasFocus) ->
                v.setBackground(hasFocus ? ReTubeHome.ring(dp(context, 1.5f), ReTubeSidebar.RED, dp(context, 8f)) : null));

        TextView name = new TextView(context);
        name.setGravity(Gravity.CENTER_HORIZONTAL);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setAllCaps(true);
        name.setTextColor(Color.WHITE);
        name.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 7f);
        ReTubeHome.letterSpacing(name, 0.3f);
        name.setIncludeFontPadding(false);
        name.setTypeface(ReTubeSidebar.font(context, R.font.retube_saira_semibold, Typeface.BOLD));
        name.setPadding(dp(context, 3), 0, dp(context, 3), 0);
        FrameLayout.LayoutParams nameParams = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nameParams.topMargin = dp(context, 52f);
        chrome.addView(name, nameParams);
        bindAccount(context, avatar, name);

        final ReTubeAccountMenu[] menu = new ReTubeAccountMenu[1];
        avatarFrame.setOnClickListener(v -> {
            if (menu[0] == null) {
                menu[0] = new ReTubeAccountMenu(root, avatarFrame);
            }
            menu[0].show();
        });

        // Search: this screen, so it keeps the red outline
        FrameLayout search = button(context, R.drawable.retube_ic_search, true);
        search.setOnClickListener(v -> {
            View editor = root.findViewById(R.id.lb_search_text_editor);
            if (editor != null) {
                editor.requestFocus();
            }
        });
        chrome.addView(search, position(context, dp(context, ReTubeSidebar.SEARCH_TOP_DP)));

        // Sections, in the user's order
        List<Integer> sections = getSections(context);
        int index = 0;
        for (final int sectionId : sections) {
            FrameLayout button = button(context, ReTubeSidebar.getIcon(sectionId), false);
            button.setOnClickListener(v -> BrowsePresenter.instance(context).selectSection(sectionId));
            chrome.addView(button, position(context, ReTubeSidebar.sectionTop(context, index, sectionId)));
            index++;
        }

        TextView version = new TextView(context);
        version.setGravity(Gravity.CENTER_HORIZONTAL);
        version.setSingleLine(true);
        version.setEllipsize(TextUtils.TruncateAt.END);
        version.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 6.5f);
        version.setTextColor(ReTubeSidebar.MUTED);
        version.setIncludeFontPadding(false);
        version.setTypeface(ReTubeSidebar.font(context, R.font.retube_saira_light, Typeface.NORMAL));
        version.setText(ReTubeSidebar.getVersion(context));
        FrameLayout.LayoutParams versionParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        versionParams.bottomMargin = dp(context, 4f);
        chrome.addView(version, versionParams);

        // In the padding on the left: a negative margin puts it at the screen edge
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(width, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.START | Gravity.TOP);
        params.leftMargin = -width;
        root.addView(chrome, params);

        // Right from the sidebar: back to the search bar
        View.OnKeyListener toContent = (v, keyCode, event) -> {
            if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT && event.getAction() == KeyEvent.ACTION_DOWN) {
                View editor = root.findViewById(R.id.lb_search_text_editor);
                return editor != null && editor.requestFocus();
            }
            return false;
        };
        for (int i = 0; i < chrome.getChildCount(); i++) {
            if (chrome.getChildAt(i).isFocusable()) {
                chrome.getChildAt(i).setOnKeyListener(toContent);
            }
        }
    }

    private static List<Integer> getSections(Context context) {
        final SidebarService sidebar = SidebarService.instance(context);
        List<Integer> result = new ArrayList<>();
        for (int id : SECTIONS) {
            boolean shown = sidebar == null
                    || (id == MediaGroup.TYPE_SETTINGS ? sidebar.isSettingsSectionEnabled() || sidebar.isSectionPinned(id) : sidebar.isSectionPinned(id));
            if (shown) {
                result.add(id);
            }
        }
        if (sidebar != null) {
            Collections.sort(result, (a, b) -> {
                if (a == MediaGroup.TYPE_SETTINGS || b == MediaGroup.TYPE_SETTINGS) {
                    return a == MediaGroup.TYPE_SETTINGS ? 1 : (b == MediaGroup.TYPE_SETTINGS ? -1 : 0); // Settings stays at the bottom
                }
                return Integer.compare(sidebar.getSectionIndex(a), sidebar.getSectionIndex(b));
            });
        }
        return result;
    }

    /** A 30 dp sidebar button: icon red when focused, red outline when it's the current screen */
    private static FrameLayout button(final Context context, int icon, final boolean current) {
        final FrameLayout button = new FrameLayout(context);
        button.setFocusable(true);
        button.setFocusableInTouchMode(true);
        final ImageView image = new ImageView(context);
        if (icon != 0) {
            image.setImageResource(icon);
        }
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        button.addView(image, new FrameLayout.LayoutParams(dp(context, ReTubeSidebar.ICON_DP), dp(context, ReTubeSidebar.ICON_DP), Gravity.CENTER));

        View.OnFocusChangeListener style = (v, hasFocus) -> {
            image.setColorFilter(hasFocus || current ? ReTubeSidebar.RED : Color.WHITE, PorterDuff.Mode.SRC_IN);
            button.setBackground(current ? ReTubeSidebar.outline(context) : null);
        };
        button.setOnFocusChangeListener(style);
        style.onFocusChange(button, false);
        return button;
    }

    private static FrameLayout.LayoutParams position(Context context, int top) {
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(dp(context, ReTubeSidebar.BUTTON_DP), dp(context, ReTubeSidebar.BUTTON_DP));
        params.leftMargin = (dp(context, ReTubeSidebar.WIDTH_DP) - dp(context, ReTubeSidebar.BUTTON_DP)) / 2;
        params.topMargin = top;
        return params;
    }

    private static void bindAccount(Context context, ImageView avatar, TextView name) {
        Account account = null;
        try {
            account = MediaServiceManager.instance().getSelectedAccount();
        } catch (Exception e) {
            // not ready yet
        }

        String userName = null;
        String avatarUrl = null;
        if (account != null && !account.isEmpty()) {
            userName = account.getName();
            if (TextUtils.isEmpty(userName) && !TextUtils.isEmpty(account.getEmail())) {
                userName = account.getEmail().split("@")[0];
            }
            avatarUrl = account.getAvatarImageUrl();
        }

        name.setText(TextUtils.isEmpty(userName) ? context.getString(R.string.retube_sign_in) : userName);

        if (TextUtils.isEmpty(avatarUrl)) {
            avatar.setScaleType(ImageView.ScaleType.CENTER);
            avatar.setBackground(ReTubeHome.rounded(0xFF2A2A2A, dp(context, 6f)));
            avatar.setImageResource(R.drawable.retube_ic_account);
        } else {
            Glide.with(context)
                    .load(avatarUrl)
                    .apply(RequestOptions.bitmapTransform(new MultiTransformation<>(new CenterCrop(), new RoundedCorners(dp(context, 6f)))))
                    .into(avatar);
        }
    }

    private static int dp(Context context, float value) {
        return ReTubeSidebar.dp(context, value);
    }
}
