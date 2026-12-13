package com.walkie.talkie;

/** The "Check my sound" screen: a microphone meter, a test tone and plain words about what it found. Plain Java. */
final class SoundCheck {
    static final int RATE = 8000;
    static final int BARS = 10;
    /** Below this the microphone is giving nothing but silence. */
    static final float SILENT = 0.003f;
    /** Below this a voice would be hard to hear on the other end. */
    static final float QUIET = 0.02f;

    private SoundCheck() {
    }

    /** How loud a piece of microphone audio is, from 0 to 1. Same scale the app uses while talking. */
    static float level(short[] pcm, int length) {
        if (length <= 0) return 0;
        long sum = 0;
        for (int i = 0; i < length; i++) sum += Math.abs((int) pcm[i]);
        return Math.min(1f, sum / (float) length / 6000f);
    }

    /** How many of the ten bars to light for this loudness. */
    static int bars(float level) {
        return Math.max(0, Math.min(BARS, Math.round(level * 25)));
    }

    static String meter(int lit) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < BARS; i++) b.append(i < lit ? '█' : '░');
        return b.toString();
    }

    /** What the loudest moment so far says about the microphone. */
    static String verdict(float peak) {
        if (peak < SILENT) return "I cannot hear anything yet. Say something. If the bars stay empty, check that "
                + "Squawk may use the microphone and that nothing covers it.";
        if (peak < QUIET) return "The microphone works, but it is very quiet. Talk closer to it.";
        return "The microphone works.";
    }

    static String volumeLine(int volume, int max) {
        return volume <= 0 ? "Volume is off. Turn it up with the volume buttons."
                : "Volume: " + volume + " of " + Math.max(max, volume);
    }

    /** A steady beep for the speaker test. */
    static short[] tone(int milliseconds, int hertz) {
        int n = RATE * milliseconds / 1000;
        short[] pcm = new short[n];
        for (int i = 0; i < n; i++) {
            double fade = Math.min(1.0, Math.min(i, n - 1 - i) / 200.0); // no click at either end
            pcm[i] = (short) (12000 * fade * Math.sin(2 * Math.PI * hertz * i / RATE));
        }
        return pcm;
    }
}
