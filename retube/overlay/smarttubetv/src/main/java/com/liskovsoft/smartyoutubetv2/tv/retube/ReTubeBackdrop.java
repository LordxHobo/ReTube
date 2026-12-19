package com.liskovsoft.smartyoutubetv2.tv.retube;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.TransitionDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.bumptech.glide.Glide;
import com.bumptech.glide.request.target.SimpleTarget;
import com.bumptech.glide.request.transition.Transition;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.tv.R;

import java.lang.ref.WeakReference;

/**
 * ReTube style: the focused video's thumbnail, blurred, behind the top of the screen
 * (design: blur 80 px, 55% opacity, fading into #0f0f0f by 560 px).
 */
public final class ReTubeBackdrop {
    private static final int SMALL_WIDTH = 48;     // blur on a tiny copy: cheap and very soft once scaled up
    private static final int SMALL_HEIGHT = 27;
    private static final int BLUR_RADIUS = 3;
    private static final long DELAY_MS = 250;      // don't reload for every card while scrolling fast

    private static WeakReference<ReTubeBackdrop> sCurrent = new WeakReference<>(null);

    private final Context mContext;
    private final ImageView mImage;
    private View mFade;
    private final Runnable mLoad = this::loadPending;
    private String mPendingUrl;
    private String mShownUrl;
    private Drawable mShown;

    private ReTubeBackdrop(ViewGroup root) {
        mContext = root.getContext();
        int top = ReTubeSidebar.dp(mContext, 380f);

        mImage = new ImageView(mContext);
        mImage.setId(R.id.retube_backdrop);
        mImage.setTag(R.id.retube_backdrop, this);
        mImage.setScaleType(ImageView.ScaleType.CENTER_CROP);
        // CENTER_CROP scales the picture past the view's edges; without this it shows outside them
        // wherever the parent doesn't clip (the search screen doesn't)
        mImage.setCropToPadding(true);
        mImage.setAlpha(0.8f);
        mImage.setFocusable(false);
        // A bit more colour, like the glow in the design (averaging in the blur greys it out)
        android.graphics.ColorMatrix saturation = new android.graphics.ColorMatrix();
        saturation.setSaturation(1.6f);
        mImage.setColorFilter(new android.graphics.ColorMatrixColorFilter(saturation));

        // Darkens towards the bottom: 15% -> 55% at 130 dp -> solid at 280 dp
        View fade = new View(mContext);
        mFade = fade;
        fade.setFocusable(false);
        GradientDrawable gradient = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x000F0F0F, 0x200F0F0F, 0x990F0F0F, 0xFF0F0F0F});
        fade.setBackground(gradient);

        FrameLayout.LayoutParams imageParams = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, top);
        imageParams.leftMargin = ReTubeSidebar.dp(mContext, ReTubeSidebar.WIDTH_DP);
        FrameLayout.LayoutParams fadeParams = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, top);
        fadeParams.leftMargin = imageParams.leftMargin;

        // Behind everything (index 0), the sidebar and the videos draw on top
        root.addView(fade, 0, fadeParams);
        root.addView(mImage, 0, imageParams);
    }

    /** Search screen: the blur sits behind the right half (the preview), fading out to the left */
    static ReTubeBackdrop attachRight(ViewGroup root) {
        ReTubeBackdrop backdrop = new ReTubeBackdrop(root);
        Context context = root.getContext();
        int left = ReTubeSidebar.dp(context, 470f);

        FrameLayout.LayoutParams imageParams = (FrameLayout.LayoutParams) backdrop.mImage.getLayoutParams();
        imageParams.leftMargin = left;
        imageParams.height = ReTubeSidebar.dp(context, 450f);
        backdrop.mImage.setLayoutParams(imageParams);

        View fade = backdrop.mFade;
        FrameLayout.LayoutParams fadeParams = (FrameLayout.LayoutParams) fade.getLayoutParams();
        fadeParams.leftMargin = left;
        fadeParams.height = imageParams.height;
        fade.setLayoutParams(fadeParams);
        // Dark on the left (results), clear on the right, then fading down at the bottom
        android.graphics.drawable.LayerDrawable layers = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{
                new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{0xFF0F0F0F, 0x590F0F0F, 0x330F0F0F}),
                new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x000F0F0F, 0x000F0F0F, 0xFF0F0F0F})});
        fade.setBackground(layers);

        sCurrent = new WeakReference<>(backdrop);
        return backdrop;
    }

    static ReTubeBackdrop attach(ViewGroup root) {
        ReTubeBackdrop backdrop = new ReTubeBackdrop(root);
        sCurrent = new WeakReference<>(backdrop);
        return backdrop;
    }

    /** Called when a video card gets focus (rows, grids and Continue watching) */
    public static void onVideoSelected(Context context, Video video) {
        if (video == null) {
            return;
        }

        ReTubeBackdrop backdrop = sCurrent.get();

        if (backdrop == null || !androidx.core.view.ViewCompat.isAttachedToWindow(backdrop.mImage)) {
            backdrop = find(context);
        }

        if (backdrop == null) {
            return;
        }

        String url = video.cardImageUrl != null ? video.cardImageUrl : video.bgImageUrl;
        backdrop.show(url);
    }

    /** The backdrop on screen in this activity (in case the remembered one belongs to an older screen) */
    private static ReTubeBackdrop find(Context context) {
        while (context instanceof android.content.ContextWrapper && !(context instanceof android.app.Activity)) {
            context = ((android.content.ContextWrapper) context).getBaseContext();
        }

        if (!(context instanceof android.app.Activity)) {
            return null;
        }

        View image = ((android.app.Activity) context).findViewById(R.id.retube_backdrop);
        Object backdrop = image != null ? image.getTag(R.id.retube_backdrop) : null;

        if (backdrop instanceof ReTubeBackdrop) {
            sCurrent = new WeakReference<>((ReTubeBackdrop) backdrop);
            return (ReTubeBackdrop) backdrop;
        }

        return null;
    }

    private void show(String url) {
        if (url == null || url.equals(mShownUrl)) {
            return;
        }

        mPendingUrl = url;
        mImage.removeCallbacks(mLoad);
        mImage.postDelayed(mLoad, DELAY_MS);
    }

    private void loadPending() {
        final String url = mPendingUrl;

        if (url == null) {
            return;
        }

        try {
            Glide.with(mImage)
                    .asBitmap()
                    .load(url)
                    .into(new SimpleTarget<Bitmap>(SMALL_WIDTH, SMALL_HEIGHT) {
                        @Override
                        public void onResourceReady(@NonNull Bitmap resource, @Nullable Transition<? super Bitmap> transition) {
                            if (!url.equals(mPendingUrl)) {
                                return;
                            }
                            Bitmap blurred = blur(resource);
                            BitmapDrawable next = new BitmapDrawable(mContext.getResources(), blurred);
                            next.setFilterBitmap(true);
                            crossfade(next);
                            mShownUrl = url;
                        }
                    });
        } catch (Exception e) {
            // activity gone
        }
    }

    private void crossfade(Drawable next) {
        Drawable previous = mShown != null ? mShown : new ColorDrawable(0x00000000);
        TransitionDrawable transition = new TransitionDrawable(new Drawable[]{previous, next});
        transition.setCrossFadeEnabled(true);
        mImage.setImageDrawable(transition);
        transition.startTransition(300);
        mShown = next;
    }

    /** Simple box blur, three passes (close to a gaussian) on the tiny bitmap */
    private static Bitmap blur(Bitmap source) {
        Bitmap bitmap = source.copy(Bitmap.Config.ARGB_8888, true);
        int w = bitmap.getWidth();
        int h = bitmap.getHeight();
        int[] pixels = new int[w * h];
        int[] temp = new int[w * h];
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h);

        for (int pass = 0; pass < 3; pass++) {
            boxBlur(pixels, temp, w, h, BLUR_RADIUS, true);
            boxBlur(temp, pixels, w, h, BLUR_RADIUS, false);
        }

        bitmap.setPixels(pixels, 0, w, 0, 0, w, h);
        return bitmap;
    }

    private static void boxBlur(int[] in, int[] out, int w, int h, int r, boolean horizontal) {
        int lines = horizontal ? h : w;
        int length = horizontal ? w : h;

        for (int line = 0; line < lines; line++) {
            for (int i = 0; i < length; i++) {
                int a = 0, red = 0, green = 0, blue = 0, count = 0;
                for (int k = -r; k <= r; k++) {
                    int j = Math.max(0, Math.min(length - 1, i + k));
                    int p = horizontal ? in[line * w + j] : in[j * w + line];
                    a += (p >>> 24) & 0xFF;
                    red += (p >> 16) & 0xFF;
                    green += (p >> 8) & 0xFF;
                    blue += p & 0xFF;
                    count++;
                }
                int index = horizontal ? line * w + i : i * w + line;
                out[index] = ((a / count) << 24) | ((red / count) << 16) | ((green / count) << 8) | (blue / count);
            }
        }
    }
}
