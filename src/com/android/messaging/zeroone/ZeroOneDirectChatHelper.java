/*
 * SPDX-FileCopyrightText: 2026 Fakhri Adi Saputra
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.messaging.zeroone;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.text.TextUtils;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.android.messaging.R;

/**
 * Opens a conversation recipient directly in WhatsApp or Telegram with Indonesian (+62)
 * local prefix normalization.
 */
public final class ZeroOneDirectChatHelper {

    private ZeroOneDirectChatHelper() {}

    public static void openWhatsApp(@NonNull Context context, @Nullable String rawNumber) {
        String normalized = normalizeInternationalDigits(rawNumber);
        if (TextUtils.isEmpty(normalized)) {
            Toast.makeText(context, R.string.zo_msg_invalid_phone, Toast.LENGTH_SHORT).show();
            return;
        }
        Uri uri = Uri.parse("https://wa.me/" + normalized);
        Intent intent = new Intent(Intent.ACTION_VIEW, uri);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            context.startActivity(intent);
        } catch (Exception e) {
            Toast.makeText(context, R.string.zo_msg_app_not_available, Toast.LENGTH_SHORT).show();
        }
    }

    public static void openTelegram(@NonNull Context context, @Nullable String rawNumber) {
        String normalized = normalizeInternationalDigits(rawNumber);
        if (TextUtils.isEmpty(normalized)) {
            Toast.makeText(context, R.string.zo_msg_invalid_phone, Toast.LENGTH_SHORT).show();
            return;
        }
        Uri uri = Uri.parse("https://t.me/+" + normalized);
        Intent intent = new Intent(Intent.ACTION_VIEW, uri);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            context.startActivity(intent);
        } catch (Exception e) {
            Toast.makeText(context, R.string.zo_msg_app_not_available, Toast.LENGTH_SHORT).show();
        }
    }

    @NonNull
    private static String normalizeInternationalDigits(@Nullable String raw) {
        if (TextUtils.isEmpty(raw)) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (Character.isDigit(c)) {
                sb.append(c);
            }
        }
        String digits = sb.toString();
        if (digits.startsWith("00")) {
            digits = digits.substring(2);
        } else if (digits.startsWith("0") && digits.length() >= 9) {
            digits = "62" + digits.substring(1);
        }
        return digits.length() >= 6 ? digits : "";
    }
}
