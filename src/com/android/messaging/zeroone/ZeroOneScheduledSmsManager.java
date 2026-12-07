/*
 * SPDX-FileCopyrightText: 2026 Fakhri Adi Saputra
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.messaging.zeroone;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.text.TextUtils;

import androidx.annotation.NonNull;

import com.android.messaging.datamodel.action.InsertNewMessageAction;
import com.android.messaging.datamodel.data.ParticipantData;
import com.android.messaging.zeroone.ZeroOneMessagingPrefs.ScheduledSms;

import java.util.List;

/**
 * Manages locally scheduled outgoing SMS using AlarmManager + InsertNewMessageAction.
 */
public final class ZeroOneScheduledSmsManager {

    public static final String ACTION_SEND_SCHEDULED =
            "com.android.messaging.zeroone.ACTION_SEND_SCHEDULED_SMS";
    public static final String EXTRA_SCHEDULED_ID = "extra_scheduled_id";

    private ZeroOneScheduledSmsManager() {}

    public static long scheduleSms(
            @NonNull Context context,
            @NonNull String recipient,
            @NonNull String recipientName,
            int subId,
            @NonNull String text,
            long triggerAtMs) {
        final long id = System.currentTimeMillis();
        final ScheduledSms entry = new ScheduledSms(
                id,
                recipient,
                TextUtils.isEmpty(recipientName) ? recipient : recipientName,
                subId,
                text,
                triggerAtMs);
        List<ScheduledSms> list = ZeroOneMessagingPrefs.getScheduledSmsList(context);
        list.add(entry);
        ZeroOneMessagingPrefs.saveScheduledSmsList(context, list);
        registerAlarm(context, entry);
        return id;
    }

    public static void cancelScheduledSms(@NonNull Context context, long id) {
        List<ScheduledSms> list = ZeroOneMessagingPrefs.getScheduledSmsList(context);
        for (int i = list.size() - 1; i >= 0; i--) {
            if (list.get(i).id == id) {
                list.remove(i);
            }
        }
        ZeroOneMessagingPrefs.saveScheduledSmsList(context, list);
        AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (am != null) {
            am.cancel(createPendingIntent(context, id));
        }
    }

    public static void executeScheduledSms(@NonNull Context context, long id) {
        List<ScheduledSms> list = ZeroOneMessagingPrefs.getScheduledSmsList(context);
        ScheduledSms target = null;
        for (int i = list.size() - 1; i >= 0; i--) {
            if (list.get(i).id == id) {
                target = list.remove(i);
                break;
            }
        }
        if (target == null) {
            return;
        }
        ZeroOneMessagingPrefs.saveScheduledSmsList(context, list);
        if (!TextUtils.isEmpty(target.recipient) && !TextUtils.isEmpty(target.text)) {
            int effectiveSubId = target.subId >= 0
                    ? target.subId : ParticipantData.DEFAULT_SELF_SUB_ID;
            InsertNewMessageAction.insertNewMessage(
                    effectiveSubId, target.recipient, target.text, null);
        }
    }

    public static void rescheduleAll(@NonNull Context context) {
        long now = System.currentTimeMillis();
        List<ScheduledSms> list = ZeroOneMessagingPrefs.getScheduledSmsList(context);
        for (ScheduledSms entry : list) {
            if (entry.triggerAtMs <= now + 5000L) {
                executeScheduledSms(context, entry.id);
            } else {
                registerAlarm(context, entry);
            }
        }
    }

    private static void registerAlarm(@NonNull Context context, @NonNull ScheduledSms entry) {
        AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (am == null) {
            return;
        }
        PendingIntent pi = createPendingIntent(context, entry.id);
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, entry.triggerAtMs, pi);
    }

    @NonNull
    private static PendingIntent createPendingIntent(@NonNull Context context, long id) {
        Intent intent = new Intent(context, ZeroOneScheduledSmsReceiver.class);
        intent.setAction(ACTION_SEND_SCHEDULED);
        intent.putExtra(EXTRA_SCHEDULED_ID, id);
        return PendingIntent.getBroadcast(
                context,
                (int) (id & 0x7FFFFFFF),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}
