package com.walkie.talkie;

import java.util.ArrayList;
import java.util.List;

/** Channels kept on this phone to join in one tap. The text it makes is stored encrypted, as it holds passwords. */
final class Saved {
    static final int MAX = 10;
    static final int MAX_LABEL = 24;

    static final class Entry {
        final String label;
        final String channel;
        final String key;

        Entry(String label, String channel, String key) {
            this.label = label;
            this.channel = channel;
            this.key = key;
        }
    }

    private static String clean(String s, int max) {
        String t = s.replaceAll("[\t\r\n]", " ").trim();
        return t.length() > max ? t.substring(0, max) : t;
    }

    static List<Entry> decode(String blob) {
        List<Entry> list = new ArrayList<>();
        if (blob == null) return list;
        for (String line : blob.split("\n")) {
            String[] part = line.split("\t", -1);
            if (part.length != 3 || part[0].isEmpty() || part[2].length() < Safety.MIN_PASSPHRASE) continue;
            list.add(new Entry(part[0], part[1], part[2]));
            if (list.size() >= MAX) break;
        }
        return list;
    }

    static String encode(List<Entry> list) {
        StringBuilder b = new StringBuilder();
        for (Entry e : list) {
            b.append(e.label).append('\t').append(e.channel).append('\t').append(e.key).append('\n');
        }
        return b.toString();
    }

    /** Adds a channel, or renames it if the same password and channel are already saved. Null if full or invalid. */
    static List<Entry> with(List<Entry> list, String label, String channel, String key) {
        String l = clean(label, MAX_LABEL);
        String c = clean(channel, 40);
        if (l.isEmpty() || c.isEmpty() || key.length() < Safety.MIN_PASSPHRASE) return null;
        List<Entry> out = new ArrayList<>();
        boolean replaced = false;
        for (Entry e : list) {
            if (e.key.equals(key) && e.channel.equals(c)) {
                out.add(new Entry(l, c, key));
                replaced = true;
            } else {
                out.add(e);
            }
        }
        if (!replaced) {
            if (out.size() >= MAX) return null;
            out.add(new Entry(l, c, key));
        }
        return out;
    }

    static List<Entry> without(List<Entry> list, Entry gone) {
        // Matched by password and channel, because the list is read fresh from storage each time.
        List<Entry> out = new ArrayList<>();
        for (Entry e : list) {
            if (!(e.key.equals(gone.key) && e.channel.equals(gone.channel))) out.add(e);
        }
        return out;
    }
}
