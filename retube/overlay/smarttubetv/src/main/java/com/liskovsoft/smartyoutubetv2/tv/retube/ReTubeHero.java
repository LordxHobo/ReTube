package com.liskovsoft.smartyoutubetv2.tv.retube;

import android.content.Context;
import android.graphics.Outline;
import android.os.Build;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.res.ResourcesCompat;

import com.bumptech.glide.Glide;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.BrowsePresenter;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.liskovsoft.smartyoutubetv2.tv.ui.browse.BrowseFragment;
import com.liskovsoft.smartyoutubetv2.tv.ui.widgets.complexcardview.ComplexImageCardView;

/**
 * Drift: big preview of the focused video above the rows (thumbnail, title, channel line, chips).
 * Read-only: OK on the card still opens the video as usual.
 */
public final class ReTubeHero {
    private static final int TOP_DP = 78;
    private static final int HEIGHT_DP = 190;
    private static final int THUMB_WIDTH_DP = 336;
    /** How far the rows move down to make room (they normally start at ~130dp) */
    private static final int SHIFT_DP = 150;

    private final BrowseFragment mFragment;
    private final ViewGroup mRoot;
    private final Context mContext;
    private final LinearLayout mView;
    private final ImageView mThumb;
    private final View mProgress;
    private final FrameLayout mProgressTrack;
    private final TextView mKicker;
    private final TextView mTitle;
    private final TextView mMeta;
    private final LinearLayout mChips;
    private final int mTextColor;
    private final int mSubColor;
    private final int mAccent;
    private final int mChipBackground;
    private Video mShown;
    private boolean mHasVideo;
    private boolean mHeadersShown;

    private ReTubeHero(BrowseFragment fragment, ViewGroup root) {
        mFragment = fragment;
        mRoot = root;
        mContext = root.getContext();
        mTextColor = ReTubeTheme.color(mContext, R.attr.cardDefaultTextColor, R.color.card_default_text);
        mSubColor = ReTubeTheme.color(mContext, R.attr.cardContentTextColor, R.color.card_default_text);
        mAccent = ReTubeTheme.color(mContext, R.attr.navFocusBackground, R.color.red);
        mChipBackground = ReTubeTheme.color(mContext, R.attr.navBarBackground, R.color.card_selected_background_grey);

        mView = new LinearLayout(mContext);
        mView.setOrientation(LinearLayout.HORIZONTAL);
        mView.setGravity(Gravity.CENTER_VERTICAL);
        mView.setFocusable(false);
        mView.setVisibility(View.GONE);

        // Thumbnail with a progress line
        FrameLayout thumbFrame = new FrameLayout(mContext);
        mThumb = new ImageView(mContext);
        mThumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        mThumb.setBackground(ReTubeNav.rounded(mChipBackground, dp(16)));
        thumbFrame.addView(mThumb, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        mProgressTrack = new FrameLayout(mContext);
        mProgressTrack.setBackground(ReTubeNav.rounded(0x40FFFFFF, dp(2)));
        mProgress = new View(mContext);
        mProgress.setBackground(ReTubeNav.rounded(mAccent, dp(2)));
        mProgressTrack.addView(mProgress, new FrameLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT));
        FrameLayout.LayoutParams trackParams = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(4), Gravity.BOTTOM);
        trackParams.setMargins(dp(14), 0, dp(14), dp(14));
        thumbFrame.addView(mProgressTrack, trackParams);
        roundCorners(thumbFrame, dp(16));
        mView.addView(thumbFrame, new LinearLayout.LayoutParams(dp(THUMB_WIDTH_DP), dp(THUMB_WIDTH_DP * 9 / 16)));

        // Text column
        LinearLayout text = new LinearLayout(mContext);
        text.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams textParams = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        textParams.setMarginStart(dp(32));
        mView.addView(text, textParams);

        mKicker = textView(12, mAccent, true);
        mKicker.setAllCaps(true);
        if (Build.VERSION.SDK_INT >= 21) {
            mKicker.setLetterSpacing(0.08f);
        }
        text.addView(mKicker);

        mTitle = textView(30, mTextColor, true);
        mTitle.setMaxLines(2);
        mTitle.setEllipsize(TextUtils.TruncateAt.END);
        mTitle.setLineSpacing(0, 1.05f);
        mTitle.setTypeface(getHeadingFont());
        text.addView(mTitle, margins(dp(8)));

        mMeta = textView(15, mSubColor, false);
        mMeta.setSingleLine(true);
        mMeta.setEllipsize(TextUtils.TruncateAt.END);
        text.addView(mMeta, margins(dp(8)));

        mChips = new LinearLayout(mContext);
        mChips.setOrientation(LinearLayout.HORIZONTAL);
        text.addView(mChips, margins(dp(12)));

        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(HEIGHT_DP), Gravity.TOP);
        params.setMargins(dp(56), dp(TOP_DP), dp(56), 0);
        mRoot.addView(mView, params);
    }

    /** Attached by ReTubeNav when the style has the preview (Drift) */
    static ReTubeHero attach(BrowseFragment fragment, ViewGroup root) {
        if (ReTubeTheme.intAttr(root.getContext(), R.attr.retubeHero, 0) != 1) {
            return null;
        }

        ReTubeHero hero = new ReTubeHero(fragment, root);
        root.getViewTreeObserver().addOnGlobalFocusChangeListener(new ViewTreeObserver.OnGlobalFocusChangeListener() {
            @Override
            public void onGlobalFocusChanged(View oldFocus, View newFocus) {
                hero.onFocusChanged(newFocus);
            }
        });
        return hero;
    }

    void onHeadersShown(boolean shown) {
        if (mHeadersShown != shown) {
            mHeadersShown = shown;
            updateVisibility();
        }
    }

    private void onFocusChanged(View newFocus) {
        if (newFocus == null || !isInside(newFocus, mRoot)) {
            return;
        }

        if (isVideoCard(newFocus)) {
            // The browse screen stores the focused video on the same event, so read it right after
            mRoot.postDelayed(this::showCurrentVideo, 30);
        } else if (isInside(newFocus, mFragment.getMainFragment() != null ? mFragment.getMainFragment().getView() : null)) {
            // Something else in the content (settings cards etc.): no preview
            mHasVideo = false;
            updateVisibility();
        }
        // Focus in the top bar or sidebar: keep the preview as it is
    }

    private void showCurrentVideo() {
        BrowsePresenter presenter = BrowsePresenter.instance(mContext);
        Video video = presenter != null ? presenter.getCurrentVideo() : null;

        if (video == null) {
            mHasVideo = false;
            updateVisibility();
            return;
        }

        mHasVideo = true;

        if (video != mShown) {
            mShown = video;
            bind(video);
        }

        updateVisibility();
    }

    private void bind(Video video) {
        String image = video.bgImageUrl != null ? video.bgImageUrl : video.cardImageUrl;
        if (image != null) {
            Glide.with(mContext).load(image).centerCrop().into(mThumb);
        } else {
            mThumb.setImageDrawable(null);
        }

        float percent = video.percentWatched;
        boolean inProgress = percent > 0 && percent < 100;
        mProgressTrack.setVisibility(inProgress ? View.VISIBLE : View.GONE);
        if (inProgress) {
            mProgressTrack.post(() -> {
                ViewGroup.LayoutParams p = mProgress.getLayoutParams();
                p.width = (int) (mProgressTrack.getWidth() * percent / 100f);
                mProgress.setLayoutParams(p);
            });
        }

        String kicker;
        if (video.isLive) {
            kicker = "Live now";
        } else if (video.isUpcoming) {
            kicker = "Upcoming";
        } else if (inProgress) {
            long leftMin = Math.max(1, (video.getDurationMs() - video.getPositionMs()) / 60_000);
            kicker = video.getDurationMs() > 0 ? "Continue watching · " + leftMin + " min left" : "Continue watching";
        } else {
            kicker = video.getAuthor() != null ? video.getAuthor() : "";
        }
        mKicker.setText(kicker);
        mKicker.setVisibility(TextUtils.isEmpty(kicker) ? View.GONE : View.VISIBLE);

        mTitle.setText(video.title);
        mMeta.setText(video.secondTitle);
        mMeta.setVisibility(TextUtils.isEmpty(video.secondTitle) ? View.GONE : View.VISIBLE);

        mChips.removeAllViews();
        if (video.isLive) {
            addChip("LIVE", true);
        } else if (video.getDurationMs() > 0) {
            addChip(formatDuration(video.getDurationMs()), false);
        }
        if (!TextUtils.isEmpty(video.badge) && !video.badge.equals(formatDuration(video.getDurationMs()))) {
            addChip(video.badge, false);
        }
        mChips.setVisibility(mChips.getChildCount() > 0 ? View.VISIBLE : View.GONE);
    }

    private void addChip(String label, boolean accent) {
        TextView chip = textView(13, accent ? 0xFF0B0B0E : mTextColor, true);
        chip.setText(label);
        chip.setPadding(dp(10), dp(4), dp(10), dp(4));
        chip.setBackground(ReTubeNav.rounded(accent ? mAccent : mChipBackground, dp(8)));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (mChips.getChildCount() > 0) {
            params.setMarginStart(dp(8));
        }
        mChips.addView(chip, params);
    }

    /** Show the preview and move the rows down, or hide it and put them back */
    private void updateVisibility() {
        boolean show = mHasVideo && !mHeadersShown;
        mView.setVisibility(show ? View.VISIBLE : View.GONE);

        View content = mRoot.findViewById(R.id.scale_frame);
        if (content != null) {
            content.setTranslationY(show ? dp(SHIFT_DP) : 0);
        }
    }

    private static boolean isVideoCard(View view) {
        View v = view;
        while (v != null) {
            if (v instanceof ComplexImageCardView) {
                return true;
            }
            v = v.getParent() instanceof View ? (View) v.getParent() : null;
        }
        return false;
    }

    private static boolean isInside(View view, View container) {
        if (container == null) {
            return false;
        }
        View v = view;
        while (v != null) {
            if (v == container) {
                return true;
            }
            v = v.getParent() instanceof View ? (View) v.getParent() : null;
        }
        return false;
    }

    private static String formatDuration(long ms) {
        long total = ms / 1000;
        long h = total / 3600;
        long m = (total % 3600) / 60;
        long s = total % 60;
        return h > 0 ? String.format(java.util.Locale.US, "%d:%02d:%02d", h, m, s)
                : String.format(java.util.Locale.US, "%d:%02d", m, s);
    }

    private android.graphics.Typeface getHeadingFont() {
        if (Build.VERSION.SDK_INT >= 26) {
            try {
                android.graphics.Typeface font = ResourcesCompat.getFont(mContext, R.font.retube_space_grotesk_bold);
                if (font != null) {
                    return font;
                }
            } catch (Exception e) {
                // fall back to the system font
            }
        }
        return android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD);
    }

    private TextView textView(int sp, int color, boolean strong) {
        TextView view = new TextView(mContext);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        view.setTextColor(color);
        view.setTypeface(ReTubeNav.getFont(mContext, strong));
        return view;
    }

    private static LinearLayout.LayoutParams margins(int top) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = top;
        return params;
    }

    private static void roundCorners(View view, int radius) {
        if (Build.VERSION.SDK_INT >= 21) {
            view.setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View v, Outline outline) {
                    outline.setRoundRect(0, 0, v.getWidth(), v.getHeight(), radius);
                }
            });
            view.setClipToOutline(true);
        }
    }

    private int dp(int value) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, mContext.getResources().getDisplayMetrics());
    }
}
