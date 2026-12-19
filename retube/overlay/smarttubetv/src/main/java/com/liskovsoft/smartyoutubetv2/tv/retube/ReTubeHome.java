package com.liskovsoft.smartyoutubetv2.tv.retube;

import android.content.Context;
import android.content.SharedPreferences;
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
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.leanback.widget.Row;
import androidx.leanback.widget.RowPresenter;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.MultiTransformation;
import com.bumptech.glide.load.resource.bitmap.CenterCrop;
import com.bumptech.glide.load.resource.bitmap.RoundedCorners;
import com.bumptech.glide.request.RequestOptions;
import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup;
import com.liskovsoft.mediaserviceinterfaces.data.MediaItem;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.VideoGroup;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.PlaybackPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.SearchPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.SignInPresenter;
import com.liskovsoft.smartyoutubetv2.common.misc.MediaServiceManager;
import com.liskovsoft.smartyoutubetv2.common.prefs.MainUIData;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.liskovsoft.youtubeapi.service.YouTubeServiceManager;

import java.util.HashSet;
import java.util.Set;

import io.reactivex.disposables.Disposable;

/**
 * The top of Home in the ReTube style (PSD px / 2 = dp, x measured from the sidebar edge):
 * the search bar, then "Continue watching..." (newest unfinished video from your history,
 * with Dismiss) or, when signed out, "Sign in to ReTube". It's the first row of Home, so it
 * scrolls away when you move down to the other rows.
 */
public final class ReTubeHome {
    /** Height of the top block; the first video row starts right under it */
    public static final float HEADER_HEIGHT_DP = 252f;
    /** Just the search bar (nothing to continue): the rows move up */
    public static final float HEADER_COLLAPSED_DP = 66f;
    private static float sHeaderHeightDp = HEADER_HEIGHT_DP;
    private static Runnable sOnHeightChanged;
    static final float SIDE_DP = 25f;             // 176 px from the screen edge, minus the 126 px sidebar

    private static final String PREFS = "retube";
    private static final String KEY_DISMISSED = "home_dismissed";
    private static final int MAX_DISMISSED = 300;

    private static Video sContinueVideo;
    private static final java.util.Map<String, String> sUploadDates = new java.util.HashMap<>();
    private static long sLoadedAt;
    private static String sLoadedFor;
    private static Disposable sLoadAction;

    private ReTubeHome() {
    }

    /** The row object Home gets at the top (ReTube style only) */
    public static final class HeaderRow extends Row {
    }

    /** A header row for Home in the ReTube style, null for every other section/style */
    public static HeaderRow headerFor(Context context, VideoGroup group) {
        if (context == null || group == null || group.getSection() == null) {
            return null;
        }

        if (group.getSection().getId() != MediaGroup.TYPE_HOME || !isReTubeStyle(context)) {
            return null;
        }

        return new HeaderRow();
    }

    /** Current height of the top block (rows line up under it) */
    public static int headerHeightPx(Context context) {
        return ReTubeSidebar.dp(context, sHeaderHeightDp);
    }

    /** Called when the top block grows or shrinks, so Home can re-align its rows */
    public static void setOnHeightChanged(Runnable onHeightChanged) {
        sOnHeightChanged = onHeightChanged;
    }

    static boolean isReTubeStyle(Context context) {
        return ReTubeTheme.intAttr(context, R.attr.retubeNav, 0) == ReTubeNav.NAV_SIDEBAR;
    }

    // ---------------------------------------------------------------- presenter

    public static final class HeaderPresenter extends RowPresenter {
        public HeaderPresenter() {
            setHeaderPresenter(null);
            setSelectEffectEnabled(false);
        }

        @Override
        protected ViewHolder createRowViewHolder(ViewGroup parent) {
            HeaderView view = new HeaderView(parent.getContext());
            return new ViewHolder(view);
        }

        @Override
        protected void onBindRowViewHolder(ViewHolder vh, Object item) {
            super.onBindRowViewHolder(vh, item);
            ((HeaderView) vh.view).bind();
        }
    }

    // ---------------------------------------------------------------- view

    static final class HeaderView extends FrameLayout {
        private final Context mContext;
        private final FrameLayout mSearch;
        private final TextView mSearchText;
        private final FrameLayout mContinueBlock;
        private final FrameLayout mThumb;
        private final ImageView mThumbImage;
        private final TextView mDuration;
        private final View mProgress;
        private final TextView mVideoTitle;
        private final TextView mMeta;
        private final TextView mDismiss;
        private final LinearLayout mSignInBlock;
        private final TextView mSignIn;
        private Video mVideo;

        HeaderView(Context context) {
            super(context);
            mContext = context;
            setClipChildren(false);
            setClipToPadding(false);
            setFocusable(false);
            setDescendantFocusability(FOCUS_AFTER_DESCENDANTS);
            setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(HEADER_HEIGHT_DP)));

            // Search bar: 1003 x 79 px at (522, 23), pill, black
            mSearch = new FrameLayout(context);
            mSearch.setFocusable(true);
            mSearch.setFocusableInTouchMode(true);
            LinearLayout searchRow = new LinearLayout(context);
            searchRow.setOrientation(LinearLayout.HORIZONTAL);
            searchRow.setGravity(Gravity.CENTER_VERTICAL);
            searchRow.setPadding(dp(13.5f), 0, dp(13.5f), 0);
            ImageView searchIcon = new ImageView(context);
            searchIcon.setImageResource(R.drawable.retube_ic_search);
            searchIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            searchRow.addView(searchIcon, new LinearLayout.LayoutParams(dp(16.5f), dp(16.5f)));
            mSearchText = text(context, R.font.retube_saira_light, 12f, 0xFF8C8C8C);
            mSearchText.setText(R.string.retube_search_youtube);
            letterSpacing(mSearchText, 0.06f);
            LinearLayout.LayoutParams searchTextParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            searchTextParams.setMarginStart(dp(12f));
            searchRow.addView(mSearchText, searchTextParams);
            mSearch.addView(searchRow, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            FrameLayout.LayoutParams searchParams = new FrameLayout.LayoutParams(dp(501.5f), dp(39.5f));
            searchParams.leftMargin = dp(198f);
            searchParams.topMargin = dp(11.5f);
            addView(mSearch, searchParams);

            // Continue watching
            mContinueBlock = new FrameLayout(context);
            mContinueBlock.setClipChildren(false);
            addView(mContinueBlock, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            // Thumbnail 540 x 303 px at (176, 150)
            mThumb = new FrameLayout(context);
            mThumb.setFocusable(true);
            mThumb.setFocusableInTouchMode(true);
            mThumbImage = new ImageView(context);
            mThumbImage.setScaleType(ImageView.ScaleType.CENTER_CROP);
            mThumb.addView(mThumbImage, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            mDuration = text(context, R.font.retube_saira_light, 8f, Color.WHITE);
            mDuration.setPadding(dp(4f), 0, dp(4f), 0);
            mDuration.setBackground(rounded(0xCC000000, dp(3f)));
            FrameLayout.LayoutParams durationParams = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.END | Gravity.BOTTOM);
            durationParams.rightMargin = dp(7f);
            durationParams.bottomMargin = dp(8f);
            mThumb.addView(mDuration, durationParams);
            FrameLayout progressTrack = new FrameLayout(context);
            progressTrack.setBackgroundColor(0x40FFFFFF);
            mProgress = new View(context);
            mProgress.setBackgroundColor(ReTubeSidebar.RED);
            progressTrack.addView(mProgress, new FrameLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT));
            mThumb.addView(progressTrack, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(3f), Gravity.BOTTOM));
            if (android.os.Build.VERSION.SDK_INT >= 21) {
                mThumb.setClipToOutline(true);
                mThumb.setOutlineProvider(new android.view.ViewOutlineProvider() {
                    @Override
                    public void getOutline(View view, android.graphics.Outline outline) {
                        outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(7f));
                    }
                });
            }
            FrameLayout.LayoutParams thumbParams = new FrameLayout.LayoutParams(dp(270f), dp(151.5f));
            thumbParams.leftMargin = dp(SIDE_DP);
            thumbParams.topMargin = dp(75f);
            mContinueBlock.addView(mThumb, thumbParams);

            TextView heading = text(context, R.font.retube_saira_extrabold, 25f, Color.WHITE);
            heading.setText(R.string.retube_continue_watching);
            FrameLayout.LayoutParams headingParams = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            headingParams.leftMargin = dp(310f);
            headingParams.topMargin = dp(64f);
            mContinueBlock.addView(heading, headingParams);

            // Title and channel/views/date stacked, with breathing room between them
            LinearLayout details = new LinearLayout(context);
            details.setOrientation(LinearLayout.VERTICAL);
            mVideoTitle = text(context, R.font.retube_saira_semibold, 16f, Color.WHITE);
            mVideoTitle.setMaxLines(2);
            mVideoTitle.setEllipsize(TextUtils.TruncateAt.END);
            mVideoTitle.setLineSpacing(dp(2f), 1f);
            details.addView(mVideoTitle, new LinearLayout.LayoutParams(dp(300f), ViewGroup.LayoutParams.WRAP_CONTENT));
            mMeta = text(context, R.font.retube_saira_light, 12f, Color.WHITE);
            mMeta.setSingleLine(true);
            mMeta.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams metaParams = new LinearLayout.LayoutParams(dp(400f), ViewGroup.LayoutParams.WRAP_CONTENT);
            metaParams.topMargin = dp(10f);
            details.addView(mMeta, metaParams);
            FrameLayout.LayoutParams detailsParams = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            detailsParams.leftMargin = dp(310f);
            detailsParams.topMargin = dp(124f);
            mContinueBlock.addView(details, detailsParams);

            mDismiss = text(context, R.font.retube_saira_regular, 9f, 0xFF9A9A9A);
            mDismiss.setText(R.string.retube_dismiss_video);
            letterSpacing(mDismiss, 0.06f);
            mDismiss.setPadding(dp(7f), dp(2f), dp(7f), dp(2f));
            mDismiss.setFocusable(true);
            mDismiss.setFocusableInTouchMode(true);
            FrameLayout.LayoutParams dismissParams = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dismissParams.leftMargin = dp(310f);
            dismissParams.topMargin = dp(212f);
            mContinueBlock.addView(mDismiss, dismissParams);

            // Signed out: "Sign in to ReTube"
            mSignInBlock = new LinearLayout(context);
            mSignInBlock.setOrientation(LinearLayout.HORIZONTAL);
            mSignInBlock.setGravity(Gravity.CENTER_VERTICAL);
            FrameLayout tile = new FrameLayout(context);
            tile.setBackground(rounded(ReTubeSidebar.SIDEBAR_BG, dp(7f)));
            ImageView accountIcon = new ImageView(context);
            accountIcon.setImageResource(R.drawable.retube_ic_account);
            accountIcon.setAlpha(0.6f);
            tile.addView(accountIcon, new FrameLayout.LayoutParams(dp(75f), dp(75f), Gravity.CENTER));
            mSignInBlock.addView(tile, new LinearLayout.LayoutParams(dp(151.5f), dp(151.5f)));
            LinearLayout signInText = new LinearLayout(context);
            signInText.setOrientation(LinearLayout.VERTICAL);
            TextView signInHeading = text(context, R.font.retube_saira_extrabold, 25f, Color.WHITE);
            signInHeading.setText(R.string.retube_sign_in_heading);
            signInText.addView(signInHeading);
            TextView signInBody = text(context, R.font.retube_saira_light, 12f, Color.WHITE);
            signInBody.setText(R.string.retube_sign_in_body);
            signInBody.setLineSpacing(0, 1.35f);
            LinearLayout.LayoutParams bodyParams = new LinearLayout.LayoutParams(dp(380f), ViewGroup.LayoutParams.WRAP_CONTENT);
            bodyParams.topMargin = dp(7f);
            signInText.addView(signInBody, bodyParams);
            mSignIn = text(context, R.font.retube_saira_extrabold, 10f, Color.WHITE);
            mSignIn.setText(R.string.retube_sign_in_button);
            letterSpacing(mSignIn, 0.08f);
            mSignIn.setPadding(dp(14f), dp(4f), dp(14f), dp(4f));
            mSignIn.setFocusable(true);
            mSignIn.setFocusableInTouchMode(true);
            LinearLayout.LayoutParams buttonParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            buttonParams.topMargin = dp(13f);
            signInText.addView(mSignIn, buttonParams);
            LinearLayout.LayoutParams signInTextParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            signInTextParams.setMarginStart(dp(24f));
            mSignInBlock.addView(signInText, signInTextParams);
            FrameLayout.LayoutParams signInParams = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(151.5f));
            signInParams.leftMargin = dp(SIDE_DP);
            signInParams.topMargin = dp(75f);
            addView(mSignInBlock, signInParams);

            // Focus looks
            mSearch.setOnFocusChangeListener((v, f) -> styleSearch());
            mThumb.setOnFocusChangeListener((v, f) -> {
                styleContinue();
                if (f && mVideo != null) {
                    ReTubeBackdrop.onVideoSelected(getContext(), mVideo);
                }
            });
            mDismiss.setOnFocusChangeListener((v, f) -> styleDismiss());
            mSignIn.setOnFocusChangeListener((v, f) -> styleSignIn());

            // Actions
            mSearch.setOnClickListener(v -> SearchPresenter.instance(mContext).startSearch(null));
            mThumb.setOnClickListener(v -> {
                if (mVideo != null) {
                    PlaybackPresenter.instance(mContext).openVideo(mVideo);
                }
            });
            mDismiss.setOnClickListener(v -> dismiss());
            mSignIn.setOnClickListener(v -> SignInPresenter.instance(mContext).start());

            // Moving around inside the block (the rows below handle Down themselves)
            mSearch.setOnKeyListener((v, keyCode, event) -> {
                if (event.getAction() != KeyEvent.ACTION_DOWN) {
                    return false;
                }
                if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                    View target = mainTarget();
                    return target != null && target.requestFocus();
                }
                return keyCode == KeyEvent.KEYCODE_DPAD_UP || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT;
            });
            mThumb.setOnKeyListener((v, keyCode, event) -> {
                if (event.getAction() != KeyEvent.ACTION_DOWN) {
                    return false;
                }
                if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                    return mSearch.requestFocus();
                }
                if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    return mDismiss.requestFocus();
                }
                return false;
            });
            mDismiss.setOnKeyListener((v, keyCode, event) -> {
                if (event.getAction() != KeyEvent.ACTION_DOWN) {
                    return false;
                }
                if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                    return mSearch.requestFocus();
                }
                if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                    return mThumb.requestFocus();
                }
                return keyCode == KeyEvent.KEYCODE_DPAD_RIGHT;
            });
            mSignIn.setOnKeyListener((v, keyCode, event) -> {
                if (event.getAction() != KeyEvent.ACTION_DOWN) {
                    return false;
                }
                if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                    return mSearch.requestFocus();
                }
                return keyCode == KeyEvent.KEYCODE_DPAD_RIGHT;
            });

            styleSearch();
            styleContinue();
            styleDismiss();
            styleSignIn();
            show(null, false);
        }

        /** Coming up from the rows: land on Continue watching (or Sign in), not the search bar */
        @Override
        protected boolean onRequestFocusInDescendants(int direction, android.graphics.Rect previouslyFocusedRect) {
            View target = mainTarget();
            if (target != null && target.requestFocus()) {
                return true;
            }
            return mSearch.requestFocus() || super.onRequestFocusInDescendants(direction, previouslyFocusedRect);
        }

        private View mainTarget() {
            if (mSignInBlock.getVisibility() == VISIBLE) {
                return mSignIn;
            }
            if (mContinueBlock.getVisibility() == VISIBLE) {
                return mThumb;
            }
            return null;
        }

        void bind() {
            boolean signedIn = MediaServiceManager.instance().getSelectedAccount() != null;
            show(signedIn ? sContinueVideo : null, !signedIn);

            if (signedIn) {
                load(mContext, false, video -> {
                    if (androidx.core.view.ViewCompat.isAttachedToWindow(this)) {
                        show(video, false);
                    }
                });
            }
        }

        private void show(Video video, boolean signedOut) {
            mVideo = video;
            mSignInBlock.setVisibility(signedOut ? VISIBLE : GONE);
            mContinueBlock.setVisibility(!signedOut && video != null ? VISIBLE : GONE);

            // Nothing to continue: shrink to just the search bar so the rows move up
            float height = signedOut || video != null ? HEADER_HEIGHT_DP : HEADER_COLLAPSED_DP;
            ViewGroup.LayoutParams params = getLayoutParams();
            if (params != null && params.height != dp(height)) {
                params.height = dp(height);
                setLayoutParams(params);
            }
            if (sHeaderHeightDp != height) {
                sHeaderHeightDp = height;
                if (sOnHeightChanged != null) {
                    post(sOnHeightChanged);
                }
            }

            if (video != null) {
                ReTubeBackdrop.onVideoSelected(mContext, video);
            }

            if (video == null) {
                if (mThumb.hasFocus() || mDismiss.hasFocus()) {
                    mSearch.requestFocus();
                }
                return;
            }

            mVideoTitle.setText(video.getTitle());
            CharSequence meta = video.getSecondTitle();
            final String baseMeta = String.valueOf(meta != null ? meta : video.getAuthor());
            mMeta.setText(withDate(baseMeta, sUploadDates.get(video.videoId)));

            // History items come without the upload date: fetch it once
            if (video.videoId != null && !sUploadDates.containsKey(video.videoId)) {
                final Video forVideo = video;
                try {
                    MediaServiceManager.instance().loadMetadata(video, metadata -> {
                        String date = metadata != null ? metadata.getPublishedDate() : null;
                        sUploadDates.put(forVideo.videoId, date != null ? date : "");
                        if (forVideo == mVideo) {
                            mMeta.setText(withDate(baseMeta, date));
                        }
                    });
                } catch (Exception e) {
                    // no date then
                }
            }
            mDuration.setText(video.badge);
            mDuration.setVisibility(TextUtils.isEmpty(video.badge) ? GONE : VISIBLE);

            final float percent = Math.max(0, Math.min(100, video.percentWatched));
            mThumb.post(() -> {
                ViewGroup.LayoutParams progressParams = mProgress.getLayoutParams();
                progressParams.width = Math.round(mThumb.getWidth() * percent / 100f);
                mProgress.setLayoutParams(progressParams);
            });

            String url = video.cardImageUrl != null ? video.cardImageUrl : video.bgImageUrl;
            Glide.with(mContext)
                    .load(url)
                    .apply(RequestOptions.bitmapTransform(new MultiTransformation<>(new CenterCrop(), new RoundedCorners(dp(7f)))))
                    .into(mThumbImage);
        }

        private void dismiss() {
            if (mVideo == null) {
                return;
            }

            // Only the latest unfinished video is ever offered: dismissed means nothing until you
            // start (and don't finish) another one
            addDismissed(mContext, mVideo.videoId);
            sContinueVideo = null;
            mSearch.requestFocus();
            show(null, false);
        }

        private void styleSearch() {
            boolean focused = mSearch.hasFocus();
            GradientDrawable background = rounded(Color.BLACK, dp(20f));
            if (focused) {
                background.setStroke(dp(2f), Color.WHITE);
            }
            mSearch.setBackground(background);
            mSearchText.setTextColor(focused ? Color.WHITE : 0xFF8C8C8C);
        }

        private void styleContinue() {
            boolean focused = mThumb.hasFocus();
            mThumb.setForeground(focused ? ring(dp(2.5f), Color.WHITE, dp(7f)) : null);
            mVideoTitle.setTextColor(focused ? ReTubeSidebar.RED : Color.WHITE);
            mVideoTitle.setTypeface(ReTubeSidebar.font(mContext,
                    focused ? R.font.retube_saira_extrabold : R.font.retube_saira_semibold,
                    focused ? Typeface.BOLD : Typeface.NORMAL));
        }

        private void styleDismiss() {
            boolean focused = mDismiss.hasFocus();
            mDismiss.setBackground(rounded(focused ? 0x24FFFFFF : 0x14FFFFFF, dp(4f)));
            mDismiss.setTextColor(focused ? ReTubeSidebar.RED : 0xFF9A9A9A);
            mDismiss.setTypeface(ReTubeSidebar.font(mContext,
                    focused ? R.font.retube_saira_extrabold : R.font.retube_saira_regular,
                    focused ? Typeface.BOLD : Typeface.NORMAL));
        }

        private void styleSignIn() {
            boolean focused = mSignIn.hasFocus();
            GradientDrawable pill = rounded(ReTubeSidebar.RED, dp(12f));
            if (focused) {
                // White ring 2 px out from the pill (design: 4 px gap, 3 px ring)
                android.graphics.drawable.LayerDrawable layers = new android.graphics.drawable.LayerDrawable(
                        new android.graphics.drawable.Drawable[]{ring(dp(1.5f), Color.WHITE, dp(15.5f)), pill});
                int inset = dp(3.5f);
                layers.setLayerInset(1, inset, inset, inset, inset);
                mSignIn.setBackground(layers);
                mSignIn.setPadding(dp(14f) + inset, dp(4f) + inset, dp(14f) + inset, dp(4f) + inset);
            } else {
                mSignIn.setBackground(pill);
                mSignIn.setPadding(dp(14f), dp(4f), dp(14f), dp(4f));
            }
        }

        private int dp(float value) {
            return ReTubeSidebar.dp(mContext, value);
        }
    }

    // ---------------------------------------------------------------- data

    interface OnVideo {
        void onVideo(Video video);
    }

    /** Newest unfinished video in your history that you haven't dismissed (cached for a minute) */
    static void load(Context context, boolean force, OnVideo callback) {
        String account = String.valueOf(MediaServiceManager.instance().getSelectedAccount() != null
                ? MediaServiceManager.instance().getSelectedAccount().getName() : null);

        if (!force && account.equals(sLoadedFor) && System.currentTimeMillis() - sLoadedAt < 60_000) {
            callback.onVideo(sContinueVideo);
            return;
        }

        if (sLoadAction != null && !sLoadAction.isDisposed()) {
            sLoadAction.dispose();
        }

        final Set<String> dismissed = getDismissed(context);

        try {
            sLoadAction = YouTubeServiceManager.instance().getContentService().getHistoryObserve()
                    .subscribe(group -> {
                        Video found = null;

                        if (group != null && group.getMediaItems() != null) {
                            for (MediaItem item : group.getMediaItems()) {
                                Video video = Video.from(item);
                                if (video.videoId == null || video.isLive) {
                                    continue;
                                }
                                if (video.percentWatched > 0 && video.percentWatched < 95) {
                                    // The latest unfinished one only; if it was dismissed, nothing
                                    found = dismissed.contains(video.videoId) ? null : video;
                                    break;
                                }
                            }
                        }

                        sContinueVideo = found;
                        sLoadedAt = System.currentTimeMillis();
                        sLoadedFor = account;
                        callback.onVideo(found);
                    }, error -> callback.onVideo(sContinueVideo));
        } catch (Exception e) {
            callback.onVideo(sContinueVideo);
        }
    }

    private static Set<String> getDismissed(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String data = prefs.getString(KEY_DISMISSED, "");
        Set<String> result = new HashSet<>();
        for (String id : data.split(",")) {
            if (!id.isEmpty()) {
                result.add(id);
            }
        }
        return result;
    }

    private static void addDismissed(Context context, String videoId) {
        if (videoId == null) {
            return;
        }

        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String data = prefs.getString(KEY_DISMISSED, "");
        String[] ids = data.isEmpty() ? new String[0] : data.split(",");
        StringBuilder builder = new StringBuilder(videoId);
        // Keep the newest few hundred so the list doesn't grow forever
        for (int i = 0; i < ids.length && i < MAX_DISMISSED - 1; i++) {
            if (!ids[i].equals(videoId)) {
                builder.append(',').append(ids[i]);
            }
        }
        prefs.edit().putString(KEY_DISMISSED, builder.toString()).apply();
    }

    // ---------------------------------------------------------------- helpers

    /** "Channel • 1.5M views" + " • 18h ago" (unless the date is already in there) */
    static String withDate(String meta, String date) {
        if (TextUtils.isEmpty(date) || (meta != null && meta.contains(date))) {
            return meta;
        }
        return TextUtils.isEmpty(meta) ? date : meta + "  •  " + date;
    }

    static TextView text(Context context, int fontRes, float sizeDp, int color) {
        TextView text = new TextView(context);
        text.setTextSize(TypedValue.COMPLEX_UNIT_DIP, sizeDp);
        text.setTextColor(color);
        text.setIncludeFontPadding(false);
        text.setTypeface(ReTubeSidebar.font(context, fontRes,
                fontRes == R.font.retube_saira_extrabold ? Typeface.BOLD : Typeface.NORMAL));
        return text;
    }

    static void letterSpacing(TextView text, float spacing) {
        if (android.os.Build.VERSION.SDK_INT >= 21) {
            text.setLetterSpacing(spacing);
        }
    }

    static GradientDrawable rounded(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(radius);
        return drawable;
    }

    static GradientDrawable ring(int width, int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(Color.TRANSPARENT);
        drawable.setStroke(width, color);
        drawable.setCornerRadius(radius);
        return drawable;
    }

    /** True when the ReTube style is the current colour scheme (used by SmartTube's code) */
    public static boolean isReTubeScheme(Context context) {
        return MainUIData.instance(context).getColorSchemes().indexOf(MainUIData.instance(context).getColorScheme())
                == MainUIData.COLOR_SCHEME_RETUBE_STYLE;
    }
}
