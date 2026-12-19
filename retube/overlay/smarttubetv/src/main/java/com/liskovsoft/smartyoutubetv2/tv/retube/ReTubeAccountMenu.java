package com.liskovsoft.smartyoutubetv2.tv.retube;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.request.RequestOptions;
import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup;
import com.liskovsoft.mediaserviceinterfaces.oauth.Account;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.BrowsePresenter;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.SignInPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.dialogs.AccountSelectionPresenter;
import com.liskovsoft.smartyoutubetv2.common.misc.MediaServiceManager;
import com.liskovsoft.smartyoutubetv2.tv.R;

import java.util.ArrayList;
import java.util.List;

/**
 * ReTube style account menu (design: "Account"), opened from the profile picture:
 * your account with "View your channel", Switch account, Add account, Sign out.
 * The screen behind dims; Back (or Left/Right) closes it.
 */
final class ReTubeAccountMenu {
    private final ViewGroup mRoot;
    private final Context mContext;
    private final View mReturnFocus;
    private Overlay mOverlay;

    ReTubeAccountMenu(ViewGroup root, View returnFocus) {
        mRoot = root;
        mContext = root.getContext();
        mReturnFocus = returnFocus;
    }

    boolean isShowing() {
        return mOverlay != null && mOverlay.getParent() != null;
    }

    void show() {
        if (isShowing()) {
            return;
        }

        MediaServiceManager.instance().loadAccounts(accounts -> build(accounts != null ? accounts : new ArrayList<>()));
    }

    void close() {
        if (mOverlay != null && mOverlay.getParent() != null) {
            mRoot.removeView(mOverlay);
        }
        mOverlay = null;

        if (mReturnFocus != null) {
            mReturnFocus.requestFocus();
        }
    }

    private void build(List<Account> accounts) {
        Account current = null;
        for (Account account : accounts) {
            if (account.isSelected()) {
                current = account;
            }
        }

        mOverlay = new Overlay(mContext);

        // Dim everything right of the sidebar (62% black)
        View dim = new View(mContext);
        dim.setBackgroundColor(0x9E000000);
        FrameLayout.LayoutParams dimParams = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        dimParams.leftMargin = dp(ReTubeSidebar.WIDTH_DP);
        mOverlay.addView(dim, dimParams);

        // Panel: 470 px wide at (150, 22), #161616, rounded 22 px
        LinearLayout panel = new LinearLayout(mContext);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(11f), dp(11f), dp(11f), dp(11f));
        panel.setBackground(ReTubeHome.rounded(ReTubeSidebar.SIDEBAR_BG, dp(11f)));
        if (android.os.Build.VERSION.SDK_INT >= 21) {
            panel.setElevation(dp(12f));
        }
        FrameLayout.LayoutParams panelParams = new FrameLayout.LayoutParams(dp(300f), ViewGroup.LayoutParams.WRAP_CONTENT);
        panelParams.leftMargin = dp(75f);
        panelParams.topMargin = dp(11f);
        mOverlay.addView(panel, panelParams);

        List<View> items = new ArrayList<>();

        if (current != null) {
            // Your account: big avatar, name, "@handle · View your channel"
            View me = row(current.getAvatarImageUrl(), name(current), handle(current), 44f, 17f, true);
            me.setOnClickListener(v -> {
                close();
                // Your own uploads ("My videos" section, opened even when it's hidden in the sidebar)
                BrowsePresenter.instance(mContext).selectSection(MediaGroup.TYPE_MY_VIDEOS);
            });
            panel.addView(me);
            items.add(me);
            panel.addView(divider());
        }

        TextView label = ReTubeHome.text(mContext, R.font.retube_saira_extrabold, 11f, Color.WHITE);
        label.setText(R.string.retube_switch_account);
        label.setAllCaps(true);
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        labelParams.setMargins(dp(9f), dp(8f), dp(9f), dp(4f));
        panel.addView(label, labelParams);

        for (final Account account : accounts) {
            boolean isCurrent = account == current;
            View item = row(account.getAvatarImageUrl(), name(account),
                    isCurrent ? mContext.getString(R.string.retube_signed_in) : account.getEmail(), 30f, 14f, false);
            if (isCurrent) {
                ImageView check = new ImageView(mContext);
                check.setImageResource(R.drawable.retube_ic_check);
                ((LinearLayout) item).addView(check, new LinearLayout.LayoutParams(dp(16f), dp(16f)));
            }
            item.setOnClickListener(v -> {
                close();
                if (account != MediaServiceManager.instance().getSelectedAccount()) {
                    AccountSelectionPresenter.instance(mContext).selectAccount(account);
                }
            });
            panel.addView(item);
            items.add(item);
        }

        View add = textRow(mContext.getString(R.string.retube_add_account), true);
        add.setOnClickListener(v -> {
            close();
            SignInPresenter.instance(mContext).start();
        });
        panel.addView(add);
        items.add(add);

        if (current != null) {
            panel.addView(divider());
            View signOut = textRow(mContext.getString(R.string.retube_sign_out), false);
            signOut.setOnClickListener(v -> {
                close();
                AccountSelectionPresenter.instance(mContext).selectAccount(null); // "without account"
            });
            panel.addView(signOut);
            items.add(signOut);
        }

        // Up/Down stay inside the menu
        for (int i = 0; i < items.size(); i++) {
            final View item = items.get(i);
            final View up = i > 0 ? items.get(i - 1) : null;
            final View down = i < items.size() - 1 ? items.get(i + 1) : null;
            item.setOnKeyListener((v, keyCode, event) -> {
                if (event.getAction() != KeyEvent.ACTION_DOWN) {
                    return keyCode == KeyEvent.KEYCODE_DPAD_UP || keyCode == KeyEvent.KEYCODE_DPAD_DOWN;
                }
                if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                    if (up != null) {
                        up.requestFocus();
                    }
                    return true;
                }
                if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                    if (down != null) {
                        down.requestFocus();
                    }
                    return true;
                }
                return false;
            });
        }

        // On top of everything
        mRoot.addView(mOverlay, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Start on the current account in the list (or the first item)
        View start = items.isEmpty() ? null : items.get(0);
        if (current != null && items.size() > 1) {
            start = items.get(1 + accounts.indexOf(current));
        }
        if (start != null) {
            start.requestFocus();
        }
    }

    // ---------------------------------------------------------------- rows

    private View row(String avatarUrl, String title, String subtitle, float avatarDp, float titleDp, boolean isMe) {
        LinearLayout row = new LinearLayout(mContext);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(9f), dp(7f), dp(9f), dp(7f));
        row.setFocusable(true);
        row.setFocusableInTouchMode(true);

        ImageView avatar = new ImageView(mContext);
        avatar.setScaleType(ImageView.ScaleType.CENTER_CROP);
        avatar.setBackground(circle(0xFF2A2A2A));
        if (!TextUtils.isEmpty(avatarUrl)) {
            Glide.with(mContext).load(avatarUrl).apply(RequestOptions.circleCropTransform()).into(avatar);
        } else {
            avatar.setImageResource(R.drawable.retube_ic_account);
        }
        row.addView(avatar, new LinearLayout.LayoutParams(dp(avatarDp), dp(avatarDp)));

        LinearLayout texts = new LinearLayout(mContext);
        texts.setOrientation(LinearLayout.VERTICAL);
        final TextView titleText = ReTubeHome.text(mContext, R.font.retube_saira_semibold, titleDp, Color.WHITE);
        titleText.setText(title);
        titleText.setSingleLine(true);
        titleText.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(titleText);
        TextView subtitleText = ReTubeHome.text(mContext, R.font.retube_saira_light, 10.5f, 0xFFAAAAAA);
        subtitleText.setSingleLine(true);
        subtitleText.setEllipsize(TextUtils.TruncateAt.END);
        if (isMe) {
            String link = mContext.getString(R.string.retube_view_channel);
            String prefix = TextUtils.isEmpty(subtitle) ? "" : subtitle + " · ";
            android.text.SpannableString text = new android.text.SpannableString(prefix + link);
            text.setSpan(new android.text.style.ForegroundColorSpan(ReTubeSidebar.RED), prefix.length(), text.length(), 0);
            subtitleText.setText(text);
        } else {
            subtitleText.setText(subtitle);
            subtitleText.setVisibility(TextUtils.isEmpty(subtitle) ? View.GONE : View.VISIBLE);
        }
        texts.addView(subtitleText);
        LinearLayout.LayoutParams textsParams = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        textsParams.setMarginStart(dp(10f));
        row.addView(texts, textsParams);

        row.setOnFocusChangeListener((v, hasFocus) -> styleRow(v, titleText, hasFocus, isMe));
        styleRow(row, titleText, false, isMe);
        return row;
    }

    private View textRow(String text, boolean isAdd) {
        LinearLayout row = new LinearLayout(mContext);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(isAdd ? 8f : 10f), dp(6f), dp(8f), dp(6f));
        row.setFocusable(true);
        row.setFocusableInTouchMode(true);

        if (isAdd) {
            TextView plus = ReTubeHome.text(mContext, R.font.retube_saira_light, 16f, 0xFFAAAAAA);
            plus.setText("+");
            plus.setGravity(Gravity.CENTER);
            GradientDrawable dashed = new GradientDrawable();
            dashed.setShape(GradientDrawable.OVAL);
            dashed.setColor(Color.TRANSPARENT);
            dashed.setStroke(dp(1f), 0xFF555555, dp(3f), dp(2f));
            plus.setBackground(dashed);
            LinearLayout.LayoutParams plusParams = new LinearLayout.LayoutParams(dp(26f), dp(26f));
            plusParams.setMarginEnd(dp(8f));
            row.addView(plus, plusParams);
        }

        final TextView label = ReTubeHome.text(mContext, R.font.retube_saira_regular, 13f, 0xFFAAAAAA);
        label.setText(text);
        row.addView(label);

        row.setOnFocusChangeListener((v, hasFocus) -> {
            v.setBackground(hasFocus ? ReTubeHome.rounded(0xFF262626, dp(7f)) : null);
            label.setTextColor(hasFocus ? ReTubeSidebar.RED : 0xFFAAAAAA);
        });
        return row;
    }

    private void styleRow(View row, TextView title, boolean focused, boolean isMe) {
        if (focused || isMe) {
            GradientDrawable background = ReTubeHome.rounded(0xFF262626, dp(7f));
            if (focused) {
                // Red bar on the left edge (design: inset 4 px #FF0000)
                android.graphics.drawable.LayerDrawable layers = new android.graphics.drawable.LayerDrawable(
                        new android.graphics.drawable.Drawable[]{background, bar()});
                layers.setLayerInset(1, 0, dp(4f), 0, dp(4f));
                row.setBackground(layers);
            } else {
                row.setBackground(background);
            }
        } else {
            row.setBackground(null);
        }
        title.setTextColor(focused ? ReTubeSidebar.RED : Color.WHITE);
        title.setTypeface(ReTubeSidebar.font(mContext,
                focused ? R.font.retube_saira_extrabold : R.font.retube_saira_semibold,
                focused ? Typeface.BOLD : Typeface.NORMAL));
    }

    private android.graphics.drawable.Drawable bar() {
        GradientDrawable bar = new GradientDrawable();
        bar.setColor(ReTubeSidebar.RED);
        bar.setCornerRadius(dp(1f));
        android.graphics.drawable.InsetDrawable inset = new android.graphics.drawable.InsetDrawable(bar, 0, 0, 0, 0);
        android.graphics.drawable.ClipDrawable clip = new android.graphics.drawable.ClipDrawable(inset, Gravity.START, android.graphics.drawable.ClipDrawable.HORIZONTAL);
        clip.setLevel(100); // ~1% of the width: a thin bar on the left
        return clip;
    }

    private View divider() {
        View line = new View(mContext);
        line.setBackgroundColor(0xFF2C2C2C);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(0.5f)));
        params.setMargins(dp(4f), dp(6f), dp(4f), dp(6f));
        line.setLayoutParams(params);
        return line;
    }

    private static GradientDrawable circle(int color) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setShape(GradientDrawable.OVAL);
        drawable.setColor(color);
        return drawable;
    }

    private static String name(Account account) {
        if (!TextUtils.isEmpty(account.getName())) {
            return account.getName();
        }
        return account.getEmail() != null ? account.getEmail().split("@")[0] : "";
    }

    private static String handle(Account account) {
        return account.getEmail();
    }

    private int dp(float value) {
        return ReTubeSidebar.dp(mContext, value);
    }

    /** Catches Back (and Left/Right) to close the menu */
    private final class Overlay extends FrameLayout {
        Overlay(Context context) {
            super(context);
            setClickable(true); // swallow touches behind the menu
        }

        @Override
        public boolean dispatchKeyEvent(KeyEvent event) {
            int code = event.getKeyCode();
            if (code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT) {
                if (event.getAction() == KeyEvent.ACTION_UP) {
                    close();
                }
                return true;
            }
            return super.dispatchKeyEvent(event);
        }
    }
}
