package com.walkie.talkie;

/**
 * For tap-to-talk: decides when someone has stopped talking and forgotten to tap again, so the
 * microphone is not left sending a quiet room to everyone. Plain Java.
 *
 * Feed it the loudness (0 to 1) of each 200 ms piece. It says stop after about six seconds of
 * quiet once someone has spoken, or about twelve seconds if nobody ever did.
 */
final class AutoStop {
    static final float SPEECH = 0.02f;
    static final int QUIET_AFTER_SPEECH = 30; // pieces of 200 ms
    static final int QUIET_AT_START = 60;

    private boolean spoke;
    private int quiet;

    /** Returns true when sending should stop. */
    boolean shouldStop(float level) {
        if (level >= SPEECH) {
            spoke = true;
            quiet = 0;
            return false;
        }
        quiet++;
        return quiet >= (spoke ? QUIET_AFTER_SPEECH : QUIET_AT_START);
    }
}
