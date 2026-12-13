package com.walkie.talkie;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * People this phone has met on a channel, with the emoji picture the owner gave each one.
 * It is a list on this phone only; nothing here is ever sent anywhere.
 */
final class Friends {
    static final int MAX = 60;

    static final class Friend {
        final String name;
        String emoji = "";
        String nick = ""; // what the owner calls them; only on this phone
        long seen;
        long saved; // when this was last written to storage

        Friend(String name) {
            this.name = name;
        }
    }

    private final Map<String, Friend> byName = new LinkedHashMap<>();

    static Friends decode(String blob) {
        Friends f = new Friends();
        if (blob == null) return f;
        for (String line : blob.split("\n")) {
            String[] part = line.split("\t", -1);
            if ((part.length != 3 && part.length != 4) || part[0].isEmpty()) continue; // 3 columns: saved by an older version
            Friend one = new Friend(part[0]);
            one.emoji = Fun.isAvatar(part[1]) ? part[1] : "";
            if (part.length == 4) one.nick = clean(part[3]);
            try {
                one.seen = Long.parseLong(part[2]);
            } catch (NumberFormatException e) {
                continue;
            }
            f.byName.put(one.name, one);
            if (f.byName.size() >= MAX) break;
        }
        return f;
    }

    String encode() {
        StringBuilder b = new StringBuilder();
        for (Friend one : byName.values()) {
            b.append(one.name.replaceAll("[\t\r\n]", " ")).append('\t').append(one.emoji).append('\t')
                    .append(one.seen).append('\t').append(one.nick).append('\n');
        }
        return b.toString();
    }

    /** True if this is someone new or their last-seen time moved, so the caller knows to save. */
    boolean seen(String name, long now) {
        if (name.isEmpty()) return false;
        Friend one = byName.get(name);
        boolean added = one == null;
        if (added) {
            one = new Friend(name);
            byName.put(name, one);
        }
        // The time is always current; the caller is only told to save about once a minute.
        one.seen = now;
        boolean moved = added || now - one.saved > 60_000;
        if (moved) one.saved = now;
        if (added) trim();
        return moved;
    }

    private void trim() {
        while (byName.size() > MAX) {
            Friend oldest = null;
            for (Friend one : byName.values()) {
                if (oldest == null || one.seen < oldest.seen) oldest = one;
            }
            byName.remove(oldest.name);
        }
    }

    void setEmoji(String name, String emoji) {
        Friend one = byName.get(name);
        if (one == null) {
            one = new Friend(name);
            one.seen = System.currentTimeMillis();
            byName.put(name, one);
            trim();
        }
        one.emoji = emoji;
    }

    private static String clean(String nick) {
        String s = Safety.cleanName(nick.replaceAll("[\t\r\n]", " "));
        return s.equals("?") ? "" : s;
    }

    /** Gives a person a nickname on this phone; an empty one takes it away. */
    void setNick(String name, String nick) {
        Friend one = byName.get(name);
        if (one == null) {
            one = new Friend(name);
            one.seen = System.currentTimeMillis();
            byName.put(name, one);
            trim();
        }
        one.nick = clean(nick.trim());
    }

    /** What to show for a person: the nickname if there is one, otherwise their own name. */
    String shown(String name) {
        Friend one = byName.get(name);
        return one == null || one.nick.isEmpty() ? name : one.nick;
    }

    String nick(String name) {
        Friend one = byName.get(name);
        return one == null ? "" : one.nick;
    }

    void forget(String name) {
        byName.remove(name);
    }

    String emoji(String name) {
        Friend one = byName.get(name);
        return one == null ? "" : one.emoji;
    }

    boolean knows(String name) {
        return byName.containsKey(name);
    }

    /** Friends who are not on the channel now, most recently seen first. */
    List<Friend> away(Set<String> online, String me, int max) {
        List<Friend> list = new ArrayList<>();
        for (Friend one : byName.values()) {
            if (!online.contains(one.name) && !one.name.equals(me)) list.add(one);
        }
        Collections.sort(list, (a, b) -> Long.compare(b.seen, a.seen));
        return list.size() > max ? new ArrayList<>(list.subList(0, max)) : list;
    }

    /** "Isaias was last on 2 h ago" for the most recently seen friend who is not on now, or empty if none. */
    String lastOnLine(Set<String> online, String me, long now) {
        List<Friend> list = away(online, me, 1);
        if (list.isEmpty() || list.get(0).seen <= 0) return "";
        Friend one = list.get(0);
        return shown(one.name) + " was last on " + ago(now - one.seen);
    }

    static String ago(long ms) {
        long minutes = Math.max(0, ms) / 60_000;
        if (minutes < 1) return "just now";
        if (minutes < 60) return minutes + " min ago";
        long hours = minutes / 60;
        if (hours < 24) return hours + " h ago";
        return hours / 24 + " d ago";
    }
}
