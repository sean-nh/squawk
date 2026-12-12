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

    /** The page friends tap. The password sits after the #, which web servers never receive. */
    static final String JOIN_PAGE = "https://sean-nh.github.io/squawk/join/";

    /** A tap-to-join link for the family password. */
    static String joinLink(String familyKey) {
        return JOIN_PAGE + "#k=" + Base64.getUrlEncoder().withoutPadding()
                .encodeToString(familyKey.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * A join link for a changed password. It also carries the password the relay login still comes
     * from, so the friend's phone can reach the relay. Without a change it is the plain link.
     */
    static String joinLink(String familyKey, String relayKey) {
        if (relayKey == null || relayKey.equals(familyKey)) return joinLink(familyKey);
        String both = "v2\n" + familyKey + "\n" + relayKey;
        return JOIN_PAGE + "#k=" + Base64.getUrlEncoder().withoutPadding()
                .encodeToString(both.getBytes(StandardCharsets.UTF_8));
    }

    /** {family password, relay password or null} from the k value of a join link; null if unusable. */
    static String[] fromLink(String k) {
        if (k == null || k.length() > 400 || !k.matches("[A-Za-z0-9_-]+")) return null;
        try {
            String text = new String(Base64.getUrlDecoder().decode(k), StandardCharsets.UTF_8);
            if (!text.startsWith("v2\n")) {
                String key = keyFromLink(k);
                return key == null ? null : new String[]{key, null};
            }
            String[] parts = text.split("\n", -1);
            if (parts.length != 3) return null;
            String key = Safety.familyKey(parts[1]);
            String relay = Safety.familyKey(parts[2]);
            if (key.length() < Safety.MIN_PASSPHRASE || key.length() > 200
                    || relay.length() < Safety.MIN_PASSPHRASE || relay.length() > 200) {
                return null;
            }
            return new String[]{key, relay.equals(key) ? null : relay};
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** The family password inside the k value of a join link, or null if it is not usable. */
    static String keyFromLink(String k) {
        if (k == null || k.length() > 400 || !k.matches("[A-Za-z0-9_-]+")) return null;
        try {
            String key = new String(Base64.getUrlDecoder().decode(k), StandardCharsets.UTF_8);
            int length = Safety.familyKey(key).length();
            return length >= Safety.MIN_PASSPHRASE && length <= 200 ? Safety.familyKey(key) : null;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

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
