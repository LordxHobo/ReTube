package com.liskovsoft.smartyoutubetv2.tv.retube;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.leanback.widget.Action;
import androidx.leanback.widget.PlaybackControlsRow;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.AppDialogPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.OptionItem;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.UiOptionItem;
import com.liskovsoft.smartyoutubetv2.common.prefs.PlayerData;
import com.liskovsoft.smartyoutubetv2.common.retube.ReTubeOptions;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.liskovsoft.smartyoutubetv2.tv.ui.mod.leanback.misc.SeekBar;
import com.liskovsoft.smartyoutubetv2.tv.ui.playback.actions.TwoStateAction;
import com.liskovsoft.smartyoutubetv2.tv.ui.playback.other.VideoPlayerGlue;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * ReTube style player (design boards "Video player"):
 *  - the bar: time, quality and speed pills / back 30s, play-pause, forward 30s / CC, add, comments, like, dislike, More
 *  - red focus, "+2:30" while seeking with the jump shown in #FF5858
 *  - title top-left with a red channel / views / age line
 *  - Up next cards with uppercase titles and a white outline
 * Everything still runs through SmartTube's own actions, so behaviour doesn't change.
 */
public final class ReTubePlayer {
    static final int RED = 0xFFFF0000;
    static final int SEEK_RED = 0xFFFF5858;
    private static final int DARK = 0x8C000000;
    public static final long SEEK_STEP_MS = 30_000;
    // Bar buttons: bigger than the PSD's so they read from the couch
    private static final float TRANSPORT_W_DP = 31f;
    private static final float TRANSPORT_H_DP = 28f;
    private static final float ROUND_DP = 24f;

    private static WeakReference<VideoPlayerGlue> sGlue = new WeakReference<>(null);
    private static CharSequence sTitle;
    private static CharSequence sSubtitle;
    private static CharSequence sMeta;
    private static final Map<View, SeekState> sSeekBars = new WeakHashMap<>();

    private ReTubePlayer() {
    }

    /** True when the current colour scheme is the ReTube style (player, dialogs) */
    public static boolean isOn(Context context) {
        return context != null && ReTubeTheme.intAttr(context, R.attr.retubePlayer, 0) == 1;
    }

    public static void setGlue(VideoPlayerGlue glue) {
        sGlue = new WeakReference<>(glue);
    }

    // ------------------------------------------------------------------ bar

    /** Layout for the controls row: the ReTube bar, or SmartTube's own */
    public static int transportLayout(Context context, int defaultLayout) {
        return isOn(context) ? R.layout.retube_playback_transport_controls_row : defaultLayout;
    }

    /** Called once per controls row after SmartTube has set it up */
    public static void initRow(View root) {
        final TextView quality = root.findViewById(R.id.retube_quality_pill);
        final TextView speed = root.findViewById(R.id.retube_speed_pill);
        if (quality == null || speed == null) {
            return;
        }
        Context context = root.getContext();

        Typeface semibold = ReTubeSidebar.font(context, R.font.retube_saira_semibold, Typeface.BOLD);
        for (int id : new int[] {R.id.current_time, R.id.separate_time, R.id.total_time}) {
            TextView text = root.findViewById(id);
            if (text != null) {
                text.setTypeface(semibold);
            }
        }
        TextView ending = root.findViewById(R.id.ending_time);
        if (ending != null) {
            ending.setTypeface(ReTubeSidebar.font(context, R.font.retube_saira_regular, Typeface.NORMAL));
        }
        TextView label = root.findViewById(R.id.retube_seek_label);
        if (label != null) {
            label.setTypeface(semibold);
        }

        for (final TextView pill : new TextView[] {quality, speed}) {
            pill.setTypeface(semibold);
            pill.setBackground(pillBackground(context));
            final int actionId = pill == quality ? R.id.lb_control_high_quality : R.id.action_video_speed;
            // Quality: OK opens the quality list, holding OK opens SmartTube's full playback settings.
            // Speed: SmartTube's speed button (OK and hold OK as in SmartTube).
            pill.setOnClickListener(v -> {
                VideoPlayerGlue glue = sGlue.get();
                if (glue == null) {
                    return;
                }
                if (pill == quality) {
                    glue.onReTubeQualityClicked();
                    return;
                }
                Action action = glue.getReTubeAction(actionId);
                if (action != null) {
                    glue.onActionClicked(action);
                }
            });
            pill.setOnLongClickListener(v -> {
                VideoPlayerGlue glue = sGlue.get();
                Action action = glue != null ? glue.getReTubeAction(actionId) : null;
                if (action == null) {
                    return false;
                }
                if (pill == quality) {
                    glue.onActionClicked(action);
                    return true;
                }
                return glue.onActionLongClicked(action);
            });
        }

        View bar = root.findViewById(R.id.playback_progress);
        if (bar instanceof SeekBar) {
            SeekBar seekBar = (SeekBar) bar;
            seekBar.setBarHeight(dp(context, 3));
            seekBar.setActiveBarHeight(dp(context, 4));
            seekBar.setActiveRadius(dp(context, 2));
            sSeekBars.put(seekBar, new SeekState());
        }

        updateSpeed(speed);
    }

    private static StateListDrawable pillBackground(Context context) {
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[] {android.R.attr.state_focused}, ReTubeHome.rounded(RED, dp(context, 10)));
        states.addState(new int[] {}, ReTubeHome.rounded(0x80000000, dp(context, 10)));
        return states;
    }

    /** SmartTube's quality text ("1080p/60/vp9/...") becomes "1080p60" on the pill */
    public static void onQualityInfo(View anyInRow, String content) {
        TextView pill = findInRow(anyInRow, R.id.retube_quality_pill);
        if (pill == null || content == null) {
            return;
        }
        String text = pill.getContext().getString(R.string.retube_quality);
        if (!TextUtils.isEmpty(content)) {
            String[] parts = content.split("/");
            text = parts[0].trim();
            if (parts.length > 1 && parts[1].trim().matches("\\d+")) {
                text += parts[1].trim();
            }
        }
        pill.setText(text);
    }

    /** Position updates (about once a second): keeps the speed pill current */
    public static void onPosition(View anyInRow) {
        TextView pill = findInRow(anyInRow, R.id.retube_speed_pill);
        if (pill != null) {
            updateSpeed(pill);
        }
    }

    /** Also drops the loading thumbnail once the position starts moving (the video is playing) */
    public static void onPosition(View anyInRow, long positionMs) {
        onPosition(anyInRow);
        ImageView thumb = sLoadingThumb.get();
        if (thumb == null || thumb.getVisibility() != View.VISIBLE) {
            return;
        }
        if (sThumbFirstPos < 0) {
            sThumbFirstPos = positionMs;
        } else if (Math.abs(positionMs - sThumbFirstPos) > 300) {
            hideLoadingThumb();
        }
    }

    private static void updateSpeed(TextView pill) {
        float speed = PlayerData.instance(pill.getContext()).getSpeed();
        String text = speed == (int) speed
                ? String.format(Locale.US, "%dx", (int) speed)
                : String.format(Locale.US, "%sx", stripZeros(speed));
        if (!TextUtils.equals(pill.getText(), text)) {
            pill.setText(text);
        }
    }

    private static String stripZeros(float value) {
        String text = String.format(Locale.US, "%.2f", value);
        while (text.endsWith("0")) {
            text = text.substring(0, text.length() - 1);
        }
        return text.endsWith(".") ? text.substring(0, text.length() - 1) : text;
    }

    private static TextView findInRow(View anyInRow, int id) {
        for (View view = anyInRow; view != null; view = view.getParent() instanceof View ? (View) view.getParent() : null) {
            View found = view.findViewById(id);
            if (found instanceof TextView) {
                return (TextView) found;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ control buttons

    /** Space between button centres: 30 dp in the middle group, 22 dp in the right group */
    public static int childMarginFromCenter(View controlBar, int defaultMargin) {
        if (controlBar == null || !isOn(controlBar.getContext())) {
            return defaultMargin;
        }
        boolean middle = controlBar.getParent() instanceof View && ((View) controlBar.getParent()).getId() == R.id.controls_dock;
        return dp(controlBar.getContext(), middle ? 42 : 31);
    }

    /** Replaces SmartTube's round button look with the design's: red when focused */
    public static void styleControlButton(View button, ImageView icon, Action action) {
        if (!(button instanceof ImageView) || action == null || !isOn(button.getContext())) {
            return;
        }
        Context context = button.getContext();
        ImageView image = (ImageView) button;

        int kind = kindOf(action);
        boolean transport = kind == ReTubeIcon.PLAY || kind == ReTubeIcon.PAUSE
                || kind == ReTubeIcon.REWIND || kind == ReTubeIcon.FORWARD;
        boolean active = action instanceof TwoStateAction && ((TwoStateAction) action).getIndex() == TwoStateAction.INDEX_ON;
        Drawable fallback = kind == ReTubeIcon.OTHER ? action.getIcon() : null;

        int width;
        int height;
        StateListDrawable states = new StateListDrawable();
        if (transport) {
            width = dp(context, TRANSPORT_W_DP);
            height = dp(context, TRANSPORT_H_DP);
            states.addState(new int[] {android.R.attr.state_focused}, new ReTubeIcon(kind, RED, 0, null, width, height));
            states.addState(new int[] {}, new ReTubeIcon(kind, Color.WHITE, 0, null, width, height));
        } else if (kind == ReTubeIcon.CC) {
            width = dp(context, 31);
            height = dp(context, 20);
            states.addState(new int[] {android.R.attr.state_focused},
                    new ReTubeIcon(kind, Color.WHITE, RED, context, width, height));
            states.addState(new int[] {},
                    new ReTubeIcon(kind, active ? RED : Color.WHITE, 0x80000000, context, width, height));
        } else {
            width = dp(context, ROUND_DP);
            height = width;
            states.addState(new int[] {android.R.attr.state_focused},
                    new ReTubeIcon(kind, Color.WHITE, RED, fallback, width, height));
            states.addState(new int[] {},
                    new ReTubeIcon(kind, active ? RED : Color.WHITE, DARK, fallback, width, height));
        }

        image.setBackground(null);
        image.setPadding(0, 0, 0, 0);
        image.setScaleType(ImageView.ScaleType.CENTER);
        image.setImageDrawable(states);
        ViewGroup.LayoutParams params = image.getLayoutParams();
        if (params != null) {
            params.width = width;
            params.height = height;
            image.setLayoutParams(params);
        }
        if (Build.VERSION.SDK_INT >= 21) {
            image.setElevation(0);
            image.setStateListAnimator(null);
        }

        if (icon != null) {
            icon.setImageDrawable(null);
            icon.setVisibility(View.GONE);
        }
    }

    private static int kindOf(Action action) {
        if (action instanceof PlaybackControlsRow.PlayPauseAction) {
            return ((PlaybackControlsRow.PlayPauseAction) action).getIndex() == PlaybackControlsRow.PlayPauseAction.INDEX_PAUSE
                    ? ReTubeIcon.PAUSE : ReTubeIcon.PLAY;
        }
        if (action.getId() == R.id.retube_back_action) {
            return ReTubeIcon.REWIND;
        }
        if (action.getId() == R.id.retube_forward_action) {
            return ReTubeIcon.FORWARD;
        }
        if (action instanceof PlaybackControlsRow.RewindAction) {
            return ReTubeIcon.REWIND;
        }
        if (action instanceof PlaybackControlsRow.FastForwardAction) {
            return ReTubeIcon.FORWARD;
        }
        long id = action.getId();
        if (id == R.id.lb_control_closed_captioning) {
            return ReTubeIcon.CC;
        } else if (id == R.id.action_playlist_add) {
            return ReTubeIcon.ADD;
        } else if (id == R.id.action_chat) {
            return ReTubeIcon.COMMENTS;
        } else if (id == R.id.action_thumbs_up) {
            return ReTubeIcon.LIKE;
        } else if (id == R.id.action_thumbs_down) {
            return ReTubeIcon.DISLIKE;
        } else if (id == R.id.retube_more_action) {
            return ReTubeIcon.MORE;
        }
        return ReTubeIcon.OTHER;
    }

    /** Back / forward 30s. Own actions without remote keys (leanback's rewind/fast-forward actions carry key codes) */
    public static Action createSeekAction(Context context, boolean forward) {
        Action action = new Action(forward ? R.id.retube_forward_action : R.id.retube_back_action);
        action.setLabel1(context.getString(forward ? R.string.retube_forward_30 : R.string.retube_back_30));
        int width = dp(context, TRANSPORT_W_DP);
        int height = dp(context, TRANSPORT_H_DP);
        action.setIcon(new ReTubeIcon(forward ? ReTubeIcon.FORWARD : ReTubeIcon.REWIND, Color.WHITE, 0, null, width, height));
        return action;
    }

    /** The ⋯ button */
    public static Action createMoreAction(Context context) {
        Action action = new Action(R.id.retube_more_action);
        action.setLabel1(context.getString(R.string.retube_more));
        action.setIcon(new ReTubeIcon(ReTubeIcon.MORE, Color.WHITE, DARK, null, dp(context, ROUND_DP), dp(context, ROUND_DP)));
        return action;
    }

    /** ⋯ panel: every other player button that's turned on in SmartTube, doing exactly what it does there */
    public static void showMore(Context context, final VideoPlayerGlue glue, List<Action> actions) {
        final AppDialogPresenter dialog = AppDialogPresenter.instance(context);
        glue.onReTubeFitVideo(); // the video moves aside, as for SmartTube's own panels
        List<OptionItem> options = new ArrayList<>();
        final Handler handler = new Handler(Looper.getMainLooper());
        for (final Action action : actions) {
            if (action == null || TextUtils.isEmpty(action.getLabel1())) {
                continue;
            }
            options.add(UiOptionItem.from(action.getLabel1().toString(), option -> {
                dialog.closeDialog();
                // Let the panel close before the action opens its own panel (quality, info...)
                handler.postDelayed(() -> glue.onActionClicked(action), 150);
            }));
        }
        String title = context.getString(R.string.retube_more);
        dialog.appendStringsCategory(title, options);
        dialog.showDialog(title);
    }

    // ------------------------------------------------------------------ seek bar

    private static final class SeekState {
        boolean seeking;
        long startMs;
        long totalMs;
        long posMs;
    }

    private static final Paint sTrack = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Paint sBuffer = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Paint sPlayed = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Paint sJump = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Paint sKnob = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Paint sKnobEdge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final RectF sRect = new RectF();
    private static final android.graphics.Path sPath = new android.graphics.Path();

    static {
        sTrack.setColor(0xB3FFFFFF);
        sBuffer.setColor(Color.WHITE);
        sPlayed.setColor(RED);
        sJump.setColor(SEEK_RED);
        sKnobEdge.setStyle(Paint.Style.STROKE);
        sKnobEdge.setColor(Color.BLACK);
        sKnobEdge.setStrokeJoin(Paint.Join.ROUND);
    }

    public static boolean isSeekBarStyled(View bar) {
        return bar != null && sSeekBars.containsKey(bar);
    }

    // Seek steps: a single press moves 1 s, for finding an exact spot.
    // Holding the button moves 10 s per step, and speeds up the longer it's held:
    // 20 s steps after 2 s held, 30 s after 4 s, 60 s after 6 s. Letting go goes back to 1 s presses.
    private static final long TAP_STEP_MS = 1_000;
    private static final long HOLD_STEP_MS = 10_000;
    private static long sHoldStartMs;
    private static boolean sHolding;

    public static void onSeekKey(android.view.KeyEvent event) {
        if (event.getRepeatCount() == 0) {
            sHoldStartMs = event.getEventTime();
            sHolding = false;
        } else {
            sHolding = true;
        }
    }

    public static long seekStep(long settingMs) {
        if (!sHolding) {
            return TAP_STEP_MS;
        }
        long held = android.os.SystemClock.uptimeMillis() - sHoldStartMs;
        if (held >= 6_000) {
            return HOLD_STEP_MS * 6;
        }
        if (held >= 4_000) {
            return HOLD_STEP_MS * 3;
        }
        if (held >= 2_000) {
            return HOLD_STEP_MS * 2;
        }
        return HOLD_STEP_MS;
    }

    public static void onSeekStart(View bar, long positionMs, long totalMs) {
        ReTubeOptions.sInSeek = true;
        SeekState state = sSeekBars.get(bar);
        if (state == null) {
            return;
        }
        state.seeking = true;
        state.startMs = positionMs;
        state.posMs = positionMs;
        state.totalMs = totalMs;
        updateSeekLabel(bar, state);
    }

    public static void onSeekMove(View bar, long positionMs, long totalMs) {
        SeekState state = sSeekBars.get(bar);
        if (state == null) {
            return;
        }
        if (!state.seeking) {
            onSeekStart(bar, positionMs, totalMs);
        }
        state.posMs = positionMs;
        state.totalMs = totalMs;
        updateSeekLabel(bar, state);
        bar.invalidate();
    }

    public static void onSeekEnd(View bar) {
        ReTubeOptions.sInSeek = false;
        SeekState state = sSeekBars.get(bar);
        if (state == null) {
            return;
        }
        state.seeking = false;
        updateSeekLabel(bar, state);
        bar.invalidate();
    }

    private static void updateSeekLabel(View bar, SeekState state) {
        View parent = (View) bar.getParent();
        TextView label = parent != null ? parent.findViewById(R.id.retube_seek_label) : null;
        if (label == null) {
            return;
        }
        long delta = state.posMs - state.startMs;
        if (!state.seeking || delta == 0 || state.totalMs <= 0) {
            label.setVisibility(View.INVISIBLE);
            return;
        }
        label.setText((delta > 0 ? "+" : "-") + formatTime(Math.abs(delta)));
        label.setVisibility(View.VISIBLE);
        float ratio = Math.max(0, Math.min(1, (float) state.posMs / state.totalMs));
        int radius = dp(bar.getContext(), 2);
        float x = bar.getLeft() + radius + ratio * (bar.getWidth() - radius * 2);
        label.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        label.setTranslationX(x - label.getMeasuredWidth() / 2f);
    }

    /** Draws the bar: white track, red played part, #FF5858 for the jump while seeking, triangle head */
    public static void drawSeekTrack(View bar, Canvas canvas, RectF background, RectF progress, RectF buffer, int radius) {
        SeekState state = sSeekBars.get(bar);
        canvas.drawRoundRect(background, radius, radius, sTrack);
        if (buffer.right > buffer.left) {
            canvas.drawRoundRect(buffer, radius, radius, sBuffer);
        }
        if (state != null && state.seeking && state.totalMs > 0) {
            float width = progress.width() > 0 && state.posMs > 0
                    ? progress.width() / ((float) state.posMs / state.totalMs)
                    : background.width();
            float mark = progress.left + width * Math.max(0, Math.min(1, (float) state.startMs / state.totalMs));
            float playedEnd = Math.min(mark, progress.right);
            sRect.set(progress.left, progress.top, playedEnd, progress.bottom);
            canvas.drawRoundRect(sRect, radius, radius, sPlayed);
            sRect.set(Math.min(mark, progress.right), progress.top, Math.max(mark, progress.right), progress.bottom);
            if (sRect.width() > 0) {
                canvas.drawRoundRect(sRect, radius, radius, sJump);
            }
        } else {
            canvas.drawRoundRect(progress, radius, radius, sPlayed);
        }
    }

    public static void drawSeekKnob(View bar, Canvas canvas, int knobX) {
        Context context = bar.getContext();
        float height = dp(context, 8);
        float width = dp(context, 7);
        float centerY = bar.getHeight() / 2f;
        float left = knobX - dp(context, 1.5f);
        sPath.reset();
        sPath.moveTo(left, centerY - height / 2);
        sPath.lineTo(left + width, centerY);
        sPath.lineTo(left, centerY + height / 2);
        sPath.close();
        sKnob.setColor(bar.isFocused() ? SEEK_RED : Color.WHITE);
        canvas.drawPath(sPath, sKnob);
        sKnobEdge.setStrokeWidth(dp(context, 0.8f));
        canvas.drawPath(sPath, sKnobEdge);
    }

    static String formatTime(long ms) {
        long seconds = ms / 1000;
        long hours = seconds / 3600;
        long minutes = (seconds % 3600) / 60;
        seconds = seconds % 60;
        return hours > 0
                ? String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
                : String.format(Locale.US, "%d:%02d", minutes, seconds);
    }

    // ------------------------------------------------------------------ title, background, live chat

    /** Adds the top-left title to the player screen. It fades with the controls. */
    public static void attach(ViewGroup root) {
        if (root == null || !isOn(root.getContext()) || root.findViewById(R.id.retube_player_title) != null) {
            return;
        }
        final Context context = root.getContext();

        final LinearLayout box = new LinearLayout(context);
        box.setId(R.id.retube_player_title);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setFocusable(false);
        box.setAlpha(0f);

        TextView title = ReTubeHome.text(context, R.font.retube_saira_semibold, 26, Color.WHITE);
        title.setId(R.id.retube_player_title_text);
        title.setTypeface(ReTubeSidebar.font(context, R.font.retube_saira_semibold, Typeface.BOLD));
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setShadowLayer(dp(context, 4), 0, dp(context, 1), 0x80000000);
        box.addView(title);

        TextView meta = ReTubeHome.text(context, R.font.retube_saira_semibold, 13, RED);
        meta.setId(R.id.retube_player_meta_text);
        meta.setSingleLine(true);
        meta.setEllipsize(TextUtils.TruncateAt.END);
        meta.setShadowLayer(dp(context, 3), 0, dp(context, 1), 0x80000000);
        LinearLayout.LayoutParams metaParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        metaParams.topMargin = dp(context, 3);
        box.addView(meta, metaParams);

        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START);
        params.leftMargin = dp(context, 25);
        params.topMargin = dp(context, 18);
        params.rightMargin = dp(context, 60);
        // Above the video, below the controls
        int index = root.indexOfChild(root.findViewById(R.id.playback_controls_dock));
        root.addView(box, index >= 0 ? index : root.getChildCount(), params);

        addLoadingThumb(root);

        final View background = root.findViewById(R.id.playback_fragment_background);
        final View chatWrapper = root.findViewById(R.id.live_chat_wrapper);
        final View chat = root.findViewById(R.id.live_chat);
        final View chatHeader = addLiveChatHeader(chatWrapper, chat);
        box.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                float alpha = 0f;
                Drawable bg = background != null ? background.getBackground() : null;
                if (bg != null && background.getVisibility() == View.VISIBLE) {
                    alpha = Build.VERSION.SDK_INT >= 19 ? bg.getAlpha() / 255f : 1f;
                }
                if (Math.abs(box.getAlpha() - alpha) > 0.01f) {
                    box.setAlpha(alpha);
                }
                // Title straight from the player (also covers the title arriving before this view is on screen)
                VideoPlayerGlue glue = sGlue.get();
                if (glue != null && glue.getTitle() != null) {
                    sTitle = glue.getTitle();
                    sSubtitle = sMeta != null ? sMeta : glue.getSubtitle();
                }
                TextView titleView = box.findViewById(R.id.retube_player_title_text);
                TextView metaView = box.findViewById(R.id.retube_player_meta_text);
                String wantMeta = sSubtitle != null ? sSubtitle.toString() : "";
                if (titleView != null && metaView != null && sTitle != null
                        && (!TextUtils.equals(titleView.getText().toString(), sTitle.toString())
                            || !TextUtils.equals(metaView.getText().toString(), wantMeta))) {
                    applyTitle(box, sTitle, sSubtitle);
                }
                // Live chat: the side panel look when it's showing
                if (chatWrapper != null && chat != null) {
                    boolean shown = chat.getVisibility() == View.VISIBLE;
                    Object tag = chatWrapper.getTag(R.id.retube_player_title);
                    if (!Boolean.valueOf(shown).equals(tag)) {
                        chatWrapper.setTag(R.id.retube_player_title, shown);
                        chatWrapper.setBackgroundColor(shown ? 0xE6161616 : Color.TRANSPARENT);
                        if (chatHeader != null) {
                            chatHeader.setVisibility(shown ? View.VISIBLE : View.GONE);
                        }
                    }
                }
                return true;
            }
        });
    }

    /** The red line under the title: channel • views • age only (no likes, subscribers...) */
    public static void setVideo(Context context, com.liskovsoft.smartyoutubetv2.common.app.models.data.Video video) {
        if (!isOn(context) || video == null) {
            return;
        }
        showLoadingThumb(video);
        CharSequence second = video.getSecondTitleFull();
        String author = video.getAuthor();
        StringBuilder meta = new StringBuilder();
        if (!TextUtils.isEmpty(author)) {
            meta.append(author);
        }
        int added = 0;
        if (second != null) {
            String[] parts = second.toString().split("\u2022");
            for (int i = 0; i < parts.length && added < 2; i++) {
                String part = parts[i].trim();
                if (part.isEmpty() || !part.matches(".*\\d.*") || (author != null && part.equals(author))) {
                    continue; // the channel, or a part without numbers (badges)
                }
                if (meta.length() > 0) {
                    meta.append("  \u2022  ");
                }
                meta.append(part);
                added++;
            }
            if (meta.length() == 0) {
                meta.append(second);
            }
        }
        sMeta = meta.length() > 0 ? meta.toString() : null;
    }

    /** "Live chat" header over SmartTube's live chat: chat icon, Saira, red underline (design board "Live chat") */
    private static View addLiveChatHeader(View wrapper, View chat) {
        if (!(wrapper instanceof LinearLayout) || chat == null || wrapper.findViewById(R.id.retube_live_chat_header) != null) {
            return null;
        }
        Context context = wrapper.getContext();
        LinearLayout column = (LinearLayout) wrapper;
        column.setOrientation(LinearLayout.VERTICAL);

        LinearLayout header = new LinearLayout(context);
        header.setId(R.id.retube_live_chat_header);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(context, 10), 0, dp(context, 10), 0);
        android.graphics.drawable.LayerDrawable underline = new android.graphics.drawable.LayerDrawable(new Drawable[] {
                new android.graphics.drawable.ColorDrawable(RED), new android.graphics.drawable.ColorDrawable(0xFF161616)});
        underline.setLayerInset(1, 0, 0, 0, dp(context, 1));
        header.setBackground(underline);
        header.setVisibility(View.GONE);

        ImageView icon = new ImageView(context);
        icon.setImageDrawable(new ReTubeIcon(ReTubeIcon.COMMENTS, Color.WHITE, 0xFF161616, null, dp(context, 22), dp(context, 22)));
        header.addView(icon, new LinearLayout.LayoutParams(dp(context, 22), dp(context, 22)));

        TextView title = ReTubeHome.text(context, R.font.retube_saira_extrabold, 18, Color.WHITE);
        title.setTypeface(ReTubeSidebar.font(context, R.font.retube_saira_extrabold, Typeface.BOLD));
        title.setText(R.string.retube_live_chat);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        titleParams.setMarginStart(dp(context, 7));
        header.addView(title, titleParams);

        column.addView(header, 0, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(context, 44)));

        // The chat takes the rest of the height under the header
        if (chat.getLayoutParams() instanceof LinearLayout.LayoutParams) {
            LinearLayout.LayoutParams chatParams = (LinearLayout.LayoutParams) chat.getLayoutParams();
            chatParams.height = 0;
            chatParams.weight = 1;
            chat.setLayoutParams(chatParams);
        }
        return header;
    }

    /** Title and the red channel • views • age line (SmartTube's title and subtitle) */
    public static void bindTitle(View anyView, CharSequence title, CharSequence subtitle) {
        if (anyView == null || !isOn(anyView.getContext())) {
            return;
        }
        sTitle = title;
        sSubtitle = sMeta != null ? sMeta : subtitle;
        applyTitle(anyView.getRootView(), sTitle, sSubtitle);
    }

    private static void applyTitle(View root, CharSequence title, CharSequence subtitle) {
        TextView titleView = root != null ? root.findViewById(R.id.retube_player_title_text) : null;
        TextView metaView = root != null ? root.findViewById(R.id.retube_player_meta_text) : null;
        if (titleView != null) {
            titleView.setText(title);
        }
        if (metaView != null) {
            metaView.setText(subtitle);
            metaView.setVisibility(TextUtils.isEmpty(subtitle) ? View.GONE : View.VISIBLE);
        }
    }

    /** Lighter backgrounds than SmartTube's: the video stays visible between the title and the bar */
    public static int background(Context context, boolean suggestions, int defaultRes) {
        if (!isOn(context)) {
            return defaultRes;
        }
        return suggestions ? R.drawable.retube_player_bg_suggestions : R.drawable.retube_player_bg_controls;
    }

    // ------------------------------------------------------------------ Up next cards

    /** Up next: uppercase extra-bold titles, red when focused, white outline on the focused thumbnail */
    public static void styleCard(TextView title, boolean selected) {
        Context context = title.getContext();
        title.setTypeface(ReTubeSidebar.font(context, R.font.retube_saira_extrabold, Typeface.BOLD));
        title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11f);
        title.setAllCaps(true);
        title.setTextColor(selected ? RED : Color.WHITE);
        ReTubeHome.letterSpacing(title, 0.02f);

        View card = title;
        while (card != null && !(card instanceof androidx.leanback.widget.ImageCardView)) {
            card = card.getParent() instanceof View ? (View) card.getParent() : null;
        }
        if (card == null) {
            return;
        }
        // Dark card so the title stays readable over any video
        card.setBackground(ReTubeHome.rounded(0xE6161616, dp(context, 7)));
        View info = card.findViewById(R.id.info_field);
        if (info != null) {
            info.setBackgroundColor(Color.TRANSPARENT);
            info.setPadding(dp(context, 8), dp(context, 7), dp(context, 8), dp(context, 8));
        }
        View content = card.findViewById(R.id.content_text);
        if (content != null) {
            content.setVisibility(View.GONE);
        }
        ImageView image = ((androidx.leanback.widget.ImageCardView) card).getMainImageView();
        if (image != null) {
            int ring = dp(context, 2.5f);
            if (selected) {
                GradientDrawable outline = ReTubeHome.ring(ring, Color.WHITE, dp(context, 6));
                image.setBackground(outline);
                image.setPadding(ring, ring, ring, ring);
            } else {
                image.setBackground(null);
                image.setPadding(0, 0, 0, 0);
            }
        }
    }

    /** Up next cards: bigger than the design's 284 x 159 px so they read well from the couch */
    public static android.util.Pair<Integer, Integer> cardDimens(Context context) {
        return new android.util.Pair<>(dp(context, 180), dp(context, 101));
    }

    static int dp(Context context, float value) {
        return ReTubeSidebar.dp(context, value);
    }

    // ------------------------------------------------------------------ loading thumbnail

    private static final long THUMB_FAILSAFE_MS = 15_000;
    private static final Handler sThumbHandler = new Handler(Looper.getMainLooper());
    private static final Runnable sHideThumb = ReTubePlayer::hideLoadingThumb;
    private static WeakReference<ImageView> sLoadingThumb = new WeakReference<>(null);
    private static String sThumbVideoId;
    private static long sThumbFirstPos = -1;

    /** The video's thumbnail over the black screen until the first frames play */
    private static void addLoadingThumb(ViewGroup root) {
        View surfaceRoot = root.findViewById(R.id.surface_root);
        ViewGroup parent = surfaceRoot != null && surfaceRoot.getParent() instanceof ViewGroup
                ? (ViewGroup) surfaceRoot.getParent() : null;
        if (parent == null) {
            return;
        }
        ImageView thumb = new ImageView(root.getContext());
        thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        thumb.setBackgroundColor(Color.BLACK);
        thumb.setFocusable(false);
        thumb.setVisibility(View.GONE);
        parent.addView(thumb, parent.indexOfChild(surfaceRoot) + 1,
                new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        sLoadingThumb = new WeakReference<>(thumb);
        sThumbVideoId = null;
        ReTubeOptions.setOnPlayerReady(sHideThumb);
    }

    private static void showLoadingThumb(com.liskovsoft.smartyoutubetv2.common.app.models.data.Video video) {
        ImageView thumb = sLoadingThumb.get();
        if (thumb == null || video.videoId == null || video.videoId.equals(sThumbVideoId)) {
            return;
        }
        sThumbVideoId = video.videoId;
        sThumbFirstPos = -1;

        String url = !TextUtils.isEmpty(video.bgImageUrl) ? video.bgImageUrl
                : !TextUtils.isEmpty(video.cardImageUrl) ? video.cardImageUrl
                : "https://i.ytimg.com/vi/" + video.videoId + "/hqdefault.jpg";
        thumb.animate().cancel();
        thumb.setAlpha(1f);
        thumb.setImageDrawable(null);
        thumb.setVisibility(View.VISIBLE);
        try {
            com.bumptech.glide.Glide.with(thumb).load(url).into(thumb);
        } catch (RuntimeException e) {
            // The black background stays; the video still loads as usual
        }
        sThumbHandler.removeCallbacks(sHideThumb);
        sThumbHandler.postDelayed(sHideThumb, THUMB_FAILSAFE_MS);
    }

    private static void hideLoadingThumb() {
        sThumbHandler.removeCallbacks(sHideThumb);
        final ImageView thumb = sLoadingThumb.get();
        if (thumb == null || thumb.getVisibility() != View.VISIBLE) {
            return;
        }
        thumb.animate().alpha(0f).setDuration(250).withEndAction(() -> {
            thumb.setVisibility(View.GONE);
            thumb.setImageDrawable(null);
        }).start();
    }
}
