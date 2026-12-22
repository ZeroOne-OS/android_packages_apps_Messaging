/*
 * SPDX-FileCopyrightText: 2026 Fakhri Adi Saputra
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.messaging.zeroone;

import android.content.Context;
import android.database.Cursor;
import android.database.CursorWrapper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.android.messaging.datamodel.data.ConversationListItemData;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Shows a part of the chats without copying them, with the pinned ones first. Hidden chats are only
 * shown when they are asked for.
 */
public final class ZeroOneFilteredCursorWrapper extends CursorWrapper {

    /** The inbox: neither hidden chats nor spam. */
    public static final int FILTER_ALL = 0;
    public static final int FILTER_UNREAD = 1;
    public static final int FILTER_VAULT = 2;
    /** Everything but hidden chats: the archive, and choosing where to forward to. */
    public static final int FILTER_VISIBLE = 3;

    private final int[] mIndices;
    private final int mSpamCount;
    private int mPos = -1;

    private ZeroOneFilteredCursorWrapper(@NonNull Cursor wrapped, @NonNull int[] indices,
            int spamCount) {
        super(wrapped);
        mIndices = indices;
        mSpamCount = spamCount;
    }

    /** How many chats were kept out of the inbox. */
    public int getSpamCount() {
        return mSpamCount;
    }

    @Nullable
    public static Cursor wrap(@NonNull Context context, @Nullable Cursor source, int filterMode) {
        if (source == null || source.isClosed()) {
            return source;
        }
        Set<String> pinnedIds = ZeroOneMessagingPrefs.getPinnedConversationIds(context);
        Set<String> lockedIds = ZeroOneMessagingPrefs.getLockedConversationIds(context);
        ZeroOneSpam spam = new ZeroOneSpam(context);

        List<Integer> pinnedMatches = new ArrayList<>();
        List<Integer> normalMatches = new ArrayList<>();
        ConversationListItemData item = new ConversationListItemData();
        int spamCount = 0;

        int savedPos = source.getPosition();
        int count = source.getCount();
        for (int i = 0; i < count; i++) {
            if (!source.moveToPosition(i)) {
                continue;
            }
            item.bind(source);
            String convId = item.getConversationId();
            boolean isLocked = convId != null && lockedIds.contains(convId);
            if (isLocked != (filterMode == FILTER_VAULT)) {
                continue;
            }
            if (filterMode != FILTER_VAULT && filterMode != FILTER_VISIBLE) {
                if (spam.reason(item) != null) {
                    spamCount++;
                    continue;
                }
                if (filterMode == FILTER_UNREAD && item.getIsRead()) {
                    continue;
                }
            }
            if (convId != null && pinnedIds.contains(convId)) {
                pinnedMatches.add(i);
            } else {
                normalMatches.add(i);
            }
        }
        if (savedPos >= -1 && savedPos <= count) {
            source.moveToPosition(savedPos);
        }

        int[] indices = new int[pinnedMatches.size() + normalMatches.size()];
        int idx = 0;
        for (int p : pinnedMatches) {
            indices[idx++] = p;
        }
        for (int n : normalMatches) {
            indices[idx++] = n;
        }
        return new ZeroOneFilteredCursorWrapper(source, indices, spamCount);
    }

    @Override
    public int getCount() {
        return mIndices.length;
    }

    @Override
    public int getPosition() {
        return mPos;
    }

    @Override
    public boolean moveToPosition(int position) {
        if (position < -1 || position > mIndices.length) {
            return false;
        }
        mPos = position;
        if (position == -1 || position == mIndices.length) {
            return false;
        }
        return super.moveToPosition(mIndices[position]);
    }

    @Override
    public boolean move(int offset) {
        return moveToPosition(mPos + offset);
    }

    @Override
    public boolean moveToFirst() {
        return moveToPosition(0);
    }

    @Override
    public boolean moveToLast() {
        return moveToPosition(mIndices.length - 1);
    }

    @Override
    public boolean moveToNext() {
        return moveToPosition(mPos + 1);
    }

    @Override
    public boolean moveToPrevious() {
        return moveToPosition(mPos - 1);
    }

    @Override
    public boolean isFirst() {
        return mPos == 0 && mIndices.length > 0;
    }

    @Override
    public boolean isLast() {
        return mPos == mIndices.length - 1 && mIndices.length > 0;
    }

    @Override
    public boolean isBeforeFirst() {
        return mIndices.length == 0 || mPos == -1;
    }

    @Override
    public boolean isAfterLast() {
        return mIndices.length == 0 || mPos == mIndices.length;
    }
}
