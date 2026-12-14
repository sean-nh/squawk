package com.walkie.talkie;

import android.annotation.SuppressLint;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.media.MediaRecorder;
import android.media.ToneGenerator;
import android.os.Binder;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.os.VibrationAttributes;
import android.os.VibrationEffect;
import android.os.Vibrator;

import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken;
import org.eclipse.paho.client.mqttv3.MqttCallbackExtended;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;

import java.security.SecureRandom;
import java.text.DateFormat;
import java.io.File;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/** Holds the relay connection so messages still arrive with the screen off. */
public class WalkieService extends Service {
    static final String STOP = "com.walkie.talkie.STOP";
    private static final String MUTE = "com.walkie.talkie.MUTE";
    private static final int KEPT_MESSAGES = 5;
    private static final int RATE = 8000;
    private static final int CHUNK = RATE / 5; // 200 ms, which stays under relay limits of 10 messages a second
    private static final int MAX_TALK_CHUNKS = 300; // 60 s
    // Every message wakes the mobile radio, which costs more battery than anything else Squawk does while idle,
    // so the "I am here" message is sent only every 40 s. Phones on older versions wait 50 s before they call
    // someone gone, so they still see us; from this version on, 100 s is waited.
    private static final long HERE_EVERY_MS = 40_000;
    private static final long GONE_AFTER_MS = 100_000;
    private static final int MAX_PEERS = 64;
    private static final long HELLO_GAP_MS = 3_000;
    private static final int MIN_CUSHION = 2; // chunks held before playing, against uneven networks
    private static final int MAX_CUSHION = 5;

    interface Listener {
        void onChanged();
    }

    private static final class Peer {
        String name;
        long seen;
        int seq = -1;
        boolean gone;
    }

    final class Local extends Binder {
        WalkieService service() {
            return WalkieService.this;
        }
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Map<Long, Peer> peers = new HashMap<>();
    private final LinkedBlockingQueue<byte[]> playQueue = new LinkedBlockingQueue<>(MAX_TALK_CHUNKS + 50);
    private static final class Heard {
        long from;
        String name;
        long at;
        long until;
        final List<byte[]> chunks = new ArrayList<>();
    }

    /** The last few transmissions, newest first, kept in memory only, for replay. */
    private final List<Heard> recent = new ArrayList<>();
    private final Leveler leveler = new Leveler();

    static final class Place {
        long from;
        String name;
        long at;
        double latitude;
        double longitude;
        int accuracy;
    }

    private static final long PLACE_LASTS_MS = 30 * 60_000;
    /** The latest position each person chose to send, newest first, kept in memory only. */
    private final List<Place> places = new ArrayList<>();
    private volatile boolean soundOn;
    private volatile boolean replaying;
    private volatile boolean muted;
    private long lastHello;
    private long buzzedFor;
    private long buzzedUntil;
    private String notified = "";
    private final long me = new SecureRandom().nextLong();
    private int seq;

    private volatile MqttClient client;
    private volatile Protocol protocol;
    private volatile String name = "";
    private volatile String code = "";
    private volatile boolean running;
    private volatile boolean talking;
    private volatile int talkTurn;
    private volatile long talkStarted;
    private volatile float level;
    private volatile String status = "Not connected";
    private volatile String speaker;
    private volatile String lastHeard = "";
    private volatile String heardBeforeNote = "";
    private volatile int heardCount; // valid packets from others since connecting
    private volatile long joinedAt; // when we last joined the channel, 0 if not
    private boolean warnedNoEcho;
    private int sendFailures;
    private volatile int echoCount; // our own messages that came back through the relay
    private int staleCount; // only touched on the relay's callback thread
    private volatile int unreadableCount; // packets on our channel that we could not open
    private long speakerId;
    private volatile long speakerUntil;

    private AudioFocusRequest focus;
    private Thread recorder;
    private Thread player;
    private PowerManager.WakeLock wakeLock;
    private Listener listener;

    @Override
    public IBinder onBind(Intent intent) {
        return new Local();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null || STOP.equals(intent.getAction())) {
            disconnect();
            return START_NOT_STICKY;
        }
        if (MUTE.equals(intent.getAction())) {
            if (running) {
                setMuted(!muted);
            } else {
                stopSelf();
            }
            return START_NOT_STICKY;
        }
        showNotification();
        if (!running) connect();
        return START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        disconnect();
        super.onDestroy();
    }

    // ---- state for the screen ----

    void setListener(Listener l) {
        listener = l;
        if (l != null && pendingSeen != 0) { // the screen is open now: the missed call has been seen
            long call = pendingSeen;
            pendingSeen = 0;
            tellSeen(call);
        }
        Heard waiting = pendingVoice;
        if (l != null && waiting != null) { // the screen is open now: play the voice message left for us
            pendingVoice = null;
            playVoicemail(waiting);
        }
        changed();
    }

    boolean isRunning() {
        return running;
    }

    boolean isConnected() {
        MqttClient c = client;
        return c != null && c.isConnected();
    }

    boolean isTalking() {
        return talking;
    }

    String status() {
        return status;
    }

    String code() {
        return code;
    }

    String speaker() {
        return speaker;
    }

    String lastHeard() {
        return lastHeard;
    }

    /** For finding out why two phones do not see each other. */
    String diagnostic() {
        return "heard " + heardCount + ", echo " + echoCount
                + (unreadableCount > 0 ? ", unreadable " + unreadableCount : "");
    }

    /** 0 = not joined yet, 1 = joined but the relay has not passed our own message back, 2 = working. */
    int relayState() {
        if (joinedAt == 0) return 0;
        return echoCount > 0 ? 2 : 1;
    }

    /** Packets on our channel that arrived but could not be opened. */
    int unreadable() {
        return unreadableCount;
    }

    float level() {
        return level;
    }

    boolean isMuted() {
        return muted;
    }

    /** While muted nothing plays on its own, but the latest message is still kept for replay. */
    void setMuted(boolean on) {
        muted = on;
        if (on && !replaying) {
            playQueue.clear();
            playQueue.offer(new byte[0]);
        }
        if (running) {
            String text = notified.isEmpty() ? "Listening to your channel" : notified;
            getSystemService(NotificationManager.class).notify(1, buildNotification(text));
        }
        changed();
    }

    private boolean inCall() {
        int mode = getSystemService(AudioManager.class).getMode();
        return mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION
                || mode == AudioManager.MODE_RINGTONE;
    }

    boolean isReplaying() {
        return replaying;
    }

    boolean canReplay() {
        synchronized (recent) {
            return !recent.isEmpty() && speaker == null && !talking;
        }
    }

    /** One line for each kept message, newest first. */
    List<String> history() {
        List<String> lines = new ArrayList<>();
        synchronized (recent) {
            for (Heard h : recent) {
                int samples = 0;
                for (byte[] chunk : h.chunks) samples += chunk.length;
                lines.add(h.name + "  " + DateFormat.getTimeInstance(DateFormat.SHORT).format(new Date(h.at))
                        + "  (" + Math.max(1, Math.round(samples / (float) RATE)) + " s)");
            }
        }
        return lines;
    }

    /** Plays a kept transmission again, 0 being the latest. Anything live cuts it off. */
    void replay(int which) {
        if (!running || !canReplay()) return;
        synchronized (recent) {
            if (which < 0 || which >= recent.size()) return;
            Heard h = recent.get(which);
            replaying = true;
            speaker = h.name;
            speakerUntil = 0;
            playQueue.clear();
            for (byte[] chunk : h.chunks) playQueue.offer(chunk);
            playQueue.offer(new byte[0]);
        }
        changed();
    }

    private void remember(Protocol.Packet p, long now) {
        synchronized (recent) {
            Heard h = recent.isEmpty() ? null : recent.get(0);
            if (h == null || p.sender != h.from || now > h.until) {
                h = new Heard();
                h.from = p.sender;
                h.at = now;
                recent.add(0, h);
                if (recent.size() > KEPT_MESSAGES) recent.remove(KEPT_MESSAGES);
            }
            h.until = now + 800;
            h.name = p.name;
            if (h.chunks.size() < MAX_TALK_CHUNKS) h.chunks.add(p.audio);
        }
    }

    long talkingSeconds() {
        return (SystemClock.elapsedRealtime() - talkStarted) / 1000;
    }

    /** True during the quiet hours chosen in Options: voices are kept for Replay and nothing buzzes. */
    boolean isQuiet() {
        int choice = getSharedPreferences("walkie", MODE_PRIVATE).getInt("quiet", 0);
        return Quiet.isQuiet(choice, Calendar.getInstance().get(Calendar.HOUR_OF_DAY));
    }

    /** Tells the sender how many others were on when the message went out. */
    private void noteSent(boolean wentQuiet, boolean spoke, Voicemail.Tape tape) {
        if (lastHeard.startsWith("Connection lost")) return; // not everything went out: do not say "Sent"
        int others = online().size();
        String note = wentQuiet ? "Stopped by itself because it was quiet"
                : others == 0 ? "Sent, but nobody else is on right now"
                : others == 1 ? "Sent. 1 other person is on" : "Sent. " + others + " other people are on";
        if (!lastHeard.startsWith("Sent")) heardBeforeNote = lastHeard;
        showNote(note);
        // Nobody to hear it: leave a note so the next person to connect is told you tried.
        if (spoke && Missed.nobodyOn(others, joinedAt, System.currentTimeMillis())) {
            // What you said is kept too, so they can hear it and not only be told.
            byte[] said = tape != null && tape.worthLeaving()
                    && getSharedPreferences("walkie", MODE_PRIVATE).getBoolean("voicemail", true) ? tape.bytes() : null;
            new Thread(() -> {
                boolean left = leaveNote();
                boolean heard = left && said != null && leaveVoice(said);
                if (left && lastHeard.equals(note) && !wentQuiet) {
                    showNote(heard ? "Sent. They can hear it later" : "Sent. They will be told you tried");
                }
            }, "walkie-note").start();
        }
    }

    /** Shows a note on the "last heard" line; after a few seconds the line goes back to what it said before. */
    private void showNote(String note) {
        lastHeard = note;
        changed();
        main.postDelayed(() -> {
            if (lastHeard.equals(note)) {
                lastHeard = heardBeforeNote;
                changed();
            }
        }, 8000);
    }

    List<String> online() {
        List<String> names = new ArrayList<>();
        long now = System.currentTimeMillis();
        synchronized (peers) {
            for (Peer p : peers.values()) {
                if (!p.gone && now - p.seen < GONE_AFTER_MS) names.add(p.name);
            }
        }
        Collections.sort(names, String.CASE_INSENSITIVE_ORDER);
        return names;
    }

    private void changed() {
        main.post(() -> {
            if (listener != null) listener.onChanged();
        });
    }

    private void setStatus(String s) {
        status = s;
        changed();
    }

    // ---- connection ----

    private void connect() {
        L.use(getSharedPreferences("walkie", MODE_PRIVATE).getInt("lang", 0));
        running = true;
        PowerManager pm = getSystemService(PowerManager.class);
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "walkie:listen");
        wakeLock.acquire();
        player = new Thread(this::playLoop, "walkie-play");
        player.start();
        code = "";
        heardCount = 0;
        echoCount = 0;
        joinedAt = 0;
        warnedNoEcho = false;
        unreadableCount = 0;
        Diag.add("Connecting");
        setStatus("Connecting...");

        SharedPreferences p = getSharedPreferences("walkie", MODE_PRIVATE);
        new Thread(() -> open(p), "walkie-connect").start();
        main.post(this::beacon);
    }

    private void open(SharedPreferences prefs) {
        try {
            name = prefs.getString("name", "");
            boolean own = Vault.ownRelayPassword(prefs);
            String passphrase = Vault.get(prefs, "passphrase");
            if (!own) passphrase = Safety.familyKey(passphrase);
            String relayPassword = own ? Vault.get(prefs, "password")
                    : Safety.relayPassword(Safety.relayBase(Vault.get(prefs, "relay"), passphrase));
            protocol = new Protocol(prefs.getString("channel", ""), passphrase);
            code = protocol.code;
            changed();

            String host = prefs.getString("host", "").trim()
                    .replaceFirst("^[a-zA-Z0-9+]+://", "")
                    .replaceFirst("/+$", "");
            if (!host.matches(".*:\\d+$")) host += ":8883";

            MqttClient c = new MqttClient("ssl://" + host, "wt-" + Long.toHexString(me), new MemoryPersistence());
            c.setTimeToWait(10_000);
            c.setCallback(new MqttCallbackExtended() {
                @Override
                public void connectComplete(boolean reconnect, String uri) {
                    Diag.add(reconnect ? "Reconnected to the relay" : "Connected to the relay");
                    // Subscribe off the callback thread, which a blocking call would stall.
                    new Thread(() -> subscribe(c)).start();
                }

                @Override
                public void connectionLost(Throwable cause) {
                    Diag.add("Connection lost: " + (cause == null ? "unknown" : cause.getClass().getSimpleName()));
                    if (running && client == c) setStatus("Connection lost, retrying...");
                }

                @Override
                public void messageArrived(String topic, MqttMessage message) {
                    if (client != c) return;
                    Protocol pr = protocol;
                    if (pr != null && topic.equals(pr.missedTopic)) receiveMissed(message);
                    else if (pr != null && topic.equals(pr.voiceTopic)) receiveVoice(message);
                    else if (pr != null && topic.equals(pr.seenTopic)) receiveSeen(message);
                    else receive(message.getPayload());
                }

                @Override
                public void deliveryComplete(IMqttDeliveryToken token) {
                }
            });

            MqttConnectOptions o = new MqttConnectOptions();
            o.setUserName(prefs.getString("user", ""));
            o.setPassword(relayPassword.toCharArray());
            o.setAutomaticReconnect(true);
            o.setMaxReconnectDelay(15_000);
            o.setCleanSession(true);
            // The "I am here" message every 40 s already keeps the connection busy, so the relay's own check
            // only needs to catch a dead connection: 60 s means it is dropped after 90 s of silence.
            o.setKeepAliveInterval(60);
            o.setMaxInflight(200);
            o.setHttpsHostnameVerificationEnabled(true);

            client = c;
            // The first connection is not retried by the library, so retry it here.
            while (running && client == c && !c.isConnected()) {
                try {
                    c.connect(o);
                } catch (MqttException e) {
                    if (client != c) break;
                    int code = e.getReasonCode();
                    Diag.add("Could not connect, reason " + code);
                    if (code == MqttException.REASON_CODE_FAILED_AUTHENTICATION
                            || code == MqttException.REASON_CODE_NOT_AUTHORIZED) {
                        setStatus(own ? "Relay refused the login" : "Relay refused the password");
                        // Nothing more will happen until the user fixes it, so let the phone sleep.
                        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
                        return;
                    }
                    setStatus(code == MqttException.REASON_CODE_BROKER_UNAVAILABLE ? "Relay is busy, retrying..."
                            : !hasInternet() ? "No internet, waiting..." : "Cannot reach relay, retrying...");
                    Thread.sleep(5000);
                }
            }
            if (client != c) close(c);
        } catch (IllegalArgumentException e) {
            setStatus("Check the relay address");
        } catch (Exception e) {
            setStatus("Error: " + e.getMessage());
        }
    }

    // ---- reactions ----

    private volatile String pop = "";
    private volatile long popUntil;
    private volatile long lastPop;

    /** The emoji to splash on screen right now, with who sent it on a second line; empty if none. */
    String pop() {
        return System.currentTimeMillis() < popUntil ? pop : "";
    }

    private void showPop(String who, String emoji) {
        long now = System.currentTimeMillis();
        pop = emoji + "\n" + who;
        popUntil = now + 2500;
        lastPop = now;
        main.postDelayed(this::changed, 2600); // so the screen clears it
    }

    /** Sends one of Fun.REACTIONS to everyone and shows it here too. */
    void sendReaction(int index) {
        if (!isConnected() || talking || index < 0 || index >= Fun.REACTIONS.length) return;
        byte[] bytes = Fun.reactionBytes(index);
        new Thread(() -> send(Protocol.REACT, bytes, bytes.length)).start();
        showPop(L.t("You"), Fun.REACTIONS[index]);
        changed();
    }

    private boolean hasInternet() {
        try {
            ConnectivityManager cm = getSystemService(ConnectivityManager.class);
            Network n = cm.getActiveNetwork();
            NetworkCapabilities caps = n == null ? null : cm.getNetworkCapabilities(n);
            return caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
        } catch (RuntimeException e) {
            return true; // cannot tell, so do not claim there is none
        }
    }

    private void subscribe(MqttClient c) {
        try {
            c.subscribe(protocol.topic, 0);
            Diag.add("Joined the channel");
            joinedAt = System.currentTimeMillis();
            if (client != c) return;
            if (lastHeard.startsWith("Connection lost")) lastHeard = "";
            setStatus("Connected");
            send(Protocol.HERE, null, 0);
        } catch (Exception e) {
            Diag.add("Could not join the channel: " + e.getClass().getSimpleName());
            setStatus("Could not join the channel");
            return;
        }
        // The relay hands over the last "tried to talk" note, and the last reply to ours, when we subscribe.
        // Nothing depends on either, so each is tried on its own.
        for (String extra : new String[]{protocol.missedTopic, protocol.seenTopic, protocol.voiceTopic}) {
            try {
                c.subscribe(extra, 1);
            } catch (Exception e) {
                Diag.add("Could not listen for missed calls: " + e.getClass().getSimpleName());
            }
        }
    }

    // ---- "tried to talk" notes ----

    private volatile long lastNoteLeft;

    /**
     * Leaves a small encrypted note on the relay, kept for whoever connects next. Returns true if it is there.
     * Runs on the caller's thread, which waits for the relay to confirm.
     */
    private boolean leaveNote() {
        MqttClient c = client;
        Protocol pr = protocol;
        if (c == null || pr == null || !c.isConnected()) return false;
        long now = System.currentTimeMillis();
        if (now - lastNoteLeft < Missed.REPEAT_MS) return true; // the one from a moment ago is still there
        try {
            MqttMessage m = new MqttMessage(pr.seal(Protocol.KNOCK, me, nextSeq(), name, null, 0, now));
            m.setQos(1);
            m.setRetained(true);
            c.publish(pr.missedTopic, m);
            lastNoteLeft = now;
            // Remembered so a reply can be matched to this call, even if the app is restarted before it comes.
            getSharedPreferences("walkie", MODE_PRIVATE).edit().putLong("knockAt", now).apply();
            Diag.add("Left a note for whoever connects next");
            return true;
        } catch (Exception e) {
            Diag.add("Could not leave a note: " + e.getClass().getSimpleName());
            return false;
        }
    }

    private void receiveMissed(MqttMessage message) {
        Protocol pr = protocol;
        Protocol.Packet p = pr == null ? null : pr.open(message.getPayload());
        if (p == null || p.type != Protocol.KNOCK || p.sender == me) return; // an empty or foreign payload is nothing
        long now = System.currentTimeMillis();
        SharedPreferences prefs = getSharedPreferences("walkie", MODE_PRIVATE);
        if (!Missed.worthShowing(p.time, now, prefs.getLong("missedSeen", 0), p.name, name)) return;
        // A note that arrives live, from someone we can see is on, means they got through after all.
        if (!message.isRetained() && online().contains(p.name)) return;
        prefs.edit().putLong("missedSeen", p.time).apply();
        String line = Missed.line(Friends.decode(prefs.getString("friends", "")).shown(p.name), p.time, now);
        Diag.add("Someone tried to talk while nobody was on");
        lastHeard = line;
        buzz();
        postNote(2, line);
        // The person who tried is told as soon as this is on screen: now if the app is open, otherwise when it opens.
        if (listener != null) tellSeen(p.time);
        else pendingSeen = p.time;
        changed();
    }

    /** A quiet notification for a missed call or a reply to one. */
    private void postNote(int id, String line) {
        NotificationManager nm = getSystemService(NotificationManager.class);
        NotificationChannel quietly = new NotificationChannel("missed", L.t("Missed"), NotificationManager.IMPORTANCE_DEFAULT);
        quietly.setSound(null, null);
        quietly.enableVibration(false);
        nm.createNotificationChannel(quietly);
        nm.notify(id, new Notification.Builder(this, "missed")
                .setSmallIcon(R.drawable.ic_radio)
                .setColor(Theme.ACCENT)
                .setContentTitle(L.t("Squawk"))
                .setContentText(L.t(line))
                .setContentIntent(PendingIntent.getActivity(this, 3, new Intent(this, MainActivity.class),
                        PendingIntent.FLAG_IMMUTABLE))
                .setAutoCancel(true)
                .build());
    }

    /** The time of a missed call that is waiting to be answered with "seen" once the app is opened. */
    private volatile long pendingSeen;

    /** Lets whoever tried to talk know it was seen. Kept on the relay for them, like the note itself. */
    private void tellSeen(long knockTime) {
        getSystemService(NotificationManager.class).cancel(2); // it has been seen
        new Thread(() -> {
            MqttClient c = client;
            Protocol pr = protocol;
            if (c == null || pr == null || !c.isConnected()) {
                pendingSeen = knockTime; // try again when the app is next opened
                return;
            }
            try {
                MqttMessage m = new MqttMessage(pr.seal(Protocol.SEEN, me, nextSeq(), name, Missed.pack(knockTime), 8));
                m.setQos(1);
                m.setRetained(true);
                c.publish(pr.seenTopic, m);
                Diag.add("Told them their missed call was seen");
            } catch (Exception e) {
                Diag.add("Could not tell them it was seen: " + e.getClass().getSimpleName());
            }
        }, "walkie-seen").start();
    }

    private void receiveSeen(MqttMessage message) {
        Protocol pr = protocol;
        Protocol.Packet p = pr == null ? null : pr.open(message.getPayload());
        if (p == null || p.type != Protocol.SEEN || p.sender == me) return;
        SharedPreferences prefs = getSharedPreferences("walkie", MODE_PRIVATE);
        long call = Missed.unpack(p.audio);
        if (call == 0 || call != prefs.getLong("knockAt", 0)) return; // about someone else's call
        long now = System.currentTimeMillis();
        if (!Missed.worthShowing(p.time, now, prefs.getLong("seenShown", 0), p.name, name)) return;
        prefs.edit().putLong("seenShown", p.time).apply();
        String line = Missed.seenLine(Friends.decode(prefs.getString("friends", "")).shown(p.name));
        Diag.add("Someone saw that we tried to talk");
        lastHeard = line;
        buzz();
        postNote(3, line);
        changed();
    }

    // ---- voice messages ----

    private final Object voiceLock = new Object();
    /** What this phone left on the relay that nobody has heard yet, so a second message can be added to it. */
    private byte[] voiceLeft;
    private long voiceLeftAt;
    /** The newest voice message this session has taken in, so a reconnect does not bring it in again. */
    private volatile long lastVoiceAt;
    /** A voice message that arrived while the screen was off; it plays when the app is opened. */
    private volatile Heard pendingVoice;

    /** Keeps what was said on the relay for whoever connects next. Waits for the relay; returns true if it is there. */
    private boolean leaveVoice(byte[] audio) {
        MqttClient c = client;
        Protocol pr = protocol;
        if (c == null || pr == null || !c.isConnected()) return false;
        synchronized (voiceLock) {
            long now = System.currentTimeMillis();
            // Added to one that is still waiting, so the second thing you say does not wipe out the first.
            byte[] all = Voicemail.combine(now - voiceLeftAt < Voicemail.ADD_WINDOW_MS ? voiceLeft : null, audio);
            try {
                MqttMessage m = new MqttMessage(pr.seal(Protocol.VOICE, me, nextSeq(), name, all, all.length, now));
                m.setQos(1);
                m.setRetained(true);
                c.publish(pr.voiceTopic, m);
                voiceLeft = all;
                voiceLeftAt = now;
                Diag.add("Left a voice message for whoever connects next");
                return true;
            } catch (Exception e) {
                Diag.add("Could not leave a voice message: " + e.getClass().getSimpleName());
                return false;
            }
        }
    }

    /** Takes the message off the relay once it has been heard, so it is not kept and not played twice. */
    private void clearVoice() {
        new Thread(() -> {
            MqttClient c = client;
            Protocol pr = protocol;
            if (c == null || pr == null || !c.isConnected()) return;
            try {
                MqttMessage m = new MqttMessage(new byte[0]);
                m.setQos(1);
                m.setRetained(true);
                c.publish(pr.voiceTopic, m);
                Diag.add("Removed the voice message from the relay");
            } catch (Exception e) {
                Diag.add("Could not remove the voice message: " + e.getClass().getSimpleName());
            }
        }, "walkie-voice-clear").start();
    }

    private void receiveVoice(MqttMessage message) {
        Protocol pr = protocol;
        byte[] data = message.getPayload();
        if (pr == null) return;
        if (data.length == 0) { // someone heard it and took it off the relay
            synchronized (voiceLock) {
                voiceLeft = null;
            }
            return;
        }
        Protocol.Packet p = pr.open(data, Voicemail.MAX_PACKET);
        if (p == null || p.type != Protocol.VOICE || !Voicemail.playable(p.audio)) return;
        if (p.sender == me || p.name.equalsIgnoreCase(name)) { // ours, still waiting on the relay: remembered, so a second message can be added to it
            synchronized (voiceLock) {
                voiceLeft = p.audio;
                voiceLeftAt = p.time;
            }
            return;
        }
        long now = System.currentTimeMillis();
        SharedPreferences prefs = getSharedPreferences("walkie", MODE_PRIVATE);
        if (p.time <= lastVoiceAt || !Missed.worthShowing(p.time, now, prefs.getLong("voiceSeen", 0), p.name, name)) return;
        // One that arrives live, from someone we can see is on, was also sent as normal speech.
        if (!message.isRetained() && online().contains(p.name)) return;
        lastVoiceAt = p.time;
        String who = Friends.decode(prefs.getString("friends", "")).shown(p.name);
        Heard h = new Heard();
        h.from = p.sender;
        h.name = who;
        h.at = p.time;
        h.chunks.addAll(Voicemail.chunks(p.audio, CHUNK));
        synchronized (recent) {
            recent.add(0, h);
            if (recent.size() > KEPT_MESSAGES) recent.remove(KEPT_MESSAGES);
        }
        // The note that they tried usually arrived a moment ago, and has already buzzed.
        long missedSeen = prefs.getLong("missedSeen", 0);
        boolean told = missedSeen != 0 && p.time >= missedSeen && p.time - missedSeen < 2 * Missed.REPEAT_MS;
        Diag.add("A voice message was left for us");
        lastHeard = Voicemail.line(who, p.time, now);
        if (!told) buzz();
        if (listener == null || !playVoicemail(h)) {
            postNote(2, lastHeard);
            pendingVoice = h;
        }
        changed();
    }

    /** Plays a voice message that was left for us, and takes it off the relay. False if it could not be played now. */
    private boolean playVoicemail(Heard h) {
        int index;
        synchronized (recent) {
            index = recent.indexOf(h);
        }
        if (index < 0 || muted || inCall() || isQuiet() || !canReplay()) return false;
        replay(index);
        if (!replaying) return false;
        getSystemService(NotificationManager.class).cancel(2); // it is being heard
        getSharedPreferences("walkie", MODE_PRIVATE).edit().putLong("voiceSeen", h.at).apply();
        clearVoice();
        return true;
    }

    void disconnect() {
        if (!running) {
            stopSelf();
            return;
        }
        running = false;
        talking = false;
        Diag.add("Left the channel");
        main.removeCallbacksAndMessages(null);
        MqttClient c = client;
        client = null;
        if (c != null) sayGoodbyeAndClose(c, protocol, name, nextSeq());
        if (player != null) player.interrupt();
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        synchronized (peers) {
            for (Peer peer : peers.values()) peer.gone = true;
        }
        speaker = null;
        replaying = false;
        muted = false;
        notified = "";
        synchronized (recent) {
            recent.clear();
        }
        synchronized (places) {
            places.clear();
        }
        soundOn = false;
        lastHeard = "";
        pendingVoice = null;
        lastVoiceAt = 0;
        synchronized (voiceLock) {
            voiceLeft = null;
        }
        pop = "";
        popUntil = 0;
        level = 0;
        code = "";
        setStatus("Not connected");
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    /** Others drop us from their list at once instead of waiting for us to time out. */
    private void sayGoodbyeAndClose(MqttClient c, Protocol pr, String myName, int number) {
        new Thread(() -> {
            try {
                if (c.isConnected()) {
                    c.publish(pr.topic, pr.seal(Protocol.BYE, me, number, myName, null, 0), 0, false);
                }
            } catch (Exception ignored) {
                // Others will time us out instead.
            }
            close(c);
        }).start();
    }

    private static void close(MqttClient c) {
        try {
            c.disconnectForcibly(500, 1000);
            c.close(true);
        } catch (MqttException ignored) {
            // Already closed.
        }
    }

    private synchronized int nextSeq() {
        return seq++;
    }

    private synchronized void send(byte type, byte[] audio, int length) {
        MqttClient c = client;
        if (c == null || !c.isConnected()) return;
        try {
            byte[] packet = protocol.seal(type, me, nextSeq(), name, audio, length);
            c.publish(protocol.topic, packet, 0, false);
        } catch (Exception e) {
            // A dropped chunk is not worth interrupting a transmission for, but note why.
            if (sendFailures++ % 20 == 0) Diag.add("Could not send: " + e.getClass().getSimpleName());
        }
    }

    private void beacon() {
        if (!running) return;
        if (!warnedNoEcho && joinedAt > 0 && echoCount == 0 && System.currentTimeMillis() - joinedAt > 30_000) {
            warnedNoEcho = true;
            Diag.add("No echo of my own messages after 30 s: the relay may be blocking this channel");
        }
        new Thread(() -> send(Protocol.HERE, null, 0)).start();
        changed();
        main.postDelayed(this::beacon, HERE_EVERY_MS);
    }

    // ---- receiving ----

    private void receive(byte[] data) {
        Protocol pr = protocol;
        if (pr == null) return;
        Protocol.Packet p = pr.open(data);
        if (p == null) {
            if (++unreadableCount == 1 || unreadableCount % 20 == 0) Diag.add("Unreadable message #" + unreadableCount);
            return;
        }
        if (p.sender == me) {
            // The relay hands our own messages back when it is passing messages both ways.
            if (++echoCount == 1) Diag.add("The relay passed my own message back");
            return;
        }
        if (++heardCount == 1) Diag.add("First message from another phone, type " + p.type);

        long now = System.currentTimeMillis();
        if (!Protocol.isFresh(p, now)) {
            if (staleCount++ % 20 == 0) Diag.add("Ignored a message: clock differs by " + (now - p.time) / 1000 + " s");
            lastHeard = "Ignored an old message: check phone clocks";
            changed();
            return;
        }
        boolean newPeer;
        synchronized (peers) {
            Peer peer = peers.get(p.sender);
            newPeer = peer == null;
            if (newPeer) {
                if (peers.size() >= MAX_PEERS) {
                    peers.values().removeIf(old -> old.gone || now - old.seen > GONE_AFTER_MS);
                    if (peers.size() >= MAX_PEERS) return;
                }
                peer = new Peer();
                peers.put(p.sender, peer);
                Diag.add("New person on the channel, now " + peers.size() + " known");
            }
            if (p.seq <= peer.seq) return; // repeated or out of order
            peer.seq = p.seq;
            peer.name = p.name;
            peer.seen = now;
            peer.gone = p.type == Protocol.BYE;
        }
        // Answer a newcomer so they see us without waiting for the next beacon.
        if (newPeer && p.type != Protocol.BYE && now - lastHello >= HELLO_GAP_MS) {
            lastHello = now;
            new Thread(() -> send(Protocol.HERE, null, 0)).start();
        }

        if ((p.type == Protocol.AUDIO || p.type == Protocol.PLACE) && isSilenced(p.name)) {
            changed();
            return;
        }
        if (p.type == Protocol.REACT) {
            String emoji = Fun.reaction(p.audio);
            if (emoji != null && !isSilenced(p.name) && now - lastPop > 300) showPop(p.name, emoji);
            changed();
            return;
        }
        if (p.type == Protocol.PLACE) receivePlace(p, now);

        if (p.type == Protocol.AUDIO) {
            // Buzz once as each message starts, not on every piece of it.
            if (!talking && (p.sender != buzzedFor || now > buzzedUntil)) buzz();
            buzzedFor = p.sender;
            buzzedUntil = now + 3000;
            if (replaying) { // live voice wins over a replay
                replaying = false;
                playQueue.clear();
                speaker = null;
            }
            // One voice at a time: whoever started first keeps the speaker.
            if (speaker != null && speakerId != p.sender && now < speakerUntil) return;
            speakerId = p.sender;
            speakerUntil = now + 800;
            speaker = p.name;
            lastHeard = "Last heard: " + p.name + " at "
                    + DateFormat.getTimeInstance(DateFormat.SHORT).format(new Date(now));
            remember(p, now); // also while we talk, so a missed message can be replayed
            updateNotification("Last heard: " + p.name);
            if (!talking) playQueue.offer(p.audio);
        } else if (p.type == Protocol.END && speakerId == p.sender && speaker != null) {
            buzzedUntil = 0;
            speakerUntil = 0;
            playQueue.offer(new byte[0]);
        }
        changed();
    }

    /** A double tap, as a notification, so the phone's silent and do-not-disturb settings apply. */
    @SuppressWarnings("deprecation")
    private void buzz() {
        Vibrator vibrator = getSystemService(Vibrator.class);
        if (!getSharedPreferences("walkie", MODE_PRIVATE).getBoolean("vibrate", true)
                || vibrator == null || !vibrator.hasVibrator() || inCall() || isQuiet()) {
            return;
        }
        VibrationEffect effect = VibrationEffect.createWaveform(new long[]{0, 70, 90, 70}, -1);
        if (Build.VERSION.SDK_INT >= 33) {
            vibrator.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_NOTIFICATION));
        } else {
            vibrator.vibrate(effect, new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION).build());
        }
    }

    private void playLoop() {
        int min = AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
        AudioTrack track = new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build())
                .setAudioFormat(new AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build())
                .setBufferSizeInBytes(Math.max(min, CHUNK * 2 * 4))
                .build();
        if (Build.VERSION.SDK_INT >= 31) track.setStartThresholdInFrames(CHUNK);
        boolean playing = false;
        int cushion = MIN_CUSHION;
        boolean late = false;
        try {
            while (running) {
                long asked = SystemClock.elapsedRealtime();
                // A voice arriving ends the wait at once. While nothing is playing, there is nothing to look at
                // often, and waking every 0.8 s all day keeps the processor from resting.
                boolean idle = !playing && speaker == null && !replaying;
                byte[] chunk = playQueue.poll(idle ? 5000 : 800, TimeUnit.MILLISECONDS);
                if (chunk == null || chunk.length == 0) {
                    if (playing) {
                        boolean over = chunk != null && !muted && !replaying;
                        boolean clicks = over && radioClicks();
                        if (clicks) { // the "over" sound, played after the voice
                            short[] end = Voice.click(true);
                            track.write(end, 0, end.length);
                        }
                        track.stop(); // plays out whatever is still buffered
                        playing = false;
                        speaker = null;
                        replaying = false;
                        level = 0;
                        if (over && !clicks) beep();
                        duck(false);
                        // Hold more next time if this one stuttered, less if it was smooth.
                        cushion = late ? Math.min(MAX_CUSHION, cushion + 1) : Math.max(MIN_CUSHION, cushion - 1);
                        late = false;
                        changed();
                    } else if (speaker != null && (!replaying || chunk != null)
                            && System.currentTimeMillis() > speakerUntil) {
                        speaker = null;
                        replaying = false;
                        changed();
                    }
                    continue;
                }
                if (!replaying && (muted || inCall() || isQuiet())) continue; // kept for replay
                if (playing) {
                    late |= SystemClock.elapsedRealtime() - asked > 450;
                    play(track, chunk);
                    continue;
                }
                duck(true);
                leveler.reset();
                List<byte[]> head = new ArrayList<>();
                head.add(chunk);
                boolean ended = false;
                long deadline = SystemClock.elapsedRealtime() + cushion * 200L + 100;
                while (head.size() < cushion) {
                    byte[] next = playQueue.poll(deadline - SystemClock.elapsedRealtime(), TimeUnit.MILLISECONDS);
                    if (next == null) break;
                    if (next.length == 0) {
                        ended = true;
                        break;
                    }
                    head.add(next);
                }
                track.play();
                playing = true;
                if (!replaying && radioClicks()) { // the click that opens the channel
                    short[] open = Voice.click(false);
                    track.write(open, 0, open.length);
                }
                for (byte[] part : head) play(track, part);
                if (ended) playQueue.offer(new byte[0]);
            }
        } catch (InterruptedException ignored) {
            // Disconnecting.
        } finally {
            duck(false);
            track.release();
            playQueue.clear();
        }
    }

    private void play(AudioTrack track, byte[] chunk) {
        short[] pcm = new short[chunk.length];
        for (int i = 0; i < chunk.length; i++) pcm[i] = Protocol.decode(chunk[i]);
        if (getSharedPreferences("walkie", MODE_PRIVATE).getBoolean("boost", true)) leveler.apply(pcm);
        level = loudness(chunk, chunk.length);
        changed();
        track.write(pcm, 0, pcm.length);
    }

    /** Turns other audio, such as music, down while a voice is playing. */
    private synchronized void duck(boolean on) {
        AudioManager audio = getSystemService(AudioManager.class);
        if (on && focus == null) {
            focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).build();
            audio.requestAudioFocus(focus);
        } else if (!on && focus != null) {
            audio.abandonAudioFocusRequest(focus);
            focus = null;
        }
    }

    private boolean radioClicks() {
        return getSharedPreferences("walkie", MODE_PRIVATE).getBoolean("radioClicks", true);
    }

    /** The "over" sound on your own phone when you let go of the button. */
    private void ownClick() {
        new Thread(() -> {
            AudioTrack t = null;
            try {
                short[] pcm = Voice.click(true);
                t = new AudioTrack.Builder()
                        .setAudioAttributes(new AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                        .setAudioFormat(new AudioFormat.Builder()
                                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                .setSampleRate(RATE)
                                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                        .setBufferSizeInBytes(Math.max(AudioTrack.getMinBufferSize(RATE,
                                AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT), pcm.length * 2))
                        .build();
                t.play();
                t.write(pcm, 0, pcm.length);
                Thread.sleep(pcm.length * 1000L / RATE + 120);
            } catch (RuntimeException | InterruptedException ignored) {
                // The click is optional.
            } finally {
                if (t != null) t.release();
            }
        }, "walkie-click").start();
    }

    private void beep() throws InterruptedException {
        Thread.sleep(250);
        try {
            ToneGenerator tone = new ToneGenerator(AudioManager.STREAM_MUSIC, 60);
            tone.startTone(ToneGenerator.TONE_PROP_BEEP, 120);
            Thread.sleep(150);
            tone.release();
        } catch (RuntimeException ignored) {
            // Some phones run out of tone generators; the beep is optional.
        }
    }

    private static float rawLoudness(short[] pcm, int length) {
        if (length == 0) return 0;
        long sum = 0;
        for (int i = 0; i < length; i++) sum += Math.abs((int) pcm[i]);
        return Math.min(1f, sum / (float) length / 6000f);
    }

    private static float loudness(byte[] ulaw, int length) {
        if (length == 0) return 0;
        long sum = 0;
        for (int i = 0; i < length; i++) sum += Math.abs(Protocol.decode(ulaw[i]));
        return Math.min(1f, sum / (float) length / 6000f);
    }

    // ---- talking ----

    /** Call only after the microphone permission has been granted. */
    void startTalking() {
        // Your voice takes over from a funny sound that is still going.
        if ((talking && !soundOn) || !isConnected()) return;
        if (inCall()) {
            lastHeard = "You are on a phone call";
            changed();
            return;
        }
        talking = true;
        soundOn = false;
        talkStarted = SystemClock.elapsedRealtime();
        level = 0;
        playQueue.clear();
        if (replaying) {
            replaying = false;
            speaker = null;
        }
        // A quick second press waits for the previous recording to let go of the microphone.
        Thread previous = recorder;
        int turn = ++talkTurn;
        recorder = new Thread(() -> {
            try {
                if (previous != null) previous.join(1000);
            } catch (InterruptedException e) {
                return;
            }
            recordLoop(turn);
        }, "walkie-record");
        recorder.start();
        changed();
    }

    /** Sends one of the funny sounds as if spoken, and plays it here so the sender hears it too. */
    void sendSound(int which) {
        sendFrom(() -> Sounds.make(which));
    }

    /** Sends one of "My clips" the same way, so the others hear it as a voice. */
    void sendClip(int slot) {
        sendFrom(() -> {
            short[] clip = new Clips(new File(getFilesDir(), "clips")).load(slot);
            return clip == null ? new short[0] : clip;
        });
    }

    private void sendFrom(Supplier<short[]> source) {
        if (talking || !isConnected()) return;
        if (inCall()) {
            lastHeard = "You are on a phone call";
            changed();
            return;
        }
        talking = true;
        soundOn = true;
        talkStarted = SystemClock.elapsedRealtime();
        playQueue.clear();
        if (replaying) {
            replaying = false;
            speaker = null;
        }
        Thread previous = recorder;
        int turn = ++talkTurn;
        recorder = new Thread(() -> {
            Voicemail.Tape tape = new Voicemail.Tape();
            try {
                if (previous != null) previous.join(1000);
                short[] pcm = source.get();
                if (pcm.length == 0) return;
                for (int from = 0; from < pcm.length && talking && turn == talkTurn; from += CHUNK) {
                    int n = Math.min(CHUNK, pcm.length - from);
                    byte[] out = new byte[n];
                    for (int i = 0; i < n; i++) out[i] = Protocol.encode(pcm[from + i]);
                    tape.add(out, n);
                    send(Protocol.AUDIO, out, n);
                    playQueue.offer(out);
                    level = loudness(out, n);
                    changed();
                    Thread.sleep(200); // the same pace as speech, which the relay allows
                }
                send(Protocol.END, null, 0);
                playQueue.offer(new byte[0]);
                if (turn == talkTurn) noteSent(false, true, tape);
            } catch (InterruptedException ignored) {
                // Disconnecting.
            } finally {
                if (turn == talkTurn) {
                    talking = false;
                    soundOn = false;
                    level = 0;
                }
                changed();
            }
        }, "walkie-sound");
        recorder.start();
        changed();
    }

    void sendPlace(double latitude, double longitude, float accuracy) {
        byte[] data = Protocol.packPlace(latitude, longitude, accuracy);
        new Thread(() -> send(Protocol.PLACE, data, data.length)).start();
        lastHeard = "Your location was sent";
        changed();
    }

    List<Place> places() {
        synchronized (places) {
            long cutoff = System.currentTimeMillis() - PLACE_LASTS_MS;
            places.removeIf(old -> old.at < cutoff || isSilenced(old.name));
            return new ArrayList<>(places);
        }
    }

    /** People this phone has chosen not to hear. */
    boolean isSilenced(String who) {
        return getSharedPreferences("walkie", MODE_PRIVATE)
                .getStringSet("silenced", Collections.emptySet()).contains(who);
    }

    void setSilenced(String who, boolean on) {
        SharedPreferences p = getSharedPreferences("walkie", MODE_PRIVATE);
        Set<String> all = new HashSet<>(p.getStringSet("silenced", Collections.emptySet()));
        if (on) {
            all.add(who);
        } else {
            all.remove(who);
        }
        p.edit().putStringSet("silenced", all).apply();
        changed();
    }

    private void receivePlace(Protocol.Packet p, long now) {
        double[] at = Protocol.readPlace(p.audio);
        if (at == null) return;
        Place place = new Place();
        place.from = p.sender;
        place.name = p.name;
        place.at = now;
        place.latitude = at[0];
        place.longitude = at[1];
        place.accuracy = (int) Math.round(at[2]);
        synchronized (places) {
            places.removeIf(old -> old.from == p.sender);
            places.add(0, place);
            if (places.size() > KEPT_MESSAGES) places.remove(KEPT_MESSAGES);
        }
        updateNotification(p.name + " shared their location");
        buzz();
    }

    boolean isSendingSound() {
        return talking && soundOn;
    }

    void stopTalking() {
        if (!talking) return;
        soundOn = false;
        talking = false;
        level = 0;
        changed();
    }

    @SuppressLint("MissingPermission")
    private void recordLoop(int turn) {
        AudioRecord mic = null;
        SharedPreferences settings = getSharedPreferences("walkie", MODE_PRIVATE);
        Voice effect = new Voice(settings.getInt("voice", 0));
        boolean sent = false;
        // Only tap-to-talk can be forgotten: hold-to-talk stops when the finger lifts.
        AutoStop quietCheck = settings.getBoolean("tapToTalk", false) && settings.getBoolean("autoStop", true)
                ? new AutoStop() : null;
        boolean wentQuiet = false;
        boolean spoke = false; // an accidental tap on a quiet room should not leave a note
        Voicemail.Tape tape = new Voicemail.Tape(); // what was said, in case nobody is on to hear it
        try {
            int min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
            mic = new AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, RATE,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(min, CHUNK * 4));
            mic.startRecording();
            short[] pcm = new short[CHUNK];
            byte[] out = new byte[CHUNK];
            for (int chunks = 0; talking && turn == talkTurn && chunks < MAX_TALK_CHUNKS; chunks++) {
                int n = mic.read(pcm, 0, CHUNK);
                if (n <= 0) break;
                if (!isConnected()) { // do not let someone keep talking into nothing
                    lastHeard = "Connection lost: not everything was sent";
                    break;
                }
                float raw = rawLoudness(pcm, n); // before any voice effect, which would change it
                if (raw >= AutoStop.SPEECH) spoke = true;
                effect.apply(pcm, n);
                for (int i = 0; i < n; i++) out[i] = Protocol.encode(pcm[i]);
                tape.add(out, n);
                send(Protocol.AUDIO, out, n);
                sent = true;
                level = loudness(out, n);
                changed();
                if (quietCheck != null && quietCheck.shouldStop(raw)) {
                    wentQuiet = true;
                    break;
                }
            }
            send(Protocol.END, null, 0);
        } catch (RuntimeException e) {
            setStatus("Microphone unavailable");
        } finally {
            if (mic != null) mic.release();
            if (sent && turn == talkTurn) noteSent(wentQuiet, spoke, tape);
            if (sent && radioClicks() && turn == talkTurn) ownClick();
            if (turn == talkTurn) {
                talking = false;
                level = 0;
            }
            changed();
        }
    }

    // ---- notification ----

    private Notification buildNotification(String text) {
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("listen", L.t("Listening"), NotificationManager.IMPORTANCE_LOW));
        PendingIntent open = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop = PendingIntent.getService(this, 1,
                new Intent(this, WalkieService.class).setAction(STOP), PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, "listen")
                .setSmallIcon(R.drawable.ic_radio)
                .setColor(Theme.ACCENT)
                .setContentTitle(L.t("Squawk is on"))
                .setContentText(L.t(text))
                .setContentIntent(open)
                .addAction(new Notification.Action.Builder(null, L.t(muted ? "Unmute" : "Mute"),
                        PendingIntent.getService(this, 2, new Intent(this, WalkieService.class).setAction(MUTE),
                                PendingIntent.FLAG_IMMUTABLE)).build())
                .addAction(new Notification.Action.Builder(null, L.t("Disconnect"), stop).build())
                .setVisibility(Notification.VISIBILITY_PRIVATE)
                .setOnlyAlertOnce(true)
                .setOngoing(true)
                .build();
    }

    private void updateNotification(String text) {
        if (!running || text.equals(notified)) return;
        notified = text;
        getSystemService(NotificationManager.class).notify(1, buildNotification(text));
    }

    private void showNotification() {
        Notification n = buildNotification("Listening to your channel");
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        } else {
            startForeground(1, n);
        }
    }
}
