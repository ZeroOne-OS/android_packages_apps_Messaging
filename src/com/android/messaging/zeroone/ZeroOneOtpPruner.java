/*
 * SPDX-FileCopyrightText: 2026 Fakhri Adi Saputra
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.messaging.zeroone;

import android.content.Context;
import android.database.Cursor;

import androidx.annotation.NonNull;

import com.android.messaging.datamodel.DataModel;
import com.android.messaging.datamodel.DatabaseHelper;
import com.android.messaging.datamodel.DatabaseHelper.MessageColumns;
import com.android.messaging.datamodel.DatabaseHelper.PartColumns;
import com.android.messaging.datamodel.DatabaseWrapper;
import com.android.messaging.datamodel.action.DeleteMessageAction;
import com.android.messaging.datamodel.data.MessageData;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Automatically prunes old incoming OTP SMS messages after the configured retention window
 * (e.g. 24 hours or 7 days), skipping any starred messages.
 */
public final class ZeroOneOtpPruner {

    private static final long MIN_PRUNE_INTERVAL_MS = 30L * 60L * 1000L;
    private static final AtomicLong LAST_PRUNE_MS = new AtomicLong(0L);

    private ZeroOneOtpPruner() {}

    public static void maybePruneAsync(@NonNull Context context) {
        final int hours = ZeroOneMessagingPrefs.getAutoDeleteOtpHours(context);
        if (hours <= 0) {
            return;
        }
        final long now = System.currentTimeMillis();
        final long last = LAST_PRUNE_MS.get();
        if (now - last < MIN_PRUNE_INTERVAL_MS || !LAST_PRUNE_MS.compareAndSet(last, now)) {
            return;
        }
        final Context appCtx = context.getApplicationContext();
        new Thread(() -> pruneExpiredOtpsInternal(appCtx, hours), "ZeroOneOtpPruner").start();
    }

    public static int pruneNowSync(@NonNull Context context) {
        final int hours = ZeroOneMessagingPrefs.getAutoDeleteOtpHours(context);
        if (hours <= 0) {
            return 0;
        }
        LAST_PRUNE_MS.set(System.currentTimeMillis());
        return pruneExpiredOtpsInternal(context.getApplicationContext(), hours);
    }

    private static int pruneExpiredOtpsInternal(@NonNull Context context, int hours) {
        final long cutoffMs = System.currentTimeMillis() - (hours * 3600_000L);
        final List<String> toDelete = new ArrayList<>();
        try {
            final DatabaseWrapper db = DataModel.get().getDatabase();
            final String sql =
                    "SELECT m." + MessageColumns._ID + ", p." + PartColumns.TEXT
                            + " FROM " + DatabaseHelper.MESSAGES_TABLE + " m"
                            + " INNER JOIN " + DatabaseHelper.PARTS_TABLE + " p"
                            + " ON m." + MessageColumns._ID + " = p." + PartColumns.MESSAGE_ID
                            + " WHERE m." + MessageColumns.STATUS + " = ?"
                            + " AND m." + MessageColumns.RECEIVED_TIMESTAMP + " > 0"
                            + " AND m." + MessageColumns.RECEIVED_TIMESTAMP + " < ?"
                            + " AND p." + PartColumns.TEXT + " IS NOT NULL";
            try (Cursor c = db.rawQuery(sql, new String[] {
                    String.valueOf(MessageData.BUGLE_STATUS_INCOMING_COMPLETE),
                    String.valueOf(cutoffMs)
            })) {
                if (c != null) {
                    while (c.moveToNext()) {
                        String msgId = c.getString(0);
                        String text = c.getString(1);
                        if (msgId != null
                                && ZeroOneOtpDetector.extractOtp(text) != null
                                && !ZeroOneMessagingPrefs.isMessageStarred(context, msgId)) {
                            toDelete.add(msgId);
                        }
                    }
                }
            }
            for (String msgId : toDelete) {
                DeleteMessageAction.deleteMessage(msgId);
            }
        } catch (Exception ignored) {
        }
        return toDelete.size();
    }
}
