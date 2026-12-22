/*
 * SPDX-FileCopyrightText: 2026 ZeroOne OS
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.messaging.zeroone;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.android.messaging.datamodel.DataModel;
import com.android.messaging.datamodel.DatabaseHelper;
import com.android.messaging.datamodel.DatabaseHelper.ConversationColumns;
import com.android.messaging.datamodel.DatabaseHelper.MessageColumns;
import com.android.messaging.datamodel.DatabaseHelper.PartColumns;
import com.android.messaging.datamodel.DatabaseWrapper;
import com.android.messaging.datamodel.data.MessageData;
import com.android.messaging.util.LogUtil;
import com.android.messaging.zeroone.ZeroOneOtpDetector.SmartAction;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Looks through all messages, off the main thread. Chats in the vault are always left out. */
public final class ZeroOneMessageFinder {

    public static final int EVERYTHING = 0;
    public static final int LINKS = 1;
    public static final int PICTURES = 2;
    public static final int PLACES = 3;

    private static final int LIMIT = 200;
    private static final int CODES_LIMIT = 60;
    private static final long CODES_AGE_MS = 30L * 24 * 60 * 60 * 1000;

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    /** A message, with the chat it is in. */
    public static final class Hit {
        public String messageId;
        public String conversationId;
        public String name;
        public Uri icon;
        public String text;
        public Uri picture;
        public long time;
        public boolean outgoing;
        /** What can be copied out of the message, on the page with codes. */
        public SmartAction code;
    }

    private static final String COLUMNS =
            "SELECT m." + MessageColumns._ID
                    + ", m." + MessageColumns.CONVERSATION_ID
                    + ", c." + ConversationColumns.NAME
                    + ", c." + ConversationColumns.ICON
                    + ", p." + PartColumns.TEXT
                    + ", p." + PartColumns.CONTENT_URI
                    + ", m." + MessageColumns.RECEIVED_TIMESTAMP
                    + ", m." + MessageColumns.STATUS
                    + ", p." + PartColumns.CONTENT_TYPE
                    + " FROM " + DatabaseHelper.MESSAGES_TABLE + " m"
                    + " INNER JOIN " + DatabaseHelper.PARTS_TABLE + " p"
                    + " ON m." + MessageColumns._ID + " = p." + PartColumns.MESSAGE_ID
                    + " INNER JOIN " + DatabaseHelper.CONVERSATIONS_TABLE + " c"
                    + " ON m." + MessageColumns.CONVERSATION_ID + " = c." + ConversationColumns._ID
                    + " WHERE m." + MessageColumns.STATUS + " <> "
                    + MessageData.BUGLE_STATUS_OUTGOING_DRAFT;
    private static final String NEWEST_FIRST =
            " ORDER BY m." + MessageColumns.RECEIVED_TIMESTAMP + " DESC LIMIT ";

    private ZeroOneMessageFinder() {}

    /** Runs {@code work} in the background and hands its result to {@code done} on the main thread. */
    public static <T> void run(@NonNull Supplier<T> work, @NonNull Consumer<T> done) {
        EXECUTOR.execute(() -> {
            T result = null;
            try {
                result = work.get();
            } catch (RuntimeException e) {
                LogUtil.e(LogUtil.BUGLE_TAG, "Could not look through the messages", e);
            }
            T found = result;
            MAIN.post(() -> done.accept(found));
        });
    }

    /** Messages with the words, newest first; all messages of the kind when there are no words. */
    @NonNull
    public static List<Hit> search(@NonNull Context context, @NonNull String words, int kind) {
        List<String> args = new ArrayList<>();
        StringBuilder sql = new StringBuilder(COLUMNS);
        String text = "p." + PartColumns.TEXT;
        if (kind == LINKS) {
            sql.append(" AND (").append(text).append(" LIKE '%http%' OR ")
                    .append(text).append(" LIKE '%www.%')");
        } else if (kind == PICTURES) {
            sql.append(" AND p.").append(PartColumns.CONTENT_TYPE).append(" LIKE 'image/%'");
        } else if (kind == PLACES) {
            sql.append(" AND (").append(text).append(" LIKE '%maps.%' OR ")
                    .append(text).append(" LIKE '%/maps%' OR ")
                    .append(text).append(" LIKE '%geo:%' OR ")
                    .append(text).append(" LIKE '%openstreetmap.org%')");
        }
        if (!TextUtils.isEmpty(words)) {
            String like = "%" + words.replace("\\", "\\\\").replace("%", "\\%")
                    .replace("_", "\\_") + "%";
            sql.append(" AND (");
            if (kind != PICTURES) {
                sql.append(text).append(" LIKE ? ESCAPE '\\' OR ");
                args.add(like);
            }
            sql.append("c.").append(ConversationColumns.NAME).append(" LIKE ? ESCAPE '\\')");
            args.add(like);
        } else if (kind == EVERYTHING) {
            return new ArrayList<>();
        }
        sql.append(NEWEST_FIRST).append(LIMIT);
        return read(context, sql.toString(), args);
    }

    /** Sign-in codes, parcel numbers and bookings of the last month, newest first. */
    @NonNull
    public static List<Hit> codes(@NonNull Context context) {
        List<String> args = new ArrayList<>();
        args.add(String.valueOf(System.currentTimeMillis() - CODES_AGE_MS));
        List<Hit> found = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Hit hit : read(context, COLUMNS
                + " AND m." + MessageColumns.STATUS + " = "
                + MessageData.BUGLE_STATUS_INCOMING_COMPLETE
                + " AND m." + MessageColumns.RECEIVED_TIMESTAMP + " > ?"
                + " AND p." + PartColumns.TEXT + " IS NOT NULL" + NEWEST_FIRST + "2000", args)) {
            hit.code = ZeroOneOtpDetector.extractSmartAction(hit.text);
            // A parcel is written about several times with the same number.
            if (hit.code == null || !seen.add(hit.conversationId + '/' + hit.code.code)) continue;
            found.add(hit);
            if (found.size() == CODES_LIMIT) break;
        }
        return found;
    }

    /** Where the message is in its chat, counted from the oldest. */
    public static int position(@NonNull Hit hit) {
        try (Cursor c = database().rawQuery("SELECT COUNT(*) FROM " + DatabaseHelper.MESSAGES_TABLE
                + " WHERE " + MessageColumns.CONVERSATION_ID + " = ? AND "
                + MessageColumns.STATUS + " <> " + MessageData.BUGLE_STATUS_OUTGOING_DRAFT
                + " AND " + MessageColumns.RECEIVED_TIMESTAMP + " < ?",
                new String[] {hit.conversationId, String.valueOf(hit.time)})) {
            return c != null && c.moveToFirst() ? c.getInt(0) : -1;
        }
    }

    private static DatabaseWrapper database() {
        return DataModel.get().getDatabase();
    }

    @NonNull
    private static List<Hit> read(@NonNull Context context, @NonNull String sql,
            @Nullable List<String> args) {
        Set<String> hidden = ZeroOneMessagingPrefs.getLockedConversationIds(context);
        List<Hit> hits = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        try (Cursor c = database().rawQuery(sql,
                args == null ? new String[0] : args.toArray(new String[0]))) {
            while (c != null && c.moveToNext()) {
                String chat = c.getString(1);
                if (chat == null || hidden.contains(chat)) continue;
                Hit hit = new Hit();
                hit.messageId = c.getString(0);
                // A picture with words is two parts of the same message.
                if (!seen.add(hit.messageId)) continue;
                hit.conversationId = chat;
                hit.name = c.getString(2) == null ? "" : c.getString(2);
                hit.icon = c.getString(3) == null ? null : Uri.parse(c.getString(3));
                hit.text = c.getString(4) == null ? "" : c.getString(4);
                String type = c.getString(8);
                if (type != null && type.startsWith("image/") && c.getString(5) != null) {
                    hit.picture = Uri.parse(c.getString(5));
                }
                hit.time = c.getLong(6);
                hit.outgoing = c.getInt(7) < MessageData.BUGLE_STATUS_FIRST_INCOMING;
                hits.add(hit);
            }
        }
        return hits;
    }
}
