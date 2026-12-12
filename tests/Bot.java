package com.walkie.talkie;

import java.util.Random;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;

/**
 * A pretend friend on the channel.
 *   Bot listen NAME PASSPHRASE SECONDS          prints what it hears
 *   Bot talk   NAME PASSPHRASE SECONDS [NOEND]  sends a tone
 *   Bot stale  NAME PASSPHRASE SECONDS          replays audio stamped ten minutes ago
 *   Bot sybil  NAME PASSPHRASE SECONDS          pretends to be hundreds of different people
 *   Bot place  NAME PASSPHRASE SECONDS          shares a location (downtown Chicago)
 *   Bot junk   NAME PASSPHRASE SECONDS          floods the app's channel with garbage
 */
public class Bot {
    public static void main(String[] args) throws Exception {
        String mode = args[0], name = args[1];
        int seconds = Integer.parseInt(args[3]);
        Protocol p = new Protocol("family", args[2]);
        Protocol real = new Protocol("family", "correct horse battery");
        long me = new Random().nextLong();

        MqttClient c = new MqttClient("ssl://localhost:8883", "bot-" + name + "-" + (me & 0xffff), new MemoryPersistence());
        MqttConnectOptions o = new MqttConnectOptions();
        o.setUserName("tester");
        o.setPassword("secret123".toCharArray());
        o.setMaxInflight(1000);
        c.connect(o);

        final int[] audio = {0, 0}, others = {0, 0, 0};
        final double[] energy = {0};
        c.subscribe(p.topic, (topic, m) -> {
            Protocol.Packet in = p.open(m.getPayload());
            if (in == null || in.sender == me) return;
            if (in.type == Protocol.PLACE) {
                double[] at = Protocol.readPlace(in.audio);
                System.out.println("got PLACE from " + in.name + ": " + (at == null ? "unreadable" : at[0] + "," + at[1]));
                System.out.flush();
            } else if (in.type == Protocol.AUDIO) {
                audio[0]++;
                audio[1] += in.audio.length;
                for (byte b : in.audio) energy[0] += Math.abs(Protocol.decode(b));
            } else {
                System.out.println("got " + (in.type == Protocol.HERE ? "HERE" : in.type == Protocol.END ? "END" : "BYE")
                        + " from " + in.name);
                System.out.flush();
            }
        });

        int seq = 0;
        c.publish(p.topic, p.seal(Protocol.HERE, me, seq++, name, null, 0), 0, false);
        if (mode.equals("listen")) {
            Thread.sleep(seconds * 1000L);
            System.out.println("audio packets=" + audio[0] + " samples=" + audio[1]
                    + " mean level=" + (audio[1] == 0 ? 0 : Math.round(energy[0] / audio[1])));
        } else if (mode.equals("talk")) {
            byte[] chunk = new byte[1600];
            for (int i = 0; i < seconds * 5; i++) {
                for (int k = 0; k < chunk.length; k++) {
                    chunk[k] = Protocol.encode((short) (9000 * Math.sin(2 * Math.PI * 600 * (i * 1600 + k) / 8000.0)));
                }
                c.publish(p.topic, p.seal(Protocol.AUDIO, me, seq++, name, chunk, chunk.length), 0, false);
                Thread.sleep(200);
            }
            if (args.length < 5) c.publish(p.topic, p.seal(Protocol.END, me, seq++, name, null, 0), 0, false);
            Thread.sleep(1000);
            c.publish(p.topic, p.seal(Protocol.BYE, me, seq++, name, null, 0), 0, false);
        } else if (mode.equals("react")) {
            // Sends the party reaction, waits, then sends it again.
            byte[] party = Fun.reactionBytes(3);
            for (int i = 0; i < 2; i++) {
                Thread.sleep(seconds * 500L);
                c.publish(p.topic, p.seal(Protocol.REACT, me, seq++, name, party, party.length), 0, false);
            }
            Thread.sleep(seconds * 500L);
        } else if (mode.equals("place")) {
            byte[] at = Protocol.packPlace(41.878113, -87.629799, 8f);
            c.publish(p.topic, p.seal(Protocol.PLACE, me, seq++, name, at, at.length), 0, false);
            Thread.sleep(seconds * 1000L);
        } else if (mode.equals("sybil")) {
            for (int i = 0; i < seconds * 100; i++) {
                c.publish(p.topic, p.seal(Protocol.HERE, me + 1000 + i, 0, name + i, null, 0), 0, false);
                Thread.sleep(10);
            }
        } else if (mode.equals("stale")) {
            for (int i = 0; i < seconds * 5; i++) {
                c.publish(p.topic, p.seal(Protocol.AUDIO, me + 1, i, name, new byte[1600], 1600,
                        System.currentTimeMillis() - 600_000), 0, false);
                Thread.sleep(200);
            }
        } else {
            Random r = new Random(1);
            for (int i = 0; i < seconds * 50; i++) {
                byte[] junk = new byte[r.nextInt(i % 50 == 0 ? 20000 : 600)];
                r.nextBytes(junk);
                c.publish(real.topic, junk, 0, false);
                Thread.sleep(20);
            }
        }
        c.disconnect();
        c.close();
    }
}
