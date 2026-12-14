package com.walkie.talkie;

import java.text.DateFormat;
import java.util.Calendar;
import java.util.Date;

/**
 * The "someone tried to talk while nobody was on" note. When you talk and nobody else is connected, a small
 * encrypted note is left on the relay; whoever connects next is told. Plain Java, so it can be tested on a PC.
 */
final class Missed {
    /** An older note than this is not worth waking anyone for. */
    static final long MAX_AGE_MS = 3 * 24 * 3600_000L;
    /** Phone clocks may differ a little. */
    static final long SKEW_MS = 10 * 60_000L;
    /** After joining, others need a few seconds to answer before "nobody is on" can be believed. */
    static final long SETTLE_MS = 6_000;
    /** Talking again within this time does not leave another note; the first is still there. */
    static final long REPEAT_MS = 60_000;

    private Missed() {
    }

    /** Whether to tell this person about a note: not their own, not already shown, not stale, not from the future. */
    static boolean worthShowing(long sentAt, long now, long lastShown, String from, String me) {
        if (from == null || from.isEmpty() || from.equalsIgnoreCase(me)) return false;
        if (sentAt <= lastShown) return false;
        if (sentAt > now + SKEW_MS) return false;
        return now - sentAt <= MAX_AGE_MS;
    }

    /** Whether it is believable that nobody else is on: connected for a few seconds with no one answering. */
    static boolean nobodyOn(int others, long joinedAt, long now) {
        return others == 0 && joinedAt > 0 && now - joinedAt >= SETTLE_MS;
    }

    /** The time of a missed call, as the eight bytes a reply carries so the right person can match it. */
    static byte[] pack(long sentAt) {
        return java.nio.ByteBuffer.allocate(8).putLong(sentAt).array();
    }

    /** The time a reply refers to, or 0 if the bytes are not a time. */
    static long unpack(byte[] bytes) {
        return bytes != null && bytes.length == 8 ? java.nio.ByteBuffer.wrap(bytes).getLong() : 0;
    }

    /** "Seen: Pipi saw you tried to talk": the reply to a missed call. Short, it must fit the radio screen. */
    static String seenLine(String who) {
        return "Seen: " + who + " saw you tried to talk";
    }

    /** "Missed: Pipi tried to talk at 2:31 AM", or the date instead of the time when it was not today. Kept short: it must fit the radio screen. */
    static String line(String who, long sentAt, long now) {
        return "Missed: " + who + " tried to talk " + stamp(sentAt, now);
    }

    /** "at 2:31 AM" for today, "on 12/3/26" for any other day. */
    static String stamp(long sentAt, long now) {
        Calendar a = Calendar.getInstance();
        a.setTimeInMillis(sentAt);
        Calendar b = Calendar.getInstance();
        b.setTimeInMillis(now);
        boolean today = a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR);
        Date when = new Date(sentAt);
        return today
                ? "at " + DateFormat.getTimeInstance(DateFormat.SHORT).format(when)
                : "on " + DateFormat.getDateInstance(DateFormat.SHORT).format(when);
    }
}
