/*
 * SPDX-FileCopyrightText: 2026 Fakhri Adi Saputra
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.messaging.zeroone;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.android.messaging.R;
import com.android.messaging.util.BuglePrefs;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Shared preferences for ZeroOne Messages 2.0 visual style and smart SMS features.
 * Uses {@link BuglePrefs#SHARED_PREFERENCES_NAME} so ApplicationSettingsFragment
 * preferences automatically stay in sync with runtime views and notifications.
 */
public final class ZeroOneMessagingPrefs {

    public static final String UI_STYLE_EXPRESSIVE = "expressive";
    public static final String UI_STYLE_SOFT_DEPTH = "soft_depth";

    public static final String KEY_UI_STYLE = "zo_msg_ui_style";
    public static final String KEY_OTP_DETECT = "zo_msg_otp_detect";
    public static final String KEY_AUTO_DELETE_OTP_HOURS = "zo_msg_auto_delete_otp_hours";
    public static final String KEY_AUTO_ARCHIVE_SPAM = "zo_msg_auto_archive_spam";
    public static final String KEY_UNDO_SEND_SECONDS = "zo_msg_undo_send_seconds";
    public static final String KEY_CHAT_FONT_SCALE = "zo_msg_chat_font_scale";
    public static final String KEY_QUICK_REPLIES_ENABLED = "zo_msg_quick_replies_enabled";
    public static final String KEY_QUICK_REPLIES_LIST = "zo_msg_quick_replies_list";
    public static final String KEY_SPAM_KEYWORDS = "zo_msg_spam_keywords";
    private static final String KEY_PINNED_CONVERSATIONS = "zo_msg_pinned_conversations";
    private static final String KEY_LOCKED_CONVERSATIONS = "zo_msg_locked_conversations";
    private static final String KEY_SAFE_SENDERS = "zo_msg_safe_senders";
    private static final String KEY_STARRED_MESSAGES = "zo_msg_starred_messages";
    private static final String KEY_SCHEDULED_SMS = "zo_msg_scheduled_sms";

    public static final class StarredMessage {
        public final String messageId;
        public final String conversationId;
        public final String sender;
        public final String text;
        public final long timestampMs;

        public StarredMessage(
                String messageId,
                String conversationId,
                String sender,
                String text,
                long timestampMs) {
            this.messageId = messageId;
            this.conversationId = conversationId;
            this.sender = sender;
            this.text = text;
            this.timestampMs = timestampMs;
        }
    }

    public static final class ScheduledSms {
        public final long id;
        public final String recipient;
        public final String recipientName;
        public final int subId;
        public final String text;
        public final long triggerAtMs;

        public ScheduledSms(
                long id,
                String recipient,
                String recipientName,
                int subId,
                String text,
                long triggerAtMs) {
            this.id = id;
            this.recipient = recipient;
            this.recipientName = recipientName;
            this.subId = subId;
            this.text = text;
            this.triggerAtMs = triggerAtMs;
        }
    }

    /**
     * The Indonesian templates that used to be the default for every language. A saved list that
     * is still exactly these was saved unchanged from the editor, so it follows the localized
     * default instead of staying Indonesian on other languages.
     */
    private static final List<String> LEGACY_QUICK_REPLIES =
            Arrays.asList(
                    "Oke, siap!",
                    "Sedang di jalan",
                    "Sebentar ya",
                    "Nanti saya hubungi lagi",
                    "Terima kasih!");

    private static final String DEFAULT_SPAM_KEYWORDS =
            "pinjol,dana cepat,slot gacor,judi online,menang undian,hadiah langsung,klik link,togel";

    private ZeroOneMessagingPrefs() {}

    @NonNull
    public static SharedPreferences getPrefs(@NonNull Context context) {
        try {
            return context.getSharedPreferences(
                    BuglePrefs.SHARED_PREFERENCES_NAME, Context.MODE_PRIVATE);
        } catch (IllegalStateException directBoot) {
            return context.createDeviceProtectedStorageContext().getSharedPreferences(
                    BuglePrefs.SHARED_PREFERENCES_NAME, Context.MODE_PRIVATE);
        }
    }

    @NonNull
    public static String getUiStyle(@NonNull Context context) {
        String val = getPrefs(context).getString(KEY_UI_STYLE, UI_STYLE_EXPRESSIVE);
        return UI_STYLE_SOFT_DEPTH.equals(val) ? UI_STYLE_SOFT_DEPTH : UI_STYLE_EXPRESSIVE;
    }

    public static boolean isSoftDepthStyle(@NonNull Context context) {
        return UI_STYLE_SOFT_DEPTH.equals(getUiStyle(context));
    }

    public static void setUiStyle(@NonNull Context context, @NonNull String style) {
        String normalized =
                UI_STYLE_SOFT_DEPTH.equals(style) ? UI_STYLE_SOFT_DEPTH : UI_STYLE_EXPRESSIVE;
        getPrefs(context).edit().putString(KEY_UI_STYLE, normalized).apply();
    }

    @NonNull
    public static String toggleUiStyle(@NonNull Context context) {
        String next = isSoftDepthStyle(context) ? UI_STYLE_EXPRESSIVE : UI_STYLE_SOFT_DEPTH;
        setUiStyle(context, next);
        return next;
    }

    public static boolean isOtpDetectionEnabled(@NonNull Context context) {
        return getPrefs(context).getBoolean(KEY_OTP_DETECT, true);
    }

    public static int getAutoDeleteOtpHours(@NonNull Context context) {
        try {
            return Integer.parseInt(getPrefs(context).getString(KEY_AUTO_DELETE_OTP_HOURS, "0"));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    public static boolean isAutoArchiveSpamEnabled(@NonNull Context context) {
        return getPrefs(context).getBoolean(KEY_AUTO_ARCHIVE_SPAM, true);
    }

    public static int getUndoSendSeconds(@NonNull Context context) {
        try {
            return Integer.parseInt(getPrefs(context).getString(KEY_UNDO_SEND_SECONDS, "3"));
        } catch (NumberFormatException e) {
            return 3;
        }
    }

    public static float getChatFontScale(@NonNull Context context) {
        float scale = getPrefs(context).getFloat(KEY_CHAT_FONT_SCALE, 1.0f);
        return Math.max(0.85f, Math.min(1.60f, scale));
    }

    public static void setChatFontScale(@NonNull Context context, float scale) {
        float clamped = Math.max(0.85f, Math.min(1.60f, scale));
        getPrefs(context).edit().putFloat(KEY_CHAT_FONT_SCALE, clamped).apply();
    }

    public static boolean isQuickRepliesEnabled(@NonNull Context context) {
        return getPrefs(context).getBoolean(KEY_QUICK_REPLIES_ENABLED, true);
    }

    @NonNull
    public static List<String> getQuickReplies(@NonNull Context context) {
        String raw = getPrefs(context).getString(KEY_QUICK_REPLIES_LIST, null);
        List<String> out = new ArrayList<>();
        if (!TextUtils.isEmpty(raw)) {
            for (String part : raw.split("[|\n]+")) {
                String trimmed = part.trim();
                if (!TextUtils.isEmpty(trimmed)) {
                    out.add(trimmed);
                }
            }
        }
        if (out.isEmpty() || out.equals(LEGACY_QUICK_REPLIES)) {
            out.clear();
            out.addAll(Arrays.asList(
                    context.getResources().getStringArray(R.array.zo_msg_quick_replies_default)));
        }
        return out;
    }

    public static void setQuickReplies(@NonNull Context context, @Nullable String raw) {
        SharedPreferences.Editor editor = getPrefs(context).edit();
        if (TextUtils.isEmpty(raw) || TextUtils.isEmpty(raw.trim())
                || isLocalizedDefault(context, raw)) {
            // Store nothing for the default list, so it keeps following the system language.
            editor.remove(KEY_QUICK_REPLIES_LIST);
        } else {
            editor.putString(KEY_QUICK_REPLIES_LIST, raw.trim());
        }
        editor.apply();
    }

    private static boolean isLocalizedDefault(@NonNull Context context, @NonNull String raw) {
        List<String> parts = new ArrayList<>();
        for (String part : raw.split("[|\n]+")) {
            String trimmed = part.trim();
            if (!TextUtils.isEmpty(trimmed)) {
                parts.add(trimmed);
            }
        }
        return parts.equals(Arrays.asList(
                context.getResources().getStringArray(R.array.zo_msg_quick_replies_default)));
    }

    @NonNull
    public static List<String> getSpamKeywords(@NonNull Context context) {
        String raw = getPrefs(context).getString(KEY_SPAM_KEYWORDS, DEFAULT_SPAM_KEYWORDS);
        List<String> out = new ArrayList<>();
        if (TextUtils.isEmpty(raw)) {
            return out;
        }
        for (String part : raw.split("[,;\n]+")) {
            String trimmed = part.trim().toLowerCase();
            if (!TextUtils.isEmpty(trimmed)) {
                out.add(trimmed);
            }
        }
        return out;
    }

    public static void setSpamKeywords(@NonNull Context context, @Nullable String raw) {
        SharedPreferences.Editor editor = getPrefs(context).edit();
        if (TextUtils.isEmpty(raw) || TextUtils.isEmpty(raw.trim())) {
            editor.putString(KEY_SPAM_KEYWORDS, "");
        } else {
            editor.putString(KEY_SPAM_KEYWORDS, raw.trim());
        }
        editor.apply();
    }

    /** Numbers the user answered or called safe; their chats are never taken for spam. */
    @NonNull
    public static Set<String> getSafeSenders(@NonNull Context context) {
        Set<String> stored = getPrefs(context).getStringSet(KEY_SAFE_SENDERS, null);
        return stored == null ? new HashSet<>() : new HashSet<>(stored);
    }

    public static void addSafeSender(@NonNull Context context, @Nullable String number) {
        if (TextUtils.isEmpty(number)) {
            return;
        }
        Set<String> safe = getSafeSenders(context);
        if (safe.add(number)) {
            getPrefs(context).edit().putStringSet(KEY_SAFE_SENDERS, safe).apply();
        }
    }

    @NonNull
    public static Set<String> getPinnedConversationIds(@NonNull Context context) {
        Set<String> stored = getPrefs(context).getStringSet(KEY_PINNED_CONVERSATIONS, null);
        return stored == null ? new HashSet<>() : new HashSet<>(stored);
    }

    public static boolean isConversationPinned(
            @NonNull Context context, @Nullable String conversationId) {
        if (TextUtils.isEmpty(conversationId)) {
            return false;
        }
        return getPinnedConversationIds(context).contains(conversationId);
    }

    public static boolean toggleConversationPinned(
            @NonNull Context context, @Nullable String conversationId) {
        if (TextUtils.isEmpty(conversationId)) {
            return false;
        }
        Set<String> pinned = getPinnedConversationIds(context);
        boolean nowPinned;
        if (pinned.contains(conversationId)) {
            pinned.remove(conversationId);
            nowPinned = false;
        } else {
            pinned.add(conversationId);
            nowPinned = true;
        }
        getPrefs(context).edit().putStringSet(KEY_PINNED_CONVERSATIONS, pinned).apply();
        return nowPinned;
    }

    // ---- Private Vault (Biometric-Locked Conversations) ----

    @NonNull
    public static Set<String> getLockedConversationIds(@NonNull Context context) {
        Set<String> stored = getPrefs(context).getStringSet(KEY_LOCKED_CONVERSATIONS, null);
        return stored == null ? new HashSet<>() : new HashSet<>(stored);
    }

    public static boolean isConversationLocked(
            @NonNull Context context, @Nullable String conversationId) {
        if (TextUtils.isEmpty(conversationId)) {
            return false;
        }
        return getLockedConversationIds(context).contains(conversationId);
    }

    public static boolean toggleConversationLocked(
            @NonNull Context context, @Nullable String conversationId) {
        if (TextUtils.isEmpty(conversationId)) {
            return false;
        }
        Set<String> locked = getLockedConversationIds(context);
        boolean nowLocked;
        if (locked.contains(conversationId)) {
            locked.remove(conversationId);
            nowLocked = false;
        } else {
            locked.add(conversationId);
            nowLocked = true;
        }
        getPrefs(context).edit().putStringSet(KEY_LOCKED_CONVERSATIONS, locked).apply();
        return nowLocked;
    }

    // ---- Starred Messages ----

    @NonNull
    public static List<StarredMessage> getStarredMessages(@NonNull Context context) {
        List<StarredMessage> out = new ArrayList<>();
        String raw = getPrefs(context).getString(KEY_STARRED_MESSAGES, "[]");
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) {
                    continue;
                }
                out.add(new StarredMessage(
                        o.optString("id", ""),
                        o.optString("cid", ""),
                        o.optString("sender", ""),
                        o.optString("text", ""),
                        o.optLong("ts", 0L)));
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    public static boolean isMessageStarred(@NonNull Context context, @Nullable String messageId) {
        if (TextUtils.isEmpty(messageId)) {
            return false;
        }
        for (StarredMessage m : getStarredMessages(context)) {
            if (messageId.equals(m.messageId)) {
                return true;
            }
        }
        return false;
    }

    public static boolean toggleStarredMessage(
            @NonNull Context context, @NonNull StarredMessage item) {
        List<StarredMessage> list = getStarredMessages(context);
        boolean removed = false;
        for (int i = list.size() - 1; i >= 0; i--) {
            if (item.messageId.equals(list.get(i).messageId)) {
                list.remove(i);
                removed = true;
            }
        }
        if (!removed) {
            list.add(0, item);
        }
        saveStarredMessages(context, list);
        return !removed;
    }

    public static void removeStarredMessage(@NonNull Context context, @NonNull String messageId) {
        List<StarredMessage> list = getStarredMessages(context);
        for (int i = list.size() - 1; i >= 0; i--) {
            if (messageId.equals(list.get(i).messageId)) {
                list.remove(i);
            }
        }
        saveStarredMessages(context, list);
    }

    private static void saveStarredMessages(
            @NonNull Context context, @NonNull List<StarredMessage> list) {
        JSONArray arr = new JSONArray();
        for (StarredMessage m : list) {
            try {
                JSONObject o = new JSONObject();
                o.put("id", m.messageId);
                o.put("cid", m.conversationId);
                o.put("sender", m.sender);
                o.put("text", m.text);
                o.put("ts", m.timestampMs);
                arr.put(o);
            } catch (Exception ignored) {
            }
        }
        getPrefs(context).edit().putString(KEY_STARRED_MESSAGES, arr.toString()).apply();
    }

    // ---- Scheduled SMS Queue ----

    @NonNull
    public static List<ScheduledSms> getScheduledSmsList(@NonNull Context context) {
        List<ScheduledSms> out = new ArrayList<>();
        String raw = getPrefs(context).getString(KEY_SCHEDULED_SMS, "[]");
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) {
                    continue;
                }
                out.add(new ScheduledSms(
                        o.optLong("id", 0L),
                        o.optString("recipient", ""),
                        o.optString("name", ""),
                        o.optInt("subId", -1),
                        o.optString("text", ""),
                        o.optLong("triggerAt", 0L)));
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    public static void saveScheduledSmsList(
            @NonNull Context context, @NonNull List<ScheduledSms> list) {
        JSONArray arr = new JSONArray();
        for (ScheduledSms s : list) {
            try {
                JSONObject o = new JSONObject();
                o.put("id", s.id);
                o.put("recipient", s.recipient);
                o.put("name", s.recipientName);
                o.put("subId", s.subId);
                o.put("text", s.text);
                o.put("triggerAt", s.triggerAtMs);
                arr.put(o);
            } catch (Exception ignored) {
            }
        }
        getPrefs(context).edit().putString(KEY_SCHEDULED_SMS, arr.toString()).apply();
    }
}
