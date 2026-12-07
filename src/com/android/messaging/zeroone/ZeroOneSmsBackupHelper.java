/*
 * SPDX-FileCopyrightText: 2026 Fakhri Adi Saputra
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.messaging.zeroone;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.Telephony.Sms;

import androidx.annotation.NonNull;

import com.android.messaging.datamodel.SyncManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;

/**
 * Local SAF-based SMS JSON Backup & Restore (zero external storage permissions required).
 */
public final class ZeroOneSmsBackupHelper {

    private ZeroOneSmsBackupHelper() {}

    /**
     * Exports all SMS messages to the SAF output URI in UTF-8 JSON format.
     * Returns the number of exported messages, or -1 on error.
     */
    public static int exportToUri(@NonNull Context context, @NonNull Uri destUri) {
        String[] projection = new String[] {
                Sms.ADDRESS,
                Sms.BODY,
                Sms.DATE,
                Sms.DATE_SENT,
                Sms.TYPE,
                Sms.READ,
                Sms.SEEN,
                Sms.SUBJECT
        };
        JSONArray arr = new JSONArray();
        try (Cursor c = context.getContentResolver().query(
                Sms.CONTENT_URI, projection, null, null, Sms.DATE + " ASC")) {
            if (c != null) {
                while (c.moveToNext()) {
                    JSONObject obj = new JSONObject();
                    obj.put("address", c.isNull(0) ? "" : c.getString(0));
                    obj.put("body", c.isNull(1) ? "" : c.getString(1));
                    obj.put("date", c.getLong(2));
                    obj.put("date_sent", c.getLong(3));
                    obj.put("type", c.getInt(4));
                    obj.put("read", c.getInt(5));
                    obj.put("seen", c.getInt(6));
                    if (!c.isNull(7)) {
                        obj.put("subject", c.getString(7));
                    }
                    arr.put(obj);
                }
            }
            JSONObject root = new JSONObject();
            root.put("format", "zeroone_sms_backup_v1");
            root.put("exported_at", System.currentTimeMillis());
            root.put("count", arr.length());
            root.put("messages", arr);

            try (OutputStream os = context.getContentResolver().openOutputStream(destUri)) {
                if (os == null) {
                    return -1;
                }
                os.write(root.toString(2).getBytes(StandardCharsets.UTF_8));
                os.flush();
            }
            return arr.length();
        } catch (Exception e) {
            return -1;
        }
    }

    /**
     * Imports non-duplicate SMS messages from a ZeroOne JSON backup URI into Telephony SMS DB.
     * Returns the number of newly restored messages, or -1 on error.
     */
    public static int importFromUri(@NonNull Context context, @NonNull Uri srcUri) {
        try {
            StringBuilder sb = new StringBuilder();
            try (InputStream is = context.getContentResolver().openInputStream(srcUri)) {
                if (is == null) {
                    return -1;
                }
                BufferedReader reader = new BufferedReader(
                        new InputStreamReader(is, StandardCharsets.UTF_8));
                String line;
                while ((line = reader.readLine()) != null) {
                    sb.append(line).append('\n');
                }
            }

            JSONObject root = new JSONObject(sb.toString());
            JSONArray messages = root.optJSONArray("messages");
            if (messages == null) {
                return -1;
            }

            // Build dedup signature set from existing Telephony SMS rows
            Set<String> existing = new HashSet<>();
            try (Cursor c = context.getContentResolver().query(
                    Sms.CONTENT_URI,
                    new String[] {Sms.ADDRESS, Sms.DATE, Sms.TYPE},
                    null, null, null)) {
                if (c != null) {
                    while (c.moveToNext()) {
                        String addr = c.isNull(0) ? "" : c.getString(0);
                        existing.add(addr + "|" + c.getLong(1) + "|" + c.getInt(2));
                    }
                }
            }

            int restored = 0;
            for (int i = 0; i < messages.length(); i++) {
                JSONObject o = messages.optJSONObject(i);
                if (o == null) {
                    continue;
                }
                String address = o.optString("address", "");
                long date = o.optLong("date", 0L);
                int type = o.optInt("type", Sms.MESSAGE_TYPE_INBOX);
                String sig = address + "|" + date + "|" + type;
                if (existing.contains(sig)) {
                    continue;
                }
                ContentValues cv = new ContentValues();
                cv.put(Sms.ADDRESS, address);
                cv.put(Sms.BODY, o.optString("body", ""));
                cv.put(Sms.DATE, date);
                cv.put(Sms.DATE_SENT, o.optLong("date_sent", date));
                cv.put(Sms.TYPE, type);
                cv.put(Sms.READ, o.optInt("read", 1));
                cv.put(Sms.SEEN, o.optInt("seen", 1));
                if (o.has("subject")) {
                    cv.put(Sms.SUBJECT, o.optString("subject", ""));
                }
                Uri inserted = context.getContentResolver().insert(Sms.CONTENT_URI, cv);
                if (inserted != null) {
                    existing.add(sig);
                    restored++;
                }
            }
            if (restored > 0) {
                SyncManager.immediateSync();
            }
            return restored;
        } catch (Exception e) {
            return -1;
        }
    }
}
