package com.walkie.talkie;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Works out whether a newer Squawk has been published. Plain Java. */
final class Update {
    private static final Pattern TAG = Pattern.compile("\"tag_name\"\\s*:\\s*\"v?([0-9]+(?:\\.[0-9]+){0,3})\"");

    private Update() {
    }

    /** The version in GitHub's "latest release" answer, or an empty text if there is none. */
    static String latest(String json) {
        if (json == null) return "";
        Matcher m = TAG.matcher(json);
        return m.find() ? m.group(1) : "";
    }

    /** True when {@code latest} is a higher version than {@code mine}. Anything odd counts as not newer. */
    static boolean isNewer(String latest, String mine) {
        if (latest == null || mine == null || latest.isEmpty() || mine.isEmpty()) return false;
        String[] a = latest.split("\\.");
        String[] b = mine.split("\\.");
        try {
            for (int i = 0; i < Math.max(a.length, b.length); i++) {
                int x = i < a.length ? Integer.parseInt(a[i]) : 0;
                int y = i < b.length ? Integer.parseInt(b[i]) : 0;
                if (x != y) return x > y;
            }
        } catch (NumberFormatException e) {
            return false;
        }
        return false;
    }
}
