/*
 * Copyright (C) 2026 ZeroOne OS
 * Copyright (C) 2024 The LineageOS Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.messaging.datamodel.action;

import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.Parcel;
import android.os.Parcelable;
import android.provider.Telephony.Sms;
import android.text.TextUtils;

import androidx.annotation.NonNull;

import com.android.messaging.Factory;
import com.android.messaging.datamodel.DataModel;
import com.android.messaging.datamodel.DatabaseHelper;
import com.android.messaging.datamodel.DatabaseHelper.MessageColumns;
import com.android.messaging.datamodel.DatabaseWrapper;
import com.android.messaging.datamodel.MessagingContentProvider;
import com.android.messaging.datamodel.data.MessageData;
import com.android.messaging.util.LogUtil;

/**
 * Marks the newest message of a chat as not read, so the chat stands out in the list again. It stays
 * "seen", so no notification comes back.
 */
public class MarkAsUnreadAction extends Action implements Parcelable {
    private static final String KEY_CONVERSATION_ID = "conversation_id";

    public static void markAsUnread(final String conversationId) {
        new MarkAsUnreadAction(conversationId).start();
    }

    private MarkAsUnreadAction(final String conversationId) {
        actionParameters.putString(KEY_CONVERSATION_ID, conversationId);
    }

    @Override
    protected Object executeAction() {
        final String conversationId = actionParameters.getString(KEY_CONVERSATION_ID);
        final DatabaseWrapper db = DataModel.get().getDatabase();
        String messageId = null;
        String uri = null;
        boolean incoming = false;
        try (Cursor c = db.rawQuery("SELECT " + MessageColumns._ID + ", "
                + MessageColumns.SMS_MESSAGE_URI + ", " + MessageColumns.STATUS
                + " FROM " + DatabaseHelper.MESSAGES_TABLE
                + " WHERE " + MessageColumns.CONVERSATION_ID + " = ? AND "
                + MessageColumns.STATUS + " <> " + MessageData.BUGLE_STATUS_OUTGOING_DRAFT
                + " ORDER BY " + MessageColumns.RECEIVED_TIMESTAMP + " DESC LIMIT 1",
                new String[] {conversationId})) {
            if (c != null && c.moveToFirst()) {
                messageId = c.getString(0);
                uri = c.getString(1);
                incoming = c.getInt(2) >= MessageData.BUGLE_STATUS_FIRST_INCOMING;
            }
        }
        if (messageId == null) return null;

        final ContentValues values = new ContentValues();
        values.put(MessageColumns.READ, 0);
        db.beginTransaction();
        try {
            db.update(DatabaseHelper.MESSAGES_TABLE, values, MessageColumns._ID + "=?",
                    new String[] {messageId});
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        if (incoming && !TextUtils.isEmpty(uri)) {
            final ContentValues telephony = new ContentValues();
            telephony.put(Sms.READ, 0);
            try {
                Factory.get().getApplicationContext().getContentResolver()
                        .update(Uri.parse(uri), telephony, null, null);
            } catch (final RuntimeException e) {
                LogUtil.w(LogUtil.BUGLE_DATAMODEL_TAG, "Could not mark the message unread", e);
            }
        }
        MessagingContentProvider.notifyMessagesChanged(conversationId);
        MessagingContentProvider.notifyConversationListChanged();
        return null;
    }

    private MarkAsUnreadAction(final Parcel in) {
        super(in);
    }

    public static final Parcelable.Creator<MarkAsUnreadAction> CREATOR = new Parcelable.Creator<>() {
        @Override
        public MarkAsUnreadAction createFromParcel(final Parcel in) {
            return new MarkAsUnreadAction(in);
        }

        @Override
        public MarkAsUnreadAction[] newArray(final int size) {
            return new MarkAsUnreadAction[size];
        }
    };

    @Override
    public void writeToParcel(@NonNull final Parcel parcel, final int flags) {
        writeActionToParcel(parcel, flags);
    }
}
