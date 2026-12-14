package com.walkie.talkie;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Locale;

import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/** Encrypted packet format and voice compression. Plain Java, so it can be tested on a PC. */
final class Protocol {
    static final byte AUDIO = 1;
    static final byte HERE = 2;
    static final byte END = 3;
    static final byte BYE = 4;
    static final byte PLACE = 5;
    static final byte REACT = 6; // a quick emoji reaction; older versions treat it as a sign of life
    /** "I tried to talk and nobody was on". Only ever sent on missedTopic, which older versions never read. */
    static final byte KNOCK = 7;
    /** "I saw your missed call". Carries the time of that call; only ever sent on seenTopic. */
    static final byte SEEN = 8;
    /** A voice message left for whoever connects next. Only ever sent on voiceTopic, which older versions never read. */
    static final byte VOICE = 9;

    private static final int NONCE = 12;
    private static final int MAX_PACKET = 8192;

    static final class Packet {
        byte type;
        long sender;
        int seq;
        long time;
        String name;
        byte[] audio;
    }

    private final SecretKeySpec key;
    private final SecureRandom random = new SecureRandom();
    /** Relay topic derived from the key, so the relay never sees the channel name. */
    final String topic;
    /** Where a "tried to talk" note is kept for whoever connects next. Separate, so older versions never see it. */
    final String missedTopic;
    /** Where the reply to a missed-call note is kept for whoever left it. */
    final String seenTopic;
    /** Where a voice message is kept for whoever connects next, until it has been heard. */
    final String voiceTopic;
    /** Four characters shown on screen: phones that can hear each other show the same ones. */
    final String code;
    private static final String CODE_LETTERS = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";

    Protocol(String channel, String passphrase) throws GeneralSecurityException {
        // "Family" and "family" are the same channel.
        String room = channel.trim().toLowerCase(Locale.ROOT);
        byte[] salt = ("walkie-v3:" + room).getBytes(StandardCharsets.UTF_8);
        PBEKeySpec spec = new PBEKeySpec(passphrase.toCharArray(), salt, 600_000, 256);
        byte[] raw = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        key = new SecretKeySpec(raw, "AES");

        MessageDigest sha = MessageDigest.getInstance("SHA-256");
        sha.update("topic".getBytes(StandardCharsets.UTF_8));
        byte[] digest = sha.digest(raw);
        StringBuilder t = new StringBuilder("walkie/");
        for (int i = 0; i < 16; i++) t.append(String.format("%02x", digest[i] & 0xff));
        topic = t.toString();
        missedTopic = topic + "/missed";
        seenTopic = topic + "/seen";
        voiceTopic = topic + "/voice";

        sha.update("code".getBytes(StandardCharsets.UTF_8));
        byte[] check = sha.digest(raw);
        StringBuilder c = new StringBuilder();
        for (int i = 0; i < 4; i++) c.append(CODE_LETTERS.charAt((check[i] & 0xff) % CODE_LETTERS.length()));
        code = c.toString();
    }

    /** A recorded message replayed later than this is ignored. Phone clocks agree far more closely. */
    static final long MAX_AGE_MS = 5 * 60_000;

    static boolean isFresh(Packet p, long now) {
        return Math.abs(now - p.time) <= MAX_AGE_MS;
    }

    byte[] seal(byte type, long sender, int seq, String name, byte[] audio, int audioLength)
            throws GeneralSecurityException {
        return seal(type, sender, seq, name, audio, audioLength, System.currentTimeMillis());
    }

    byte[] seal(byte type, long sender, int seq, String name, byte[] audio, int audioLength, long time)
            throws GeneralSecurityException {
        byte[] n = name.getBytes(StandardCharsets.UTF_8);
        if (n.length > 60) n = Arrays.copyOf(n, 60);
        ByteBuffer plain = ByteBuffer.allocate(1 + 8 + 4 + 8 + 1 + n.length + audioLength);
        plain.put(type).putLong(sender).putInt(seq).putLong(time).put((byte) n.length).put(n);
        if (audioLength > 0) plain.put(audio, 0, audioLength);

        byte[] nonce = new byte[NONCE];
        random.nextBytes(nonce);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(128, nonce));
        byte[] sealed = c.doFinal(plain.array());
        return ByteBuffer.allocate(NONCE + sealed.length).put(nonce).put(sealed).array();
    }

    /** Returns null for anything that was not sealed with this channel's key. */
    Packet open(byte[] data) {
        return open(data, MAX_PACKET);
    }

    /** Like open, for the rare message that is allowed to be larger than a live packet. */
    Packet open(byte[] data, int largest) {
        if (data == null || data.length <= NONCE + 16 || data.length > largest) return null;
        try {
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, data, 0, NONCE));
            ByteBuffer b = ByteBuffer.wrap(c.doFinal(data, NONCE, data.length - NONCE));
            Packet p = new Packet();
            p.type = b.get();
            p.sender = b.getLong();
            p.seq = b.getInt();
            p.time = b.getLong();
            byte[] n = new byte[b.get() & 0xff];
            b.get(n);
            p.name = Safety.cleanName(new String(n, StandardCharsets.UTF_8));
            p.audio = new byte[b.remaining()];
            b.get(p.audio);
            return p;
        } catch (GeneralSecurityException | RuntimeException e) {
            return null;
        }
    }

    /** A shared position: latitude, longitude and how far off it may be, in metres. */
    static byte[] packPlace(double latitude, double longitude, float accuracy) {
        return ByteBuffer.allocate(20).putDouble(latitude).putDouble(longitude).putFloat(accuracy).array();
    }

    /** Returns {latitude, longitude, accuracy}, or null for anything that is not a real position. */
    static double[] readPlace(byte[] data) {
        if (data == null || data.length != 20) return null;
        ByteBuffer b = ByteBuffer.wrap(data);
        double latitude = b.getDouble();
        double longitude = b.getDouble();
        float accuracy = b.getFloat();
        // Written so that "not a number" fails every test.
        boolean real = latitude >= -90 && latitude <= 90 && longitude >= -180 && longitude <= 180
                && accuracy >= 0 && accuracy < 1_000_000;
        return real ? new double[]{latitude, longitude, accuracy} : null;
    }

    // G.711 mu-law: 16-bit samples to 8 bits, good enough for voice.
    static byte encode(short sample) {
        int s = sample;
        int sign = 0;
        if (s < 0) {
            s = -s;
            sign = 0x80;
        }
        s = Math.min(s, 32635) + 0x84;
        int exponent = 7;
        for (int mask = 0x4000; (s & mask) == 0 && exponent > 0; mask >>= 1) exponent--;
        int mantissa = (s >> (exponent + 3)) & 0x0f;
        return (byte) ~(sign | (exponent << 4) | mantissa);
    }

    static short decode(byte value) {
        int u = ~value & 0xff;
        int s = (((u & 0x0f) << 3) + 0x84) << ((u & 0x70) >> 4);
        s -= 0x84;
        return (short) ((u & 0x80) != 0 ? -s : s);
    }
}
