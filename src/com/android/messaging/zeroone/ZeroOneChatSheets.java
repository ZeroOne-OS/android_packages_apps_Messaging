/*
 * SPDX-FileCopyrightText: 2026 ZeroOne OS
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.messaging.zeroone;

import android.Manifest;
import android.app.Activity;
import android.content.ContentUris;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.provider.MediaStore;
import android.text.format.DateFormat;
import android.util.Size;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.android.messaging.R;

import org.zeroone.support.appstyle.ZeroOnePalette;
import org.zeroone.support.appstyle.ZeroOneSheet;
import org.zeroone.support.appstyle.ZeroOneUi;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.LongConsumer;

/** What slides up from below in a chat: actions for a message, things to attach, times to send at. */
public final class ZeroOneChatSheets {

    private static final int COLUMNS = 3;
    private static final int LAST_PICTURES = 12;

    /** Something that can be done, as a square with an icon and a word. */
    public static final class Action {
        final int icon;
        final int label;
        final boolean danger;
        final Runnable run;

        public Action(int icon, int label, @NonNull Runnable run) {
            this(icon, label, false, run);
        }

        public Action(int icon, int label, boolean danger, @NonNull Runnable run) {
            this.icon = icon;
            this.label = label;
            this.danger = danger;
            this.run = run;
        }
    }

    private ZeroOneChatSheets() {}

    @NonNull
    private static ViewGroup window(@NonNull Activity activity) {
        return (ViewGroup) activity.getWindow().getDecorView();
    }

    /** Closes the sheet that is open, for the back button. Returns whether there was one. */
    public static boolean closeOpen(@NonNull Activity activity) {
        ViewGroup window = window(activity);
        for (int i = window.getChildCount() - 1; i >= 0; i--) {
            View child = window.getChildAt(i);
            if (child instanceof ZeroOneSheet && ((ZeroOneSheet) child).isOpen()) {
                ((ZeroOneSheet) child).close();
                return true;
            }
        }
        return false;
    }

    /** What can be done with a message. */
    @NonNull
    public static ZeroOneSheet actions(@NonNull Activity activity, @NonNull List<Action> actions,
            @Nullable Runnable closed) {
        ZeroOneSheet sheet = new ZeroOneSheet(activity);
        addTiles(activity, sheet, actions);
        sheet.show(window(activity), closed);
        return sheet;
    }

    /** The whole text of a message, to choose a part of it. */
    @NonNull
    public static ZeroOneSheet text(@NonNull Activity activity, @NonNull CharSequence text) {
        ZeroOneSheet sheet = new ZeroOneSheet(activity);
        sheet.addTitle(activity.getString(R.string.zo_msg_select_text));
        TextView view = ZeroOneUi.text(activity, text, 17f,
                ZeroOnePalette.textPrimary(activity), false);
        view.setTextIsSelectable(true);
        int side = ZeroOneUi.dp(activity, 6f);
        view.setPadding(side, 0, side, ZeroOneUi.dp(activity, 12f));
        sheet.content().addView(view);
        sheet.show(window(activity), null);
        return sheet;
    }

    /**
     * Things to attach, with the last pictures first.
     *
     * @param pick takes a picture that was tapped, with its type
     * @param allow asks for access to the pictures, when there is none yet
     */
    @NonNull
    public static ZeroOneSheet attach(@NonNull Activity activity, @NonNull List<Action> actions,
            @NonNull BiConsumer<Uri, String> pick, @NonNull Runnable allow) {
        ZeroOneSheet sheet = new ZeroOneSheet(activity);
        sheet.addTitle(activity.getString(R.string.zo_msg_attach));
        if (canSeePictures(activity)) {
            LinearLayout strip = new LinearLayout(activity);
            HorizontalScrollView scroll = new HorizontalScrollView(activity);
            scroll.setHorizontalScrollBarEnabled(false);
            scroll.setVisibility(View.GONE);
            scroll.addView(strip);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            params.bottomMargin = ZeroOneUi.dp(activity, 12f);
            sheet.content().addView(scroll, params);
            Context app = activity.getApplicationContext();
            ZeroOneMessageFinder.run(() -> lastPictures(app), pictures -> {
                if (pictures == null || pictures.isEmpty() || !sheet.isOpen()) return;
                scroll.setVisibility(View.VISIBLE);
                for (Picture picture : pictures) {
                    addPicture(activity, strip, picture, () -> {
                        sheet.close();
                        pick.accept(picture.uri, picture.type);
                    });
                }
            });
        } else {
            sheet.content().addView(ZeroOneUi.row(activity, R.drawable.ic_zo_pictures,
                    activity.getString(R.string.zo_msg_attach_recent),
                    activity.getString(R.string.zo_msg_attach_recent_text), null, v -> {
                        sheet.close();
                        allow.run();
                    }));
        }
        addTiles(activity, sheet, actions);
        sheet.show(window(activity), null);
        return sheet;
    }

    /**
     * When a message goes out.
     *
     * @param sim the SIM it goes out with, or null when there is only one
     */
    @NonNull
    public static ZeroOneSheet later(@NonNull Activity activity, @Nullable CharSequence sim,
            @NonNull Runnable changeSim, @NonNull Runnable subject, @NonNull LongConsumer send) {
        ZeroOneSheet sheet = new ZeroOneSheet(activity);
        sheet.addTitle(activity.getString(R.string.zo_msg_later));
        long now = System.currentTimeMillis();
        long tonight = at(0, 20);
        if (tonight > now + 15 * 60_000L) {
            addTime(activity, sheet, R.string.zo_msg_later_tonight, tonight, send);
        }
        addTime(activity, sheet, R.string.zo_msg_later_tomorrow, at(1, 8), send);
        Calendar monday = Calendar.getInstance();
        int days = (Calendar.MONDAY - monday.get(Calendar.DAY_OF_WEEK) + 7) % 7;
        // On a Sunday that is tomorrow, which is there already
        if (days != 1) {
            addTime(activity, sheet, R.string.zo_msg_later_monday, at(days == 0 ? 7 : days, 8),
                    send);
        }
        List<Action> more = new ArrayList<>();
        more.add(new Action(R.drawable.ic_zo_calendar, R.string.zo_msg_later_pick,
                () -> ZeroOneTimePicker.pick(activity, now + 10 * 60_000L, send)));
        more.add(new Action(R.drawable.ic_zo_edit, R.string.zo_msg_later_subject, subject));
        LinearLayout tiles = addTiles(activity, sheet, more);
        if (sim != null) {
            tiles.addView(ZeroOneUi.tile(activity, R.drawable.ic_zo_sim, sim,
                    ZeroOnePalette.surfaceHigh(activity), ZeroOnePalette.textPrimary(activity),
                    v -> {
                        sheet.close();
                        changeSim.run();
                    }), ZeroOneUi.share(activity));
        }
        sheet.show(window(activity), null);
        return sheet;
    }

    private static long at(int days, int hour) {
        Calendar cal = Calendar.getInstance();
        cal.add(Calendar.DAY_OF_YEAR, days);
        cal.set(Calendar.HOUR_OF_DAY, hour);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        return cal.getTimeInMillis();
    }

    private static void addTime(@NonNull Activity activity, @NonNull ZeroOneSheet sheet, int name,
            long time, @NonNull LongConsumer send) {
        LinearLayout row = new LinearLayout(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(ZeroOneUi.dp(activity, 54f));
        int side = ZeroOneUi.dp(activity, 18f);
        row.setPadding(side, 0, side, 0);
        row.setBackground(ZeroOneUi.pressable(
                activity, ZeroOnePalette.surfaceHigh(activity), 22f));
        row.setFocusable(true);
        row.addView(ZeroOneUi.text(activity, activity.getString(name), 16.5f,
                        ZeroOnePalette.textPrimary(activity), true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(ZeroOneUi.text(activity,
                DateFormat.getTimeFormat(activity).format(new Date(time)), 15f,
                ZeroOnePalette.textSecondary(activity), false));
        row.setOnClickListener(v -> {
            sheet.close();
            send.accept(time);
        });
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = ZeroOneUi.dp(activity, 8f);
        sheet.content().addView(row, params);
    }

    /** Adds the actions, three beside each other. Returns the last row. */
    @NonNull
    private static LinearLayout addTiles(@NonNull Activity activity, @NonNull ZeroOneSheet sheet,
            @NonNull List<Action> actions) {
        LinearLayout row = null;
        for (int i = 0; i < actions.size(); i++) {
            Action action = actions.get(i);
            if (i % COLUMNS == 0) {
                row = new LinearLayout(activity);
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                params.bottomMargin = ZeroOneUi.dp(activity, 8f);
                sheet.content().addView(row, params);
            }
            row.addView(ZeroOneUi.tile(activity, action.icon, activity.getString(action.label),
                    ZeroOnePalette.surfaceHigh(activity),
                    action.danger ? ZeroOnePalette.danger(activity)
                            : ZeroOnePalette.textPrimary(activity),
                    v -> {
                        sheet.close();
                        action.run.run();
                    }), ZeroOneUi.share(activity));
        }
        // The last row keeps the columns of the ones above it
        for (int i = actions.size(); actions.size() > COLUMNS && i % COLUMNS != 0; i++) {
            row.addView(new View(activity), ZeroOneUi.share(activity));
        }
        return row;
    }

    // The last pictures

    private static final class Picture {
        Uri uri;
        String type;
    }

    public static boolean canSeePictures(@NonNull Context context) {
        return context.checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES)
                        == PackageManager.PERMISSION_GRANTED
                || context.checkSelfPermission(
                        Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
                        == PackageManager.PERMISSION_GRANTED;
    }

    @NonNull
    private static List<Picture> lastPictures(@NonNull Context context) {
        List<Picture> pictures = new ArrayList<>();
        try (Cursor c = context.getContentResolver().query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                new String[] {MediaStore.Images.Media._ID, MediaStore.Images.Media.MIME_TYPE},
                null, null, MediaStore.Images.Media.DATE_ADDED + " DESC")) {
            while (c != null && c.moveToNext() && pictures.size() < LAST_PICTURES) {
                Picture picture = new Picture();
                picture.uri = ContentUris.withAppendedId(
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI, c.getLong(0));
                picture.type = c.getString(1) == null ? "image/jpeg" : c.getString(1);
                pictures.add(picture);
            }
        }
        return pictures;
    }

    private static void addPicture(@NonNull Activity activity, @NonNull LinearLayout strip,
            @NonNull Picture picture, @NonNull Runnable tapped) {
        int size = ZeroOneUi.dp(activity, 92f);
        ImageView view = new ImageView(activity);
        view.setScaleType(ImageView.ScaleType.CENTER_CROP);
        view.setBackgroundColor(ZeroOnePalette.surfaceHigh(activity));
        view.setContentDescription(activity.getString(R.string.zo_msg_attach_picture));
        view.setFocusable(true);
        ZeroOneUi.round(view, 18f);
        view.setOnClickListener(v -> tapped.run());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(size, size);
        params.setMarginEnd(ZeroOneUi.dp(activity, 6f));
        strip.addView(view, params);
        Context app = activity.getApplicationContext();
        ZeroOneMessageFinder.run(() -> {
            try {
                return app.getContentResolver().loadThumbnail(
                        picture.uri, new Size(size, size), null);
            } catch (IOException e) {
                return null;
            }
        }, view::setImageBitmap);
    }
}
