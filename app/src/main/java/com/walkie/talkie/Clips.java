package com.walkie.talkie;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * "My clips": a few short recordings kept on this phone and sent to the channel like a voice,
 * for inside jokes. Stored in the app's private folder, never uploaded anywhere else.
 */
final class Clips {
    static final int MAX = 6;
    static final int SECONDS = 3;
    static final int RATE = 8000;
    /** What the clip was too quiet to keep. */
    static final int SILENT = -2, FULL = -1;
    private static final int QUIET_PEAK = 150;

    private final File dir;

    Clips(File dir) {
        this.dir = dir;
    }

    private File file(int slot) {
        return new File(dir, "clip" + slot + ".u8");
    }

    /** Slot numbers (1 to MAX) that hold a clip, in order. */
    List<Integer> slots() {
        List<Integer> out = new ArrayList<>();
        for (int i = 1; i <= MAX; i++) if (file(i).isFile() && file(i).length() > 0) out.add(i);
        return out;
    }

    /** Keeps a recording in the first free slot. Returns the slot, or FULL or SILENT. */
    int save(short[] pcm, int length) {
        int n = Math.min(length, SECONDS * RATE);
        int peak = 0;
        for (int i = 0; i < n; i++) peak = Math.max(peak, Math.abs((int) pcm[i]));
        if (peak < QUIET_PEAK) return SILENT;
        int slot = 0;
        for (int i = 1; i <= MAX && slot == 0; i++) if (!file(i).isFile() || file(i).length() == 0) slot = i;
        if (slot == 0) return FULL;
        double gain = peak < 20000 ? Math.min(8.0, 20000.0 / peak) : 1.0; // quiet clips are turned up
        byte[] bytes = new byte[n];
        for (int i = 0; i < n; i++) {
            bytes[i] = Protocol.encode((short) Math.max(-32768, Math.min(32767, Math.round(pcm[i] * gain))));
        }
        if (!dir.isDirectory() && !dir.mkdirs()) return FULL;
        try (FileOutputStream out = new FileOutputStream(file(slot))) {
            out.write(bytes);
        } catch (IOException e) {
            file(slot).delete();
            return FULL;
        }
        return slot;
    }

    /** The clip as audio, or null if it is gone. */
    short[] load(int slot) {
        File f = file(slot);
        if (slot < 1 || slot > MAX || !f.isFile() || f.length() == 0 || f.length() > SECONDS * RATE) return null;
        byte[] bytes = new byte[(int) f.length()];
        try (FileInputStream in = new FileInputStream(f)) {
            int got = 0;
            while (got < bytes.length) {
                int r = in.read(bytes, got, bytes.length - got);
                if (r < 0) return null;
                got += r;
            }
        } catch (IOException e) {
            return null;
        }
        short[] pcm = new short[bytes.length];
        for (int i = 0; i < bytes.length; i++) pcm[i] = Protocol.decode(bytes[i]);
        return pcm;
    }

    void delete(int slot) {
        if (slot >= 1 && slot <= MAX) file(slot).delete();
    }

    void deleteAll() {
        for (int i = 1; i <= MAX; i++) file(i).delete();
    }
}
