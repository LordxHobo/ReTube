package com.liskovsoft.smartyoutubetv2.tv.retube;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.leanback.widget.HeaderItem;
import androidx.leanback.widget.HorizontalGridView;
import androidx.leanback.widget.ListRowPresenter;
import androidx.leanback.widget.Presenter;
import androidx.leanback.widget.Row;
import androidx.leanback.widget.RowHeaderPresenter;
import androidx.leanback.widget.RowPresenter;

import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.VideoGroup;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.BrowsePresenter;
import com.liskovsoft.smartyoutubetv2.tv.R;

/**
 * ReTube style rows on Home: "RECOMMENDED / SUBSCRIPTIONS / PLAYLISTS" headers with a
 * VIEW ALL pill (Up from a row reaches it, OK opens that section), and stacked playlist cards.
 */
public final class ReTubeRows {
    private ReTubeRows() {
    }

    /** Header id for Home's Recommended row (no section of its own: VIEW ALL opens a grid) */
    static final long RECOMMENDED_ID = 9_001;

    /** Header id for a row: the section VIEW ALL opens, or -1 (no pill) */
    public static long headerIdFor(Context context, VideoGroup group) {
        if (context == null || group == null || group.getSection() == null
                || group.getSection().getId() != MediaGroup.TYPE_HOME || !ReTubeHome.isReTubeStyle(context)) {
            return -1;
        }

        int type = group.getMediaGroup() != null ? group.getMediaGroup().getType() : -1;
        String title = group.getTitle();

        if (type == MediaGroup.TYPE_SUBSCRIPTIONS || context.getString(R.string.header_subscriptions).equals(title)) {
            return MediaGroup.TYPE_SUBSCRIPTIONS;
        }
        if (type == MediaGroup.TYPE_USER_PLAYLISTS || context.getString(R.string.header_playlists).equals(title)) {
            return MediaGroup.TYPE_USER_PLAYLISTS;
        }
        if (context.getString(R.string.recommended).equals(title)) {
            return RECOMMENDED_ID; // VIEW ALL: a grid of the whole row
        }

        return -1;
    }

    /** Rows presenter for the ReTube style (SmartTube's own, plus the header with VIEW ALL) */
    public static ListRowPresenter createRowPresenter(Context context) {
        return ReTubeHome.isReTubeStyle(context) ? new ViewAllRowPresenter() : null;
    }

    // ---------------------------------------------------------------- rows

    static final class ViewAllRowPresenter extends ListRowPresenter {
        ViewAllRowPresenter() {
            // No Leanback zoom: the focused thumbnail grows on its own (see ReTubeTheme.styleCardTitle)
            super(androidx.leanback.widget.FocusHighlight.ZOOM_FACTOR_NONE, false);
            setSelectEffectEnabled(false);
            setShadowEnabled(false); // no card-shaped shadow behind the focused video
            setHeaderPresenter(new ViewAllHeaderPresenter());
        }

        @Override
        protected void initializeRowViewHolder(RowPresenter.ViewHolder holder) {
            super.initializeRowViewHolder(holder);

            final ListRowPresenter.ViewHolder rowHolder = (ListRowPresenter.ViewHolder) holder;
            final HorizontalGridView grid = rowHolder.getGridView();
            final RowHeaderPresenter.ViewHolder header = holder.getHeaderViewHolder();

            // 284 x 159 px cards, 45 px apart (PSD)
            grid.setHorizontalSpacing(ReTubeSidebar.dp(grid.getContext(), 22.5f));
            grid.setClipChildren(false);
            grid.setClipToPadding(false);

            if (header != null) {
                header.view.setTag(R.id.retube_rail, grid);
            }

            // Up from the videos: first the row's VIEW ALL pill, then the row above
            grid.setOnKeyInterceptListener(event -> {
                if (event.getKeyCode() != KeyEvent.KEYCODE_DPAD_UP || header == null) {
                    return false;
                }

                View pill = header.view.findViewById(R.id.retube_view_all);

                if (pill == null || pill.getVisibility() != View.VISIBLE || !grid.hasFocus()) {
                    return false;
                }

                if (event.getAction() == KeyEvent.ACTION_DOWN) {
                    pill.setFocusable(true);
                    pill.requestFocus();
                }
                return true;
            });
        }
    }

    static final class ViewAllHeaderPresenter extends RowHeaderPresenter {
        @Override
        public Presenter.ViewHolder onCreateViewHolder(ViewGroup parent) {
            Context context = parent.getContext();
            LinearLayout view = new LinearLayout(context);
            view.setOrientation(LinearLayout.HORIZONTAL);
            view.setGravity(Gravity.CENTER_VERTICAL);
            // Leanback already starts the header where the cards start (browsePaddingStart)
            view.setPadding(0, 0, 0, ReTubeSidebar.dp(context, 8.5f));
            view.setClipChildren(false);

            TextView title = ReTubeHome.text(context, R.font.retube_saira_extrabold, 12.5f, Color.WHITE);
            title.setId(R.id.retube_row_title);
            title.setSingleLine(true);
            title.setAllCaps(true); // after setSingleLine, which would replace the caps
            ReTubeHome.letterSpacing(title, 0.01f);
            view.addView(title);

            final TextView pill = ReTubeHome.text(context, R.font.retube_saira_extrabold, 6f, Color.WHITE);
            pill.setId(R.id.retube_view_all);
            pill.setText(R.string.retube_view_all);
            pill.setGravity(Gravity.CENTER);
            ReTubeHome.letterSpacing(pill, 0.08f);
            int padding = ReTubeSidebar.dp(context, 5f);
            pill.setPadding(padding, ReTubeSidebar.dp(context, 1f), padding, ReTubeSidebar.dp(context, 1f));
            pill.setFocusable(false);
            pill.setFocusableInTouchMode(false);
            LinearLayout.LayoutParams pillParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            pillParams.setMarginStart(ReTubeSidebar.dp(context, 6f));
            pillParams.topMargin = ReTubeSidebar.dp(context, 1f);
            view.addView(pill, pillParams);
            stylePill(pill, false);

            pill.setOnFocusChangeListener((v, hasFocus) -> {
                stylePill(pill, hasFocus);
                if (!hasFocus) {
                    pill.setFocusable(false); // only reachable with Up from its row
                }
            });
            pill.setOnKeyListener((v, keyCode, event) -> {
                if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                    if (event.getAction() == KeyEvent.ACTION_DOWN) {
                        Object grid = view.getTag(R.id.retube_rail);
                        if (grid instanceof View) {
                            ((View) grid).requestFocus();
                        }
                    }
                    return true;
                }
                return keyCode == KeyEvent.KEYCODE_DPAD_RIGHT;
            });
            pill.setOnClickListener(v -> {
                Object section = pill.getTag();
                if (section instanceof Long && (Long) section == RECOMMENDED_ID) {
                    com.liskovsoft.smartyoutubetv2.common.app.presenters.ChannelUploadsPresenter.instance(context).openReTubeGroup(
                            context.getString(R.string.recommended),
                            BrowsePresenter.instance(context).getReTubeRecommendedVideos());
                } else if (section instanceof Long && (Long) section >= 0) {
                    BrowsePresenter.instance(context).selectSection((int) (long) (Long) section);
                }
            });

            return new RowHeaderPresenter.ViewHolder(view);
        }

        @Override
        public void onBindViewHolder(Presenter.ViewHolder viewHolder, Object item) {
            HeaderItem headerItem = item instanceof Row ? ((Row) item).getHeaderItem() : null;
            TextView title = viewHolder.view.findViewById(R.id.retube_row_title);
            TextView pill = viewHolder.view.findViewById(R.id.retube_view_all);

            title.setText(headerItem != null ? headerItem.getName() : null);
            long section = headerItem != null ? headerItem.getId() : -1;
            pill.setTag(section);
            pill.setVisibility(section >= 0 ? View.VISIBLE : View.GONE);
            viewHolder.view.setVisibility(headerItem != null ? View.VISIBLE : View.GONE);
        }

        @Override
        public void onUnbindViewHolder(Presenter.ViewHolder viewHolder) {
            TextView title = viewHolder.view.findViewById(R.id.retube_row_title);
            if (title != null) {
                title.setText(null);
            }
        }

        @Override
        protected void onSelectLevelChanged(RowHeaderPresenter.ViewHolder holder) {
            holder.view.setAlpha(1f); // headers stay white
        }
    }

    static void stylePill(TextView pill, boolean focused) {
        Context context = pill.getContext();
        GradientDrawable background = ReTubeHome.ring(ReTubeSidebar.dp(context, 1f), ReTubeSidebar.RED, ReTubeSidebar.dp(context, 5f));
        if (focused) {
            background.setColor(ReTubeSidebar.RED);
        }
        pill.setBackground(background);
    }

    // ---------------------------------------------------------------- stacked playlist cards

    /**
     * ReTube style: playlists look like a small stack of thumbnails (PSD: three 148 x 118 px
     * tiles in a 284 x 158 px card, fanned up and to the right). Other cards stay as they are.
     */
    public static void bindCard(ImageView image, Video video) {
        if (image == null) {
            return;
        }

        boolean stacked = video != null && video.videoId == null && (video.hasPlaylist() || video.isPlaylistAsChannel())
                && ReTubeHome.isReTubeStyle(image.getContext());

        Object original = image.getTag(R.id.retube_current);

        if (stacked) {
            if (!(image.getBackground() instanceof StackDrawable)) {
                image.setTag(R.id.retube_current, new Object[]{image.getBackground()});
            }
            StackDrawable stack = new StackDrawable(image);
            image.setBackground(stack);
            loadBackTiles(image, stack, video);
            // Front tile: 52% wide, 75% tall, bottom left
            image.post(() -> {
                if (image.getBackground() instanceof StackDrawable) {
                    image.setPadding(0, Math.round(image.getHeight() * 0.253f), Math.round(image.getWidth() * 0.479f), 0);
                }
            });
        } else if (image.getBackground() instanceof StackDrawable) {
            image.setBackground(original instanceof Object[] ? (Drawable) ((Object[]) original)[0] : null);
            image.setPadding(0, 0, 0, 0);
        }
    }

    /** Thumbnails of the 2nd and 3rd videos of each playlist (looked up once) */
    private static final java.util.Map<String, java.util.List<String>> sPlaylistThumbs = new java.util.HashMap<>();
    private static final java.util.Set<String> sLoading = new java.util.HashSet<>();

    private static void loadBackTiles(ImageView image, StackDrawable stack, Video playlist) {
        final String key = playlist.playlistId != null ? playlist.playlistId : playlist.channelId;
        if (key == null) {
            return;
        }

        java.util.List<String> urls = sPlaylistThumbs.get(key);
        if (urls != null) {
            stack.setThumbs(urls);
            return;
        }

        if (playlist.mediaItem == null || !sLoading.add(key)) {
            return;
        }

        try {
            com.liskovsoft.youtubeapi.service.YouTubeServiceManager.instance().getContentService()
                    .getGroupObserve(playlist.mediaItem)
                    .subscribe(group -> {
                        sLoading.remove(key);
                        java.util.List<String> found = new java.util.ArrayList<>();
                        if (group != null && group.getMediaItems() != null) {
                            for (com.liskovsoft.mediaserviceinterfaces.data.MediaItem item : group.getMediaItems()) {
                                Video video = Video.from(item);
                                String url = video.cardImageUrl != null ? video.cardImageUrl : video.bgImageUrl;
                                if (url != null) {
                                    found.add(url);
                                }
                                if (found.size() == 3) {
                                    break;
                                }
                            }
                        }
                        // the playlist's own picture is usually its first video: use the next two behind it
                        java.util.List<String> back = found.size() > 1 ? found.subList(1, found.size()) : found;
                        sPlaylistThumbs.put(key, new java.util.ArrayList<>(back));
                        if (image.getBackground() == stack) {
                            stack.setThumbs(back);
                        }
                    }, error -> sLoading.remove(key));
        } catch (Exception e) {
            sLoading.remove(key);
        }
    }

    /** Draws the two back tiles: the playlist's 2nd and 3rd videos (or its own picture, darkened) */
    static final class StackDrawable extends Drawable {
        private final ImageView mImage;
        private final Drawable[] mThumbs = new Drawable[2];

        void setThumbs(java.util.List<String> urls) {
            for (int i = 0; i < 2 && i < urls.size(); i++) {
                final int index = i;
                com.bumptech.glide.Glide.with(mImage.getContext())
                        .load(urls.get(i))
                        .into(new com.bumptech.glide.request.target.SimpleTarget<Drawable>(320, 180) {
                            @Override
                            public void onResourceReady(@NonNull Drawable resource,
                                                        @Nullable com.bumptech.glide.request.transition.Transition<? super Drawable> transition) {
                                mThumbs[index] = resource;
                                invalidateSelf();
                                mImage.invalidate();
                            }
                        });
            }
        }
        private final Paint mBorder = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mShade = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path mClip = new Path();
        private final RectF mTile = new RectF();
        private final Rect mSaved = new Rect();

        StackDrawable(ImageView image) {
            mImage = image;
            mBorder.setColor(0xFF0F0F0F);
            mShade.setColor(Color.BLACK);
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            Rect bounds = getBounds();
            float w = bounds.width();
            float h = bounds.height();
            float tileW = w * 0.521f;
            float tileH = h * 0.747f;
            float radius = ReTubeSidebar.dp(mImage.getContext(), 6f);
            float border = ReTubeSidebar.dp(mImage.getContext(), 1.5f);

            drawTile(canvas, mThumbs[1] != null ? mThumbs[1] : mImage.getDrawable(), bounds.left + w * 0.479f, bounds.top, tileW, tileH, radius, border, 110);
            drawTile(canvas, mThumbs[0] != null ? mThumbs[0] : mImage.getDrawable(), bounds.left + w * 0.239f, bounds.top + h * 0.127f, tileW, tileH, radius, border, 60);
            // Border around the front tile (the ImageView draws the thumbnail itself)
            mTile.set(bounds.left - border, bounds.top + h * 0.253f - border, bounds.left + tileW + border, bounds.bottom + border);
            canvas.drawRoundRect(mTile, radius + border, radius + border, mBorder);
        }

        private void drawTile(Canvas canvas, Drawable thumb, float left, float top, float w, float h, float radius, float border, int shade) {
            mTile.set(left - border, top - border, left + w + border, top + h + border);
            canvas.drawRoundRect(mTile, radius + border, radius + border, mBorder);

            mTile.set(left, top, left + w, top + h);

            canvas.save();
            mClip.reset();
            mClip.addRoundRect(mTile, radius, radius, Path.Direction.CW);
            canvas.clipPath(mClip);

            if (thumb != null && thumb.getIntrinsicWidth() > 0 && thumb.getIntrinsicHeight() > 0) {
                // centre-crop the thumbnail into the tile
                float scale = Math.max(w / thumb.getIntrinsicWidth(), h / thumb.getIntrinsicHeight());
                int dw = Math.round(thumb.getIntrinsicWidth() * scale);
                int dh = Math.round(thumb.getIntrinsicHeight() * scale);
                int dl = Math.round(left + (w - dw) / 2f);
                int dt = Math.round(top + (h - dh) / 2f);
                mSaved.set(thumb.getBounds());
                thumb.setBounds(dl, dt, dl + dw, dt + dh);
                thumb.draw(canvas);
                thumb.setBounds(mSaved);
            } else {
                canvas.drawColor(0xFF2A2A2A);
            }

            mShade.setAlpha(shade);
            canvas.drawRect(mTile, mShade);
            canvas.restore();
        }

        @Override
        public void setAlpha(int alpha) {
        }

        @Override
        public void setColorFilter(@Nullable ColorFilter colorFilter) {
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
