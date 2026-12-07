/*
 * SPDX-FileCopyrightText: 2026 Fakhri Adi Saputra
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.messaging.zeroone;

import android.app.KeyguardManager;
import android.content.Context;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.os.CancellationSignal;
import android.widget.Toast;

import androidx.annotation.NonNull;

import com.android.messaging.R;

/**
 * Biometric / Device Credential gate for ZeroOne Private SMS Vault using standard Android
 * framework BiometricPrompt (supports fingerprint, face, and screen PIN/pattern).
 */
public final class ZeroOneVaultHelper {

    public interface Callback {
        void onUnlocked();
    }

    private ZeroOneVaultHelper() {}

    public static void authenticate(@NonNull Context context, @NonNull Callback callback) {
        KeyguardManager km = (KeyguardManager) context.getSystemService(Context.KEYGUARD_SERVICE);
        if (km == null || !km.isDeviceSecure()) {
            // No device lock set — unlock directly rather than stranding hidden conversations.
            callback.onUnlocked();
            return;
        }
        try {
            BiometricPrompt prompt = new BiometricPrompt.Builder(context)
                    .setTitle(context.getString(R.string.zo_msg_vault_prompt_title))
                    .setSubtitle(context.getString(R.string.zo_msg_vault_prompt_subtitle))
                    .setAllowedAuthenticators(
                            BiometricManager.Authenticators.BIOMETRIC_WEAK
                                    | BiometricManager.Authenticators.DEVICE_CREDENTIAL)
                    .build();
            prompt.authenticate(
                    new CancellationSignal(),
                    context.getMainExecutor(),
                    new BiometricPrompt.AuthenticationCallback() {
                        @Override
                        public void onAuthenticationSucceeded(
                                BiometricPrompt.AuthenticationResult result) {
                            callback.onUnlocked();
                        }

                        @Override
                        public void onAuthenticationError(int errorCode, CharSequence errString) {
                            if (errorCode != BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED
                                    && errorCode != BiometricPrompt.BIOMETRIC_ERROR_CANCELED
                                    && errString != null) {
                                Toast.makeText(context, errString, Toast.LENGTH_SHORT).show();
                            }
                        }
                    });
        } catch (Exception e) {
            Toast.makeText(context, R.string.zo_msg_vault_auth_unavailable, Toast.LENGTH_SHORT)
                    .show();
        }
    }
}
