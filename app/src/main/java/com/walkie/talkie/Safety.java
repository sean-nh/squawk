package com.walkie.talkie;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Locale;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/** Small rules for text that comes from other people or protects the channel. Plain Java. */
final class Safety {
    static final int MIN_PASSPHRASE = 12;
    private static final int MAX_NAME = 20;
    /** No 0/o or 1/l/i, so a passphrase can be read out loud or typed from a screen. */
    private static final String ALPHABET = "abcdefghjkmnpqrstuvwxyz23456789";

    /** Strips characters that could disguise a call sign or break the layout. */
    static String cleanName(String name) {
        StringBuilder out = new StringBuilder();
        int kept = 0;
        for (int i = 0; i < name.length() && kept < MAX_NAME; ) {
            int c = name.codePointAt(i);
            i += Character.charCount(c);
            boolean hidden = Character.isISOControl(c)
                    || c == 0x200B || c == 0x200E || c == 0x200F || c == 0xFEFF || c == 0x2028 || c == 0x2029
                    || (c >= 0x202A && c <= 0x202E) || (c >= 0x2060 && c <= 0x2069) || c == 0x061C;
            if (hidden) continue;
            out.appendCodePoint(c);
            kept++;
        }
        String clean = out.toString().trim();
        return clean.isEmpty() ? "?" : clean;
    }

    /** Sixteen random characters in groups of four: about 79 bits, and still easy to type. */
    static String newPassphrase(SecureRandom random) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < 16; i++) {
            if (i > 0 && i % 4 == 0) out.append('-');
            out.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        }
        return out.toString();
    }

    /** The family password as the app uses it: capitals, spaces and dashes are forgiven. */
    static String familyKey(String typed) {
        return typed.toLowerCase(Locale.ROOT).replaceAll("[\\s\\p{Pd}]", "");
    }

    /** Stored next to a changed password: which password the relay login is still worked out from. */
    static String relayPair(String familyKey, String relayKey) {
        return familyKey + "\n" + relayKey;
    }

    /**
     * The password the relay login is worked out from. Normally the family password itself. After
     * "new password for everyone" the relay login stays what it was, so the pair says which
     * password it came from, and the pair only counts while the family password is still the same.
     */
    static String relayBase(String pair, String familyKey) {
        if (pair != null) {
            int cut = pair.indexOf('\n');
            if (cut > 0 && cut < pair.length() - 1 && pair.substring(0, cut).equals(familyKey)) {
                return pair.substring(cut + 1);
            }
        }
        return familyKey;
    }

    /**
     * The relay login password, worked out from the family password. The relay is only ever given
     * this, which cannot be turned back into the password that encrypts the voices.
     */
    static String relayPassword(String typed) throws GeneralSecurityException {
        PBEKeySpec spec = new PBEKeySpec(familyKey(typed).toCharArray(),
                "squawk-relay-v1".getBytes(StandardCharsets.UTF_8), 600_000, 192);
        byte[] raw = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        StringBuilder out = new StringBuilder();
        for (byte b : raw) out.append(ALPHABET.charAt((b & 0xff) % ALPHABET.length()));
        return out.toString();
    }
}
