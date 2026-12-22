/*
 * SPDX-FileCopyrightText: 2026 ZeroOne OS
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.messaging.zeroone;

import android.annotation.SuppressLint;
import android.content.Context;
import android.location.Location;
import android.location.LocationManager;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Locale;
import java.util.function.Consumer;

/** Finds where the phone is, to put it in a message. */
public final class ZeroOnePlace {

    private static final long FRESH_NS = 2L * 60 * 1_000_000_000L;
    private static final long PATIENCE_MS = 20_000L;

    private ZeroOnePlace() {}

    /** Hands a link to the place to {@code found}, or null when it stays unknown. */
    @SuppressLint("MissingPermission")
    public static void find(@NonNull Context context, @NonNull Consumer<String> found) {
        LocationManager manager = context.getSystemService(LocationManager.class);
        String provider = manager == null ? null : provider(manager);
        if (provider == null) {
            found.accept(null);
            return;
        }
        try {
            Location last = manager.getLastKnownLocation(provider);
            if (last != null && SystemClock.elapsedRealtimeNanos()
                    - last.getElapsedRealtimeNanos() < FRESH_NS) {
                found.accept(link(last));
                return;
            }
            CancellationSignal stop = new CancellationSignal();
            Handler handler = new Handler(Looper.getMainLooper());
            boolean[] done = new boolean[1];
            Consumer<Location> once = location -> {
                if (done[0]) return;
                done[0] = true;
                handler.removeCallbacksAndMessages(null);
                found.accept(location == null ? null : link(location));
            };
            manager.getCurrentLocation(provider, stop, context.getMainExecutor(), once);
            handler.postDelayed(() -> {
                stop.cancel();
                once.accept(null);
            }, PATIENCE_MS);
        } catch (SecurityException | IllegalArgumentException e) {
            found.accept(null);
        }
    }

    @Nullable
    private static String provider(@NonNull LocationManager manager) {
        for (String name : new String[] {LocationManager.FUSED_PROVIDER,
                LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER}) {
            if (manager.hasProvider(name) && manager.isProviderEnabled(name)) return name;
        }
        return null;
    }

    @NonNull
    private static String link(@NonNull Location place) {
        return String.format(Locale.ROOT, "https://maps.google.com/?q=%.5f,%.5f",
                place.getLatitude(), place.getLongitude());
    }
}
