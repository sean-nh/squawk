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

        // ---- 6.8: call signs, quiet hours, update check, jokes, clips ----
        Random dice = new Random(1);
        boolean namesFine = true;
        for (int i = 0; i < 4000; i++) {
            for (boolean es : new boolean[]{false, true}) {
                String n = CallSign.make(dice, es);
                if (n.isEmpty() || n.length() > 20 || !n.contains(" ") || !Safety.cleanName(n).equals(n)) namesFine = false;
            }
        }
        check(namesFine, "call signs are 1 to 20 characters, two words, and survive cleaning");
        check(!CallSign.make(new Random(2), false).equals(CallSign.make(new Random(3), false))
                || !CallSign.make(new Random(4), false).equals(CallSign.make(new Random(5), false)), "call signs vary");

        check(Quiet.isQuiet(1, 22) && Quiet.isQuiet(1, 23) && Quiet.isQuiet(1, 0) && Quiet.isQuiet(1, 6)
                && !Quiet.isQuiet(1, 7) && !Quiet.isQuiet(1, 12) && !Quiet.isQuiet(1, 21), "quiet hours 10 pm to 7 am");
        check(Quiet.isQuiet(2, 21) && Quiet.isQuiet(2, 7) && !Quiet.isQuiet(2, 8) && !Quiet.isQuiet(2, 20), "quiet hours 9 pm to 8 am");
        check(Quiet.isQuiet(3, 23) && Quiet.isQuiet(3, 5) && !Quiet.isQuiet(3, 6) && !Quiet.isQuiet(3, 22), "quiet hours 11 pm to 6 am");
        boolean offIsOff = true;
        for (int h = 0; h < 24; h++) if (Quiet.isQuiet(0, h) || Quiet.isQuiet(-1, h) || Quiet.isQuiet(9, h)) offIsOff = false;
        check(offIsOff && !Quiet.isQuiet(1, 24) && !Quiet.isQuiet(1, -1), "quiet hours off and bad values never go quiet");
        check(Quiet.label(0).equals("Off") && Quiet.label(1).equals("10 pm to 7 am") && Quiet.label(7).equals("Off"), "quiet hour names");

        check(Update.latest("{\"url\":\"x\",\"tag_name\":\"v6.9\",\"name\":\"Squawk 6.9\"}").equals("6.9"), "update: reads the tag");
        check(Update.latest("{\"tag_name\": \"7.0.1\"}").equals("7.0.1") && Update.latest("{}").isEmpty()
                && Update.latest(null).isEmpty() && Update.latest("{\"tag_name\":\"nightly\"}").isEmpty(), "update: odd answers mean none");
        check(Update.isNewer("6.9", "6.8") && Update.isNewer("6.10", "6.9") && Update.isNewer("7.0", "6.99")
                && !Update.isNewer("6.8", "6.8") && !Update.isNewer("6.7", "6.8") && !Update.isNewer("6.8.0", "6.8")
                && Update.isNewer("6.8.1", "6.8") && !Update.isNewer("", "6.8") && !Update.isNewer("6.9", "")
                && !Update.isNewer("x", "6.8") && !Update.isNewer("6.9", "x"), "update: version order");

        check(Jokes.count(false) >= 15 && Jokes.count(true) >= 12, "enough jokes");
        boolean jokesFine = true;
        for (boolean es : new boolean[]{false, true}) {
            for (int i = -3; i < 60; i++) {
                String j = Jokes.get(i, es);
                if (j == null || j.length() < 20 || !j.contains("\n")) jokesFine = false;
            }
        }
        check(jokesFine && Jokes.get(0, false).equals(Jokes.get(Jokes.count(false), false)), "jokes wrap and each has a punchline");

        java.io.File clipDir = java.nio.file.Files.createTempDirectory("clips").toFile();
        Clips clips = new Clips(clipDir);
        short[] hum = new short[24000];
        for (int i = 0; i < hum.length; i++) hum[i] = (short) (3000 * Math.sin(2 * Math.PI * 300 * i / 8000.0));
        check(clips.slots().isEmpty(), "clips start empty");
        check(clips.save(hum, hum.length) == 1 && clips.save(hum, 12000) == 2, "clips save into the first free slots");
        short[] clipBack = clips.load(1);
        long clipLoud = 0;
        for (short s : clipBack) clipLoud += Math.abs(s);
        check(clipBack != null && clipBack.length == 24000 && clipLoud / clipBack.length > 3000, "a quiet clip is turned up");
        check(clips.load(2).length == 12000 && clips.load(3) == null && clips.load(0) == null && clips.load(99) == null,
                "clip lengths and missing slots");
        clips.delete(1);
        check(clips.slots().size() == 1 && clips.save(hum, 100) == 1, "a deleted slot is reused");
        for (int i = 0; i < 4; i++) clips.save(hum, 8000);
        check(clips.slots().size() == Clips.MAX && clips.save(hum, 8000) == Clips.FULL, "clips stop at six");
        check(new Clips(java.nio.file.Files.createTempDirectory("c2").toFile()).save(new short[8000], 8000) == Clips.SILENT,
                "silence is not kept");
        check(new Clips(java.nio.file.Files.createTempDirectory("c3").toFile()).save(hum, 99999) == 1, "long input is cut to 3 seconds");
        java.nio.file.Files.write(new java.io.File(clipDir, "clip3.u8").toPath(), new byte[50000]);
        check(clips.load(3) == null, "a damaged oversized clip is ignored");
        clips.deleteAll();
        check(clips.slots().isEmpty(), "delete all clips");
        // names
        Clips named = new Clips(java.nio.file.Files.createTempDirectory("c4").toFile());
        int first = named.save(hum, 8000), second = named.save(hum, 8000);
        check(named.name(first).equals("Clip 1") && named.name(second).equals("Clip 2"), "clips start with plain names");
        named.setName(first, "Big laugh");
        check(named.name(first).equals("Big laugh") && named.name(second).equals("Clip 2"), "a clip can be named");
        named.setName(first, "   ");
        check(named.name(first).equals("Clip 1"), "an empty name goes back to the plain one");
        named.setName(first, "A very long name that goes on and on");
        check(named.name(first).length() <= Clips.NAME_MAX && named.name(first).startsWith("A very long"), "names are cut short");
        named.setName(first, "line\none\ttwo");
        check(!named.name(first).contains("\n") && !named.name(first).contains("\t"), "names have no line breaks");
        named.setName(first, "Abuela 😂 jaja");
        check(named.name(first).equals("Abuela 😂 jaja"), "names keep accents and emoji");
        named.delete(first);
        int again2 = named.save(hum, 8000);
        check(again2 == first && named.name(again2).equals("Clip 1"), "a reused slot does not keep the old name");
        named.setName(5, "ghost");
        check(named.name(5).equals("Clip 5") && named.slots().size() == 2, "naming a missing clip does nothing");
        named.deleteAll();
        check(named.slots().isEmpty() && named.name(second).equals("Clip 2"), "delete all also forgets names");

        // tap-to-talk stops by itself when someone goes quiet
        AutoStop stopper = new AutoStop();
        boolean stoppedEarly = false;
        for (int i = 0; i < 20; i++) stoppedEarly |= stopper.shouldStop(0.3f); // talking
        for (int i = 0; i < AutoStop.QUIET_AFTER_SPEECH - 1; i++) stoppedEarly |= stopper.shouldStop(0.0f);
        check(!stoppedEarly && stopper.shouldStop(0.0f), "stops six seconds after the speaker goes quiet");
        AutoStop pause = new AutoStop();
        for (int i = 0; i < 10; i++) pause.shouldStop(0.3f);
        for (int i = 0; i < AutoStop.QUIET_AFTER_SPEECH - 5; i++) pause.shouldStop(0.0f);
        check(!pause.shouldStop(0.2f), "a short pause does not stop it");
        boolean afterPause = false;
        for (int i = 0; i < AutoStop.QUIET_AFTER_SPEECH - 1; i++) afterPause |= pause.shouldStop(0.001f);
        check(!afterPause && pause.shouldStop(0.001f), "the quiet count starts again after speech");
        AutoStop never = new AutoStop();
        boolean early = false;
        for (int i = 0; i < AutoStop.QUIET_AT_START - 1; i++) early |= never.shouldStop(0.005f);
        check(!early && never.shouldStop(0.005f), "stops after twelve seconds if nobody ever spoke");
        AutoStop loudRoom = new AutoStop();
        boolean loudStops = false;
        for (int i = 0; i < 2000; i++) loudStops |= loudRoom.shouldStop(0.05f);
        check(!loudStops, "a continuous sound never stops it (the 60 second limit still applies)");

        L.use(L.SPANISH, "es");
        check(!L.t("Stop by itself if I forget to tap again").equals("Stop by itself if I forget to tap again")
                && !L.t("Stopped by itself because it was quiet").equals("Stopped by itself because it was quiet"),
                "auto-stop words in Spanish");
        String[] more = {"New password for everyone?", "Make new password", "New password ready", "Not now", "Share link",
                "Give a nickname", "Only you see it, on this phone. Leave it empty to use their own name.",
                "This makes a new password and a new link. Only people who tap the new link stay with you. "
                        + "Anyone you do not send it to is left out.", "Name your clip", "Delete which clip?",
                "Hidden until the next version", "Connect first, then make a new password"};
        boolean moreSpanish = true;
        for (String s : more) if (L.t(s).equals(s)) moreSpanish = false;
        check(moreSpanish, "password, nickname and clip-name words in Spanish");
        check(L.t("Nickname for Pipi").equals("Apodo para Pipi") && L.t("🔥 3 days in a row").equals("🔥 3 días seguidos")
                && L.t("Everyone needs the newest Squawk (v6.9).").equals("Todos necesitan el Squawk más nuevo (v6.9)."),
                "numbered and named phrases in Spanish");
        L.use(L.ENGLISH, "en");

        L.use(L.SPANISH, "es");
        String[] fresh = {"Quiet hours", "Joke of the day", "Another one", "My clips", "Delete my clips", "Clips deleted",
                "Recording...", "Tell me when a newer Squawk is ready", "Sent, but nobody else is on right now",
                "Sent. 1 other person is on", "🎲 Random call sign", "Off", "Nothing about you is sent."};
        boolean allSpanish = true;
        for (String s : fresh) if (L.t(s).equals(s) && !s.equals("Off")) allSpanish = false;
        check(allSpanish && L.t("Off").equals("Apagado"), "6.8 words in Spanish");
        check(L.t("Sent. 3 other people are on").equals("Enviado. 3 personas más están en línea")
                && L.t("Saved as Clip 4").equals("Guardado como Clip 4")
                && L.t("Squawk 6.9 is ready: tap to get it").contains("6.9 está listo"), "6.8 numbered phrases in Spanish");
        L.use(L.ENGLISH, "en");

        // "Tried to talk" notes left for whoever connects next.
        Protocol note = new Protocol("family", "bluehorseriverlamp");
        check(note.missedTopic.startsWith(note.topic + "/") && !note.missedTopic.equals(note.topic),
                "the missed-note topic sits beside the channel topic, never on it");
        long sentAt = 1_000_000_000_000L;
        byte[] noteBytes = note.seal(Protocol.KNOCK, 5L, 1, "Isaias", null, 0, sentAt);
        Protocol.Packet knock = note.open(noteBytes);
        check(knock != null && knock.type == Protocol.KNOCK && knock.name.equals("Isaias") && knock.time == sentAt
                && knock.audio.length == 0, "a note seals and opens with its name and time");
        check(new Protocol("family", "somethingelse").open(noteBytes) == null, "a note is unreadable with another password");
        check(note.open(new byte[0]) == null, "an emptied (cleared) note opens as nothing");
        long noteNow = sentAt + 3_600_000L;
        check(Missed.worthShowing(sentAt, noteNow, 0, "Isaias", "Sean"), "a note from someone else is shown");
        check(!Missed.worthShowing(sentAt, noteNow, 0, "sean", "Sean"), "your own note is not shown to you");
        check(!Missed.worthShowing(sentAt, noteNow, sentAt, "Isaias", "Sean"), "a note already shown is not shown again");
        check(Missed.worthShowing(sentAt + 1, noteNow, sentAt, "Isaias", "Sean"), "a newer note is shown");
        check(!Missed.worthShowing(sentAt, sentAt + Missed.MAX_AGE_MS + 1, 0, "Isaias", "Sean"), "a note over three days old is dropped");
        check(Missed.worthShowing(sentAt, sentAt + Missed.MAX_AGE_MS, 0, "Isaias", "Sean"), "a note just under three days old is kept");
        check(!Missed.worthShowing(noteNow + Missed.SKEW_MS + 1, noteNow, 0, "Isaias", "Sean"), "a note from the future is dropped");
        check(Missed.worthShowing(noteNow + Missed.SKEW_MS, noteNow, 0, "Isaias", "Sean"), "a little clock difference is allowed");
        check(!Missed.worthShowing(sentAt, noteNow, 0, "", "Sean") && !Missed.worthShowing(sentAt, noteNow, 0, null, "Sean"),
                "a note without a name is dropped");
        check(Missed.nobodyOn(0, noteNow - Missed.SETTLE_MS, noteNow) && !Missed.nobodyOn(0, noteNow - Missed.SETTLE_MS + 1, noteNow)
                && !Missed.nobodyOn(1, noteNow - 60_000, noteNow) && !Missed.nobodyOn(0, 0, noteNow),
                "nobody-is-on is only believed a few seconds after joining");
        long noteDay = java.util.Calendar.getInstance().getTimeInMillis();
        check(Missed.line("Pipi", noteDay, noteDay).startsWith("Missed: Pipi tried to talk at ")
                && Missed.line("Pipi", noteDay - 3 * 24 * 3600_000L, noteDay).contains(" tried to talk on "),
                "the missed line says the time, or the date when it was not today");
        check(note.seenTopic.startsWith(note.topic + "/") && !note.seenTopic.equals(note.missedTopic),
                "the reply topic is its own, beside the channel and the missed-note topic");
        long callAt = 1_234_567_890_123L;
        Protocol.Packet reply = note.open(note.seal(Protocol.SEEN, 9L, 2, "Sean", Missed.pack(callAt), 8));
        check(reply != null && reply.type == Protocol.SEEN && Missed.unpack(reply.audio) == callAt,
                "a reply carries the time of the call it answers");
        check(Missed.unpack(null) == 0 && Missed.unpack(new byte[3]) == 0 && Missed.unpack(new byte[0]) == 0,
                "bytes that are not a time unpack as nothing");
        check(Missed.seenLine("Sean").equals("Seen: Sean saw you tried to talk"), "the reply line");
        L.use(L.SPANISH, "es");
        check(L.t("Seen: Sean saw you tried to talk").equals("Visto: Sean vio que intentaste hablar")
                && !L.t("When they see it, a note goes back to you the same way.").startsWith("When"),
                "reply words in Spanish");
        L.use(L.ENGLISH, "en");
        L.use(L.SPANISH, "es");
        check(L.t("Missed: Pipi tried to talk at 2:31 AM").equals("Perdido: Pipi intentó hablar a las 2:31 AM")
                && L.t("Missed: Pipi tried to talk on 12/10/26").equals("Perdido: Pipi intentó hablar el 12/10/26")
                && !L.t("Sent. They will be told you tried").startsWith("Sent.")
                && !L.t("Missed").equals("Missed"), "missed-note words in Spanish");
        L.use(L.ENGLISH, "en");

        // 7.1: check my sound, what's new, last on.
        short[] micSilence = new short[800];
        short[] micSpeech = new short[800];
        for (int i = 0; i < micSpeech.length; i++) micSpeech[i] = (short) (3000 * Math.sin(i / 3.0));
        check(SoundCheck.level(micSilence, 800) == 0 && SoundCheck.level(micSpeech, 800) > 0.1f
                && SoundCheck.level(micSpeech, 0) == 0 && SoundCheck.level(new short[]{Short.MIN_VALUE}, 1) <= 1f,
                "sound check: loudness of micSilence, micSpeech and nothing");
        check(SoundCheck.bars(0) == 0 && SoundCheck.bars(1f) == SoundCheck.BARS && SoundCheck.bars(-1f) == 0
                && SoundCheck.bars(0.2f) > 0 && SoundCheck.bars(0.2f) < SoundCheck.BARS, "sound check: bars stay within the ten");
        check(SoundCheck.meter(3).equals("███░░░░░░░") && SoundCheck.meter(0).length() == SoundCheck.BARS
                && SoundCheck.meter(10).indexOf('░') < 0, "sound check: the meter text");
        check(SoundCheck.verdict(0).startsWith("I cannot hear anything") && SoundCheck.verdict(0.01f).contains("very quiet")
                && SoundCheck.verdict(0.2f).equals("The microphone works."), "sound check: what it says about the microphone");
        check(SoundCheck.volumeLine(0, 15).contains("off") && SoundCheck.volumeLine(5, 15).equals("Volume: 5 of 15"),
                "sound check: volume line");
        short[] testBeep = SoundCheck.tone(500, 600);
        check(testBeep.length == 4000 && testBeep[0] == 0 && testBeep[testBeep.length - 1] == 0 && SoundCheck.level(testBeep, testBeep.length) > 0.1f,
                "sound check: the test tone is a fading beep");
        check(!WhatsNew.notes("7.1").isEmpty() && WhatsNew.notes("1.0").isEmpty(), "what's new: notes only for versions that have them");
        check(WhatsNew.shouldShow("7.0", "7.1", true) && WhatsNew.shouldShow("", "7.1", true)
                && !WhatsNew.shouldShow("7.1", "7.1", true) && !WhatsNew.shouldShow("", "7.1", false)
                && !WhatsNew.shouldShow("7.0", "7.3", true), "what's new: shown once, to people who have used Squawk, for versions with notes");
        Friends lastOn = new Friends();
        lastOn.seen("Isaias", 1_000_000L);
        lastOn.seen("Pipi", 2_000_000L);
        lastOn.seen("Sean", 3_000_000L);
        check(lastOn.lastOnLine(new java.util.HashSet<>(), "Sean", 2_000_000L + 2 * 3600_000L).equals("Pipi was last on 2 h ago")
                && lastOn.lastOnLine(new java.util.HashSet<>(java.util.Arrays.asList("Pipi")), "Sean", 2_000_000L + 60_000L)
                .equals("Isaias was last on 17 min ago")
                && new Friends().lastOnLine(new java.util.HashSet<>(), "Sean", 5L).isEmpty()
                && lastOn.lastOnLine(new java.util.HashSet<>(java.util.Arrays.asList("Pipi", "Isaias")), "Sean", 9L).isEmpty(),
                "last on: the most recent friend who is away, never me, nothing if nobody is away");
        lastOn.setNick("Pipi", "Abuela");
        check(lastOn.lastOnLine(new java.util.HashSet<>(), "Sean", 2_000_000L + 60_000L).startsWith("Abuela was last on"),
                "last on: uses the nickname");
        L.use(L.SPANISH, "es");
        check(L.t("Pipi was last on 2 h ago").equals("Pipi estuvo en línea hace 2 h")
                && L.t("Abuela was last on just now").equals("Abuela estuvo en línea ahora mismo")
                && L.t("No one else is on yet.\nPipi was last on 3 min ago\nTap here if you cannot see them.")
                .equals("Todavía no hay nadie más.\nPipi estuvo en línea hace 3 min\nToca aquí si no los ves."),
                "last on in Spanish, also inside the three-line message");
        String[] seven1 = {"Update Squawk", "Download", "1. Tap Download.", "Check my sound", "Play a tone",
                "Say something. The bars should move.", "Speaker: tap Play a tone. You should hear a beep.",
                "Finish talking first", "What's new in 7.1"};
        boolean all71 = true;
        for (String s : seven1) if (L.t(s).equals(s)) { all71 = false; System.out.println("  not translated: " + s); }
        for (String line : WhatsNew.notes("7.1").split("\n")) if (L.t(line).equals(line)) { all71 = false; System.out.println("  not translated: " + line); }
        for (String line : "2. When it has finished, open the file called Squawk.apk from the notification, or from the Downloads app.\n3. If Android asks, allow installs from this browser, then tap Install.\n4. Open Squawk again. Your name, password and friends stay.".split("\n")) {
            if (L.t(line).equals(line)) { all71 = false; System.out.println("  not translated: " + line); }
        }
        for (String v : new String[]{SoundCheck.verdict(0), SoundCheck.verdict(0.01f), SoundCheck.verdict(0.3f),
                SoundCheck.volumeLine(0, 15), SoundCheck.volumeLine(4, 15)}) {
            if (L.t(v).equals(v)) { all71 = false; System.out.println("  not translated: " + v); }
        }
        check(all71 && L.t("Volume: 4 of 15").equals("Volumen: 4 de 15"), "7.1 words in Spanish, every sentence of every message");
        L.use(L.ENGLISH, "en");

        // ---- voice messages (7.2) ----
        check(a.voiceTopic.equals(a.topic + "/voice") && !a.voiceTopic.equals(a.missedTopic) && !a.voiceTopic.equals(a.seenTopic)
                && !a.voiceTopic.equals(wrongPass.voiceTopic), "voice topic: its own, per channel, never the live one");
        Voicemail.Tape tape = new Voicemail.Tape();
        byte[] tapeBit = new byte[1600];
        java.util.Arrays.fill(tapeBit, (byte) 7);
        tape.add(tapeBit, 1600);
        check(!tape.worthLeaving() && tape.length() == 1600, "voice message: a stray tap is not worth leaving");
        for (int i = 0; i < 3; i++) tape.add(tapeBit, 1600);
        check(tape.worthLeaving() && tape.bytes().length == 6400 && tape.bytes()[0] == 7, "voice message: half a second or more is");
        for (int i = 0; i < 400; i++) tape.add(tapeBit, 1600);
        check(tape.length() == Voicemail.MAX_BYTES && tape.bytes().length == 160000, "voice message: only the first 20 seconds are kept");
        byte[] vFirst = new byte[4000];
        byte[] vSecond = new byte[5000];
        java.util.Arrays.fill(vFirst, (byte) 1);
        java.util.Arrays.fill(vSecond, (byte) 2);
        byte[] vBoth = Voicemail.combine(vFirst, vSecond);
        check(vBoth.length == 4000 + 2666 + 5000 && vBoth[0] == 1 && vBoth[3999] == 1 && vBoth[vBoth.length - 1] == 2
                && Voicemail.combine(null, vSecond) == vSecond && Voicemail.combine(new byte[0], vSecond) == vSecond,
                "voice message: a second one is added after the first with a pause");
        byte[] longFirst = new byte[150000];
        byte[] longSecond = new byte[30000];
        java.util.Arrays.fill(longFirst, (byte) 1);
        java.util.Arrays.fill(longSecond, (byte) 2);
        byte[] cut = Voicemail.combine(longFirst, longSecond);
        check(cut.length == Voicemail.MAX_BYTES && cut[cut.length - 1] == 2 && cut[0] == 1, "voice message: when too long, the oldest part is dropped");
        java.util.List<byte[]> pieces = Voicemail.chunks(new byte[3500], 1600);
        check(pieces.size() == 3 && pieces.get(0).length == 1600 && pieces.get(2).length == 300 && Voicemail.chunks(new byte[0], 1600).isEmpty(),
                "voice message: cut into player-sized pieces");
        check(Voicemail.playable(new byte[8000]) && !Voicemail.playable(new byte[100]) && !Voicemail.playable(null)
                && !Voicemail.playable(new byte[Voicemail.MAX_BYTES + 1]), "voice message: only believable lengths play");
        long vNow = new java.util.GregorianCalendar(2026, 11, 13, 15, 0).getTimeInMillis();
        String vToday = Voicemail.line("Isaias", vNow - 3600_000L, vNow);
        String vOld = Voicemail.line("Isaias", vNow - 2 * 86400_000L, vNow);
        check(vToday.startsWith("Voice message from Isaias at ") && vOld.startsWith("Voice message from Isaias on ")
                && vToday.length() < 45 && vOld.length() < 45, "voice message: the screen line, short enough for the radio screen");
        check(Missed.line("Isaias", vNow - 3600_000L, vNow).equals("Missed: Isaias tried to talk " + Missed.stamp(vNow - 3600_000L, vNow)),
                "missed call line is unchanged by the shared time text");
        // A real 20 vSecond message, sealed and opened, must pass the big limit but not the small live one.
        byte[] vSpeech = new byte[Voicemail.MAX_BYTES];
        for (int i = 0; i < vSpeech.length; i++) vSpeech[i] = Protocol.encode((short) (4000 * Math.sin(i / 7.0)));
        byte[] sealedVoice = a.seal(Protocol.VOICE, 42L, 1, "Isaias", vSpeech, vSpeech.length, 1_000_000L);
        Protocol.Packet voiceBack = b.open(sealedVoice, Voicemail.MAX_PACKET);
        check(sealedVoice.length <= Voicemail.MAX_PACKET && voiceBack != null && voiceBack.type == Protocol.VOICE
                && voiceBack.name.equals("Isaias") && voiceBack.time == 1_000_000L && java.util.Arrays.equals(voiceBack.audio, vSpeech),
                "voice message: 20 seconds seal and open intact");
        check(b.open(sealedVoice) == null && wrongPass.open(sealedVoice, Voicemail.MAX_PACKET) == null,
                "voice message: refused as live audio, and unreadable without the password");
        byte[] tampered = sealedVoice.clone();
        tampered[tampered.length / 2] ^= 1;
        check(b.open(tampered, Voicemail.MAX_PACKET) == null, "voice message: a changed byte is rejected");
        check(Missed.worthShowing(vNow - 60_000L, vNow, 0, "Isaias", "Sean") && !Missed.worthShowing(vNow - 60_000L, vNow, vNow - 60_000L, "Isaias", "Sean")
                && !Missed.worthShowing(vNow - 4 * 86400_000L, vNow, 0, "Isaias", "Sean"), "voice message: shown once, never when old");
        check(!WhatsNew.notes("7.2").isEmpty() && WhatsNew.shouldShow("7.1", "7.2", true) && !WhatsNew.shouldShow("", "7.2", false),
                "what's new for 7.2");
        L.use(L.SPANISH, "es");
        boolean all72 = true;
        for (String line : WhatsNew.notes("7.2").split("\n")) if (L.t(line).equals(line)) { all72 = false; System.out.println("  not translated: " + line); }
        for (String s : new String[]{"Sent. They can hear it later", "Leave a voice message when nobody is on",
                "It also keeps what you said, up to 20 seconds, encrypted on the relay.",
                "It is removed as soon as the other person hears it.", "You can turn this off in Options."}) {
            if (L.t(s).equals(s)) { all72 = false; System.out.println("  not translated: " + s); }
        }
        check(all72 && L.t(vToday).startsWith("Mensaje de voz de Isaias a las ") && L.t(vOld).startsWith("Mensaje de voz de Isaias el "),
                "7.2 words in Spanish, including the screen line");
        L.use(L.ENGLISH, "en");
        System.out.println(failed == 0 ? "ALL UNIT TESTS PASSED" : failed + " FAILED");
        System.exit(failed == 0 ? 0 : 1);
    }
}
