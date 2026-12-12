package com.walkie.talkie;

import java.util.Arrays;
import java.util.Random;

/** Encryption, audio compression and invite codes. Runs on a PC. */
public class UnitTests {
    static int failed;

    static void check(boolean ok, String what) {
        System.out.println((ok ? "PASS " : "FAIL ") + what);
        if (!ok) failed++;
    }

    public static void main(String[] args) throws Exception {
        Protocol a = new Protocol("family", "correct horse");
        Protocol b = new Protocol("family", "correct horse");
        Protocol wrongPass = new Protocol("family", "wrong horse!");
        Protocol wrongChannel = new Protocol("work", "correct horse");

        Protocol capitals = new Protocol("  FaMiLy ", "correct horse");
        check(capitals.topic.equals(a.topic) && capitals.code.equals(a.code),
                "capitals and spaces around the channel name do not matter");
        check(a.code.matches("[A-HJKMNP-Z2-9]{4}") && a.code.equals(b.code)
                && !a.code.equals(wrongPass.code) && !a.code.equals(wrongChannel.code),
                "channel code matches only for the same channel and passphrase");
        check(!new Protocol("family", "Correct horse").topic.equals(a.topic), "capitals in the passphrase still matter");

        byte[] audio = new byte[1600];
        new Random(1).nextBytes(audio);
        byte[] sealed = a.seal(Protocol.AUDIO, -42L, 7, "Zoë 🎙", audio, audio.length);
        Protocol.Packet p = b.open(sealed);
        check(p != null && p.type == Protocol.AUDIO && p.sender == -42 && p.seq == 7
                && p.name.equals("Zoë 🎙") && Arrays.equals(p.audio, audio), "round trip with accented and emoji name");
        check(a.topic.equals(b.topic) && !a.topic.contains("family"), "topic matches and hides the channel name");
        check(wrongPass.open(sealed) == null && wrongChannel.open(sealed) == null, "wrong passphrase or channel rejected");
        check(!Arrays.equals(sealed, a.seal(Protocol.AUDIO, -42L, 7, "Zoë 🎙", audio, audio.length)),
                "same message never encrypts the same way twice");

        boolean allRejected = true;
        for (int i = 0; i < sealed.length; i += 7) {
            byte[] bad = sealed.clone();
            bad[i] ^= 1;
            allRejected &= b.open(bad) == null;
        }
        check(allRejected, "any flipped bit rejected");
        Random r = new Random(2);
        boolean junkRejected = b.open(null) == null;
        for (int i = 0; i < 3000; i++) {
            byte[] junk = new byte[r.nextInt(10000)];
            r.nextBytes(junk);
            junkRejected &= b.open(junk) == null;
        }
        check(junkRejected, "3000 random packets rejected without crashing");
        Protocol.Packet longName = b.open(a.seal(Protocol.HERE, 1, 1, "x".repeat(500), null, 0));
        check(longName != null && longName.name.length() == 20, "overlong name trimmed");
        String disguised = "Sa\u202Em\u0000\n\u200B";
        check(b.open(a.seal(Protocol.HERE, 1, 1, disguised, null, 0)).name.equals("Sam"),
                "hidden and direction-flipping characters removed from names");
        check(Safety.cleanName("\u202E\u200B").equals("?") && Safety.cleanName("Zoë 🎙").equals("Zoë 🎙"),
                "empty names replaced, ordinary accents and emoji kept");
        java.util.Set<String> made = new java.util.HashSet<>();
        boolean shaped = true;
        java.security.SecureRandom secure = new java.security.SecureRandom();
        for (int i = 0; i < 1000; i++) {
            String s = Safety.newPassphrase(secure);
            shaped &= s.matches("([a-hj-km-np-z2-9]{4}-){3}[a-hj-km-np-z2-9]{4}") && s.length() >= Safety.MIN_PASSPHRASE;
            made.add(s);
        }
        check(shaped && made.size() == 1000, "generated passphrases are well formed and never repeat");

        check(Safety.familyKey(" Abcd-EFGH ijkl\u2013mnop ").equals("abcdefghijklmnop"),
                "capitals, spaces and dashes in the family password are forgiven");
        String relay = Safety.relayPassword("blue horse river lamp");
        check(relay.matches("[a-z2-9]{24}") && relay.equals(Safety.relayPassword("Blue-Horse-River-Lamp"))
                && !relay.equals(Safety.relayPassword("blue horse river lamb")),
                "relay password is steady for one family password and differs for another");
        check(!relay.contains("blue") && !new Protocol("family", relay).topic.equals(
                new Protocol("family", Safety.familyKey("blue horse river lamp")).topic),
                "relay password does not open the channel");

        boolean sound = true;
        for (int i = 0; i < Sounds.NAMES.length; i++) {
            short[] s = Sounds.make(i);
            int peak = 0;
            long total = 0;
            for (short v : s) {
                peak = Math.max(peak, Math.abs(v));
                total += Math.abs(v);
            }
            boolean ok = s.length >= Sounds.RATE / 2 && s.length <= Sounds.RATE * 4 && peak > 20000
                    && peak <= 24000 && total / s.length > 300 && Arrays.equals(s, Sounds.make(i));
            if (!ok) System.out.println("  bad sound: " + Sounds.NAMES[i] + " peak " + peak + " mean " + total / s.length);
            sound &= ok;
        }
        check(sound, "every funny sound is audible, short, unclipped and repeatable");

        Leveler leveler = new Leveler();
        short[] quiet = new short[1600], loud = new short[1600], hush = new short[1600];
        for (int i = 0; i < 1600; i++) {
            quiet[i] = (short) (3000 * Math.sin(i * 0.4));
            loud[i] = (short) (30000 * Math.sin(i * 0.4));
            hush[i] = (short) (200 * Math.sin(i * 0.4));
        }
        short[] heard = null;
        for (int k = 0; k < 6; k++) {
            heard = quiet.clone();
            leveler.apply(heard);
        }
        int top = 0;
        for (short v : heard) top = Math.max(top, Math.abs(v));
        check(top > 11000 && top <= 12000, "a quiet voice is turned up, at most four times");
        short[] shout = loud.clone();
        leveler.apply(shout);
        check(Arrays.equals(shout, loud), "a shout right after is passed through untouched, not distorted");
        leveler.reset();
        short[] still = hush.clone();
        leveler.apply(still);
        check(Arrays.equals(still, hush), "background hiss is not boosted");

        byte[] place = Protocol.packPlace(41.878113, -87.629799, 12.5f);
        double[] spot = Protocol.readPlace(b.open(a.seal(Protocol.PLACE, 1, 1, "n", place, place.length)).audio);
        check(spot != null && spot[0] == 41.878113 && spot[1] == -87.629799 && spot[2] == 12.5,
                "a shared location arrives exactly");
        check(Protocol.readPlace(Protocol.packPlace(91, 0, 1)) == null
                && Protocol.readPlace(Protocol.packPlace(0, -181, 1)) == null
                && Protocol.readPlace(Protocol.packPlace(Double.NaN, 0, 1)) == null
                && Protocol.readPlace(Protocol.packPlace(0, 0, Float.POSITIVE_INFINITY)) == null
                && Protocol.readPlace(new byte[19]) == null && Protocol.readPlace(null) == null,
                "impossible or damaged locations are refused");

        String joinKey = Safety.familyKey("Maple Tiger-Orbit lunar 42!");
        String joined = Invite.joinLink(joinKey);
        String kValue = joined.substring(joined.indexOf("#k=") + 3);
        check(joined.startsWith(Invite.JOIN_PAGE + "#k=") && kValue.matches("[A-Za-z0-9_-]+")
                && !joined.contains(joinKey) && joinKey.equals(Invite.keyFromLink(kValue)),
                "a join link carries the family password and reads back");
        check(Invite.keyFromLink(null) == null && Invite.keyFromLink("") == null
                && Invite.keyFromLink("c2hvcnQ") == null && Invite.keyFromLink("a b") == null
                && Invite.keyFromLink("!!!!") == null && Invite.keyFromLink("A".repeat(500)) == null,
                "damaged or too-short join links are refused");

        double signal = 0, noise = 0;
        for (int i = 0; i < 8000; i++) {
            short s = (short) (12000 * Math.sin(2 * Math.PI * 440 * i / 8000.0));
            double d = s - Protocol.decode(Protocol.encode(s));
            signal += (double) s * s;
            noise += d * d;
        }
        check(10 * Math.log10(signal / noise) > 30, "voice compression keeps over 30 dB of quality");
        boolean monotonic = true;
        for (int s = -32768; s < 32767; s++) {
            monotonic &= Protocol.decode(Protocol.encode((short) s)) <= Protocol.decode(Protocol.encode((short) (s + 1)));
        }
        check(monotonic, "every sample value compresses without wrapping");

        long now = System.currentTimeMillis();
        check(Protocol.isFresh(b.open(a.seal(Protocol.HERE, 1, 1, "n", null, 0)), now), "new message is accepted");
        check(!Protocol.isFresh(b.open(a.seal(Protocol.HERE, 1, 1, "n", null, 0, now - 6 * 60_000)), now),
                "message recorded 6 minutes ago is rejected");
        check(Protocol.isFresh(b.open(a.seal(Protocol.HERE, 1, 1, "n", null, 0, now + 60_000)), now),
                "a one-minute clock difference is tolerated");

        String[] settings = {"family", "pa ss=word&é", "abc.emqxsl.com", "user", "p@ss w0rd "};
        String invite = Invite.encode(settings);
        check(Arrays.equals(Invite.decode(invite), settings), "invite round trip");
        check(Arrays.equals(Invite.decode("Join me!\n\n" + invite + "\nbye"), settings), "invite found inside a message");
        check(Invite.decode("hello") == null && Invite.decode("") == null && Invite.decode(null) == null,
                "text without an invite ignored");
        boolean truncatedRejected = true;
        for (int i = 0; i < invite.length(); i++) {
            String[] got = Invite.decode(invite.substring(0, i));
            truncatedRejected &= got == null;
        }
        check(truncatedRejected, "cut-off invite rejected");

        System.out.println(failed == 0 ? "ALL UNIT TESTS PASSED" : failed + " FAILED");
        System.exit(failed == 0 ? 0 : 1);
    }
}
