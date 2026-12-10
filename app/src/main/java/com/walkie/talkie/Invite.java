package com.walkie.talkie;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Packs the shared settings into one string, so friends can paste it instead of typing them.
 * This is packaging, not encryption: the invite is as secret as the settings inside it.
 */
final class Invite {
    /** Settings carried by an invite, in order. The user's own name is not one of them. */
    static final String[] KEYS = {"channel", "passphrase", "host", "user", "password"};

    private static final Pattern TOKEN = Pattern.compile("SQK1\\.([A-Za-z0-9_-]+)");

    static String encode(String[] values) {
        StringBuilder joined = new StringBuilder();
        for (String v : values) joined.append(v.replace("\n", "")).append('\n');
        return "SQK1." + Base64.getUrlEncoder().withoutPadding()
                .encodeToString(joined.toString().getBytes(StandardCharsets.UTF_8));
    }

    /** Finds an invite anywhere in the text. Returns null if there is no complete one. */
    static String[] decode(String text) {
        if (text == null || text.length() > 4000) return null;
        Matcher m = TOKEN.matcher(text);
        if (!m.find()) return null;
        try {
            String joined = new String(Base64.getUrlDecoder().decode(m.group(1)), StandardCharsets.UTF_8);
            if (!joined.endsWith("\n")) return null;
            String[] values = joined.substring(0, joined.length() - 1).split("\n", -1);
            if (values.length != KEYS.length) return null;
            for (String v : values) {
                if (v.isEmpty()) return null;
            }
            return values;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
