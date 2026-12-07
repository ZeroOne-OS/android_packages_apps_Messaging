/*
 * SPDX-FileCopyrightText: 2026 Fakhri Adi Saputra
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.messaging.zeroone;

import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.PersistableBundle;
import android.text.TextUtils;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.android.messaging.R;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Local, privacy-first OTP extractor (Indonesian & English) and local spam/phishing classifier.
 */
public final class ZeroOneOtpDetector {

    private static final Pattern OTP_KEYWORD_PATTERN = Pattern.compile(
            "(?i)\\b(otp|kode|code|verifikasi|verification|verify|pin|passcode|token|auth|"
                    + "one[-\\s]?time|rahasia|jangan\\s+berikan|do\\s+not\\s+share|login|masuk|"
                    + "konfirmasi|confirm|sandi|aktivasi|security\\s+code)\\b");

    // Matches G-123456 or standalone 4-8 digit codes (avoiding currency like Rp 50.000 or dates)
    private static final Pattern PREFIXED_CODE_PATTERN = Pattern.compile(
            "(?i)(?:^|[\\s:(])([A-Z]-\\d{4,8})(?:$|[\\s.),!?])");
    private static final Pattern DIGIT_CODE_PATTERN = Pattern.compile(
            "(?<![\\d.,+\\-/])(\\d{4,8})(?![\\d.,\\-/])");

    // Indonesian courier tracking / resi patterns (SPX, J&T, JNE, SiCepat, AnterAja, TIKI, Pos)
    private static final Pattern TRACKING_KEYWORD_PATTERN = Pattern.compile(
            "(?i)\\b(resi|awb|tracking|no\\.?\\s*resi|nomor\\s+resi|lacak|paket|pengiriman|kurir|"
                    + "jne|j&t|jnt|sicepat|spx|shopee\\s*express|anteraja|tiki|ninja)\\b");
    private static final Pattern TRACKING_CODE_PATTERN = Pattern.compile(
            "(?i)\\b((?:SPXID|JX|JP|JD|CM|TLJR|SOC|ID)[A-Z0-9]{7,18}|[A-Z]{2,4}\\d{8,16})\\b");

    // Virtual Account / Payment / Booking codes
    private static final Pattern BOOKING_KEYWORD_PATTERN = Pattern.compile(
            "(?i)\\b(virtual\\s+account|no\\.?\\s*va|kode\\s+bayar|kode\\s+booking|booking\\s+code|"
                    + "payment\\s+code|kode\\s+pembayaran|briva|billing|pnr)\\b");
    private static final Pattern BOOKING_CODE_PATTERN = Pattern.compile(
            "(?i)(?:[:\\s#])([A-Z0-9]{6,18})(?:$|[\\s.),!?])");

    public static final class SmartAction {
        public static final int TYPE_OTP = 1;
        public static final int TYPE_TRACKING = 2;
        public static final int TYPE_BOOKING = 3;

        public final int type;
        @NonNull public final String code;

        public SmartAction(int type, @NonNull String code) {
            this.type = type;
            this.code = code;
        }
    }

    private ZeroOneOtpDetector() {}

    /**
     * Extracts an OTP/verification code from an SMS body if it looks like an OTP message.
     * Returns null if not an OTP message or no safe code candidate is found.
     */
    @Nullable
    public static String extractOtp(@Nullable CharSequence body) {
        if (TextUtils.isEmpty(body)) {
            return null;
        }
        String text = body.toString();
        if (!OTP_KEYWORD_PATTERN.matcher(text).find()) {
            // Also accept Google-style "G-123456 is your ..." even without extra words
            Matcher prefixed = PREFIXED_CODE_PATTERN.matcher(text);
            if (prefixed.find()) {
                return prefixed.group(1);
            }
            return null;
        }

        Matcher prefixed = PREFIXED_CODE_PATTERN.matcher(text);
        if (prefixed.find()) {
            return prefixed.group(1);
        }

        Matcher matcher = DIGIT_CODE_PATTERN.matcher(text);
        while (matcher.find()) {
            String candidate = matcher.group(1);
            if (candidate == null) {
                continue;
            }
            // Skip obvious years (2020-2035) when length == 4
            if (candidate.length() == 4) {
                try {
                    int val = Integer.parseInt(candidate);
                    if (val >= 2020 && val <= 2035) {
                        continue;
                    }
                } catch (NumberFormatException ignored) {
                }
            }
            // Skip Indonesian phone prefixes starting with 08 / 628 when length >= 7
            if (candidate.length() >= 7
                    && (candidate.startsWith("08") || candidate.startsWith("628"))) {
                continue;
            }
            return candidate;
        }
        return null;
    }

    /**
     * Unified smart extractor: detects OTP first, then courier tracking/resi numbers,
     * then Virtual Account / booking / payment codes.
     */
    @Nullable
    public static SmartAction extractSmartAction(@Nullable CharSequence body) {
        if (TextUtils.isEmpty(body)) {
            return null;
        }
        String otp = extractOtp(body);
        if (otp != null) {
            return new SmartAction(SmartAction.TYPE_OTP, otp);
        }
        String text = body.toString();
        if (TRACKING_KEYWORD_PATTERN.matcher(text).find()) {
            Matcher m = TRACKING_CODE_PATTERN.matcher(text);
            if (m.find() && m.group(1) != null) {
                return new SmartAction(SmartAction.TYPE_TRACKING, m.group(1).toUpperCase(Locale.US));
            }
        }
        if (BOOKING_KEYWORD_PATTERN.matcher(text).find()) {
            Matcher m = BOOKING_CODE_PATTERN.matcher(text);
            while (m.find()) {
                String c = m.group(1);
                if (c != null && hasDigit(c) && c.length() >= 6) {
                    return new SmartAction(SmartAction.TYPE_BOOKING, c.toUpperCase(Locale.US));
                }
            }
        }
        return null;
    }

    private static boolean hasDigit(@NonNull String s) {
        for (int i = 0; i < s.length(); i++) {
            if (Character.isDigit(s.charAt(i))) {
                return true;
            }
        }
        return false;
    }

    public static void copySmartCodeToClipboard(
            @NonNull Context context, @NonNull SmartAction action) {
        if (action.type == SmartAction.TYPE_OTP) {
            copyOtpToClipboard(context, action.code);
            return;
        }
        ClipboardManager clipboard =
                (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard == null) {
            return;
        }
        clipboard.setPrimaryClip(ClipData.newPlainText("Code", action.code));
        int toastRes = action.type == SmartAction.TYPE_TRACKING
                ? R.string.zo_msg_tracking_copied
                : R.string.zo_msg_code_copied;
        Toast.makeText(context, context.getString(toastRes, action.code), Toast.LENGTH_SHORT).show();
    }

    /**
     * Copies an OTP code to clipboard with sensitive flag so Android 13+ clipboard overlay
     * masks the secret code, and shows a confirmation toast.
     */
    public static void copyOtpToClipboard(@NonNull Context context, @NonNull String otpCode) {
        ClipboardManager clipboard =
                (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard == null) {
            return;
        }
        ClipData clip = ClipData.newPlainText("OTP", otpCode);
        PersistableBundle extras = new PersistableBundle();
        extras.putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true);
        clip.getDescription().setExtras(extras);
        clipboard.setPrimaryClip(clip);
        Toast.makeText(
                context,
                context.getString(R.string.zo_msg_otp_copied, otpCode),
                Toast.LENGTH_SHORT).show();
    }

    /**
     * Checks whether a sender/snippet matches the user's local anti-spam keyword list.
     */
    public static boolean isSuspectedSpam(
            @NonNull Context context, @Nullable String sender, @Nullable String snippet) {
        List<String> keywords = ZeroOneMessagingPrefs.getSpamKeywords(context);
        if (keywords.isEmpty()) {
            return false;
        }
        String combined = ((sender != null ? sender : "") + " " + (snippet != null ? snippet : ""))
                .toLowerCase(Locale.getDefault());
        if (TextUtils.isEmpty(combined.trim())) {
            return false;
        }
        for (String kw : keywords) {
            if (!TextUtils.isEmpty(kw) && combined.contains(kw)) {
                return true;
            }
        }
        return false;
    }
}
