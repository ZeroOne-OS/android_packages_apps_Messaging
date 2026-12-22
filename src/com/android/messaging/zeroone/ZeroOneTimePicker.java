/*
 * SPDX-FileCopyrightText: 2026 ZeroOne OS
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.messaging.zeroone;

import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.Context;
import android.text.format.DateFormat;
import android.text.format.DateUtils;
import android.widget.Toast;

import androidx.annotation.NonNull;

import com.android.messaging.R;

import java.util.Calendar;
import java.util.function.LongConsumer;

/** Asks for a day and a time that is still to come. */
public final class ZeroOneTimePicker {

    private static final long SOONEST_MS = 5000L;

    private ZeroOneTimePicker() {}

    public static void pick(@NonNull Context context, long start, @NonNull LongConsumer picked) {
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(start);
        DatePickerDialog days = new DatePickerDialog(context, (view, year, month, day) -> {
            cal.set(year, month, day);
            new TimePickerDialog(context, (time, hour, minute) -> {
                cal.set(Calendar.HOUR_OF_DAY, hour);
                cal.set(Calendar.MINUTE, minute);
                cal.set(Calendar.SECOND, 0);
                if (cal.getTimeInMillis() <= System.currentTimeMillis() + SOONEST_MS) {
                    Toast.makeText(context, R.string.zo_msg_schedule_past_time, Toast.LENGTH_SHORT)
                            .show();
                    return;
                }
                picked.accept(cal.getTimeInMillis());
            }, cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE),
                    DateFormat.is24HourFormat(context)).show();
        }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH));
        days.getDatePicker().setMinDate(System.currentTimeMillis() - 1000L);
        days.show();
    }

    /** The day and the time, in as few words as the day needs. */
    @NonNull
    public static CharSequence label(@NonNull Context context, long time) {
        return DateUtils.getRelativeDateTimeString(context, time, DateUtils.DAY_IN_MILLIS,
                DateUtils.WEEK_IN_MILLIS, DateUtils.FORMAT_SHOW_TIME | DateUtils.FORMAT_ABBREV_ALL);
    }
}
