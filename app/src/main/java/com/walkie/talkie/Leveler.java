package com.walkie.talkie;

/**
 * Turns up quiet voices as they play. Loud ones are left alone, faint background hiss is not
 * boosted, and nothing is ever pushed into distortion. Plain Java.
 */
final class Leveler {
    private static final int TARGET = 22000;
    private static final int HISS = 500; // quieter than this is a pause, not speech
    private static final float MOST = 4f;

    private float gain = 1f;

    /** Forget the last speaker's level. */
    void reset() {
        gain = 1f;
    }

    void apply(short[] pcm) {
        int peak = 0;
        for (short s : pcm) peak = Math.max(peak, Math.abs((int) s));
        if (peak >= HISS) {
            float wanted = Math.max(1f, Math.min(MOST, TARGET / (float) peak));
            // Come down at once for a shout; come up gently so the volume does not pump.
            gain = wanted < gain ? wanted : gain + (wanted - gain) * 0.5f;
        }
        for (int i = 0; i < pcm.length; i++) {
            float v = pcm[i] * gain;
            pcm[i] = (short) Math.max(-32767, Math.min(32767, Math.round(v)));
        }
    }
}
