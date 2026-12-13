package com.walkie.talkie;

import java.util.Random;

/**
 * Voice effects applied to your own microphone before sending, and the little radio clicks.
 * Every effect keeps the length of the audio the same, so timing on the other phone is unchanged.
 * Plain Java so it can be checked on a PC.
 */
final class Voice {
    static final int RATE = 8000;
    static final String[] NAMES = {"Normal", "Robot", "Chipmunk", "Deep voice", "Cave echo", "Old radio"};

    private static final int WINDOW = 640; // 80 ms for the pitch shifter
    private static final int ECHO = 2000;  // 250 ms

    private final int mode;
    private final float[] ring = new float[WINDOW];
    private int write;
    private double phase;
    private final double ratio;
    private final float[] echo = new float[ECHO];
    private int echoAt;
    private long count;
    private double low;
    private final Random noise = new Random(11);

    Voice(int mode) {
        this.mode = mode < 0 || mode >= NAMES.length ? 0 : mode;
        this.ratio = this.mode == 2 ? 1.5 : this.mode == 3 ? 0.72 : 1.0;
    }

    boolean isNormal() {
        return mode == 0;
    }

    /** Changes the first n samples in place. */
    void apply(short[] pcm, int n) {
        if (mode == 0) return;
        for (int i = 0; i < n; i++) pcm[i] = clip(one(pcm[i]));
    }

    private double one(short in) {
        switch (mode) {
            case 1: { // robot: the voice multiplied by a low hum
                double hum = Math.sin(2 * Math.PI * 70 * (count++) / RATE);
                return in * (0.35 + 0.65 * hum) * 1.5;
            }
            case 2:
            case 3:
                return shift(in);
            case 4: { // cave: the voice plus its own repeats
                double out = in + 0.5 * echo[echoAt];
                echo[echoAt] = (float) clip(out);
                echoAt = (echoAt + 1) % ECHO;
                return out;
            }
            default: { // old radio: narrow, crunchy and a little hissy
                low += 0.35 * (in * 3.0 - low);
                double crunch = Math.max(-11000, Math.min(11000, low));
                return crunch + (noise.nextDouble() - 0.5) * 900;
            }
        }
    }

    /** Pitch shift with two crossfading read points that glide through a short delay line. */
    private double shift(short in) {
        ring[write] = in;
        phase += (1 - ratio) / WINDOW;
        phase -= Math.floor(phase);
        double out = 0;
        for (int k = 0; k < 2; k++) {
            double p = phase + 0.5 * k;
            p -= Math.floor(p);
            double at = write - p * WINDOW;
            while (at < 0) at += WINDOW;
            int a = (int) at;
            double frac = at - a;
            double sample = ring[a % WINDOW] * (1 - frac) + ring[(a + 1) % WINDOW] * frac;
            double s = Math.sin(Math.PI * p);
            out += sample * s * s;
        }
        write = (write + 1) % WINDOW;
        return out;
    }

    private static short clip(double v) {
        return (short) Math.max(-32768, Math.min(32767, Math.round(v)));
    }

    /** The click when a voice starts (false) or the "over" when it ends (true). */
    static short[] click(boolean end) {
        Random r = new Random(end ? 5 : 3);
        int hissLength = (int) ((end ? 0.11 : 0.06) * RATE);
        int beepLength = end ? (int) (0.07 * RATE) : 0;
        short[] out = new short[hissLength + beepLength];
        double last = 0;
        for (int i = 0; i < hissLength; i++) {
            double white = r.nextDouble() * 2 - 1;
            double v = (white - last) * 5200 * Math.exp(-5.0 * i / hissLength);
            last = white;
            out[i] = clip(v);
        }
        for (int i = 0; i < beepLength; i++) {
            double edge = Math.min(1, Math.min(i / 40.0, (beepLength - i) / 80.0));
            out[hissLength + i] = clip(Math.sin(2 * Math.PI * 1300 * i / RATE) * 7000 * edge);
        }
        return out;
    }
}
