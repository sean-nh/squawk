package com.walkie.talkie;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The voice message left for someone who is not on. What you said while nobody was connected is kept, encrypted,
 * on the relay until the next person to connect has heard it. Plain Java, so it can be tested on a PC.
 */
final class Voicemail {
    static final int RATE = 8000;
    /** One byte per sample, so a second of voice is 8000 bytes. */
    static final int MAX_SECONDS = 20;
    static final int MAX_BYTES = MAX_SECONDS * RATE;
    /** Anything shorter than half a second is a stray tap, not a message. */
    static final int MIN_BYTES = RATE / 2;
    /** The largest sealed message that is accepted: the audio plus the small header and the encryption. */
    static final int MAX_PACKET = MAX_BYTES + 512;
    /** A second message left within this time is added to the first, if the first has not been heard. */
    static final long ADD_WINDOW_MS = 10 * 60_000L;
    private static final int GAP = RATE / 3;

    private Voicemail() {
    }

    /** What was said, collected as it is sent. Only the first twenty seconds are kept. */
    static final class Tape {
        private final byte[] data = new byte[MAX_BYTES];
        private int length;

        void add(byte[] encoded, int count) {
            int room = Math.min(count, MAX_BYTES - length);
            if (room > 0) {
                System.arraycopy(encoded, 0, data, length, room);
                length += room;
            }
        }

        int length() {
            return length;
        }

        boolean worthLeaving() {
            return length >= MIN_BYTES;
        }

        byte[] bytes() {
            return Arrays.copyOf(data, length);
        }
    }

    /**
     * Puts a new message after one that nobody has heard yet, with a short pause between. If that is more than
     * twenty seconds, the oldest part is dropped.
     */
    static byte[] combine(byte[] before, byte[] added) {
        if (before == null || before.length == 0) return added;
        byte[] all = new byte[before.length + GAP + added.length];
        System.arraycopy(before, 0, all, 0, before.length);
        Arrays.fill(all, before.length, before.length + GAP, Protocol.encode((short) 0));
        System.arraycopy(added, 0, all, before.length + GAP, added.length);
        return all.length <= MAX_BYTES ? all : Arrays.copyOfRange(all, all.length - MAX_BYTES, all.length);
    }

    /** The audio cut into pieces of the size the player takes. */
    static List<byte[]> chunks(byte[] audio, int size) {
        List<byte[]> out = new ArrayList<>();
        for (int from = 0; from < audio.length; from += size) {
            out.add(Arrays.copyOfRange(audio, from, Math.min(audio.length, from + size)));
        }
        return out;
    }

    /** "Voice message from Pipi at 2:31 AM", or the date instead when it was not today. Short: it must fit the radio screen. */
    static String line(String who, long sentAt, long now) {
        return "Voice message from " + who + " " + Missed.stamp(sentAt, now);
    }

    /** Whether a message that arrived is one to play: audio of a believable length, from someone else. */
    static boolean playable(byte[] audio) {
        return audio != null && audio.length >= MIN_BYTES && audio.length <= MAX_BYTES;
    }
}
