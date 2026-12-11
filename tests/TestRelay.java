import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.ThreadLocalRandom;
import javax.net.ssl.*;

/** Just enough of an MQTT broker (TLS, QoS 0) to test Squawk on one PC. Listens on localhost only. */
public class TestRelay {
    static final Map<Client, Set<String>> clients = new ConcurrentHashMap<>();

    static final class Client {
        String id = "?";
        OutputStream out;
        volatile long lastDue;
        final ScheduledExecutorService queue = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r);
            t.setDaemon(true);
            return t;
        });

        synchronized void send(int header, byte[] body) throws IOException {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            b.write(header);
            int n = body.length;
            do {
                int d = n % 128;
                n /= 128;
                b.write(n > 0 ? d | 128 : d);
            } while (n > 0);
            b.write(body);
            out.write(b.toByteArray());
            out.flush();
        }
    }

    static int jitterMs; // optional second argument: delay deliveries by up to this long

    /** Queues a delivery for later while keeping each client's messages in order, as TCP would. */
    static void deliver(Client to, byte[] body) {
        long due = Math.max(to.lastDue, System.currentTimeMillis() + ThreadLocalRandom.current().nextInt(jitterMs));
        to.lastDue = due;
        to.queue.schedule(() -> {
            try {
                to.send(0x30, body);
            } catch (IOException gone) {
                clients.remove(to);
            }
        }, due - System.currentTimeMillis(), TimeUnit.MILLISECONDS);
    }

    static void log(String s) {
        System.out.println(System.currentTimeMillis() + " " + s);
        System.out.flush();
    }

    public static void main(String[] args) throws Exception {
        if (args.length > 1) jitterMs = Integer.parseInt(args[1]);
        KeyStore ks = KeyStore.getInstance("PKCS12");
        try (InputStream in = new FileInputStream(args[0])) {
            ks.load(in, "testpass".toCharArray());
        }
        KeyManagerFactory kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        kmf.init(ks, "testpass".toCharArray());
        SSLContext ctx = SSLContext.getInstance("TLS");
        ctx.init(kmf.getKeyManagers(), null, null);
        try (SSLServerSocket server = (SSLServerSocket) ctx.getServerSocketFactory()
                .createServerSocket(8883, 50, InetAddress.getByName("127.0.0.1"))) {
            log("LISTENING");
            while (true) {
                SSLSocket s = (SSLSocket) server.accept();
                new Thread(() -> serve(s)).start();
            }
        }
    }

    static void serve(SSLSocket socket) {
        Client c = new Client();
        try (socket) {
            socket.startHandshake();
            List<SNIServerName> sni = ((ExtendedSSLSession) socket.getSession()).getRequestedServerNames();
            String name = sni.isEmpty() ? "none" : ((SNIHostName) sni.get(0)).getAsciiName();
            DataInputStream in = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
            c.out = socket.getOutputStream();
            while (true) {
                int header = in.readUnsignedByte();
                int length = 0, shift = 0, d;
                do {
                    d = in.readUnsignedByte();
                    length += (d & 127) << shift;
                    shift += 7;
                } while ((d & 128) != 0);
                byte[] body = new byte[length];
                in.readFully(body);
                DataInputStream b = new DataInputStream(new ByteArrayInputStream(body));
                int type = header >> 4;
                if (type == 1) { // CONNECT
                    b.readUTF();
                    b.readUnsignedByte();
                    int flags = b.readUnsignedByte();
                    b.readUnsignedShort();
                    c.id = b.readUTF();
                    String user = (flags & 0x80) != 0 ? b.readUTF() : "";
                    String pass = (flags & 0x40) != 0 ? b.readUTF() : "";
                    boolean ok = user.equals("tester") && pass.equals("secret123");
                    log((ok ? "CONNECT " : "REFUSED ") + c.id + " sni=" + name);
                    c.send(0x20, new byte[]{0, (byte) (ok ? 0 : 4)});
                    if (!ok) return;
                    clients.put(c, ConcurrentHashMap.newKeySet());
                } else if (type == 8) { // SUBSCRIBE
                    int id = b.readUnsignedShort();
                    String topic = b.readUTF();
                    clients.get(c).add(topic);
                    log("SUBSCRIBE " + c.id + " " + topic);
                    c.send(0x90, new byte[]{(byte) (id >> 8), (byte) id, 0});
                } else if (type == 3) { // PUBLISH
                    String topic = b.readUTF();
                    log("PUBLISH " + c.id + " " + length);
                    for (Map.Entry<Client, Set<String>> e : clients.entrySet()) {
                        if (e.getValue().contains(topic)) {
                            if (jitterMs > 0) {
                                deliver(e.getKey(), body);
                                continue;
                            }
                            try {
                                e.getKey().send(0x30, body);
                            } catch (IOException gone) {
                                clients.remove(e.getKey());
                            }
                        }
                    }
                } else if (type == 12) { // PINGREQ
                    c.send(0xD0, new byte[0]);
                } else if (type == 14) { // DISCONNECT
                    return;
                }
            }
        } catch (EOFException e) {
            // Client went away.
        } catch (Exception e) {
            log("ERROR " + c.id + " " + e);
        } finally {
            if (clients.remove(c) != null) log("GONE " + c.id);
        }
    }
}
