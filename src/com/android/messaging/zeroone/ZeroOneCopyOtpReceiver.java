/*
 * SPDX-FileCopyrightText: 2026 Fakhri Adi Saputra
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.messaging.zeroone;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.android.messaging.datamodel.action.MarkAsReadAction;

/**
 * Copies a code, or marks a chat read, from the notification of a message.
 */
public class ZeroOneCopyOtpReceiver extends BroadcastReceiver {

    public static final String ACTION_COPY_OTP = "com.android.messaging.zeroone.ACTION_COPY_OTP";
    public static final String ACTION_MARK_READ = "com.android.messaging.zeroone.ACTION_MARK_READ";
    public static final String EXTRA_OTP_CODE = "extra_otp_code";
    public static final String EXTRA_CONVERSATION_ID = "extra_conversation_id";

    /** Marks the chat read, without opening it. */
    @NonNull
    public static PendingIntent createReadIntent(
            @NonNull Context context, @NonNull String conversationId) {
        Intent intent = new Intent(context, ZeroOneCopyOtpReceiver.class);
        intent.setAction(ACTION_MARK_READ);
        intent.putExtra(EXTRA_CONVERSATION_ID, conversationId);
        return PendingIntent.getBroadcast(context, conversationId.hashCode() ^ 0x5A02, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    @NonNull
    public static PendingIntent createPendingIntent(
            @NonNull Context context,
            @NonNull String otpCode,
            @Nullable String conversationId,
            int requestCode) {
        Intent intent = new Intent(context, ZeroOneCopyOtpReceiver.class);
        intent.setAction(ACTION_COPY_OTP);
        intent.putExtra(EXTRA_OTP_CODE, otpCode);
        if (!TextUtils.isEmpty(conversationId)) {
            intent.putExtra(EXTRA_CONVERSATION_ID, conversationId);
        }
        return PendingIntent.getBroadcast(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null || (!ACTION_COPY_OTP.equals(intent.getAction())
                && !ACTION_MARK_READ.equals(intent.getAction()))) {
            return;
        }
        String otpCode = intent.getStringExtra(EXTRA_OTP_CODE);
        if (!TextUtils.isEmpty(otpCode)) {
            ZeroOneOtpDetector.copyOtpToClipboard(context, otpCode);
        }
        String conversationId = intent.getStringExtra(EXTRA_CONVERSATION_ID);
        if (!TextUtils.isEmpty(conversationId)) {
            MarkAsReadAction.markAsRead(conversationId);
        }
    }
}
