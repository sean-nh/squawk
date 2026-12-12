package com.walkie.talkie;

/** Counts the days in a row someone else was on the channel while this phone was too. Local only. */
final class Streak {
    private Streak() {
    }

    private static final long DAY_MS = 86_400_000L;

    /** The day number for a time, in the phone's own time zone (offsetMs is the zone's offset). */
    static long day(long nowMs, long offsetMs) {
        return Math.floorDiv(nowMs + offsetMs, DAY_MS);
    }

    /** {day, count} after seeing someone today, given the last day counted and the count then. */
    static long[] next(long lastDay, long count, long today) {
        if (lastDay == today) return new long[]{lastDay, Math.max(1, count)};
        if (lastDay == today - 1) return new long[]{today, count + 1};
        return new long[]{today, 1};
    }
}
