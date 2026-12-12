package com.walkie.talkie;

import java.nio.charset.StandardCharsets;

/** The emoji people can send as quick reactions, and the ones they can pick as their picture. */
final class Fun {
    private Fun() {
    }

    private static String s(int... codePoints) {
        StringBuilder b = new StringBuilder();
        for (int c : codePoints) b.appendCodePoint(c);
        return b.toString();
    }

    /** Only these travel as reactions, so a reaction can never carry anything else. */
    static final String[] REACTIONS = {
            s(0x1F602), s(0x1F44D), s(0x2764, 0xFE0F), s(0x1F389), s(0x1F44B), s(0x1F525), s(0x1F4A9)};

    static final String[] AVATARS = {
            s(0x1F436), s(0x1F431), s(0x1F98A), s(0x1F43C), s(0x1F438), s(0x1F984),
            s(0x1F42F), s(0x1F435), s(0x1F981), s(0x1F419), s(0x1F680), s(0x26A1, 0xFE0F),
            s(0x1F32E), s(0x1F355), s(0x1F3B8), s(0x1F451), s(0x1F916), s(0x1F47D),
            s(0x1F427), s(0x1F989), s(0x1F433), s(0x1F354), s(0x26BD), s(0x1F60E)};

    static byte[] reactionBytes(int index) {
        return REACTIONS[index].getBytes(StandardCharsets.UTF_8);
    }

    /** The reaction inside a packet, or null if it is not exactly one of ours. */
    static String reaction(byte[] data) {
        if (data == null || data.length == 0 || data.length > 16) return null;
        String text = new String(data, StandardCharsets.UTF_8);
        for (String r : REACTIONS) {
            if (r.equals(text)) return r;
        }
        return null;
    }

    static boolean isAvatar(String text) {
        for (String a : AVATARS) {
            if (a.equals(text)) return true;
        }
        return false;
    }
}
