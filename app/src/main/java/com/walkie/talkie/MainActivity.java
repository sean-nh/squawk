package com.walkie.talkie;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.ActivityNotFoundException;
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
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class MainActivity extends Activity {
    private static final String[][] FIELDS = {
            {"name", "Your call sign", "e.g. Maverick", "YOU"},
            {"channel", "Channel name (capitals don't matter)", "e.g. family", "CHANNEL"},
            {"passphrase", "Channel passphrase", "12 or more characters", "CHANNEL"},
            {"host", "Relay address", "from your relay's overview page", "RELAY"},
            {"user", "Relay username", "", "RELAY"},
            {"password", "Relay password", "", "RELAY"},
    };
    private static final int[] BADGES = {0xFF3DDC84, 0xFFFFB000, 0xFF35D6F5, 0xFFB794FF, 0xFFFF7AA2, 0xFFE2E86B};

    private final Map<String, EditText> inputs = new LinkedHashMap<>();
    private SharedPreferences prefs;
    private WalkieService service;
    private boolean bound;
    private boolean volumeHeld;

    private View setup;
    private View radio;
    private TextView led;
    private TextView channel;
    private TextView code;
    private TextView status;
    private TextView last;
    private TextView count;
    private LinearLayout roster;
    private ScopeView scope;
    private TalkButton talk;
    private Button replay;
    private Button mute;
    private Boolean shownMuted;
    private final Handler ticker = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            refresh(); // notices things with no event of their own, such as the volume
            ticker.postDelayed(this, 2000);
        }
    };
    private String shownRoster;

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
        prefs = getSharedPreferences("walkie", MODE_PRIVATE);
        int skin = prefs.getInt("skin", 0);
        Theme.use(skin);
        if (skin == 1) setTheme(R.style.Squawk_Ice);
        if (skin == 2) setTheme(R.style.Squawk_Violet);
        super.onCreate(state);
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        getWindow().setStatusBarColor(Theme.BACKGROUND);
        getWindow().setNavigationBarColor(Theme.BACKGROUND);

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
        form.setPadding(dp(20), dp(20), dp(20), dp(24));

        form.addView(new HeroView(this), new LinearLayout.LayoutParams(-1, dp(86)));

        Button paste = button("Paste invite", false);
        paste.setOnClickListener(v -> pasteInvite());
        form.addView(paste, spaced(16));

        LinearLayout card = null;
        String section = "";
        for (String[] f : FIELDS) {
            if (!f[3].equals(section)) {
                section = f[3];
                card = card(form, section);
            }
            card.addView(text(f[1], 12, Theme.MUTED), spaced(8));
            EditText e = new EditText(this);
            e.setHint(f[2]);
            e.setHintTextColor(Theme.OFF);
            e.setTextColor(Theme.TEXT);
            e.setSingleLine(true);
            e.setBackground(box(Theme.BACKGROUND, Theme.EDGE, 10));
            e.setPadding(dp(14), dp(12), dp(14), dp(12));
            e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
            e.setInputType(inputType(f[0], false));
            e.setTypeface(Typeface.DEFAULT); // password fields default to a different font
            e.setId(1000 + inputs.size()); // a stable id lets Android keep typed text across rotation
            if (f[0].equals("name")) e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(20)});
            e.setText(Vault.get(prefs, f[0]));
            inputs.put(f[0], e);
            card.addView(e, new LinearLayout.LayoutParams(-1, -2));
            if (f[0].equals("passphrase")) {
                Button make = button("Make a strong one", false);
                make.setTextSize(13);
                make.setOnClickListener(v -> {
                    inputs.get("passphrase").setText(Safety.newPassphrase(new SecureRandom()));
                    toast("New passphrase made. Send everyone a new invite after you connect.");
                });
                card.addView(make, spaced(8));
            }
        }

        CheckBox reveal = check("Show passwords", false);
        reveal.setOnCheckedChangeListener((b, on) -> {
            if (on) {
                getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
            } else {
                getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
            }
            for (String key : new String[]{"passphrase", "password"}) {
                inputs.get(key).setInputType(inputType(key, on));
                inputs.get(key).setTypeface(Typeface.DEFAULT);
            }
        });
        card.addView(reveal, spaced(8));

        LinearLayout options = card(form, "OPTIONS");
        CheckBox volume = check("Volume-down button talks", prefs.getBoolean("volumeTalk", false));
        volume.setOnCheckedChangeListener((b, on) -> prefs.edit().putBoolean("volumeTalk", on).apply());
        options.addView(volume, spaced(4));
        Button battery = button("Battery settings", false);
        battery.setTextSize(13);
        battery.setOnClickListener(v -> {
            try {
                startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            } catch (ActivityNotFoundException e) {
                toast("Open Settings > Apps > Squawk > Battery");
            }
        });
        options.addView(battery, spaced(8));
        options.addView(text("If messages stop arriving with the screen off, allow Squawk unrestricted battery use.",
                12, Theme.MUTED));
        options.addView(text("Colour", 12, Theme.MUTED), spaced(8));
        LinearLayout skins = new LinearLayout(this);
        for (int i = 0; i < Theme.NAMES.length; i++) {
            int skin = i;
            boolean chosen = prefs.getInt("skin", 0) == i;
            Button b = button((chosen ? "● " : "○ ") + Theme.NAMES[i], false);
            b.setTextSize(13);
            b.setTextColor(Theme.accentOf(i));
            b.setContentDescription(Theme.NAMES[i] + (chosen ? " colour, selected" : " colour"));
            b.setOnClickListener(v -> {
                saveFields();
                prefs.edit().putInt("skin", skin).apply();
                recreate();
            });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1);
            if (i > 0) p.setMarginStart(dp(8));
            skins.addView(b, p);
        }
        options.addView(skins, spaced(4));

        Button go = button("CONNECT", true);
        go.setOnClickListener(v -> connect());
        form.addView(go, spaced(18));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(form);
        return scroll;
    }

    private LinearLayout card(LinearLayout parent, String title) {
        LinearLayout card = column();
        card.setBackground(box(Theme.PANEL, Theme.EDGE, 14));
        card.setPadding(dp(14), dp(10), dp(14), dp(14));
        TextView heading = text(title, 12, Theme.ACCENT);
        heading.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        heading.setLetterSpacing(0.2f);
        card.addView(heading);
        parent.addView(card, spaced(14));
        return card;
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
        if (Build.VERSION.SDK_INT >= 28) {
            clipboard.clearPrimaryClip();
        } else {
            clipboard.setPrimaryClip(ClipData.newPlainText("", ""));
        }
        toast("Invite loaded and cleared from the clipboard. Add your call sign and connect.");
    }

    private void shareInvite() {
        new AlertDialog.Builder(this)
                .setTitle("Share invite?")
                .setMessage("The invite holds your relay login and channel passphrase. "
                        + "Anyone who gets it can listen and talk, so send it only to people you trust.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Share", (d, w) -> {
                    String[] values = new String[Invite.KEYS.length];
                    for (int i = 0; i < values.length; i++) values[i] = Vault.get(prefs, Invite.KEYS[i]);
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
        Configuration config = getResources().getConfiguration();
        boolean sideways = config.orientation == Configuration.ORIENTATION_LANDSCAPE;
        boolean compact = sideways || config.screenHeightDp < 720;
        LinearLayout v = column();
        v.setPadding(dp(18), dp(12), dp(18), dp(12));

        LinearLayout panel = column();
        panel.setBackground(new Screen(getResources().getDisplayMetrics().density));
        panel.setPadding(dp(18), dp(10), dp(18), dp(10));
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        led = fixed("\u25CF", 13, Theme.OFF);
        led.setPadding(0, 0, dp(8), 0);
        status = fixed("", 13, Theme.MUTED);
        status.setTypeface(Typeface.MONOSPACE);
        status.setSingleLine(true);
        status.setEllipsize(TextUtils.TruncateAt.END);
        count = fixed("", 11, Theme.alpha(Theme.ACCENT, 210));
        count.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        top.addView(led);
        top.addView(status, new LinearLayout.LayoutParams(0, -2, 1));
        top.addView(count);
        panel.addView(top);
        channel = fixed("", compact ? 24 : 30, Theme.ACCENT);
        channel.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        channel.setSingleLine(true);
        channel.setEllipsize(TextUtils.TruncateAt.END);
        channel.setShadowLayer(dp(5), 0, 0, Theme.alpha(Theme.ACCENT, 90));
        channel.setPadding(dp(12), dp(2), dp(12), dp(2));
        code = fixed("", 12, Theme.alpha(Theme.ACCENT, 210));
        code.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        code.setGravity(Gravity.END);
        LinearLayout name = new LinearLayout(this);
        name.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams stretch = new LinearLayout.LayoutParams(0, -2, 1);
        stretch.setMarginStart(-dp(12)); // room for the glow around the lettering
        name.addView(channel, stretch);
        name.addView(code);
        panel.addView(name);
        scope = new ScopeView(this);
        panel.addView(scope, new LinearLayout.LayoutParams(-1, dp(compact ? 28 : 46)));
        last = fixed("", 12, Theme.MUTED);
        last.setTypeface(Typeface.MONOSPACE);
        last.setSingleLine(true);
        last.setEllipsize(TextUtils.TruncateAt.END);
        panel.addView(last);

        roster = new LinearLayout(this);
        roster.setGravity(Gravity.CENTER_VERTICAL);
        HorizontalScrollView people = new HorizontalScrollView(this);
        people.setHorizontalScrollBarEnabled(false);
        people.setHorizontalFadingEdgeEnabled(true); // shows there are more people off to the side
        people.setFadingEdgeLength(dp(36));
        people.addView(roster);

        talk = new TalkButton(this);
        talk.setOnTouchListener(this::onTalkTouch);

        LinearLayout bar = new LinearLayout(this);
        replay = tile("Replay", R.drawable.ic_replay, "Replay last message");
        replay.setOnClickListener(b -> {
            if (service != null) service.replay();
        });
        mute = tile("Mute", R.drawable.ic_sound, "Mute incoming voices");
        mute.setOnClickListener(b -> {
            if (service != null) service.setMuted(!service.isMuted());
        });
        Button invite = tile("Invite", R.drawable.ic_invite, "Share invite");
        invite.setFilterTouchesWhenObscured(true);
        invite.setOnClickListener(b -> shareInvite());
        Button leave = tile("Leave", R.drawable.ic_leave, "Disconnect");
        leave.setOnClickListener(b -> {
            if (service != null) service.disconnect();
            show(false);
        });
        for (Button b : new Button[]{replay, mute, invite, leave}) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -1, 1);
            if (b != replay) p.setMarginStart(dp(8));
            bar.addView(b, p);
        }

        if (!sideways) {
            v.addView(panel, new LinearLayout.LayoutParams(-1, -2));
            v.addView(people, spaced(8));
            v.addView(talk, new LinearLayout.LayoutParams(-1, 0, 1));
            v.addView(bar, new LinearLayout.LayoutParams(-1, -2));
            return v;
        }
        // Sideways the left column scrolls if it must, so no control is ever cut off.
        LinearLayout info = column();
        info.addView(panel, new LinearLayout.LayoutParams(-1, -2));
        info.addView(people, spaced(8));
        info.addView(new View(this), new LinearLayout.LayoutParams(-1, 0, 1));
        info.addView(bar, spaced(8));
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(info);
        v.setOrientation(LinearLayout.HORIZONTAL);
        v.addView(scroll, new LinearLayout.LayoutParams(0, -1, 1));
        v.addView(talk, new LinearLayout.LayoutParams(0, -1, 1));
        return v;
    }

    /** Text that grows with the system font setting only so far, so the radio keeps its shape. */
    private TextView fixed(String value, int size, int color) {
        TextView t = text(value, size, color);
        t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, size * fontScale());
        return t;
    }

    private float fontScale() {
        return Math.min(1.25f, getResources().getConfiguration().fontScale);
    }

    private Button tile(String label, int icon, String description) {
        Button b = button(label, false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12 * fontScale());
        b.setSingleLine(true);
        b.setContentDescription(description);
        Drawable d = getDrawable(icon).mutate();
        d.setTint(Theme.ACCENT);
        d.setBounds(0, 0, dp(22), dp(22));
        b.setCompoundDrawables(null, d, null, null);
        b.setCompoundDrawablePadding(dp(2));
        b.setPadding(dp(4), dp(10), dp(4), dp(8));
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(dp(60));
        return b;
    }

    private boolean onTalkTouch(View view, MotionEvent event) {
        if (service == null) return true;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (!talk.hits(event.getX(), event.getY())) return false;
                press();
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                release();
                break;
            default:
                break;
        }
        return true;
    }

    private void press() {
        if (!hasMic()) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 2);
        } else if (service.isConnected()) {
            talk.setPressed(true);
            talk.animate().scaleX(0.97f).scaleY(0.97f).setDuration(80).start();
            talk.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            service.startTalking();
        }
    }

    private void release() {
        talk.setPressed(false);
        talk.animate().scaleX(1f).scaleY(1f).setDuration(120).start();
        if (service == null) return;
        service.stopTalking();
        refresh();
    }

    // Volume-down as a talk key, for use without looking at the screen.
    private boolean volumeTalks(int keyCode) {
        return keyCode == KeyEvent.KEYCODE_VOLUME_DOWN && service != null && service.isRunning()
                && prefs.getBoolean("volumeTalk", false);
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (!volumeTalks(keyCode)) return super.onKeyDown(keyCode, event);
        if (event.getRepeatCount() == 0) {
            volumeHeld = true;
            press();
        }
        return true;
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN && volumeHeld) {
            volumeHeld = false;
            release();
            return true;
        }
        return super.onKeyUp(keyCode, event);
    }

    private void refresh() {
        if (service == null) return;
        show(service.isRunning());
        if (!service.isRunning()) return;

        boolean connected = service.isConnected();
        status.setText(service.status());
        channel.setText(prefs.getString("channel", "").toUpperCase(Locale.getDefault()));
        String heard = service.lastHeard();
        boolean muted = service.isMuted();
        if (muted) {
            heard = "Muted: tap Replay to catch up";
        } else if (getSystemService(AudioManager.class).getStreamVolume(AudioManager.STREAM_MUSIC) == 0) {
            heard = "Media volume is off: turn it up";
        }
        last.setText(heard.isEmpty() ? (connected ? "Standing by" : "") : heard);
        last.setTextColor(muted || heard.startsWith("Media volume") ? Theme.RED : Theme.MUTED);
        showMute(muted);
        List<String> online = service.online();
        count.setText(connected ? (online.size() + 1) + " ON" : "");
        count.setContentDescription((online.size() + 1) + " on this channel, counting you");
        showCode(service.code());
        showRoster(online, service.speaker());
        boolean canReplay = service.canReplay();
        replay.setEnabled(canReplay);
        replay.setAlpha(canReplay ? 1f : 0.4f);

        String speaker = service.speaker();
        int color;
        boolean live = false;
        if (service.isTalking()) {
            long s = service.talkingSeconds();
            color = Theme.RED;
            live = true;
            talk.show("ON AIR", String.format(Locale.ROOT, "%d:%02d / 1:00", s / 60, s % 60),
                    color, service.level(), true);
        } else if (speaker != null) {
            color = Theme.GREEN;
            live = true;
            talk.show(speaker, service.isReplaying() ? "replay" : "is talking", color, service.level(), true);
        } else if (connected) {
            color = Theme.ACCENT;
            talk.show("HOLD", "to talk", color, 0, false);
        } else {
            color = Theme.OFF;
            talk.show("WAIT", "", color, 0, false);
        }
        led.setTextColor(connected ? (live ? color : Theme.GREEN) : Theme.OFF);
        scope.show(color, service.level(), live);
    }

    private void showMute(boolean muted) {
        if (shownMuted != null && shownMuted == muted) return;
        shownMuted = muted;
        Drawable icon = getDrawable(muted ? R.drawable.ic_mute : R.drawable.ic_sound).mutate();
        icon.setTint(muted ? Theme.RED : Theme.ACCENT);
        icon.setBounds(0, 0, dp(22), dp(22));
        mute.setCompoundDrawables(null, icon, null, null);
        mute.setText(muted ? "Muted" : "Mute");
        mute.setTextColor(muted ? Theme.RED : Theme.ACCENT);
        mute.setContentDescription(muted ? "Muted. Tap to hear voices again" : "Mute incoming voices");
    }

    private void showCode(String value) {
        code.setText(value.isEmpty() ? "" : "CODE\n" + value);
        // Spelled out, so a screen reader does not try to say it as a word.
        code.setContentDescription("Channel code " + String.join(" ", value.split("")));
    }

    /** One badge per person on the channel, rebuilt only when something changes. */
    private void showRoster(List<String> online, String speaker) {
        String match = service.code();
        String key = online + "|" + speaker + "|" + match;
        if (key.equals(shownRoster)) return;
        shownRoster = key;
        roster.removeAllViews();
        if (online.isEmpty()) {
            TextView alone = fixed(match.isEmpty() ? "No one else is on yet"
                    : "No one else is on yet.\nTheir code must be " + match + " too.", 13, Theme.MUTED);
            alone.setPadding(dp(4), dp(8), dp(4), dp(8));
            roster.addView(alone);
            return;
        }
        for (String name : online) {
            roster.addView(chip(name, BADGES[Math.floorMod(name.hashCode(), BADGES.length)], name.equals(speaker)));
        }
    }

    private View chip(String name, int color, boolean talking) {
        TextView t = fixed(name, 14, talking ? 0xFF08130C : Theme.TEXT);
        t.setBackground(box(talking ? Theme.GREEN : Theme.PANEL, talking ? Theme.GREEN : Theme.EDGE, 22));
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setCompoundDrawables(new Avatar(name, talking ? Theme.TEXT : color, dp(24)), null, null, null);
        t.setCompoundDrawablePadding(dp(8));
        t.setPadding(dp(5), dp(5), dp(14), dp(5));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
        p.setMarginEnd(dp(8));
        t.setLayoutParams(p);
        return t;
    }

    // ---- connecting ----

    private void saveFields() {
        SharedPreferences.Editor edit = prefs.edit();
        for (Map.Entry<String, EditText> e : inputs.entrySet()) {
            Vault.put(edit, e.getKey(), e.getValue().getText().toString());
        }
        edit.apply();
    }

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
            if (f[0].equals("passphrase") && value.length() < Safety.MIN_PASSPHRASE) {
                toast("The passphrase needs at least " + Safety.MIN_PASSPHRASE + " characters. Tap Make a strong one.");
                input.requestFocus();
                return;
            }
            Vault.put(edit, f[0], value);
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
        channel.setText(prefs.getString("channel", "").toUpperCase(Locale.getDefault()));
        last.setText("");
        count.setText("");
        code.setText("");
        shownRoster = null;
        roster.removeAllViews();
        replay.setEnabled(false);
        replay.setAlpha(0.4f);
        talk.show("WAIT", "", Theme.OFF, 0, false);
        scope.show(Theme.OFF, 0, false);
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
    protected void onResume() {
        super.onResume();
        ticker.postDelayed(tick, 2000);
    }

    @Override
    protected void onPause() {
        ticker.removeCallbacks(tick);
        super.onPause();
    }

    @Override
    protected void onStop() {
        volumeHeld = false;
        if (talk != null) talk.setPressed(false);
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
        View coming = on ? radio : setup;
        if (coming.getVisibility() != View.VISIBLE) {
            coming.setAlpha(0f);
            coming.animate().alpha(1f).setDuration(220).start();
        }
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

    private CheckBox check(String label, boolean on) {
        CheckBox c = new CheckBox(this);
        c.setText(label);
        c.setTextColor(Theme.TEXT);
        c.setButtonTintList(ColorStateList.valueOf(Theme.ACCENT));
        c.setChecked(on);
        return c;
    }

    private Button button(String label, boolean primary) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(15);
        b.setTextColor(primary ? Theme.BACKGROUND : Theme.ACCENT);
        b.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        b.setStateListAnimator(null);
        GradientDrawable face = primary
                ? box(Theme.ACCENT, Theme.ACCENT, 12)
                : box(Theme.PANEL, Theme.EDGE, 12);
        b.setBackground(new RippleDrawable(
                ColorStateList.valueOf(Theme.alpha(primary ? 0xFFFFFFFF : Theme.ACCENT, 70)), face, null));
        b.setMinHeight(dp(50));
        b.setGravity(Gravity.CENTER);
        return b;
    }

    private GradientDrawable box(int fill, int edge, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setStroke(dp(1), edge);
        d.setCornerRadius(dp(radius));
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
