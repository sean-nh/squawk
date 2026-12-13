package com.walkie.talkie;

/** Quiet hours: no sounds or buzzing from others at night. Voices are kept for Replay. Plain Java. */
final class Quiet {
    /** Start and end hour (24 hour clock) for each choice. The first is off. */
    private static final int[][] HOURS = {{0, 0}, {22, 7}, {21, 8}, {23, 6}};
    static final int CHOICES = HOURS.length;

    private Quiet() {
    }

    static boolean isQuiet(int choice, int hourNow) {
        if (choice <= 0 || choice >= HOURS.length || hourNow < 0 || hourNow > 23) return false;
        int from = HOURS[choice][0], to = HOURS[choice][1];
        return from > to ? hourNow >= from || hourNow < to : hourNow >= from && hourNow < to;
    }

    static String label(int choice) {
        switch (choice) {
            case 1: return "10 pm to 7 am";
            case 2: return "9 pm to 8 am";
            case 3: return "11 pm to 6 am";
            default: return "Off";
        }
    }
}
