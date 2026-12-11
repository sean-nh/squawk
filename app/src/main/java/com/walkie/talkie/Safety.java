package com.walkie.talkie;

import java.security.SecureRandom;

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

    /** Twenty random characters in groups of four: about 99 bits, far beyond guessing. */
    static String newPassphrase(SecureRandom random) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < 20; i++) {
            if (i > 0 && i % 4 == 0) out.append('-');
            out.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        }
        return out.toString();
    }
}
