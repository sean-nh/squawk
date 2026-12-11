package com.walkie.talkie;

import java.util.Random;

/**
 * The funny sounds, worked out from scratch so there are no recordings to license or ship.
 * Plain Java at 8 kHz, so they can be checked on a PC and travel like any other voice.
 */
final class Sounds {
    static final int RATE = 8000;
    static final String[] NAMES = {
            "Air horn", "Sad trombone", "Ba-dum-tss", "Boing", "Laser", "Crickets", "Siren", "Ta-da!",
            "Fart", "Long wet fart", "Burp", "Bleeped rant",
    };
    /** Sounds from this index on are the rude ones, which can be switched off. */
    static final int FIRST_RUDE = 8;

    static short[] make(int which) {
        Random r = new Random(which * 31 + 7); // the same sound every time
        switch (which) {
            case 0: return finish(horn());
            case 1: return finish(trombone());
            case 2: return finish(drums(r));
            case 3: return finish(boing());
            case 4: return finish(laser());
            case 5: return finish(crickets());
            case 6: return finish(siren());
            case 7: return finish(fanfare());
            case 8: return finish(fart(r, 1.1, 95, 62, false));
            case 9: return finish(fart(r, 2.8, 120, 48, true));
            case 10: return finish(burp(r));
            default: return finish(rant(r));
        }
    }

    // ---- building blocks ----

    private static double[] silence(double seconds) {
        return new double[(int) (seconds * RATE)];
    }

    /** A sawtooth from -1 to 1 for a phase counted in turns. */
    private static double saw(double phase) {
        return 2 * (phase - Math.floor(phase)) - 1;
    }

    /** Adds a note that slides from one pitch to another, with soft edges. */
    private static void tone(double[] out, double at, double length, double from, double to,
                             double loud, boolean buzzy, double wobble) {
        int start = (int) (at * RATE);
        int n = (int) (length * RATE);
        double phase = 0;
        for (int i = 0; i < n && start + i < out.length; i++) {
            double t = i / (double) n;
            double f = (from + (to - from) * t) * (1 + wobble * Math.sin(2 * Math.PI * 6 * i / RATE));
            phase += f / RATE;
            double edge = Math.min(1, Math.min(i / 80.0, (n - i) / 240.0));
            double wave = buzzy ? saw(phase) : Math.sin(2 * Math.PI * phase);
            out[start + i] += wave * edge * loud;
        }
    }

    /** Hiss that dies away, for cymbals and snares. */
    private static void hiss(double[] out, Random r, double at, double length, double loud) {
        int start = (int) (at * RATE);
        int n = (int) (length * RATE);
        double last = 0;
        for (int i = 0; i < n && start + i < out.length; i++) {
            double white = r.nextDouble() * 2 - 1;
            out[start + i] += (white - last) * loud * Math.exp(-4.0 * i / n);
            last = white;
        }
    }

    /** Rings at one pitch, which turns a buzz into something like a mouth or a throat. */
    private static double[] resonate(double[] in, double from, double to, double sharp) {
        double[] out = new double[in.length];
        double y1 = 0, y2 = 0;
        for (int i = 0; i < in.length; i++) {
            double f = from + (to - from) * i / in.length;
            double a = 2 * sharp * Math.cos(2 * Math.PI * f / RATE);
            double y = in[i] * (1 - sharp) + a * y1 - sharp * sharp * y2;
            y2 = y1;
            y1 = y;
            out[i] = y;
        }
        return out;
    }

    private static short[] finish(double[] in) {
        double peak = 1e-9;
        for (double v : in) peak = Math.max(peak, Math.abs(v));
        short[] out = new short[in.length];
        for (int i = 0; i < in.length; i++) {
            double fade = Math.min(1, Math.min(i / 40.0, (in.length - 1 - i) / 120.0));
            out[i] = (short) (in[i] / peak * 24000 * fade);
        }
        return out;
    }

    // ---- the sounds ----

    private static double[] horn() {
        double[] out = silence(1.7);
        double[][] blasts = {{0, 0.18}, {0.26, 0.18}, {0.52, 1.1}};
        for (double[] b : blasts) {
            for (double f : new double[]{466, 470, 587, 932}) tone(out, b[0], b[1], f * 0.96, f, 0.3, true, 0);
        }
        return out;
    }

    private static double[] trombone() {
        double[] out = silence(2.4);
        tone(out, 0.0, 0.38, 240, 233, 1, true, 0.005);
        tone(out, 0.45, 0.38, 226, 220, 1, true, 0.005);
        tone(out, 0.9, 0.38, 213, 207, 1, true, 0.005);
        tone(out, 1.35, 1.0, 198, 170, 1, true, 0.03);
        return resonate(out, 650, 450, 0.8);
    }

    private static double[] drums(Random r) {
        double[] out = silence(1.5);
        tone(out, 0.05, 0.2, 210, 110, 1, false, 0);
        tone(out, 0.3, 0.25, 160, 80, 1, false, 0);
        tone(out, 0.62, 0.12, 120, 60, 0.9, false, 0);
        hiss(out, r, 0.62, 0.85, 0.7);
        return out;
    }

    private static double[] boing() {
        double[] out = silence(1.1);
        double phase = 0;
        for (int i = 0; i < out.length; i++) {
            double t = i / (double) RATE;
            double f = 220 + 160 * t + 120 * Math.sin(2 * Math.PI * 14 * t) * Math.exp(-2.5 * t);
            phase += f / RATE;
            out[i] = Math.sin(2 * Math.PI * phase) * Math.exp(-2.2 * t);
        }
        return out;
    }

    private static double[] laser() {
        double[] out = silence(1.0);
        for (int i = 0; i < 4; i++) tone(out, i * 0.23, 0.18, 2600, 300, 0.8, false, 0);
        return out;
    }

    private static double[] crickets() {
        double[] out = silence(2.6);
        for (double at = 0.1; at < 2.4; at += 0.7) {
            for (int i = 0; i < 5; i++) tone(out, at + i * 0.055, 0.03, 3300, 3300, 0.5, false, 0);
        }
        return out;
    }

    private static double[] siren() {
        double[] out = silence(2.4);
        for (int i = 0; i < 3; i++) {
            tone(out, i * 0.8, 0.4, 600, 1200, 0.8, false, 0);
            tone(out, i * 0.8 + 0.4, 0.4, 1200, 600, 0.8, false, 0);
        }
        return out;
    }

    private static double[] fanfare() {
        double[] out = silence(1.5);
        tone(out, 0.0, 0.14, 523, 523, 0.6, true, 0);
        tone(out, 0.16, 0.14, 659, 659, 0.6, true, 0);
        tone(out, 0.32, 0.14, 784, 784, 0.6, true, 0);
        for (double f : new double[]{523, 659, 784, 1047}) tone(out, 0.5, 0.95, f, f, 0.3, true, 0.006);
        return out;
    }

    /** Short slaps of air whose pitch drifts about; the wet kind also splutters. */
    private static double[] fart(Random r, double seconds, double from, double to, boolean wet) {
        double[] out = silence(seconds);
        double phase = 0, drift = 0, gate = 1;
        for (int i = 0; i < out.length; i++) {
            double t = i / (double) out.length;
            if (i % 160 == 0) {
                drift = (r.nextDouble() - 0.5) * (wet ? 44 : 22);
                gate = wet && r.nextDouble() < 0.18 ? 0.1 : 0.7 + r.nextDouble() * 0.3;
            }
            phase += Math.max(30, from + (to - from) * t + drift) / RATE;
            double slap = Math.pow(1 - (phase - Math.floor(phase)), 3) * 2 - 0.5;
            double air = (r.nextDouble() - 0.5) * (wet ? 0.7 : 0.25);
            double swell = Math.min(1, t * 20) * Math.min(1, (1 - t) * 4);
            out[i] = (slap + air * Math.max(0, slap + 0.3)) * gate * swell;
        }
        double[] body = resonate(out, 260, 180, 0.88);
        for (int i = 0; i < out.length; i++) out[i] = body[i] * 2 + out[i] * 0.35;
        return out;
    }

    private static double[] burp(Random r) {
        double[] out = silence(1.2);
        double phase = 0, drift = 0;
        for (int i = 0; i < out.length; i++) {
            double t = i / (double) out.length;
            if (i % 120 == 0) drift = (r.nextDouble() - 0.5) * 30;
            phase += (105 - 45 * t + drift) / RATE;
            double rough = 0.55 + 0.45 * Math.sin(2 * Math.PI * 27 * i / RATE);
            double swell = Math.min(1, t * 8) * Math.min(1, (1 - t) * 3);
            out[i] = (saw(phase) + (r.nextDouble() - 0.5) * 0.4) * rough * swell;
        }
        double[] low = resonate(out, 520, 320, 0.93);
        double[] high = resonate(out, 1100, 800, 0.9);
        for (int i = 0; i < out.length; i++) out[i] = low[i] + high[i] * 0.5;
        return out;
    }

    /** Grumbling nonsense with the worst words bleeped out, so nothing is actually said. */
    private static double[] rant(Random r) {
        double[] out = silence(3.0);
        double at = 0.05;
        for (int word = 0; at < 2.7; word++) {
            double length = 0.12 + r.nextDouble() * 0.16;
            if (word % 3 == 2) {
                tone(out, at, length + 0.12, 1000, 1000, 0.7, false, 0);
                at += length + 0.16;
            } else {
                double[] voice = silence(length);
                double pitch = 130 + r.nextInt(90);
                tone(voice, 0, length, pitch * 1.15, pitch * 0.85, 1, true, 0.02);
                double[] mouth = resonate(voice, 350 + r.nextInt(500), 350 + r.nextInt(500), 0.92);
                int start = (int) (at * RATE);
                for (int i = 0; i < mouth.length && start + i < out.length; i++) out[start + i] += mouth[i] * 1.6;
                at += length + 0.03;
            }
        }
        return out;
    }
}
