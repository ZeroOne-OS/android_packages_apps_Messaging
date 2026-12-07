/*
 * SPDX-FileCopyrightText: 2026 Fakhri Adi Saputra
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.messaging.zeroone;

import android.content.Context;
import android.database.Cursor;
import android.database.CursorWrapper;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.android.messaging.datamodel.data.ConversationListItemData;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Zero-copy CursorWrapper that filters conversations by search query and smart category
 * (All, Unread, OTP, Personal, Spam) and keeps pinned conversations at the top.
 */
public final class ZeroOneFilteredCursorWrapper extends CursorWrapper {

    public static final int FILTER_ALL = 0;
    public static final int FILTER_UNREAD = 1;
    public static final int FILTER_OTP = 2;
    public static final int FILTER_PERSONAL = 3;
    public static final int FILTER_SPAM = 4;
    public static final int FILTER_VAULT = 5;

    private final int[] mIndices;
    private int mPos = -1;

    private ZeroOneFilteredCursorWrapper(@NonNull Cursor wrapped, @NonNull int[] indices) {
        super(wrapped);
        mIndices = indices;
    }

    @Nullable
    public static Cursor wrap(
            @NonNull Context context,
            @Nullable Cursor source,
            int filterMode,
            @Nullable String rawQuery) {
        if (source == null || source.isClosed()) {
            return source;
        }
        String query = rawQuery == null ? "" : rawQuery.trim().toLowerCase(Locale.getDefault());
        Set<String> pinnedIds = ZeroOneMessagingPrefs.getPinnedConversationIds(context);
        Set<String> lockedIds = ZeroOneMessagingPrefs.getLockedConversationIds(context);

        if (filterMode == FILTER_ALL
                && TextUtils.isEmpty(query)
                && pinnedIds.isEmpty()
                && lockedIds.isEmpty()) {
            return source;
        }

        List<Integer> pinnedMatches = new ArrayList<>();
        List<Integer> normalMatches = new ArrayList<>();
        ConversationListItemData item = new ConversationListItemData();

        int savedPos = source.getPosition();
        int count = source.getCount();
        for (int i = 0; i < count; i++) {
            if (!source.moveToPosition(i)) {
                continue;
            }
            item.bind(source);
            String convId = item.getConversationId();
            boolean isLocked = convId != null && lockedIds.contains(convId);
            if (filterMode == FILTER_VAULT) {
                if (!isLocked) {
                    continue;
                }
            } else if (isLocked) {
                // Hide Private Vault conversations from normal inbox views
                continue;
            }
            String name = item.getName() != null ? item.getName() : "";
            String snippet = item.getSnippetText() != null ? item.getSnippetText() : "";
            String number = item.getOtherParticipantNormalizedDestination() != null
                    ? item.getOtherParticipantNormalizedDestination() : "";

            if (!TextUtils.isEmpty(query)) {
                boolean queryMatch =
                        name.toLowerCase(Locale.getDefault()).contains(query)
                                || snippet.toLowerCase(Locale.getDefault()).contains(query)
                                || number.toLowerCase(Locale.getDefault()).contains(query);
                if (!queryMatch) {
                    continue;
                }
            }

            if (filterMode == FILTER_UNREAD && item.getIsRead()) {
                continue;
            } else if (filterMode == FILTER_OTP) {
                if (ZeroOneOtpDetector.extractOtp(snippet) == null) {
                    continue;
                }
            } else if (filterMode == FILTER_SPAM) {
                if (!ZeroOneOtpDetector.isSuspectedSpam(context, name, snippet)) {
                    continue;
                }
            } else if (filterMode == FILTER_PERSONAL) {
                boolean isOtp = ZeroOneOtpDetector.extractOtp(snippet) != null;
                boolean isSpam = ZeroOneOtpDetector.isSuspectedSpam(context, name, snippet);
                if (isOtp || isSpam) {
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
        return new ZeroOneFilteredCursorWrapper(source, indices);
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
