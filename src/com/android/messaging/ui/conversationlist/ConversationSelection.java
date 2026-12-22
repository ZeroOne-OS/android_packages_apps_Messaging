/*
 * SPDX-FileCopyrightText: 2026 ZeroOne OS
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.messaging.ui.conversationlist;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.android.messaging.datamodel.data.ConversationListItemData;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The chats chosen in the list. */
public final class ConversationSelection {

    /** A chosen chat, as it was when it was chosen. */
    public static final class Chat {
        public final String conversationId;
        public final long timestamp;
        public final String icon;
        public final String number;
        public final CharSequence lookupKey;
        public final boolean isGroup;
        public final boolean isArchived;
        public final boolean isRead;

        Chat(@NonNull ConversationListItemData data) {
            conversationId = data.getConversationId();
            timestamp = data.getTimestamp();
            icon = data.getIcon();
            number = data.getOtherParticipantNormalizedDestination();
            lookupKey = data.getParticipantLookupKey();
            isGroup = data.getIsGroup();
            isArchived = data.getIsArchived();
            isRead = data.getIsRead();
        }
    }

    private final Map<String, Chat> mChats = new LinkedHashMap<>();

    void toggle(@NonNull ConversationListItemData data) {
        String id = data.getConversationId();
        if (mChats.remove(id) == null) mChats.put(id, new Chat(data));
    }

    void add(@NonNull ConversationListItemData data) {
        mChats.put(data.getConversationId(), new Chat(data));
    }

    boolean contains(@Nullable String conversationId) {
        return mChats.containsKey(conversationId);
    }

    public int size() {
        return mChats.size();
    }

    @NonNull
    public List<Chat> chats() {
        return new ArrayList<>(mChats.values());
    }

    /** The chosen chat when there is exactly one. */
    @Nullable
    public Chat single() {
        return mChats.size() == 1 ? mChats.values().iterator().next() : null;
    }

    /** Whether every chosen chat is read, so the button offers to mark them unread. */
    public boolean allRead() {
        for (Chat chat : mChats.values()) {
            if (!chat.isRead) return false;
        }
        return true;
    }
}
