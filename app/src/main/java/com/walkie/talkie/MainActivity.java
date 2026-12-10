package com.walkie.talkie;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class MainActivity extends Activity {
    private static final String[][] FIELDS = {
            {"name", "Your call sign", "e.g. Maverick"},
            {"channel", "Channel name", "e.g. family"},
            {"passphrase", "Channel passphrase", "8 or more characters"},
            {"host", "Relay address", "from your relay's overview page"},
            {"user", "Relay username", ""},
            {"password", "Relay password", ""},
    };

    private final Map<String, EditText> inputs = new LinkedHashMap<>();
    private SharedPreferences prefs;
    private WalkieService service;
    private boolean bound;

    private View setup;
    private View radio;
    private TextView led;
    private TextView channel;
    private TextView status;
    private TextView who;
    private TextView last;
    private TalkButton talk;

    private final ServiceConnection connection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName n, IBinder binder) {
            service = ((WalkieService.Local) binder).service();
            service.setListener(MainActivity.this::refresh);
        }

        @Override
        public void onServiceDisconnected(ComponentName n) {
            service = null;
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("walkie", MODE_PRIVATE);
        setVolumeControlStream(AudioManager.STREAM_MUSIC);

        LinearLayout root = column();
        root.setBackgroundColor(Theme.BACKGROUND);
        if (Build.VERSION.SDK_INT >= 30) {
            root.setOnApplyWindowInsetsListener((v, insets) -> {
                android.graphics.Insets i = insets.getInsets(WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                v.setPadding(i.left, i.top, i.right, i.bottom);
                return insets;
            });
        } else {
            root.setFitsSystemWindows(true);
        }

        setup = buildSetup();
        radio = buildRadio();
        root.addView(setup, new LinearLayout.LayoutParams(-1, -1));
        root.addView(radio, new LinearLayout.LayoutParams(-1, -1));
        setContentView(root);
        show(false);
    }

    // ---- setup screen ----

    private View buildSetup() {
        LinearLayout form = column();
        form.setPadding(dp(20), dp(24), dp(20), dp(24));
        TextView title = text("SQUAWK", 40, Theme.AMBER);
        title.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        title.setLetterSpacing(0.2f);
        form.addView(title);
        form.addView(text("Push to talk, any distance", 15, Theme.MUTED));

        Button paste = button("Paste invite", false);
        paste.setOnClickListener(v -> pasteInvite());
        form.addView(paste, spaced(16));

        for (String[] f : FIELDS) {
            form.addView(text(f[1].toUpperCase(java.util.Locale.ROOT), 12, Theme.MUTED), spaced(10));
            EditText e = new EditText(this);
            e.setHint(f[2]);
            e.setHintTextColor(Theme.OFF);
            e.setTextColor(Theme.TEXT);
            e.setSingleLine(true);
            e.setBackground(box(Theme.PANEL, Theme.EDGE));
            e.setPadding(dp(14), dp(12), dp(14), dp(12));
            e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
            e.setInputType(inputType(f[0], false));
            e.setTypeface(Typeface.DEFAULT); // password fields default to a different font
            e.setId(1000 + inputs.size()); // a stable id lets Android keep typed text across rotation
            if (f[0].equals("name")) e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(20)});
            e.setText(prefs.getString(f[0], ""));
            inputs.put(f[0], e);
            form.addView(e, new LinearLayout.LayoutParams(-1, -2));
        }

        CheckBox reveal = new CheckBox(this);
        reveal.setText("Show passwords");
        reveal.setTextColor(Theme.MUTED);
        reveal.setButtonTintList(ColorStateList.valueOf(Theme.AMBER));
        reveal.setOnCheckedChangeListener((b, on) -> {
            for (String key : new String[]{"passphrase", "password"}) {
                inputs.get(key).setInputType(inputType(key, on));
                inputs.get(key).setTypeface(Typeface.DEFAULT);
            }
        });
        form.addView(reveal, spaced(8));

        Button go = button("CONNECT", true);
        go.setOnClickListener(v -> connect());
        form.addView(go, spaced(16));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(form);
        return scroll;
    }

    private static int inputType(String key, boolean reveal) {
        boolean secret = key.equals("passphrase") || key.equals("password");
        if (secret && !reveal) return InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD;
        if (secret) return InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD;
        if (key.equals("host")) return InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI;
        return InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;
    }

    private void pasteInvite() {
        ClipboardManager clipboard = getSystemService(ClipboardManager.class);
        ClipData clip = clipboard.getPrimaryClip();
        CharSequence copied = clip == null || clip.getItemCount() == 0
                ? null : clip.getItemAt(0).coerceToText(this);
        String[] values = copied == null ? null : Invite.decode(copied.toString());
        if (values == null) {
            toast("Copy an invite message first, then tap Paste invite");
            return;
        }
        for (int i = 0; i < Invite.KEYS.length; i++) inputs.get(Invite.KEYS[i]).setText(values[i]);
        toast("Invite loaded. Add your call sign and connect.");
    }

    private void shareInvite() {
        new AlertDialog.Builder(this)
                .setTitle("Share invite?")
                .setMessage("The invite holds your relay login and channel passphrase. "
                        + "Anyone who gets it can listen and talk, so send it only to people you trust.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Share", (d, w) -> {
                    String[] values = new String[Invite.KEYS.length];
                    for (int i = 0; i < values.length; i++) values[i] = prefs.getString(Invite.KEYS[i], "");
                    Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain")
                            .putExtra(Intent.EXTRA_TEXT, "Join me on Squawk. Copy this whole message, "
                                    + "open the app and tap Paste invite.\n\n" + Invite.encode(values));
                    startActivity(Intent.createChooser(send, "Share invite"));
                })
                .show();
    }

    // ---- radio screen ----

    @SuppressLint("ClickableViewAccessibility")
    private View buildRadio() {
        boolean sideways = getResources().getConfiguration().orientation
                == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        LinearLayout v = column();
        v.setPadding(dp(20), dp(12), dp(20), dp(12));

        LinearLayout panel = column();
        panel.setBackground(box(Theme.PANEL, Theme.EDGE));
        panel.setPadding(dp(16), dp(12), dp(16), dp(12));
        LinearLayout top = new LinearLayout(this);
        led = text("●", 16, Theme.OFF);
        led.setPadding(0, 0, dp(8), 0);
        status = text("", 14, Theme.MUTED);
        status.setTypeface(Typeface.MONOSPACE);
        top.addView(led);
        top.addView(status);
        panel.addView(top);
        channel = text("", 28, Theme.AMBER);
        channel.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        channel.setSingleLine(true);
        panel.addView(channel);
        who = text("", 14, Theme.TEXT);
        who.setMaxLines(3);
        panel.addView(who);
        last = text("", 12, Theme.MUTED);
        panel.addView(last);
        talk = new TalkButton(this);
        talk.setOnTouchListener(this::onTalkTouch);

        LinearLayout bottom = new LinearLayout(this);
        Button invite = button("Share invite", false);
        invite.setOnClickListener(b -> shareInvite());
        Button leave = button("Disconnect", false);
        leave.setOnClickListener(b -> {
            if (service != null) service.disconnect();
            show(false);
        });
        LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(0, -2, 1);
        half.setMarginEnd(dp(8));
        bottom.addView(invite, half);
        bottom.addView(leave, new LinearLayout.LayoutParams(0, -2, 1));

        if (!sideways) {
            v.addView(panel, new LinearLayout.LayoutParams(-1, -2));
            v.addView(talk, new LinearLayout.LayoutParams(-1, 0, 1));
            v.addView(bottom, new LinearLayout.LayoutParams(-1, -2));
            return v;
        }
        v.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout side = column();
        side.addView(panel, new LinearLayout.LayoutParams(-1, -2));
        side.addView(new View(this), new LinearLayout.LayoutParams(-1, 0, 1));
        side.addView(bottom, new LinearLayout.LayoutParams(-1, -2));
        v.addView(side, new LinearLayout.LayoutParams(0, -1, 1));
        v.addView(talk, new LinearLayout.LayoutParams(0, -1, 1));
        return v;
    }

    private boolean onTalkTouch(View view, MotionEvent event) {
        if (service == null) return true;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (!talk.hits(event.getX(), event.getY())) return false;
                if (!hasMic()) {
                    requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 2);
                } else if (service.isConnected()) {
                    talk.setPressed(true);
                    talk.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                    service.startTalking();
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                talk.setPressed(false);
                service.stopTalking();
                refresh();
                break;
            default:
                break;
        }
        return true;
    }

    private void refresh() {
        if (service == null) return;
        show(service.isRunning());
        if (!service.isRunning()) return;

        boolean connected = service.isConnected();
        status.setText(service.status());
        channel.setText(prefs.getString("channel", ""));
        List<String> online = service.online();
        who.setText(online.isEmpty() ? "No one else is on yet" : "Online: " + String.join(", ", online));
        last.setText(service.lastHeard());

        String speaker = service.speaker();
        if (service.isTalking()) {
            long s = service.talkingSeconds();
            talk.show("ON AIR", String.format(java.util.Locale.ROOT, "%d:%02d / 1:00", s / 60, s % 60),
                    Theme.RED, service.level());
            led.setTextColor(Theme.RED);
        } else if (speaker != null) {
            talk.show(speaker, "is talking", Theme.GREEN, service.level());
            led.setTextColor(Theme.GREEN);
        } else if (connected) {
            talk.show("HOLD", "to talk", Theme.AMBER, 0);
            led.setTextColor(Theme.GREEN);
        } else {
            talk.show("WAIT", "", Theme.OFF, 0);
            led.setTextColor(Theme.OFF);
        }
    }

    // ---- connecting ----

    private void connect() {
        SharedPreferences.Editor edit = prefs.edit();
        for (String[] f : FIELDS) {
            EditText input = inputs.get(f[0]);
            String value = input.getText().toString();
            if (!f[0].equals("password") && !f[0].equals("passphrase")) value = value.trim();
            if (value.isEmpty()) {
                toast("Fill in: " + f[1]);
                input.requestFocus();
                return;
            }
            if (f[0].equals("passphrase") && value.length() < 8) {
                toast("The passphrase needs at least 8 characters");
                input.requestFocus();
                return;
            }
            edit.putString(f[0], value);
        }
        edit.apply();

        List<String> needed = new ArrayList<>();
        if (!hasMic()) needed.add(Manifest.permission.RECORD_AUDIO);
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.POST_NOTIFICATIONS);
        }
        if (needed.isEmpty()) {
            start();
        } else {
            requestPermissions(needed.toArray(new String[0]), 1);
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        if (code != 1) return;
        if (hasMic()) {
            start();
        } else {
            toast("Allow the microphone to use Squawk (Settings > Apps > Squawk > Permissions)");
        }
    }

    private void start() {
        startForegroundService(new Intent(this, WalkieService.class));
        show(true);
        status.setText("Connecting...");
        channel.setText(prefs.getString("channel", ""));
        who.setText("");
        last.setText("");
        talk.show("WAIT", "", Theme.OFF, 0);
    }

    private boolean hasMic() {
        return checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    @Override
    protected void onStart() {
        super.onStart();
        bound = bindService(new Intent(this, WalkieService.class), connection, Context.BIND_AUTO_CREATE);
    }

    @Override
    protected void onStop() {
        if (service != null) {
            service.stopTalking();
            service.setListener(null);
        }
        if (bound) unbindService(connection);
        bound = false;
        service = null;
        super.onStop();
    }

    // ---- little view helpers ----

    private void show(boolean on) {
        setup.setVisibility(on ? View.GONE : View.VISIBLE);
        radio.setVisibility(on ? View.VISIBLE : View.GONE);
    }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private TextView text(String value, int size, int color) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setPadding(0, dp(2), 0, dp(2));
        return t;
    }

    private Button button(String label, boolean primary) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(16);
        b.setTextColor(primary ? Theme.BACKGROUND : Theme.AMBER);
        b.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        b.setStateListAnimator(null);
        b.setBackground(primary ? box(Theme.AMBER, Theme.AMBER) : box(Theme.PANEL, Theme.EDGE));
        b.setMinHeight(dp(52));
        b.setGravity(Gravity.CENTER);
        return b;
    }

    private GradientDrawable box(int fill, int edge) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setStroke(dp(1), edge);
        d.setCornerRadius(dp(10));
        return d;
    }

    private LinearLayout.LayoutParams spaced(int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(top);
        return p;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }
}
