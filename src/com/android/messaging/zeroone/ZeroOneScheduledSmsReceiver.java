/*
 * SPDX-FileCopyrightText: 2026 Fakhri Adi Saputra
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.messaging.zeroone;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Dispatches due scheduled SMS messages when their AlarmManager trigger fires.
 */
public class ZeroOneScheduledSmsReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null) {
            return;
        }
        String action = intent.getAction();
        if (ZeroOneScheduledSmsManager.ACTION_SEND_SCHEDULED.equals(action)) {
            long id = intent.getLongExtra(ZeroOneScheduledSmsManager.EXTRA_SCHEDULED_ID, -1L);
            if (id != -1L) {
                ZeroOneScheduledSmsManager.executeScheduledSms(context, id);
            }
        } else if (Intent.ACTION_BOOT_COMPLETED.equals(action)
                || Intent.ACTION_LOCKED_BOOT_COMPLETED.equals(action)) {
            ZeroOneScheduledSmsManager.rescheduleAll(context);
        }
    }
}
