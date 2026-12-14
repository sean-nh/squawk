package com.walkie.talkie;

/** The short "what's new" shown once after an update. Plain Java. */
final class WhatsNew {
    private WhatsNew() {
    }

    /** Notes for a version, one line per change, or empty if that version has none worth showing. */
    static String notes(String version) {
        if (version.equals("7.2")) {
            return "• Talk when nobody is on, and what you said is kept for them as a voice message, up to 20 seconds.\n"
                    + "• It plays when they open Squawk, and is removed as soon as it has played.\n"
                    + "• You can turn it off in Options.\n"
                    + "• Both phones need to be up to date.";
        }
        if (version.equals("7.1")) {
            return "• When nobody is on, the screen says when your friends were last on.\n"
                    + "• Options > Check my sound shows a microphone meter and plays a test tone, so you can see what is wrong.\n"
                    + "• Updating is now a short guide, step by step.\n"
                    + "• Missed calls and the Seen reply work when both phones are up to date.";
        }
        return "";
    }

    /**
     * Shown when someone who has used Squawk before opens a version they have not seen notes for.
     * A brand new install is not shown it: it has just been through the tour.
     */
    static boolean shouldShow(String seen, String current, boolean usedBefore) {
        return usedBefore && !current.equals(seen) && !notes(current).isEmpty();
    }
}
