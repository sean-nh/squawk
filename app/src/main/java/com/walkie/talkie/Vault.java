package com.walkie.talkie;

import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Stores the passphrase and relay password encrypted with a key held by the Android Keystore,
 * so the settings file alone does not reveal them.
 */
final class Vault {
    private static final String ALIAS = "squawk-settings";
    private static final String PREFIX = "enc1:";

    static boolean isSecret(String key) {
        return key.equals("passphrase") || key.equals("password") || key.equals("saved")
                || key.equals("relay");
    }

    /** True for a setup with its own relay password; false when one family password does both jobs. */
    static boolean ownRelayPassword(SharedPreferences prefs) {
        // Settings saved before this choice existed always had their own.
        return prefs.getBoolean("ownRelayPassword", !get(prefs, "password").isEmpty());
    }

    static void put(SharedPreferences.Editor edit, String key, String value) {
        if (!isSecret(key) || value.isEmpty()) {
            edit.putString(key, value);
            return;
        }
        try {
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, key());
            byte[] sealed = c.doFinal(value.getBytes(StandardCharsets.UTF_8));
            byte[] iv = c.getIV();
            byte[] all = new byte[1 + iv.length + sealed.length];
            all[0] = (byte) iv.length;
            System.arraycopy(iv, 0, all, 1, iv.length);
            System.arraycopy(sealed, 0, all, 1 + iv.length, sealed.length);
            edit.putString(key, PREFIX + Base64.encodeToString(all, Base64.NO_WRAP));
        } catch (Exception e) {
            // A phone with a broken keystore forgets the secret rather than writing it in the clear.
            edit.remove(key);
        }
    }

    static String get(SharedPreferences prefs, String key) {
        String stored = prefs.getString(key, "");
        if (!isSecret(key) || !stored.startsWith(PREFIX)) return stored; // saved by an older version
        try {
            byte[] all = Base64.decode(stored.substring(PREFIX.length()), Base64.NO_WRAP);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, all, 1, all[0]));
            byte[] plain = c.doFinal(all, 1 + all[0], all.length - 1 - all[0]);
            return new String(plain, StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }

    private static synchronized SecretKey key() throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        SecretKey existing = (SecretKey) store.getKey(ALIAS, null);
        if (existing != null) return existing;
        KeyGenerator maker = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        maker.init(new KeyGenParameterSpec.Builder(ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build());
        return maker.generateKey();
    }
}
