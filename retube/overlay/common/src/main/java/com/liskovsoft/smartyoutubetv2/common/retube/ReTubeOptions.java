package com.liskovsoft.smartyoutubetv2.common.retube;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import com.liskovsoft.sharedutils.helpers.MessageHelpers;
import com.liskovsoft.smartyoutubetv2.common.R;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.OptionItem;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.UiOptionItem;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.AppDialogPresenter;
import com.liskovsoft.smartyoutubetv2.common.prefs.PlayerData;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * ReTube's own options and small fixes that SmartTube's settings don't cover.
 * Kept in their own preferences file, so SmartTube's saved settings never change shape.
 */
public final class ReTubeOptions {
    private static final String PREFS = "retube_options";
    private static final String KEY_HIDE_MEMBERS = "hide_members_only";
    private static final String KEY_ORIGINAL_AUDIO = "original_audio_only";
    private static final String KEY_HIDE_PAUSED = "hide_controls_paused";
    private static final String KEY_SEEK_DEFAULT_DONE = "seek_confirm_default_done";

    /** Room an update needs: the download plus Android's own copy while installing */
    private static final long UPDATE_SPACE_BYTES = 150L * 1024 * 1024;

    /** Badge text YouTube puts on members-only videos (English plus the most common languages) */
    private static final String[] MEMBERS_MARKERS = {
            "members only", "members-only", "members first",
            "nur für mitglieder", "solo para miembros", "réservé aux membres", "apenas para membros",
            "solo per gli abbonati", "alleen voor leden", "tylko dla członków", "только для спонсоров",
            "メンバー限定", "회원 전용"
    };

    private static boolean sLoaded;
    private static boolean sHideMembers;
    private static boolean sOriginalAudio = true;
    private static boolean sHidePaused = true;

    /** Set by the player while the user scrubs the seek bar */
    public static volatile boolean sInSeek;

    private ReTubeOptions() {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static void init(Context context) {
        if (sLoaded || context == null) {
            return;
        }
        SharedPreferences prefs = prefs(context);
        sHideMembers = prefs.getBoolean(KEY_HIDE_MEMBERS, false);
        sOriginalAudio = prefs.getBoolean(KEY_ORIGINAL_AUDIO, true);
        sHidePaused = prefs.getBoolean(KEY_HIDE_PAUSED, true);
        sLoaded = true;
    }

    private static void put(Context context, String key, boolean value) {
        prefs(context).edit().putBoolean(key, value).apply();
    }

    /**
     * Seeking asks for OK before it jumps (SmartTube's "confirm, keep playing" seek type).
     * Set once as ReTube's default; the Seek type setting can still change it afterwards.
     */
    public static void applyPlayerDefaults(Context context, PlayerData playerData) {
        if (context == null || playerData == null) {
            return;
        }
        init(context);
        SharedPreferences prefs = prefs(context);
        if (prefs.getBoolean(KEY_SEEK_DEFAULT_DONE, false)) {
            return;
        }
        prefs.edit().putBoolean(KEY_SEEK_DEFAULT_DONE, true).apply();
        if (!playerData.isSeekConfirmPauseEnabled() && !playerData.isSeekConfirmPlayEnabled()) {
            playerData.setSeekConfirmPlayEnabled(true);
        }
    }

    // ------------------------------------------------------------------ members-only

    public static boolean isHideMembersOnly(Context context) {
        init(context);
        return sHideMembers;
    }

    /** True when a video should be left out of its row (members-only, when that's hidden) */
    public static boolean isHidden(Video video) {
        if (!sHideMembers || video == null) {
            return false;
        }
        return hasMembersMarker(video.badge) || hasMembersMarker(video.secondTitle);
    }

    private static boolean hasMembersMarker(CharSequence text) {
        if (text == null || text.length() == 0) {
            return false;
        }
        String lower = text.toString().toLowerCase(Locale.ROOT);
        for (String marker : MEMBERS_MARKERS) {
            if (lower.contains(marker)) {
                return true;
            }
        }
        return false;
    }

    /** "Hide members-only videos", for SmartTube's Hide unwanted content list */
    public static OptionItem membersOnlyOption(Context context) {
        init(context);
        return UiOptionItem.from(context.getString(R.string.retube_hide_members_only), option -> {
            sHideMembers = option.isSelected();
            put(context, KEY_HIDE_MEMBERS, sHideMembers);
        }, sHideMembers);
    }

    // ------------------------------------------------------------------ player

    public static boolean isOriginalAudio(Context context) {
        init(context);
        return sOriginalAudio;
    }

    public static boolean isHidePaused(Context context) {
        init(context);
        return sHidePaused;
    }

    /** ReTube's player options, as their own checklist in Player settings */
    public static void appendPlayerOptions(Context context, AppDialogPresenter settingsPresenter) {
        init(context);
        List<OptionItem> options = new ArrayList<>();

        options.add(UiOptionItem.from(context.getString(R.string.retube_original_audio), option -> {
            sOriginalAudio = option.isSelected();
            put(context, KEY_ORIGINAL_AUDIO, sOriginalAudio);
        }, sOriginalAudio));

        options.add(UiOptionItem.from(context.getString(R.string.retube_hide_paused), option -> {
            sHidePaused = option.isSelected();
            put(context, KEY_HIDE_PAUSED, sHidePaused);
        }, sHidePaused));

        settingsPresenter.appendCheckedCategory(context.getString(R.string.retube_player_options), options);
    }

    // ------------------------------------------------------------------ updates

    private static long freeBytes(Context context) {
        File dir = context.getCacheDir();
        return dir != null ? dir.getUsableSpace() : Long.MAX_VALUE;
    }

    public static boolean isStorageLow(Context context) {
        return context != null && freeBytes(context) < UPDATE_SPACE_BYTES;
    }

    /**
     * Checks there's room to install an update. When there isn't, says so (with the numbers)
     * instead of letting the install fail with Android's vague "App not installed".
     */
    public static boolean checkUpdateSpace(Context context, String apkPath) {
        if (context == null) {
            return true;
        }
        long apkBytes = 0;
        if (apkPath != null) {
            File apk = new File(apkPath);
            apkBytes = apk.exists() ? apk.length() : 0;
        }
        long needed = Math.max(UPDATE_SPACE_BYTES, apkBytes * 3);
        long free = freeBytes(context);
        if (free >= needed) {
            return true;
        }
        showStorageMessage(context, needed, free);
        return false;
    }

    public static void showStorageMessage(Context context, long needed, long free) {
        MessageHelpers.showLongMessage(context, context.getString(R.string.retube_update_no_space,
                needed / (1024 * 1024), free / (1024 * 1024)));
    }

    /** For a failed download: explain it when storage is the cause */
    public static boolean explainDownloadError(Context context) {
        if (!isStorageLow(context)) {
            return false;
        }
        showStorageMessage(context, UPDATE_SPACE_BYTES, freeBytes(context));
        return true;
    }

    // ------------------------------------------------------------------ player state

    private static Runnable sOnPlayerReady;
    private static final Handler sHandler = new Handler(Looper.getMainLooper());

    /** The player view listens for "video is ready" to drop the loading thumbnail */
    public static void setOnPlayerReady(Runnable callback) {
        sOnPlayerReady = callback;
    }

    public static void onPlayerReady() {
        final Runnable callback = sOnPlayerReady;
        if (callback != null) {
            sHandler.post(callback);
        }
    }
}
