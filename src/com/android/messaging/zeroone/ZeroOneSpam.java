/*
 * SPDX-FileCopyrightText: 2026 ZeroOne OS
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.messaging.zeroone;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.ContactsContract.PhoneLookup;
import android.telephony.PhoneNumberUtils;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.StrikethroughSpan;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.android.messaging.R;
import com.android.messaging.datamodel.data.ConversationListItemData;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Tells which chats look like spam, and why. Everything is decided on the phone.
 *
 * <p>A chat with somebody from the contacts, a chat the user answered, and one the user called safe
 * are never spam. Reading the preferences is done once, so one instance checks a whole list.
 */
public final class ZeroOneSpam {

    /** A web address, also without "http" in front of it. */
    private static final Pattern LINK = Pattern.compile(
            "(?i)(https?://|www\\.)\\S+|\\b[a-z0-9-]{2,}(\\.[a-z0-9-]{2,})*\\.[a-z]{2,10}/\\S+");
    /** Shorter numbers belong to services: banks, couriers, the network. */
    private static final int PERSONAL_NUMBER_DIGITS = 9;

    private final Context mContext;
    private final List<String> mWords;
    private final Set<String> mSafe;
    private final Set<String> mPinned;

    public ZeroOneSpam(@NonNull Context context) {
        mContext = context;
        mWords = ZeroOneMessagingPrefs.getSpamKeywords(context);
        mSafe = ZeroOneMessagingPrefs.getSafeSenders(context);
        mPinned = ZeroOneMessagingPrefs.getPinnedConversationIds(context);
    }

    /** One line saying why the chat looks like spam, or null when it does not. */
    @Nullable
    public CharSequence reason(@NonNull ConversationListItemData item) {
        if (item.getIsGroup() || !TextUtils.isEmpty(item.getParticipantLookupKey())
                || mPinned.contains(item.getConversationId())) {
            return null;
        }
        // The user wrote last, so the user knows them.
        if (item.getIsMessageTypeOutgoing() || item.getShowDraft()) return null;
        String number = item.getOtherParticipantNormalizedDestination();
        return reason(TextUtils.isEmpty(number) ? item.getName() : number, item.getSnippetText());
    }

    /** As above, for a message of somebody who is not in the contacts. */
    @Nullable
    public CharSequence reason(@Nullable String sender, @Nullable String text) {
        if (!TextUtils.isEmpty(sender) && mSafe.contains(sender)) return null;
        if (TextUtils.isEmpty(text)) return null;
        String word = blockedWord(sender, text);
        if (word != null) return mContext.getString(R.string.zo_msg_spam_word, word);
        if (isPersonalNumber(sender) && LINK.matcher(text).find()) {
            return mContext.getString(R.string.zo_msg_spam_link);
        }
        return null;
    }

    /** Whether one of the user's own spam words is in the message. */
    public boolean hasBlockedWord(@Nullable String sender, @Nullable String text) {
        return (TextUtils.isEmpty(sender) || !mSafe.contains(sender))
                && blockedWord(sender, text) != null;
    }

    @Nullable
    private String blockedWord(@Nullable String sender, @Nullable String text) {
        String all = ((sender != null ? sender : "") + " " + (text != null ? text : ""))
                .toLowerCase(Locale.getDefault());
        for (String word : mWords) {
            if (!TextUtils.isEmpty(word) && all.contains(word)) return word;
        }
        return null;
    }

    /** The text with its web addresses struck through, and none of them a link. */
    @NonNull
    public static CharSequence strikeLinks(@NonNull String text) {
        SpannableString struck = new SpannableString(text);
        Matcher matcher = LINK.matcher(text);
        while (matcher.find()) {
            struck.setSpan(new StrikethroughSpan(), matcher.start(), matcher.end(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return struck;
    }

    /** Whether the address is a number a person has, not a service with a name or a short number. */
    public static boolean isPersonalNumber(@Nullable String address) {
        if (TextUtils.isEmpty(address)) return false;
        int digits = 0;
        for (int i = 0; i < address.length(); i++) {
            char c = address.charAt(i);
            if (Character.isDigit(c)) digits++;
            else if (Character.isLetter(c) || c == '@') return false;
        }
        return digits >= PERSONAL_NUMBER_DIGITS;
    }

    /** Whether nobody would receive an answer: the sender is a name, not a number. */
    public static boolean cannotReply(@Nullable String address) {
        if (TextUtils.isEmpty(address) || address.indexOf('@') >= 0) return false;
        for (int i = 0; i < address.length(); i++) {
            if (Character.isLetter(address.charAt(i))) return true;
        }
        return false;
    }

    /** Looks the number up in the contacts. Not for the main thread. */
    public static boolean isInContacts(@NonNull Context context, @Nullable String address) {
        if (TextUtils.isEmpty(address) || !PhoneNumberUtils.isGlobalPhoneNumber(address)) {
            return false;
        }
        Uri uri = Uri.withAppendedPath(PhoneLookup.CONTENT_FILTER_URI, Uri.encode(address));
        try (Cursor c = context.getContentResolver().query(
                uri, new String[] {PhoneLookup._ID}, null, null, null)) {
            return c != null && c.getCount() > 0;
        } catch (RuntimeException e) {
            return false;
        }
    }
}
