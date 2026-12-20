package com.liskovsoft.smartyoutubetv2.tv.retube;

import android.content.Context;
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

import androidx.leanback.widget.ArrayObjectAdapter;
import androidx.leanback.widget.ClassPresenterSelector;
import androidx.leanback.widget.HeaderItem;
import androidx.leanback.widget.ListRow;
import androidx.leanback.widget.ListRowPresenter;
import androidx.leanback.widget.ObjectAdapter;
import androidx.leanback.widget.Presenter;
import androidx.leanback.widget.Row;
import androidx.leanback.widget.RowPresenter;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.MultiTransformation;
import com.bumptech.glide.load.resource.bitmap.CenterCrop;
import com.bumptech.glide.load.resource.bitmap.RoundedCorners;
import com.bumptech.glide.request.RequestOptions;
import com.liskovsoft.mediaserviceinterfaces.data.ChapterItem;
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemMetadata;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.VideoGroup;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.SearchPresenter;
import com.liskovsoft.smartyoutubetv2.common.misc.MediaServiceManager;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.liskovsoft.smartyoutubetv2.tv.ui.widgets.embedplayer.EmbedPlayerView;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * ReTube style search results (design: "Search"):
 * filters row, CHANNELS strip, VIDEOS as a vertical list, and a preview of the highlighted
 * video on the right. SmartTube's search (query, suggestions, loading more) is unchanged.
 */
public final class ReTubeSearch {
    private static final float PREVIEW_WIDTH_DP = 380f;   // 760 px
    private static final long PLAYER_DELAY_MS = 1_500;
    private static final float PREVIEW_TOP_DP = 158f;      // under the suggestions
    private static final float ROWS_TOP_DP = 110f;         // results start just under the search bar
    private static final float PREVIEW_RAISED_TOP_DP = 100f; // just under the search bar
    private static final int ROWS_PER_PAGE_END = 4;       // load more when this close to the end

    private static WeakReference<Preview> sPreview = new WeakReference<>(null);

    private ReTubeSearch() {
    }

    public static boolean isEnabled(Context context) {
        return context != null && ReTubeHome.isReTubeStyle(context);
    }

    /** Results adapter for SmartTube's search: knows the ReTube row types too */
    public static ArrayObjectAdapter createResultsAdapter(Context context, ListRowPresenter listRowPresenter) {
        if (!isEnabled(context)) {
            return new ArrayObjectAdapter(listRowPresenter);
        }

        ClassPresenterSelector selector = new ClassPresenterSelector();
        selector.addClassPresenter(ListRow.class, listRowPresenter);
        selector.addClassPresenter(FiltersRow.class, new FiltersPresenter());
        selector.addClassPresenter(VideoRow.class, new VideoRowPresenter());
        return new ArrayObjectAdapter(selector);
    }

    // ---------------------------------------------------------------- results

    /** Keeps track of what ReTube added to SmartTube's results adapter */
    public static final class Results {
        private final Context mContext;
        private final Set<String> mVideoIds = new HashSet<>();
        private final Set<String> mChannelIds = new HashSet<>();
        private ArrayObjectAdapter mChannels;
        private boolean mHasVideosHeader;

        public Results(Context context) {
            mContext = context;
        }

        /** Returns true when the group was handled (ReTube style), false to let SmartTube do it */
        public boolean update(ObjectAdapter resultsAdapter, VideoGroup group) {
            if (!isEnabled(mContext) || !(resultsAdapter instanceof ArrayObjectAdapter) || group == null || group.isShorts()) {
                return false;
            }

            ArrayObjectAdapter rows = (ArrayObjectAdapter) resultsAdapter;

            if (group.getAction() == VideoGroup.ACTION_SYNC) {
                return true;
            }

            if (group.getAction() == VideoGroup.ACTION_REPLACE) {
                clear(rows);
            }

            if (group.isEmpty()) {
                return true;
            }

            if (indexOf(rows, FiltersRow.class) == -1) {
                rows.add(firstResultIndex(rows), new FiltersRow());
            }

            List<Video> channels = new ArrayList<>();
            List<Video> videos = new ArrayList<>();

            for (Video video : group.getVideos()) {
                if (video == null) {
                    continue;
                }
                if (video.isChannel()) {
                    if (video.channelId != null && mChannelIds.add(video.channelId)) {
                        channels.add(video);
                    }
                } else {
                    String id = video.videoId != null ? video.videoId : video.playlistId;
                    if (id == null || mVideoIds.add(id)) {
                        videos.add(video);
                    }
                }
            }

            if (!channels.isEmpty()) {
                if (mChannels == null) {
                    mChannels = new ArrayObjectAdapter(new ChannelChipPresenter());
                    rows.add(indexOf(rows, FiltersRow.class) + 1,
                            new ListRow(new HeaderItem(mContext.getString(R.string.retube_channels)), mChannels));
                }
                mChannels.addAll(mChannels.size(), channels);
            }

            for (Video video : videos) {
                rows.add(new VideoRow(video, !mHasVideosHeader));
                mHasVideosHeader = true;
            }

            return true;
        }

        /** Removes ReTube's rows (called with SmartTube's clearSearch) */
        public void clear(ObjectAdapter resultsAdapter) {
            mVideoIds.clear();
            mChannelIds.clear();
            mHasVideosHeader = false;

            if (!(resultsAdapter instanceof ArrayObjectAdapter)) {
                mChannels = null;
                return;
            }

            ArrayObjectAdapter rows = (ArrayObjectAdapter) resultsAdapter;

            for (int i = rows.size() - 1; i >= 0; i--) {
                Object row = rows.get(i);
                if (row instanceof FiltersRow || row instanceof VideoRow
                        || (row instanceof ListRow && mChannels != null && ((ListRow) row).getAdapter() == mChannels)) {
                    rows.removeItems(i, 1);
                }
            }

            mChannels = null;
        }

        /** Right after the search suggestions row, if there is one */
        private static int firstResultIndex(ArrayObjectAdapter rows) {
            if (rows.size() > 0 && rows.get(0) instanceof ListRow) {
                ObjectAdapter adapter = ((ListRow) rows.get(0)).getAdapter();
                if (adapter != null && adapter.size() > 0 && !(adapter.get(0) instanceof Video)) {
                    return 1; // suggestions (tags) stay on top
                }
            }
            return 0;
        }

        private static int indexOf(ArrayObjectAdapter rows, Class<?> type) {
            for (int i = 0; i < rows.size(); i++) {
                if (type.isInstance(rows.get(i))) {
                    return i;
                }
            }
            return -1;
        }
    }

    // ---------------------------------------------------------------- filters

    public static final class FiltersRow extends Row {
    }

    static final class FiltersPresenter extends RowPresenter {
        // SearchPresenter filter ids: 0 sort, 1 upload date, 2 duration, 3 type, 4 features
        private static final int[] FILTERS = {0, 1, 2, 3, 4};
        private static final int[] LABELS = {R.string.search_sorting, R.string.upload_date,
                R.string.video_duration, R.string.content_type, R.string.video_features};

        FiltersPresenter() {
            setHeaderPresenter(null);
            setSelectEffectEnabled(false);
        }

        @Override
        protected ViewHolder createRowViewHolder(ViewGroup parent) {
            Context context = parent.getContext();
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(sidePadding(context), dp(context, 8f), 0, dp(context, 14f));
            row.setClipChildren(false);

            final List<TextView> pills = new ArrayList<>();
            for (int i = 0; i < FILTERS.length; i++) {
                final int filter = FILTERS[i];
                TextView pill = ReTubeHome.text(context, R.font.retube_saira_semibold, 9f, Color.WHITE);
                pill.setText(context.getString(LABELS[i]) + "  ▾");
                pill.setPadding(dp(context, 9f), dp(context, 3f), dp(context, 9f), dp(context, 3f));
                pill.setFocusable(true);
                pill.setFocusableInTouchMode(true);
                pill.setOnClickListener(v -> SearchPresenter.instance(context).showReTubeFilter(filter));
                pill.setOnFocusChangeListener((v, hasFocus) -> stylePill((TextView) v, filter, hasFocus));
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (i > 0) {
                    params.setMarginStart(dp(context, 5f));
                }
                row.addView(pill, params);
                pills.add(pill);
            }

            // Left/Right between the pills (the results list only moves up and down)
            for (int i = 0; i < pills.size(); i++) {
                final View left = i > 0 ? pills.get(i - 1) : null;
                final View right = i < pills.size() - 1 ? pills.get(i + 1) : null;
                pills.get(i).setOnKeyListener((v, keyCode, event) -> {
                    if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                        if (event.getAction() == KeyEvent.ACTION_DOWN && right != null) {
                            right.requestFocus();
                        }
                        return true;
                    }
                    if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT && left != null) {
                        if (event.getAction() == KeyEvent.ACTION_DOWN) {
                            left.requestFocus();
                        }
                        return true;
                    }
                    return false;
                });
            }

            return new ViewHolder(row);
        }

        @Override
        protected void onBindRowViewHolder(ViewHolder vh, Object item) {
            super.onBindRowViewHolder(vh, item);
            ViewGroup row = (ViewGroup) vh.view;
            for (int i = 0; i < row.getChildCount(); i++) {
                stylePill((TextView) row.getChildAt(i), FILTERS[i], row.getChildAt(i).hasFocus());
            }
        }

        private static void stylePill(TextView pill, int filter, boolean focused) {
            Context context = pill.getContext();
            boolean active = SearchPresenter.instance(context).isReTubeFilterActive(filter);
            GradientDrawable background = ReTubeHome.rounded(active ? ReTubeSidebar.RED : 0x1AFFFFFF, dp(context, 12f));
            if (focused) {
                background.setStroke(dp(context, 1.5f), Color.WHITE);
            }
            pill.setBackground(background);
            pill.setTextColor(Color.WHITE);
        }
    }

    // ---------------------------------------------------------------- channels

    static final class ChannelChipPresenter extends Presenter {
        @Override
        public ViewHolder onCreateViewHolder(ViewGroup parent) {
            Context context = parent.getContext();
            LinearLayout chip = new LinearLayout(context);
            chip.setOrientation(LinearLayout.HORIZONTAL);
            chip.setGravity(Gravity.CENTER_VERTICAL);
            chip.setFocusable(true);
            chip.setFocusableInTouchMode(true);
            chip.setPadding(dp(context, 4f), dp(context, 4f), dp(context, 10f), dp(context, 4f));

            ImageView avatar = new ImageView(context);
            avatar.setId(R.id.retube_avatar);
            avatar.setBackground(circle(0xFF2A2A2A));
            chip.addView(avatar, new LinearLayout.LayoutParams(dp(context, 32f), dp(context, 32f)));

            LinearLayout texts = new LinearLayout(context);
            texts.setOrientation(LinearLayout.VERTICAL);
            TextView name = ReTubeHome.text(context, R.font.retube_saira_semibold, 10f, Color.WHITE);
            name.setId(R.id.retube_row_title);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            name.setMaxWidth(dp(context, 150f));
            texts.addView(name);
            TextView subs = ReTubeHome.text(context, R.font.retube_saira_light, 7.5f, Color.WHITE);
            subs.setId(R.id.retube_view_all);
            subs.setSingleLine(true);
            subs.setEllipsize(TextUtils.TruncateAt.END);
            subs.setMaxWidth(dp(context, 150f));
            texts.addView(subs);
            LinearLayout.LayoutParams textsParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            textsParams.setMarginStart(dp(context, 7f));
            chip.addView(texts, textsParams);

            chip.setOnFocusChangeListener((v, hasFocus) -> {
                name.setTextColor(hasFocus ? ReTubeSidebar.RED : Color.WHITE);
                name.setTypeface(ReTubeSidebar.font(context,
                        hasFocus ? R.font.retube_saira_extrabold : R.font.retube_saira_semibold,
                        hasFocus ? Typeface.BOLD : Typeface.NORMAL));
                v.setBackground(hasFocus ? ReTubeHome.rounded(0x14FFFFFF, dp(context, 20f)) : null);
            });

            return new ViewHolder(chip);
        }

        @Override
        public void onBindViewHolder(ViewHolder viewHolder, Object item) {
            Video channel = (Video) item;
            View view = viewHolder.view;
            ((TextView) view.findViewById(R.id.retube_row_title)).setText(channel.getTitle());
            CharSequence subs = channel.getSecondTitle();
            ((TextView) view.findViewById(R.id.retube_view_all)).setText(subs != null ? subs : "");
            ImageView avatar = view.findViewById(R.id.retube_avatar);
            String url = channel.cardImageUrl != null ? channel.cardImageUrl : channel.bgImageUrl;
            Glide.with(view.getContext()).load(url).apply(RequestOptions.circleCropTransform()).into(avatar);
        }

        @Override
        public void onUnbindViewHolder(ViewHolder viewHolder) {
            ImageView avatar = viewHolder.view.findViewById(R.id.retube_avatar);
            Glide.with(viewHolder.view.getContext().getApplicationContext()).clear(avatar);
        }
    }

    // ---------------------------------------------------------------- videos

    public static final class VideoRow extends Row {
        final Video video;
        final boolean withHeader;

        VideoRow(Video video, boolean withHeader) {
            this.video = video;
            this.withHeader = withHeader;
        }
    }

    static final class VideoRowPresenter extends RowPresenter {
        VideoRowPresenter() {
            setHeaderPresenter(null);
            setSelectEffectEnabled(false);
        }

        @Override
        protected ViewHolder createRowViewHolder(ViewGroup parent) {
            return new ViewHolder(new VideoRowView(parent.getContext()));
        }

        @Override
        protected void onBindRowViewHolder(ViewHolder vh, Object item) {
            super.onBindRowViewHolder(vh, item);
            VideoRow row = (VideoRow) item;
            ((VideoRowView) vh.view).bind(row.video, row.withHeader);
        }
    }

    /** One result: 284 x 159 px thumbnail, then title, channel/views/date and description */
    static final class VideoRowView extends LinearLayout {
        private final TextView mHeader;
        private final FrameLayout mThumb;
        private final ImageView mImage;
        private final TextView mDuration;
        private final TextView mTitle;
        private final TextView mMeta;
        private final TextView mDescription;
        private Video mVideo;

        VideoRowView(Context context) {
            super(context);
            setOrientation(VERTICAL);
            setPadding(sidePadding(context), 0, 0, dp(context, 14f));
            setClipChildren(false);
            setClipToPadding(false);

            mHeader = ReTubeHome.text(context, R.font.retube_saira_extrabold, 12.5f, Color.WHITE);
            mHeader.setText(R.string.retube_videos);
            mHeader.setAllCaps(true);
            LayoutParams headerParams = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            headerParams.bottomMargin = dp(context, 8f);
            addView(mHeader, headerParams);

            LinearLayout item = new LinearLayout(context);
            item.setOrientation(HORIZONTAL);
            item.setFocusable(true);
            item.setFocusableInTouchMode(true);
            item.setClipChildren(false);
            addView(item, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            mThumb = new FrameLayout(context);
            mImage = new ImageView(context);
            mImage.setScaleType(ImageView.ScaleType.CENTER_CROP);
            mThumb.addView(mImage, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            mDuration = ReTubeHome.text(context, R.font.retube_saira_light, 7f, Color.WHITE);
            mDuration.setPadding(dp(context, 3.5f), 0, dp(context, 3.5f), 0);
            mDuration.setBackground(ReTubeHome.rounded(0xCC000000, dp(context, 2.5f)));
            FrameLayout.LayoutParams durationParams = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.END | Gravity.BOTTOM);
            durationParams.rightMargin = dp(context, 5f);
            durationParams.bottomMargin = dp(context, 5f);
            mThumb.addView(mDuration, durationParams);
            item.addView(mThumb, new LayoutParams(dp(context, 142f), dp(context, 79.5f)));

            LinearLayout texts = new LinearLayout(context);
            texts.setOrientation(VERTICAL);
            mTitle = ReTubeHome.text(context, R.font.retube_saira_semibold, 11.5f, Color.WHITE);
            mTitle.setMaxLines(2);
            mTitle.setEllipsize(TextUtils.TruncateAt.END);
            texts.addView(mTitle);
            mMeta = ReTubeHome.text(context, R.font.retube_saira_regular, 9f, Color.WHITE);
            mMeta.setSingleLine(true);
            mMeta.setEllipsize(TextUtils.TruncateAt.END);
            LayoutParams metaParams = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            metaParams.topMargin = dp(context, 4f);
            texts.addView(mMeta, metaParams);
            mDescription = ReTubeHome.text(context, R.font.retube_saira_light, 8f, 0xFFB4B4B4);
            mDescription.setMaxLines(2);
            mDescription.setEllipsize(TextUtils.TruncateAt.END);
            mDescription.setLineSpacing(0, 1.2f);
            LayoutParams descriptionParams = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            descriptionParams.topMargin = dp(context, 4f);
            texts.addView(mDescription, descriptionParams);
            LayoutParams textsParams = new LayoutParams(dp(context, 280f), ViewGroup.LayoutParams.WRAP_CONTENT);
            textsParams.setMarginStart(dp(context, 15f));
            item.addView(texts, textsParams);

            if (android.os.Build.VERSION.SDK_INT >= 21) {
                mThumb.setClipToOutline(true);
                mThumb.setOutlineProvider(new android.view.ViewOutlineProvider() {
                    @Override
                    public void getOutline(View view, android.graphics.Outline outline) {
                        outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(context, 6f));
                    }
                });
            }

            item.setOnFocusChangeListener((v, hasFocus) -> {
                style(hasFocus);
                if (hasFocus && mVideo != null) {
                    onVideoFocused(getContext(), mVideo);
                }
            });
            item.setOnClickListener(v -> {
                if (mVideo != null) {
                    SearchPresenter.instance(getContext()).onVideoItemClicked(mVideo);
                }
            });
            item.setOnLongClickListener(v -> {
                if (mVideo != null) {
                    SearchPresenter.instance(getContext()).onVideoItemLongClicked(mVideo);
                }
                return true;
            });
            style(false);
        }

        void bind(Video video, boolean withHeader) {
            mVideo = video;
            mHeader.setVisibility(withHeader ? VISIBLE : GONE);
            mTitle.setText(video.getTitle());
            CharSequence meta = video.getSecondTitle();
            mMeta.setText(meta != null ? meta : "");
            mDescription.setText(video.description);
            mDescription.setVisibility(TextUtils.isEmpty(video.description) ? GONE : VISIBLE);
            mDuration.setText(video.badge);
            mDuration.setVisibility(TextUtils.isEmpty(video.badge) ? GONE : VISIBLE);
            String url = video.cardImageUrl != null ? video.cardImageUrl : video.bgImageUrl;
            Glide.with(getContext()).load(url).into(mImage);
        }

        private void style(boolean focused) {
            Context context = getContext();
            mThumb.setForeground(focused ? ReTubeHome.ring(dp(context, 2.5f), Color.WHITE, dp(context, 6f)) : null);
            mTitle.setTextColor(focused ? ReTubeSidebar.RED : Color.WHITE);
            mTitle.setTypeface(ReTubeSidebar.font(context,
                    focused ? R.font.retube_saira_extrabold : R.font.retube_saira_semibold,
                    focused ? Typeface.BOLD : Typeface.NORMAL));
        }
    }

    /** Highlighted result: preview panel, blurred background, and SmartTube's own "load more" */
    static void onVideoFocused(Context context, Video video) {
        SearchPresenter presenter = SearchPresenter.instance(context);
        presenter.onVideoItemSelected(video);

        Preview preview = sPreview.get();
        if (preview != null) {
            preview.show(video);
            preview.raise(preview.indexOf(video) >= 1); // moves up once you scroll down the results
        }
        ReTubeBackdrop.onVideoSelected(context, video);

        // Near the end of the list: ask SmartTube for the next page
        Object last = preview != null ? preview.lastVideo() : null;
        if (last instanceof Video && preview.isNearEnd(video)) {
            presenter.onScrollEnd((Video) last);
        }
    }

    // ---------------------------------------------------------------- preview

    /** Called from SmartTube's search screen once its view exists (ReTube style only) */
    public static void attach(ViewGroup root, final ObjectAdapter resultsAdapter) {
        Context context = root.getContext();

        if (!isEnabled(context)) {
            return;
        }

        // Results take the left part, the preview the right part
        // (Leanback sizes it to its content, so give it a real width)
        View results = root.findViewById(R.id.lb_results_frame);
        if (results != null && results.getLayoutParams() != null) {
            android.util.DisplayMetrics metrics = context.getResources().getDisplayMetrics();
            ViewGroup.LayoutParams params = results.getLayoutParams();
            // Full width, so the suggestions run across; the other rows keep clear of the preview (keepClearOfPreview)
            params.width = Math.max(metrics.widthPixels, metrics.heightPixels) - dp(context, ReTubeSidebar.WIDTH_DP);
            results.setLayoutParams(params);
        }

        ReTubeBackdrop.attachRight(root);

        Preview preview = new Preview(context, resultsAdapter);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(dp(context, PREVIEW_WIDTH_DP), ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.END | Gravity.TOP);
        params.rightMargin = dp(context, 25f);
        params.topMargin = dp(context, PREVIEW_TOP_DP); // under the suggestions; moves up once you scroll the results
        root.addView(preview, params);

        keepClearOfPreview(root);
        // Back up to the suggestions, filters or search bar: the preview moves back down
        root.getViewTreeObserver().addOnGlobalFocusChangeListener((oldFocus, newFocus) -> {
            if (newFocus != null && findParent(newFocus, VideoRowView.class) == null) {
                preview.raise(false);
            }
        });

        // The filters row replaces SmartTube's search settings button
        View settings = root.findViewById(R.id.search_settings_orb);
        if (settings != null) {
            settings.setVisibility(View.GONE);
        }
        sPreview = new WeakReference<>(preview);

        styleSearchBar(root);
        ReTubeSearchSidebar.attach(root);
    }

    /**
     * Design board "Search bar": a black pill with SmartTube's submit button (magnifier) on the
     * left and the voice button on the right, inside the pill. Same buttons, same actions.
     */
    private static void styleSearchBar(ViewGroup root) {
        Context context = root.getContext();
        View items = root.findViewById(R.id.lb_search_bar_items);
        View speech = root.findViewById(R.id.lb_search_bar_speech_orb);
        View submit = root.findViewById(R.id.lb_search_bar_search_orb);
        View editor = root.findViewById(R.id.lb_search_text_editor);

        if (!(items != null && items.getLayoutParams() instanceof android.widget.RelativeLayout.LayoutParams)) {
            return;
        }

        int orb = context.getResources().getDimensionPixelSize(R.dimen.lb_search_orb_size);
        int inset = dp(context, 4f);

        items.setBackground(ReTubeHome.rounded(Color.BLACK, dp(context, 40f)));
        // Centred on the screen right of the sidebar
        View bar = root.findViewById(R.id.lb_search_bar);
        if (bar != null && bar.getLayoutParams() != null) {
            ViewGroup.LayoutParams barParams = bar.getLayoutParams();
            barParams.width = ViewGroup.LayoutParams.MATCH_PARENT;
            bar.setLayoutParams(barParams);
            bar.setPadding(0, bar.getPaddingTop(), 0, bar.getPaddingBottom());
        }
        android.widget.RelativeLayout.LayoutParams itemsParams = (android.widget.RelativeLayout.LayoutParams) items.getLayoutParams();
        itemsParams.removeRule(android.widget.RelativeLayout.END_OF);
        itemsParams.removeRule(android.widget.RelativeLayout.RIGHT_OF);
        itemsParams.setMarginStart(0);
        itemsParams.addRule(android.widget.RelativeLayout.CENTER_HORIZONTAL);
        itemsParams.width = dp(context, 501.5f);   // 1003 px
        itemsParams.height = orb + inset * 2;
        items.setLayoutParams(itemsParams);

        // Text: Saira, white, with room for a button at each end
        if (editor instanceof TextView) {
            TextView text = (TextView) editor;
            text.setTypeface(ReTubeSidebar.font(context, R.font.retube_saira_regular, Typeface.NORMAL));
            text.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f);
            text.setTextColor(Color.WHITE);
            text.setHintTextColor(0xFF8A8A8A);
            text.setHint(R.string.retube_search_youtube);
            if (editor.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
                ViewGroup.MarginLayoutParams editorParams = (ViewGroup.MarginLayoutParams) editor.getLayoutParams();
                editorParams.setMarginStart(submit != null ? orb + inset * 3 : dp(context, 20f));
                editor.setLayoutParams(editorParams);
            }
            editor.setPaddingRelative(0, 0, speech != null ? orb + inset * 3 : 0, 0);
        }

        // Voice: dark circle inside the pill, on the right; red while listening
        if (speech instanceof androidx.leanback.widget.SpeechOrbView
                && speech.getLayoutParams() instanceof android.widget.RelativeLayout.LayoutParams) {
            androidx.leanback.widget.SpeechOrbView orbView = (androidx.leanback.widget.SpeechOrbView) speech;
            orbView.setNotListeningOrbColors(new androidx.leanback.widget.SearchOrbView.Colors(0xFF1F1F1F, ReTubeSidebar.RED, Color.WHITE));
            orbView.setListeningOrbColors(new androidx.leanback.widget.SearchOrbView.Colors(ReTubeSidebar.RED, ReTubeSidebar.RED, Color.WHITE));
            orbView.showNotListening();
            android.widget.RelativeLayout.LayoutParams params = (android.widget.RelativeLayout.LayoutParams) speech.getLayoutParams();
            params.setMarginStart(0);
            params.addRule(android.widget.RelativeLayout.ALIGN_END, R.id.lb_search_bar_items);
            params.setMarginEnd(inset);
            params.addRule(android.widget.RelativeLayout.CENTER_VERTICAL);
            speech.setLayoutParams(params);
            speech.bringToFront();
        }

        // Submit (SmartTube's magnifier): inside the pill, on the left
        if (submit instanceof androidx.leanback.widget.SearchOrbView
                && submit.getLayoutParams() instanceof android.widget.RelativeLayout.LayoutParams) {
            ((androidx.leanback.widget.SearchOrbView) submit).setOrbColors(
                    new androidx.leanback.widget.SearchOrbView.Colors(0xFF1F1F1F, ReTubeSidebar.RED, Color.WHITE));
            android.widget.RelativeLayout.LayoutParams params = (android.widget.RelativeLayout.LayoutParams) submit.getLayoutParams();
            params.removeRule(android.widget.RelativeLayout.ALIGN_PARENT_END);
            params.removeRule(android.widget.RelativeLayout.ALIGN_PARENT_RIGHT);
            params.setMarginEnd(0);
            params.addRule(android.widget.RelativeLayout.ALIGN_START, R.id.lb_search_bar_items);
            params.setMarginStart(inset);
            params.addRule(android.widget.RelativeLayout.CENTER_VERTICAL);
            submit.setLayoutParams(params);
            submit.bringToFront();
        }
    }

    /** Where the results list starts (SmartTube: 147 dp, which left a big gap under the ReTube search bar) */
    public static int rowsAlignTop(Context context, int defaultTop) {
        return isEnabled(context) ? dp(context, ROWS_TOP_DP) : defaultTop;
    }

    /** Every results row but the suggestions stops short of the preview panel */
    private static void keepClearOfPreview(final ViewGroup root) {
        final int clear = dp(root.getContext(), PREVIEW_WIDTH_DP + 50f);
        root.getViewTreeObserver().addOnGlobalLayoutListener(() -> {
            View list = root.findViewById(R.id.container_list);
            if (!(list instanceof androidx.recyclerview.widget.RecyclerView)) {
                return;
            }
            androidx.recyclerview.widget.RecyclerView grid = (androidx.recyclerview.widget.RecyclerView) list;
            for (int i = 0; i < grid.getChildCount(); i++) {
                View child = grid.getChildAt(i);
                androidx.recyclerview.widget.RecyclerView.ViewHolder holder = grid.getChildViewHolder(child);
                Object row = holder instanceof androidx.leanback.widget.ItemBridgeAdapter.ViewHolder
                        ? ((androidx.leanback.widget.ItemBridgeAdapter.ViewHolder) holder).getItem() : null;
                int end = isSuggestions(row) ? 0 : clear;
                if (child.getPaddingRight() != end) {
                    child.setPadding(child.getPaddingLeft(), child.getPaddingTop(), end, child.getPaddingBottom());
                }
            }
        });
    }

    private static boolean isSuggestions(Object row) {
        if (!(row instanceof ListRow)) {
            return false;
        }
        ObjectAdapter adapter = ((ListRow) row).getAdapter();
        return adapter != null && adapter.size() > 0
                && adapter.get(0) instanceof com.liskovsoft.smartyoutubetv2.common.app.models.search.vineyard.Tag;
    }

    static <T> T findParent(View view, Class<T> type) {
        for (View v = view; v != null; v = v.getParent() instanceof View ? (View) v.getParent() : null) {
            if (type.isInstance(v)) {
                return type.cast(v);
            }
        }
        return null;
    }

    /** Search suggestions (SmartTube's tags) as ReTube pills: white text, red when focused */
    public static boolean styleTag(View card, boolean selected) {
        Context context = card.getContext();
        if (!isEnabled(context)) {
            return false;
        }
        card.setBackground(ReTubeHome.rounded(selected ? ReTubeSidebar.RED : 0x1AFFFFFF, dp(context, 20f)));
        View text = card.findViewById(R.id.text_tag_name);
        if (text instanceof TextView) {
            TextView tag = (TextView) text;
            tag.setTextColor(Color.WHITE);
            tag.setTypeface(ReTubeSidebar.font(context, R.font.retube_saira_semibold, Typeface.BOLD));
            tag.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11f);
            tag.setPadding(dp(context, 12f), dp(context, 5f), dp(context, 12f), dp(context, 5f));
        }
        return true;
    }

    static final class Preview extends LinearLayout {
        private final ObjectAdapter mResults;
        private final ImageView mImage;
        private final TextView mDuration;
        private final View mProgress;
        private final TextView mTitle;
        private final ImageView mChannelAvatar;
        private final TextView mChannelName;
        private final TextView mSubscribers;
        private final LinearLayout mChips;
        private final TextView mDescription;
        private final LinearLayout mChapters;
        private final Map<String, MediaItemMetadata> mCache = new HashMap<>();
        private final Runnable mLoad = this::loadMetadata;
        private final Runnable mStartPlayer = this::startPlayer;
        private final FrameLayout mThumb;
        private EmbedPlayerView mPlayer;
        private Video mVideo;

        Preview(Context context, ObjectAdapter results) {
            super(context);
            mResults = results;
            setOrientation(VERTICAL);
            setFocusable(false);
            setVisibility(INVISIBLE);

            FrameLayout thumb = new FrameLayout(context);
            mThumb = thumb;
            mImage = new ImageView(context);
            mImage.setScaleType(ImageView.ScaleType.CENTER_CROP);
            thumb.addView(mImage, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            mDuration = ReTubeHome.text(context, R.font.retube_saira_light, 8f, Color.WHITE);
            mDuration.setPadding(dp(context, 4f), 0, dp(context, 4f), 0);
            mDuration.setBackground(ReTubeHome.rounded(0xCC000000, dp(context, 3f)));
            FrameLayout.LayoutParams durationParams = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.END | Gravity.BOTTOM);
            durationParams.rightMargin = dp(context, 7f);
            durationParams.bottomMargin = dp(context, 9f);
            thumb.addView(mDuration, durationParams);
            FrameLayout track = new FrameLayout(context);
            track.setBackgroundColor(0x40FFFFFF);
            mProgress = new View(context);
            mProgress.setBackgroundColor(ReTubeSidebar.RED);
            track.addView(mProgress, new FrameLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT));
            thumb.addView(track, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(context, 2.5f), Gravity.BOTTOM));
            if (android.os.Build.VERSION.SDK_INT >= 21) {
                thumb.setClipToOutline(true);
                thumb.setOutlineProvider(new android.view.ViewOutlineProvider() {
                    @Override
                    public void getOutline(View view, android.graphics.Outline outline) {
                        outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(context, 8f));
                    }
                });
            }
            addView(thumb, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(context, 213.5f)));

            mTitle = ReTubeHome.text(context, R.font.retube_saira_extrabold, 16f, Color.WHITE);
            mTitle.setMaxLines(2);
            mTitle.setEllipsize(TextUtils.TruncateAt.END);
            addView(mTitle, margins(context, 10f));

            LinearLayout channel = new LinearLayout(context);
            channel.setOrientation(HORIZONTAL);
            channel.setGravity(Gravity.CENTER_VERTICAL);
            mChannelAvatar = new ImageView(context);
            mChannelAvatar.setBackground(circle(0xFF2A2A2A));
            channel.addView(mChannelAvatar, new LayoutParams(dp(context, 20f), dp(context, 20f)));
            mChannelName = ReTubeHome.text(context, R.font.retube_saira_semibold, 10f, Color.WHITE);
            mChannelName.setSingleLine(true);
            LayoutParams nameParams = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            nameParams.setMarginStart(dp(context, 6f));
            channel.addView(mChannelName, nameParams);
            mSubscribers = ReTubeHome.text(context, R.font.retube_saira_light, 8f, 0xFFB4B4B4);
            mSubscribers.setSingleLine(true);
            LayoutParams subsParams = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            subsParams.setMarginStart(dp(context, 6f));
            channel.addView(mSubscribers, subsParams);
            addView(channel, margins(context, 7f));

            mChips = new LinearLayout(context);
            mChips.setOrientation(HORIZONTAL);
            addView(mChips, margins(context, 7f));

            mDescription = ReTubeHome.text(context, R.font.retube_saira_light, 8.5f, 0xFFD6D6D6);
            mDescription.setMaxLines(4);
            mDescription.setEllipsize(TextUtils.TruncateAt.END);
            mDescription.setLineSpacing(0, 1.3f);
            addView(mDescription, margins(context, 7f));

            mChapters = new LinearLayout(context);
            mChapters.setOrientation(VERTICAL);
            addView(mChapters, margins(context, 9f));
        }

        void show(Video video) {
            boolean same = video == mVideo;
            mVideo = video;
            setVisibility(VISIBLE);

            // Muted video in the preview, once you stay on a result for a moment
            if (!same) {
                stopPlayer();
                removeCallbacks(mStartPlayer);
                if (video.videoId != null) {
                    postDelayed(mStartPlayer, PLAYER_DELAY_MS);
                }
            }

            String url = video.bgImageUrl != null ? video.bgImageUrl : video.cardImageUrl;
            Glide.with(getContext()).load(url).into(mImage);
            mTitle.setText(video.getTitle());
            mDuration.setText(video.badge);
            mDuration.setVisibility(TextUtils.isEmpty(video.badge) ? GONE : VISIBLE);
            final float percent = Math.max(0, Math.min(100, video.percentWatched));
            post(() -> {
                ViewGroup.LayoutParams params = mProgress.getLayoutParams();
                params.width = Math.round(((View) mProgress.getParent()).getWidth() * percent / 100f);
                mProgress.setLayoutParams(params);
            });

            mChannelName.setText(video.getAuthor());
            mSubscribers.setText(null);
            mChannelAvatar.setImageDrawable(null);
            mDescription.setText(video.description);
            mChapters.removeAllViews();
            setChips(null, null, null);

            MediaItemMetadata cached = video.videoId != null ? mCache.get(video.videoId) : null;
            if (cached != null) {
                applyMetadata(cached);
            } else {
                removeCallbacks(mLoad);
                postDelayed(mLoad, 400); // not for every result you scroll past
            }
        }

        private void startPlayer() {
            Video video = mVideo;
            if (video == null || video.videoId == null || getWindowVisibility() != VISIBLE) {
                return;
            }
            if (mPlayer == null) {
                mPlayer = new EmbedPlayerView(getContext());
                mPlayer.setQuality(EmbedPlayerView.QUALITY_NORMAL);
                mPlayer.setUseController(false);
                mPlayer.setMute(true);
                mPlayer.setBackgroundColor(Color.BLACK);
                // Above the thumbnail, under the duration and the progress line
                mThumb.addView(mPlayer, 1, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            }
            mPlayer.openVideo(video);
        }

        private void stopPlayer() {
            removeCallbacks(mStartPlayer);
            if (mPlayer != null) {
                final EmbedPlayerView player = mPlayer;
                mPlayer = null;
                player.setMute(true);
                mThumb.removeView(player);
                player.finish();
            }
        }

        @Override
        protected void onWindowVisibilityChanged(int visibility) {
            super.onWindowVisibilityChanged(visibility);
            if (visibility != VISIBLE) {
                stopPlayer(); // a video opened, or the screen closed
            }
        }

        @Override
        protected void onDetachedFromWindow() {
            stopPlayer();
            super.onDetachedFromWindow();
        }

        private void loadMetadata() {
            final Video video = mVideo;
            if (video == null || video.videoId == null) {
                return;
            }
            try {
                MediaServiceManager.instance().loadMetadata(video, metadata -> {
                    if (metadata == null) {
                        return;
                    }
                    mCache.put(video.videoId, metadata);
                    if (video == mVideo) {
                        applyMetadata(metadata);
                    }
                });
            } catch (Exception e) {
                // keep what we have
            }
        }

        private void applyMetadata(MediaItemMetadata metadata) {
            Context context = getContext();
            if (!TextUtils.isEmpty(metadata.getAuthor())) {
                mChannelName.setText(metadata.getAuthor());
            }
            mSubscribers.setText(metadata.getSubscriberCount());
            if (!TextUtils.isEmpty(metadata.getAuthorImageUrl())) {
                Glide.with(context).load(metadata.getAuthorImageUrl()).apply(RequestOptions.circleCropTransform()).into(mChannelAvatar);
            }
            if (!TextUtils.isEmpty(metadata.getDescription())) {
                mDescription.setText(metadata.getDescription());
            }
            setChips(metadata.getViewCount(), metadata.getPublishedDate(), metadata.getLikeCount());

            mChapters.removeAllViews();
            List<ChapterItem> chapters = metadata.getChapters();
            if (chapters != null && !chapters.isEmpty()) {
                TextView header = ReTubeHome.text(context, R.font.retube_saira_extrabold, 9f, Color.WHITE);
                header.setText(R.string.retube_chapters);
                header.setAllCaps(true);
                mChapters.addView(header);
                for (int i = 0; i < chapters.size() && i < 3; i++) {
                    LinearLayout line = new LinearLayout(context);
                    line.setOrientation(HORIZONTAL);
                    TextView time = ReTubeHome.text(context, R.font.retube_saira_semibold, 8f, ReTubeSidebar.RED);
                    time.setText(formatTime(chapters.get(i).getStartTimeMs()));
                    line.addView(time, new LayoutParams(dp(context, 32f), ViewGroup.LayoutParams.WRAP_CONTENT));
                    TextView title = ReTubeHome.text(context, R.font.retube_saira_regular, 8f, Color.WHITE);
                    title.setText(chapters.get(i).getTitle());
                    title.setSingleLine(true);
                    title.setEllipsize(TextUtils.TruncateAt.END);
                    LayoutParams titleParams = new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                    titleParams.setMarginStart(dp(context, 9f));
                    line.addView(title, titleParams);
                    LayoutParams lineParams = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    lineParams.topMargin = dp(context, 3f);
                    mChapters.addView(line, lineParams);
                }
            }
        }

        private void setChips(String views, String date, String likes) {
            mChips.removeAllViews();
            for (String text : new String[]{views, date, likes}) {
                if (TextUtils.isEmpty(text)) {
                    continue;
                }
                TextView chip = ReTubeHome.text(getContext(), R.font.retube_saira_semibold, 8f, Color.WHITE);
                chip.setText(text);
                chip.setSingleLine(true);
                chip.setPadding(dp(getContext(), 6f), dp(getContext(), 1f), dp(getContext(), 6f), dp(getContext(), 1f));
                chip.setBackground(ReTubeHome.rounded(0x1AFFFFFF, dp(getContext(), 4f)));
                LayoutParams params = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (mChips.getChildCount() > 0) {
                    params.setMarginStart(dp(getContext(), 5f));
                }
                mChips.addView(chip, params);
            }
        }

        Object lastVideo() {
            for (int i = mResults.size() - 1; i >= 0; i--) {
                Object row = mResults.get(i);
                if (row instanceof VideoRow) {
                    return ((VideoRow) row).video;
                }
            }
            return null;
        }

        /** Moves the panel up under the search bar (true) or back under the suggestions (false) */
        void raise(boolean raised) {
            float target = raised ? -dp(getContext(), PREVIEW_TOP_DP - PREVIEW_RAISED_TOP_DP) : 0f;
            if (getTranslationY() != target) {
                animate().translationY(target).setDuration(200).start();
            }
        }

        int indexOf(Video video) {
            int count = 0;
            for (int i = 0; i < mResults.size(); i++) {
                Object row = mResults.get(i);
                if (row instanceof VideoRow) {
                    if (((VideoRow) row).video == video) {
                        return count;
                    }
                    count++;
                }
            }
            return -1;
        }

        boolean isNearEnd(Video video) {
            int index = -1;
            int count = 0;
            for (int i = 0; i < mResults.size(); i++) {
                Object row = mResults.get(i);
                if (row instanceof VideoRow) {
                    if (((VideoRow) row).video == video) {
                        index = count;
                    }
                    count++;
                }
            }
            return index != -1 && index >= count - ROWS_PER_PAGE_END;
        }

        private static String formatTime(long ms) {
            long seconds = ms / 1000;
            long h = seconds / 3600;
            long m = (seconds % 3600) / 60;
            long s = seconds % 60;
            return h > 0 ? String.format(java.util.Locale.US, "%d:%02d:%02d", h, m, s)
                    : String.format(java.util.Locale.US, "%d:%02d", m, s);
        }
    }

    // ---------------------------------------------------------------- helpers

    private static LinearLayout.LayoutParams margins(Context context, float topDp) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(context, topDp);
        return params;
    }

    private static GradientDrawable circle(int color) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setShape(GradientDrawable.OVAL);
        drawable.setColor(color);
        return drawable;
    }

    /** Same start as the other rows (browsePaddingStart) */
    private static int sidePadding(Context context) {
        TypedValue value = new TypedValue();
        if (context.getTheme().resolveAttribute(R.attr.browsePaddingStart, value, true) && value.type == TypedValue.TYPE_DIMENSION) {
            return (int) value.getDimension(context.getResources().getDisplayMetrics());
        }
        return dp(context, 25f);
    }

    private static int dp(Context context, float value) {
        return ReTubeSidebar.dp(context, value);
    }
}
