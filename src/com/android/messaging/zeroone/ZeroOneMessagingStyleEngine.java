/*
 * SPDX-FileCopyrightText: 2026 Fakhri Adi Saputra
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.messaging.zeroone;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.util.TypedValue;
import android.view.View;
import android.view.Window;
import android.view.WindowInsetsController;
import android.view.animation.OvershootInterpolator;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.ActionBar;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.ColorUtils;

import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton;
import com.google.android.material.shape.CornerFamily;
import com.google.android.material.shape.ShapeAppearanceModel;
import org.zeroone.support.appstyle.ZeroOnePalette;

/**
 * ZeroOne Messages 2.0 dual-variant Monet design engine.
 * Twin visual language of ZeroOne Phone 2.0:
 * - Material 3 Expressive: solid Monet tonal surfaces, connected radii, bold primary accents.
 * - Soft Depth UI: calm semi-solid ceramic frosted surfaces, hairline top highlight, gentle depth.
 */
public final class ZeroOneMessagingStyleEngine {

    private static final OvershootInterpolator BOUNCE_INTERPOLATOR = new OvershootInterpolator(1.7f);

    private ZeroOneMessagingStyleEngine() {}

    public static boolean isNightMode(@NonNull Context context) {
        return ZeroOnePalette.isNight(context);
    }

    public static boolean isSoftDepth(@NonNull Context context) {
        return ZeroOneMessagingPrefs.isSoftDepthStyle(context);
    }

    /** Settings > Dark theme > Pure black (see ZeroOnePalette#isPureBlack). */
    public static boolean isAmoled(@NonNull Context context) {
        return ZeroOnePalette.isPureBlack(context);
    }

    public static float dp(@NonNull Context context, float dp) {
        return TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, dp, context.getResources().getDisplayMetrics());
    }

    public static int dpInt(@NonNull Context context, float dp) {
        return Math.round(dp(context, dp));
    }

    /**
     * Applies ZeroOne Messages 2.0 seamless canvas + Pure Black AMOLED + flat ActionBar chrome to
     * secondary activities (Settings, Archived, Blocked, People & Options, Forward, etc.).
     */
    public static void applyActivityChrome(@Nullable Activity activity) {
        if (activity == null) {
            return;
        }
        int canvas = getCanvasColor(activity);
        boolean night = isNightMode(activity);
        Window window = activity.getWindow();
        if (window != null) {
            window.setStatusBarColor(canvas);
            window.setNavigationBarColor(canvas);
            View decor = window.getDecorView();
            if (decor != null) {
                decor.setBackgroundColor(canvas);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    WindowInsetsController ctrl = decor.getWindowInsetsController();
                    if (ctrl != null) {
                        int flags = night
                                ? 0
                                : (WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                                        | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
                        ctrl.setSystemBarsAppearance(
                                flags,
                                WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                                        | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
                    }
                }
            }
        }
        if (activity instanceof AppCompatActivity) {
            styleActionBar(activity, ((AppCompatActivity) activity).getSupportActionBar());
        }
    }

    public static void styleActionBar(@NonNull Context context, @Nullable ActionBar actionBar) {
        if (actionBar == null) {
            return;
        }
        actionBar.setElevation(0f);
        actionBar.setBackgroundDrawable(new ColorDrawable(getCanvasColor(context)));
        CharSequence title = actionBar.getTitle();
        if (!TextUtils.isEmpty(title)) {
            SpannableString styled = new SpannableString(title.toString());
            styled.setSpan(
                    new ForegroundColorSpan(getTextPrimary(context)),
                    0,
                    styled.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            styled.setSpan(
                    new StyleSpan(android.graphics.Typeface.BOLD),
                    0,
                    styled.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            actionBar.setTitle(styled);
        }
    }

    @ColorInt
    public static int getPrimary(@NonNull Context context) {
        return ZeroOnePalette.primary(context);
    }

    @ColorInt
    public static int getOnPrimary(@NonNull Context context) {
        return ZeroOnePalette.onPrimary(context);
    }

    @ColorInt
    public static int getPrimaryContainer(@NonNull Context context) {
        return ZeroOnePalette.primaryContainer(context);
    }

    @ColorInt
    public static int getOnPrimaryContainer(@NonNull Context context) {
        return ZeroOnePalette.onPrimaryContainer(context);
    }

    @ColorInt
    public static int getTertiaryContainer(@NonNull Context context) {
        return ZeroOnePalette.tertiaryContainer(context);
    }

    @ColorInt
    public static int getOnTertiaryContainer(@NonNull Context context) {
        return ZeroOnePalette.onTertiaryContainer(context);
    }

    @ColorInt
    public static int getCanvasColor(@NonNull Context context) {
        return ZeroOnePalette.canvas(context);
    }

    @ColorInt
    public static int getSurfaceLow(@NonNull Context context) {
        return ZeroOnePalette.surfaceLow(context);
    }

    @ColorInt
    public static int getSurfaceMid(@NonNull Context context) {
        return ZeroOnePalette.surfaceMid(context);
    }

    @ColorInt
    public static int getSurfaceHigh(@NonNull Context context) {
        return ZeroOnePalette.surfaceHigh(context);
    }

    @ColorInt
    public static int getTextPrimary(@NonNull Context context) {
        return ZeroOnePalette.textPrimary(context);
    }

    @ColorInt
    public static int getTextSecondary(@NonNull Context context) {
        return ZeroOnePalette.textSecondary(context);
    }

    @ColorInt
    public static int getDangerText(@NonNull Context context) {
        return ZeroOnePalette.danger(context);
    }

    @ColorInt
    public static int getDangerContainer(@NonNull Context context) {
        return ZeroOnePalette.dangerContainer(context);
    }

    @ColorInt
    public static int getRippleColor(@NonNull Context context) {
        return ZeroOnePalette.ripple(context);
    }

    private static float[] uniformRadii(float r) {
        return new float[] {r, r, r, r, r, r, r, r};
    }

    private static float[] topBottomRadii(float topR, float bottomR) {
        return new float[] {topR, topR, topR, topR, bottomR, bottomR, bottomR, bottomR};
    }

    @NonNull
    private static Drawable buildCeramicSurface(
            @NonNull Context context,
            @ColorInt int topColor,
            @ColorInt int bottomColor,
            @NonNull float[] cornerRadiiPx) {
        boolean night = isNightMode(context);

        GradientDrawable base = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM, new int[] {topColor, bottomColor});
        base.setCornerRadii(cornerRadiiPx);
        base.setStroke(Math.max(1, dpInt(context, 1f)), night ? 0x16FFFFFF : 0x10141C38);

        GradientDrawable topSheen = new GradientDrawable();
        topSheen.setColor(Color.TRANSPARENT);
        topSheen.setCornerRadii(cornerRadiiPx);
        topSheen.setStroke(Math.max(1, dpInt(context, 1f)), night ? 0x14FFFFFF : 0xCCFFFFFF);

        LayerDrawable layer = new LayerDrawable(new Drawable[] {base, topSheen});
        int inset = Math.max(1, dpInt(context, 1f));
        layer.setLayerInset(1, inset, inset, inset, dpInt(context, 2f));
        return layer;
    }

    @NonNull
    public static Drawable createCanvasBackground(@NonNull Context context) {
        int base = getCanvasColor(context);
        if (!isSoftDepth(context)) {
            return new ColorDrawable(base);
        }
        int tint = getPrimary(context);
        int topGlow = ColorUtils.blendARGB(
                base, tint, isNightMode(context) ? (isAmoled(context) ? 0.14f : 0.16f) : 0.10f);
        int midTint = ColorUtils.blendARGB(base, tint, isNightMode(context) ? 0.04f : 0.03f);
        return new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM, new int[] {topGlow, midTint, base});
    }

    @NonNull
    public static Drawable createHeaderPillBackground(@NonNull Context context, boolean accent) {
        float r = dp(context, 999f);
        boolean night = isNightMode(context);
        Drawable content;
        if (isSoftDepth(context)) {
            int top = accent
                    ? ColorUtils.blendARGB(getPrimaryContainer(context), getSurfaceHigh(context), 0.25f)
                    : (night ? ColorUtils.blendARGB(getSurfaceMid(context), Color.WHITE, 0.05f) : Color.WHITE);
            int bottom = accent
                    ? getPrimaryContainer(context)
                    : (night ? getSurfaceLow(context) : ColorUtils.blendARGB(Color.WHITE, getSurfaceMid(context), 0.55f));
            content = buildCeramicSurface(context, top, bottom, uniformRadii(r));
        } else {
            GradientDrawable solid = new GradientDrawable();
            solid.setCornerRadius(r);
            solid.setColor(accent ? getPrimaryContainer(context) : getSurfaceMid(context));
            content = solid;
        }
        return new RippleDrawable(ColorStateList.valueOf(getRippleColor(context)), content, null);
    }

    @NonNull
    public static Drawable createSearchPillBackground(@NonNull Context context) {
        float r = dp(context, 28f);
        boolean night = isNightMode(context);
        if (isSoftDepth(context)) {
            int top = night ? ColorUtils.blendARGB(getSurfaceMid(context), Color.WHITE, 0.05f) : Color.WHITE;
            int bottom = night ? getSurfaceLow(context)
                    : ColorUtils.blendARGB(Color.WHITE, getSurfaceMid(context), 0.45f);
            return buildCeramicSurface(context, top, bottom, uniformRadii(r));
        }
        GradientDrawable solid = new GradientDrawable();
        solid.setCornerRadius(r);
        solid.setColor(night ? getSurfaceMid(context) : getSurfaceLow(context));
        if (!night) {
            solid.setStroke(Math.max(1, dpInt(context, 1f)), 0x10141C38);
        }
        return solid;
    }

    @NonNull
    public static Drawable createChipBackground(@NonNull Context context, boolean active) {
        float r = dp(context, 999f);
        boolean night = isNightMode(context);
        Drawable content;
        if (active) {
            int container = getPrimaryContainer(context);
            if (isSoftDepth(context)) {
                int top = ColorUtils.blendARGB(container, Color.WHITE, night ? 0.09f : 0.22f);
                content = buildCeramicSurface(context, top, container, uniformRadii(r));
            } else {
                GradientDrawable solid = new GradientDrawable();
                solid.setCornerRadius(r);
                solid.setColor(container);
                content = solid;
            }
        } else if (isSoftDepth(context)) {
            int top = night ? ColorUtils.blendARGB(getSurfaceMid(context), Color.WHITE, 0.04f) : Color.WHITE;
            int bottom = night ? getSurfaceLow(context)
                    : ColorUtils.blendARGB(Color.WHITE, getSurfaceMid(context), 0.50f);
            content = buildCeramicSurface(context, top, bottom, uniformRadii(r));
        } else {
            GradientDrawable solid = new GradientDrawable();
            solid.setCornerRadius(r);
            solid.setColor(night ? getSurfaceMid(context) : getSurfaceLow(context));
            solid.setStroke(Math.max(1, dpInt(context, 1f)), night ? 0x12FFFFFF : 0x10141C38);
            content = solid;
        }
        return new RippleDrawable(ColorStateList.valueOf(getRippleColor(context)), content, null);
    }

    @NonNull
    public static Drawable createConversationCardBackground(
            @NonNull Context context,
            boolean unread,
            boolean selected,
            float topRadiusDp,
            float bottomRadiusDp) {
        boolean soft = isSoftDepth(context);
        boolean night = isNightMode(context);
        float topR = dp(context, soft ? 22f : topRadiusDp);
        float botR = dp(context, soft ? 22f : bottomRadiusDp);
        float[] radii = topBottomRadii(topR, botR);

        Drawable surface;
        if (selected) {
            GradientDrawable sel = new GradientDrawable();
            sel.setCornerRadii(radii);
            sel.setColor(getPrimaryContainer(context));
            surface = sel;
        } else if (soft) {
            int top;
            int bottom;
            if (unread) {
                top = night
                        ? ColorUtils.blendARGB(getSurfaceHigh(context), getPrimary(context), 0.10f)
                        : Color.WHITE;
                bottom = night
                        ? getSurfaceMid(context)
                        : ColorUtils.blendARGB(Color.WHITE, getPrimaryContainer(context), 0.30f);
            } else {
                top = night
                        ? ColorUtils.blendARGB(getSurfaceMid(context), Color.WHITE, 0.03f)
                        : Color.WHITE;
                bottom = night
                        ? getSurfaceLow(context)
                        : ColorUtils.blendARGB(Color.WHITE, getSurfaceMid(context), 0.40f);
            }
            surface = buildCeramicSurface(context, top, bottom, radii);
        } else {
            GradientDrawable solid = new GradientDrawable();
            solid.setCornerRadii(radii);
            if (unread) {
                solid.setColor(night
                        ? ColorUtils.blendARGB(getSurfaceMid(context), getPrimaryContainer(context), 0.22f)
                        : ColorUtils.blendARGB(getSurfaceLow(context), getPrimaryContainer(context), 0.26f));
            } else {
                solid.setColor(getSurfaceLow(context));
            }
            surface = solid;
        }
        return new RippleDrawable(ColorStateList.valueOf(getRippleColor(context)), surface, null);
    }

    @NonNull
    public static Drawable createOtpPillBackground(@NonNull Context context) {
        float r = dp(context, 999f);
        int bg = getTertiaryContainer(context);
        Drawable content;
        if (isSoftDepth(context)) {
            int top = ColorUtils.blendARGB(bg, Color.WHITE, isNightMode(context) ? 0.10f : 0.25f);
            content = buildCeramicSurface(context, top, bg, uniformRadii(r));
        } else {
            GradientDrawable solid = new GradientDrawable();
            solid.setCornerRadius(r);
            solid.setColor(bg);
            content = solid;
        }
        return new RippleDrawable(ColorStateList.valueOf(getRippleColor(context)), content, null);
    }

    @NonNull
    public static Drawable createSpamBadgeBackground(@NonNull Context context) {
        GradientDrawable solid = new GradientDrawable();
        solid.setCornerRadius(dp(context, 999f));
        solid.setColor(getDangerContainer(context));
        return solid;
    }

    /**
     * Asymmetric sculpted chat bubble drawable:
     * - Incoming: surface tonal (Expressive) or ceramic frosted (Soft Depth), small top-start tail.
     * - Outgoing: Monet primaryContainer/primary, small bottom-end tail.
     */
    @NonNull
    public static Drawable createBubbleDrawable(
            @NonNull Context context,
            boolean incoming,
            boolean selected,
            boolean isError) {
        boolean soft = isSoftDepth(context);
        boolean night = isNightMode(context);
        float big = dp(context, 22f);
        float tail = dp(context, 7f);
        float[] radii = incoming
                ? new float[] {tail, tail, big, big, big, big, big, big}
                : new float[] {big, big, big, big, tail, tail, big, big};

        if (selected) {
            GradientDrawable sel = new GradientDrawable();
            sel.setCornerRadii(radii);
            sel.setColor(getTertiaryContainer(context));
            return sel;
        }
        if (isError) {
            GradientDrawable err = new GradientDrawable();
            err.setCornerRadii(radii);
            err.setColor(getDangerContainer(context));
            return err;
        }

        if (incoming) {
            if (soft) {
                int top = night
                        ? ColorUtils.blendARGB(getSurfaceHigh(context), Color.WHITE, 0.05f)
                        : Color.WHITE;
                int bottom = night
                        ? getSurfaceMid(context)
                        : ColorUtils.blendARGB(Color.WHITE, getSurfaceMid(context), 0.48f);
                return buildCeramicSurface(context, top, bottom, radii);
            }
            GradientDrawable solid = new GradientDrawable();
            solid.setCornerRadii(radii);
            solid.setColor(night ? getSurfaceMid(context) : getSurfaceLow(context));
            return solid;
        } else {
            int primary = getPrimary(context);
            if (soft) {
                int top = ColorUtils.blendARGB(primary, Color.WHITE, night ? 0.12f : 0.14f);
                return buildCeramicSurface(context, top, primary, radii);
            }
            GradientDrawable solid = new GradientDrawable();
            solid.setCornerRadii(radii);
            solid.setColor(primary);
            return solid;
        }
    }

    @ColorInt
    public static int getBubbleTextColor(@NonNull Context context, boolean incoming, boolean selected) {
        if (selected) {
            return getOnTertiaryContainer(context);
        }
        return incoming ? getTextPrimary(context) : getOnPrimary(context);
    }

    @ColorInt
    public static int getBubbleSecondaryTextColor(
            @NonNull Context context, boolean incoming, boolean selected) {
        return ColorUtils.setAlphaComponent(getBubbleTextColor(context, incoming, selected), 185);
    }

    @NonNull
    public static Drawable createComposerInputBackground(@NonNull Context context) {
        float r = dp(context, 24f);
        boolean night = isNightMode(context);
        if (isSoftDepth(context)) {
            int top = night
                    ? ColorUtils.blendARGB(getSurfaceHigh(context), Color.WHITE, 0.05f)
                    : Color.WHITE;
            int bottom = night
                    ? getSurfaceMid(context)
                    : ColorUtils.blendARGB(Color.WHITE, getSurfaceMid(context), 0.45f);
            return buildCeramicSurface(context, top, bottom, uniformRadii(r));
        }
        GradientDrawable solid = new GradientDrawable();
        solid.setCornerRadius(r);
        solid.setColor(night ? getSurfaceMid(context) : getSurfaceLow(context));
        if (!night) {
            solid.setStroke(Math.max(1, dpInt(context, 1f)), 0x12141C38);
        }
        return solid;
    }

    @NonNull
    public static Drawable createSendButtonBackground(@NonNull Context context) {
        float r = dp(context, 18f);
        int primary = getPrimary(context);
        Drawable content;
        if (isSoftDepth(context)) {
            int top = ColorUtils.blendARGB(primary, Color.WHITE, 0.14f);
            content = buildCeramicSurface(context, top, primary, uniformRadii(r));
        } else {
            GradientDrawable solid = new GradientDrawable();
            solid.setCornerRadius(r);
            solid.setColor(primary);
            content = solid;
        }
        return new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), content, null);
    }

    public static void styleExtendedFab(@NonNull ExtendedFloatingActionButton fab) {
        Context ctx = fab.getContext();
        float cornerPx = dp(ctx, isSoftDepth(ctx) ? 20f : 22f);
        fab.setShapeAppearanceModel(
                ShapeAppearanceModel.builder()
                        .setAllCorners(CornerFamily.ROUNDED, cornerPx)
                        .build());
        fab.setBackgroundTintList(ColorStateList.valueOf(getPrimary(ctx)));
        fab.setTextColor(getOnPrimary(ctx));
        fab.setIconTint(ColorStateList.valueOf(getOnPrimary(ctx)));
        fab.setElevation(dp(ctx, isSoftDepth(ctx) ? 8f : 4f));
    }

    public static void animateBounce(@NonNull View view) {
        view.animate().cancel();
        view.setScaleX(0.92f);
        view.setScaleY(0.92f);
        view.animate()
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(240L)
                .setInterpolator(BOUNCE_INTERPOLATOR)
                .start();
    }
}
