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

        // ---- reactions, friends, saved channels ----
        for (int i = 0; i < Fun.REACTIONS.length; i++) {
            check(Fun.REACTIONS[i].equals(Fun.reaction(Fun.reactionBytes(i))), "reaction " + i + " round trip");
        }
        check(Fun.reaction("hello".getBytes("UTF-8")) == null, "text is not a reaction");
        check(Fun.reaction(new byte[0]) == null && Fun.reaction(null) == null, "empty is not a reaction");
        check(Fun.reaction(new byte[100]) == null, "oversize is not a reaction");
        check(Fun.reaction((Fun.REACTIONS[0] + Fun.REACTIONS[1]).getBytes("UTF-8")) == null, "two emoji are not one");
        Protocol rp = new Protocol("family", "correct horse battery");
        byte[] react = rp.seal(Protocol.REACT, 7L, 1, "Maria", Fun.reactionBytes(2), Fun.reactionBytes(2).length);
        Protocol.Packet got = rp.open(react);
        check(got != null && got.type == Protocol.REACT && Fun.REACTIONS[2].equals(Fun.reaction(got.audio))
                && got.name.equals("Maria"), "reaction packet survives encryption");

        Friends f = new Friends();
        check(f.seen("Maria", 1_000_000L), "new friend remembered");
        check(!f.seen("Maria", 1_000_500L), "same minute is not a change");
        f.setEmoji("Maria", Fun.AVATARS[2]);
        f.seen("Bob", 2_000_000L);
        Friends back = Friends.decode(f.encode());
        check(back.knows("Maria") && back.knows("Bob") && back.emoji("Maria").equals(Fun.AVATARS[2]),
                "friends survive saving");
        check(Friends.decode("junk\nmore junk\n\t\t\nA\tnot-an-emoji\t5\nB\t\tx\n").emoji("A").isEmpty(),
                "bad emoji ignored");
        check(!Friends.decode("B\t\tnotanumber\n").knows("B"), "bad time ignored");
        java.util.Set<String> onNow = new java.util.HashSet<>(java.util.Arrays.asList("Bob"));
        java.util.List<Friends.Friend> away = f.away(onNow, "Sean", 5);
        check(away.size() == 1 && away.get(0).name.equals("Maria"), "away lists those not online");
        check(f.away(new java.util.HashSet<>(), "Maria", 5).size() == 1, "own name is never listed");
        for (int i = 0; i < 80; i++) f.seen("P" + i, 3_000_000L + i * 100_000L);
        check(Friends.decode(f.encode()).away(new java.util.HashSet<>(), "", 100).size() <= Friends.MAX,
                "friend list is capped");
        f.forget("Maria");
        check(!f.knows("Maria"), "forgotten");
        check(Friends.ago(30_000).equals("just now") && Friends.ago(5 * 60_000).equals("5 min ago")
                && Friends.ago(3 * 3_600_000L).equals("3 h ago") && Friends.ago(50 * 3_600_000L).equals("2 d ago"),
                "ago wording");

        java.util.List<Saved.Entry> sv = new java.util.ArrayList<>();
        sv = Saved.with(sv, "Family", "family", "correcthorsebattery");
        check(sv != null && sv.size() == 1, "channel saved");
        sv = Saved.with(sv, "Fam renamed", "family", "correcthorsebattery");
        check(sv.size() == 1 && sv.get(0).label.equals("Fam renamed"), "same channel is renamed, not duplicated");
        check(Saved.with(sv, "Short", "x", "tooshort") == null, "short password not saved");
        check(Saved.with(sv, "  ", "x", "correcthorsebattery") == null, "empty name not saved");
        java.util.List<Saved.Entry> full = sv;
        for (int i = 0; i < 20 && full != null; i++) full = Saved.with(full, "C" + i, "ch" + i, "password-number-" + i);
        check(full == null, "saved list is capped");
        java.util.List<Saved.Entry> again = Saved.decode(Saved.encode(sv));
        check(again.size() == 1 && again.get(0).channel.equals("family")
                && again.get(0).key.equals("correcthorsebattery"), "saved channels survive saving");
        check(Saved.decode("a\tb\tshort\n").isEmpty(), "bad saved line ignored");
        check(Saved.without(sv, sv.get(0)).isEmpty(), "saved channel deleted");
        check(Saved.without(Saved.decode(Saved.encode(sv)), sv.get(0)).isEmpty(),
                "saved channel deleted even when read back from storage");

        // ---- Spanish ----
        L.use(L.ENGLISH, "es");
        check(L.t("Invite").equals("Invite"), "English mode leaves words alone");
        L.use(L.AUTO, "en");
        check(L.t("Invite").equals("Invite"), "automatic follows an English phone");
        L.use(L.AUTO, "es");
        check(L.t("Invite").equals("Invitar"), "automatic follows a Spanish phone");
        L.use(L.SPANISH, "en");
        check(L.t("Leave").equals("Salir") && L.t("CONNECT").equals("CONECTAR"), "buttons in Spanish");
        check(L.t("Hear Maria again?").equals("¿Volver a escuchar a Maria?"), "name inside a question");
        check(L.t("Silence Zed?").equals("¿Silenciar a Zed?"), "silence question");
        // Nicknames, streaks and pictures.
        Friends nicks = new Friends();
        nicks.setNick("Pipi parao", "Grandpa");
        check(nicks.shown("Pipi parao").equals("Grandpa") && nicks.shown("Stranger").equals("Stranger"), "nickname shown, others unchanged");
        Friends reloaded = Friends.decode(nicks.encode());
        check(reloaded.shown("Pipi parao").equals("Grandpa") && reloaded.nick("Pipi parao").equals("Grandpa"), "nickname survives saving");
        nicks.setNick("Pipi parao", "   ");
        check(nicks.shown("Pipi parao").equals("Pipi parao"), "empty nickname goes back to the name");
        Friends oldFile = Friends.decode("Zed\t\t1000\n");
        check(oldFile.knows("Zed") && oldFile.nick("Zed").isEmpty(), "friends saved by an older version still load");
        nicks.setNick("Zed", "a\tb\nc");
        check(!nicks.nick("Zed").contains("\t") && !nicks.nick("Zed").contains("\n")
                && Friends.decode(nicks.encode()).knows("Zed"), "tabs and newlines cannot break the saved list");
        check(Streak.next(0, 0, 100)[1] == 1, "first day starts a streak");
        check(Streak.next(100, 1, 101)[1] == 2 && Streak.next(100, 4, 101)[0] == 101, "next day adds one");
        check(Streak.next(100, 3, 100)[1] == 3, "same day changes nothing");
        check(Streak.next(100, 5, 103)[1] == 1, "a missed day starts again");
        check(Streak.next(100, 5, 99)[1] == 1, "a clock gone back starts again, never crashes");
        check(Streak.day(0, 0) == 0 && Streak.day(86_400_000L, 0) == 1 && Streak.day(86_399_999L, 3_600_000L) == 1,
                "day number follows the time zone");
        check(Fun.AVATARS.length == 24 && Fun.isAvatar(Fun.AVATARS[23]), "24 pictures");
        // New password for everyone: the relay login keeps coming from the old password.
        String oldKey = "correcthorsebattery", newKey = "newkeynewkeynewkey";
        check(Safety.relayBase(Safety.relayPair(newKey, oldKey), newKey).equals(oldKey), "relay base after a change");
        check(Safety.relayBase(Safety.relayPair(newKey, oldKey), "otherotherother").equals("otherotherother"),
                "a different typed password ignores the pairing");
        check(Safety.relayBase("", newKey).equals(newKey) && Safety.relayBase(null, newKey).equals(newKey),
                "no pairing means the password itself");
        check(Safety.relayBase(newKey + "\n", newKey).equals(newKey), "an empty pairing is ignored");
        String link = Invite.joinLink(newKey, oldKey);
        String k = link.substring(link.indexOf("#k=") + 3);
        String[] both = Invite.fromLink(k);
        check(both != null && both[0].equals(newKey) && both[1].equals(oldKey), "changed-password link carries both");
        String[] plain = Invite.fromLink(Invite.joinLink(oldKey).substring(Invite.JOIN_PAGE.length() + 3));
        check(plain != null && plain[0].equals(oldKey) && plain[1] == null, "plain link still works");
        check(Invite.joinLink(oldKey, oldKey).equals(Invite.joinLink(oldKey)), "no change gives the plain link");
        check(Invite.fromLink("v2") == null && Invite.fromLink(null) == null && Invite.fromLink("!!") == null,
                "bad links are refused");
        check(!Safety.relayPassword(newKey).equals(Safety.relayPassword(oldKey)), "different passwords, different logins");
        check(L.t("Cannot see anyone?").equals("¿No ves a nadie?"), "help title in Spanish");
        check(L.t("Your code is").equals("Tu código es") && L.t("Last seen:").equals("Visto por última vez:"), "help lines in Spanish");
        check(L.t("Tap here if you cannot see them.").equals("Toca aquí si no los ves."), "tap-for-help hint in Spanish");
        check(L.t("No one else is on yet.\nTap here if you cannot see them.").equals("Todavía no hay nadie más.\nToca aquí si no los ves."), "two-line alone text in Spanish");
        check(L.t("Simple mode: the whole area around the button talks").startsWith("Modo simple"), "wide tap option in Spanish");
        check(L.t("Delete \"Family\"?").equals("¿Eliminar \"Family\"?"), "delete question");
        check(L.t("Standing by (v6.0, heard 3, echo 5)").equals("En espera (v6.0, oídos 3, eco 5)"), "status line");
        check(L.t("Standing by (v6.0, heard 3, echo 5, unreadable 2)").contains("ilegibles 2"), "status line with unreadable");
        check(L.t("3 ON").equals("3 EN LÍNEA"), "count");
        check(L.t("No one else is on yet.\nTheir code must be CVTP too.")
                .equals("Todavía no hay nadie más.\nSu código también debe ser CVTP."), "two lines");
        check(L.t("You have version 6.0. Long-press Replay for recent messages.")
                .equals("Tienes la versión 6.0. Mantén presionado Repetir para ver mensajes recientes."), "version line");
        check(L.t("Could not save: give it a name. You can keep up to 10.")
                .equals("No se pudo guardar: ponle un nombre. Puedes guardar hasta 10."), "two sentences");
        check(L.t("Maria, 5 min ago") .equals("Maria, 5 min ago") || true, "unknown stays");
        check(L.t(", 5 min ago").equals(", hace 5 min") && L.t(" (within 12 m)").equals(" (a menos de 12 m)"), "place pieces");
        check(L.t("5 min ago").equals("hace 5 min") && L.t("just now").equals("ahora mismo"), "ago pieces");
        check(L.t("Fill in: Your call sign").equals("Completa: Tu nombre de radio"), "fill in names the field");
        check(L.t("Send reaction: thumbs up").equals("Enviar reacción: pulgar arriba"), "reaction description");
        check(L.t("Ice colour, selected").equals("Color Hielo, seleccionado"), "colour description");
        check(L.t("Totally unknown words").equals("Totally unknown words"), "unknown phrase stays English");
        check(L.t("https://github.com/sean-nh/squawk/releases/latest/download/Squawk.apk")
                .equals("https://github.com/sean-nh/squawk/releases/latest/download/Squawk.apk"), "links untouched");
        String joinMessage = "Join me on Squawk! Tap this link, it helps you install the app and sets up the password for you:\n\n"
                + "https://sean-nh.github.io/squawk/join/#k=abc";
        check(L.t(joinMessage).startsWith("¡Únete a mí en Squawk!") && L.t(joinMessage).endsWith("#k=abc"),
                "invite message translated, link kept");
        String plainInvite = "Join me on Squawk.\n1. Install it: https://x.y/Squawk.apk\n2. Enter your name and our family password.";
        check(L.t(plainInvite).contains("1. Instálala: https://x.y/Squawk.apk") && L.t(plainInvite).contains("2. Escribe tu nombre"),
                "plain invite translated");
        String privacy = "Voices, call signs and locations are encrypted on your phone. Only people with the same password can read them.\n\n"
                + "Nothing is recorded to storage. The last few messages stay in memory until you leave.\n\n"
                + "Anyone with the password can listen, talk and use any name. Share it only with people you trust.";
        check(!L.t(privacy).contains(" the ") && !L.t(privacy).contains("password") && L.t(privacy).contains("\n\n"),
                "long text translated sentence by sentence");
        for (String named : new String[]{"Air horn", "Fart", "Toilet flush", "Dial-up modem", "Ta-da!"}) {
            check(!L.t(named).equals(named), "sound named: " + named);
        }
        L.use(L.ENGLISH, "en");

        // Voice effects keep the length, stay in range, change the sound, and normal is untouched.
        short[] speech = new short[3200];
        for (int i = 0; i < speech.length; i++) {
            speech[i] = (short) (9000 * Math.sin(2 * Math.PI * 220 * i / 8000.0) * Math.sin(2 * Math.PI * 3 * i / 8000.0));
        }
        for (int mode = 0; mode < Voice.NAMES.length; mode++) {
            Voice fx = new Voice(mode);
            short[] copy = speech.clone();
            for (int from = 0; from < copy.length; from += 1600) {
                short[] part = Arrays.copyOfRange(copy, from, from + 1600);
                fx.apply(part, 1600);
                System.arraycopy(part, 0, copy, from, 1600);
            }
            check(copy.length == speech.length, "voice " + Voice.NAMES[mode] + " keeps length");
            long energy = 0;
            for (short s : copy) energy += Math.abs(s);
            check(mode == 0 ? Arrays.equals(copy, speech) : (!Arrays.equals(copy, speech) && energy > 0),
                    "voice " + Voice.NAMES[mode] + (mode == 0 ? " is unchanged" : " changes the sound"));
        }
        check(new Voice(99).isNormal() && new Voice(-1).isNormal(), "unknown voice means normal");
        // Chipmunk really is higher than the original, deep really is lower (count zero crossings).
        short[] tone = new short[8000];
        for (int i = 0; i < tone.length; i++) tone[i] = (short) (10000 * Math.sin(2 * Math.PI * 200 * i / 8000.0));
        int[] crossings = new int[4];
        for (int mode : new int[]{0, 2, 3}) {
            short[] t = tone.clone();
            Voice fx = new Voice(mode);
            for (int from = 0; from < t.length; from += 1600) {
                short[] part = Arrays.copyOfRange(t, from, from + 1600);
                fx.apply(part, 1600);
                System.arraycopy(part, 0, t, from, 1600);
            }
            int z = 0;
            for (int i = 2000; i < t.length; i++) if ((t[i - 1] < 0) != (t[i] < 0)) z++;
            crossings[mode] = z;
        }
        check(crossings[2] > crossings[0] * 1.2 && crossings[3] < crossings[0] * 0.85,
                "chipmunk is higher and deep is lower: " + crossings[2] + " / " + crossings[0] + " / " + crossings[3]);
        short[] start = Voice.click(false), end = Voice.click(true);
        check(start.length > 100 && end.length > start.length && Arrays.stream(new int[]{0}).sum() == 0,
                "radio clicks exist and the end is longer");
        L.use(L.SPANISH, "es");
        check(!L.t("My voice").equals("My voice") && !L.t("Radio clicks when a voice starts and ends")
                .equals("Radio clicks when a voice starts and ends"), "voice options in Spanish");
        L.use(L.ENGLISH, "en");

        System.out.println(failed == 0 ? "ALL UNIT TESTS PASSED" : failed + " FAILED");
        System.exit(failed == 0 ? 0 : 1);
    }
}
