package com.walkie.talkie;

import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.Locale;

/**
 * A short memory of what the connection did, for the report a person can send.
 * It never holds passwords, keys, names or what anyone said, and it is gone when the app closes.
 */
final class Diag {
    private static final int KEEP = 60;
    private static final ArrayDeque<String> EVENTS = new ArrayDeque<>();

    private Diag() {
    }

    static synchronized void add(String what) {
        String time = new SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(new Date());
        if (what.length() > 160) what = what.substring(0, 160);
        EVENTS.addLast(time + "  " + what);
        while (EVENTS.size() > KEEP) EVENTS.removeFirst();
    }

    static synchronized String events() {
        if (EVENTS.isEmpty()) return "(nothing yet)";
        StringBuilder b = new StringBuilder();
        for (String e : EVENTS) b.append(e).append('\n');
        return b.toString();
    }
}
