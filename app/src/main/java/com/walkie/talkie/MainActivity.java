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
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.location.LocationRequest;
import android.os.CancellationSignal;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Typeface;
import android.os.PowerManager;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.net.Uri;
import android.os.Looper;
import android.os.PersistableBundle;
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
import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

public class MainActivity extends Activity {
    /** Key, label, hint, and the value a new install starts with. */
    private static final String[][] FIELDS = {
            {"name", "Your call sign", "e.g. Maverick", ""},
            {"passphrase", "Family password", "12 or more characters", ""},
            {"channel", "Channel name (capitals don't matter)", "e.g. family", "family"},
            // This family's own relay. Anyone else can replace it under Advanced settings.
            {"host", "Relay address", "from your relay's overview page", "ybf0fa04.aka.us-east-1.emqxsl.com"},
            {"user", "Relay username", "", "radio"},
            {"password", "Relay password", "", ""},
    };
    private static final String APP_LINK = "https://github.com/sean-nh/squawk/releases/latest/download/Squawk.apk";
    private static final int[] BADGES = {0xFF3DDC84, 0xFFFFB000, 0xFF35D6F5, 0xFFB794FF, 0xFFFF7AA2, 0xFFE2E86B};

    private final Map<String, EditText> inputs = new LinkedHashMap<>();
    private CheckBox ownPassword;
    private View advanced;
    private Button advancedToggle;
    private SharedPreferences prefs;
    private WalkieService service;
    private boolean bound;
    private boolean volumeHeld;
    private boolean reportSent; // a report was just shared, so ask about stopping when we come back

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
    private Button sounds;
    private Button whereAmI;
    private Button found;
    private Button upgrade;
    private boolean recording;
    private boolean batteryAsking;
    private boolean tourShowing;
    private static long updateTried;
    private CancellationSignal looking;
    private Boolean shownMuted;
    private Friends friends;
    private TextView popView;
    private String shownPop = "";
    private final List<TextView> reactButtons = new ArrayList<>();
    private LinearLayout savedBox;
    private static final String[] REACTION_NAMES = {"laughing", "thumbs up", "heart", "party", "wave", "fire", "poop"};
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

    private boolean autoTried;
    private static boolean left; // the person chose Leave: do not reconnect by itself
    private Boolean shownSimple;
    private View reactionRow, extrasRow, inviteTile, leaveTile, moreTile;
    private TextView callout;

    private boolean simple() {
        return prefs.getBoolean("simple", false);
    }

    @Override
    protected void onCreate(Bundle state) {
        prefs = getSharedPreferences("walkie", MODE_PRIVATE);
        friends = Friends.decode(prefs.getString("friends", ""));
        L.use(prefs.getInt("lang", 0));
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
        if (state == null) handleJoin(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleJoin(intent);
    }

    /** A squawk://join?k=... link, from the join page: offer to use the password inside it. */
    private void handleJoin(Intent intent) {
        Uri link = intent == null ? null : intent.getData();
        if (link == null || !"squawk".equals(link.getScheme()) || !"join".equals(link.getHost())) return;
        intent.setData(null); // used once, so rotating the phone does not ask again
        String[] got = Invite.fromLink(link.getQueryParameter("k"));
        String key = got == null ? null : got[0];
        String relayKey = got == null ? null : got[1];
        if (key == null) {
            toast("That link is not a valid Squawk invite");
        } else if (service != null && service.isConnected()) {
            toast("Tap Leave first, then tap the link again");
        } else {
            // One prompt: who are you, and join. The name is kept for next time.
            EditText who = new EditText(this);
            who.setHint(L.t("Your name, e.g. Maverick"));
            who.setSingleLine(true);
            who.setInputType(inputType("name", false));
            who.setFilters(new InputFilter[]{new InputFilter.LengthFilter(20)});
            who.setText(inputs.get("name").getText());
            LinearLayout box = column();
            box.setPadding(dp(22), dp(8), dp(22), 0);
            box.addView(who);
            // On a phone that has never been set up, offer the easy version by default.
            CheckBox easy = check("Simple mode: just the big talk button",
                    who.getText().length() == 0 || simple());
            box.addView(easy, spaced(8));
            new Dlg(this)
                    .setTitle("Join this channel?")
                    .setMessage("The link holds the family password. It will replace the one on this phone.")
                    .setView(box)
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Join", (d, w) -> {
                        SharedPreferences.Editor e = prefs.edit().putBoolean("simple", easy.isChecked())
                                .putBoolean("autoConnect", true); // an invite means: open the app and you are on
                        if (easy.isChecked()) e.putBoolean("tapToTalk", true).putBoolean("keepOn", true);
                        e.apply();
                        joinWith(key, who.getText().toString(), relayKey);
                    })
                    .show();
        }
    }

    private void joinWith(String key, String name) {
        joinWith(key, name, null);
    }

    /** relayKey: the password the relay login comes from, when the link comes from a changed password. */
    private void joinWith(String key, String name, String relayKey) {
        left = false;
        key = Safety.familyKey(key);
        // Keep a pairing we already have for this very password (a saved channel); otherwise start clean.
        String base = relayKey != null ? Safety.familyKey(relayKey)
                : Safety.relayBase(Vault.get(prefs, "relay"), key);
        SharedPreferences.Editor pairing = prefs.edit();
        if (base.equals(key)) {
            pairing.remove("relay");
        } else {
            Vault.put(pairing, "relay", Safety.relayPair(key, base));
        }
        pairing.apply();
        ownPassword.setChecked(false); // one password: the relay login comes from it
        inputs.get("passphrase").setText(key);
        inputs.get("name").setText(name.trim());
        show(false);
        if (name.trim().isEmpty()) {
            inputs.get("name").requestFocus();
            toast("Type your name, then tap Connect");
        } else {
            connect();
        }
    }

    // ---- saved channels ----

    private List<Saved.Entry> loadSaved() {
        return Saved.decode(Vault.get(prefs, "saved"));
    }

    private void storeSaved(List<Saved.Entry> list) {
        SharedPreferences.Editor edit = prefs.edit();
        Vault.put(edit, "saved", Saved.encode(list));
        edit.apply();
        refreshSaved();
    }

    /** Rebuilds the list of saved channels: tap one to join, press and hold to delete it. */
    private void refreshSaved() {
        savedBox.removeAllViews();
        List<Saved.Entry> list = loadSaved();
        if (list.isEmpty()) {
            savedBox.addView(text("Save the channels you use, then join any of them with one tap.",
                    12, Theme.MUTED), spaced(0));
        }
        for (Saved.Entry e : list) {
            Button b = button(e.label, false);
            b.setTextSize(14);
            b.setOnClickListener(v -> joinSaved(e));
            b.setOnLongClickListener(v -> {
                new Dlg(this)
                        .setTitle("Delete \"" + e.label + "\"?")
                        .setMessage("It is only removed from this phone.")
                        .setNegativeButton("Cancel", null)
                        .setPositiveButton("Delete", (d, w) -> storeSaved(Saved.without(loadSaved(), e)))
                        .show();
                return true;
            });
            savedBox.addView(b, spaced(8));
        }
        Button save = button("Save this channel", false);
        save.setTextSize(13);
        save.setOnClickListener(v -> askToSave());
        savedBox.addView(save, spaced(8));
        if (!list.isEmpty()) {
            savedBox.addView(text("Press and hold a channel to delete it.", 12, Theme.MUTED), spaced(6));
        }
    }

    private void askToSave() {
        String key = Safety.familyKey(inputs.get("passphrase").getText().toString());
        if (ownPassword.isChecked()) {
            toast("Saved channels need the one-password setup");
            return;
        }
        if (key.length() < Safety.MIN_PASSPHRASE) {
            toast("Type the password first, then save");
            return;
        }
        String channelName = inputs.get("channel").getText().toString().trim();
        if (channelName.isEmpty()) channelName = "family";
        final String chosen = channelName;
        EditText label = new EditText(this);
        label.setSingleLine(true);
        label.setHint(L.t("A name, e.g. Family"));
        label.setFilters(new InputFilter[]{new InputFilter.LengthFilter(Saved.MAX_LABEL)});
        label.setText(chosen);
        label.selectAll();
        LinearLayout box = column();
        box.setPadding(dp(22), dp(8), dp(22), 0);
        box.addView(label);
        new Dlg(this)
                .setTitle("Save this channel")
                .setMessage("The password is kept encrypted on this phone.")
                .setView(box)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Save", (d, w) -> {
                    List<Saved.Entry> list = Saved.with(loadSaved(), label.getText().toString(), chosen, key);
                    if (list == null) {
                        toast("Could not save: give it a name. You can keep up to " + Saved.MAX + ".");
                    } else {
                        storeSaved(list);
                        toast("Saved");
                    }
                })
                .show();
    }

    private void joinSaved(Saved.Entry e) {
        if (service != null && service.isConnected()) {
            toast("Tap Leave first");
            return;
        }
        inputs.get("channel").setText(e.channel);
        joinWith(e.key, inputs.get("name").getText().toString());
    }

    // ---- setup screen ----

    private View buildSetup() {
        LinearLayout form = column();
        form.setPadding(dp(20), dp(20), dp(20), dp(24));
        form.addView(new HeroView(this), new LinearLayout.LayoutParams(-1, dp(86)));

        // What everyone needs: a name and one password.
        LinearLayout you = card(form, "YOU");
        field(you, "name");
        Button dice = button("🎲 Random call sign", false);
        dice.setTextSize(13);
        dice.setOnClickListener(v -> inputs.get("name").setText(CallSign.make(new java.util.Random(), L.isSpanish())));
        you.addView(dice, spaced(8));

        LinearLayout secret = card(form, "PASSWORD");
        TextView label = field(secret, "passphrase");
        TextView note = text("Everyone types the same one. Capitals, spaces and dashes don't matter.",
                12, Theme.MUTED);
        secret.addView(note, spaced(6));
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
        secret.addView(reveal, spaced(8));
        Button make = button("Make a strong one", false);
        make.setTextSize(13);
        make.setOnClickListener(v -> {
            inputs.get("passphrase").setText(Safety.newPassphrase(new SecureRandom()));
            reveal.setChecked(true);
            toast("Write it down: everyone types this same password.");
        });
        secret.addView(make, spaced(8));
        Button single = button("Switch to one password", false);
        single.setTextSize(13);
        secret.addView(single, spaced(8));

        savedBox = card(form, "SAVED CHANNELS");
        refreshSaved();

        Button go = button("CONNECT", true);
        go.setOnClickListener(v -> {
            left = false;
            connect();
        });
        form.addView(go, spaced(18));

        LinearLayout options = card(form, "OPTIONS");
        CheckBox vibrate = check("Vibrate when someone talks", prefs.getBoolean("vibrate", true));
        vibrate.setOnCheckedChangeListener((b, on) -> prefs.edit().putBoolean("vibrate", on).apply());
        options.addView(vibrate, spaced(4));
        CheckBox volume = check("Volume-down or headset button talks", prefs.getBoolean("volumeTalk", false));
        volume.setOnCheckedChangeListener((b, on) -> prefs.edit().putBoolean("volumeTalk", on).apply());
        options.addView(volume, spaced(4));
        CheckBox easy = check("Simple mode: just the big talk button", simple());
        easy.setOnCheckedChangeListener((b, on) -> {
            SharedPreferences.Editor e = prefs.edit().putBoolean("simple", on);
            if (on) e.putBoolean("tapToTalk", true); // no holding: tap, talk, tap
            e.apply();
        });
        options.addView(easy, spaced(4));
        CheckBox wide = check("Simple mode: the whole area around the button talks", prefs.getBoolean("easyTap", true));
        wide.setOnCheckedChangeListener((b, on) -> prefs.edit().putBoolean("easyTap", on).apply());
        options.addView(wide, spaced(4));
        CheckBox auto = check("Connect by itself when I open Squawk", prefs.getBoolean("autoConnect", false));
        auto.setOnCheckedChangeListener((b, on) -> prefs.edit().putBoolean("autoConnect", on).apply());
        options.addView(auto, spaced(4));
        CheckBox stayOn = check("Keep the screen on while Squawk is open", prefs.getBoolean("keepOn", false));
        stayOn.setOnCheckedChangeListener((b, on) -> {
            prefs.edit().putBoolean("keepOn", on).apply();
            applyKeepOn();
        });
        options.addView(stayOn, spaced(4));
        CheckBox tap = check("Tap to start and stop talking", tapToTalk());
        tap.setOnCheckedChangeListener((b, on) -> prefs.edit().putBoolean("tapToTalk", on).apply());
        options.addView(tap, spaced(4));
        CheckBox autoStop = check("Stop by itself if I forget to tap again", prefs.getBoolean("autoStop", true));
        autoStop.setOnCheckedChangeListener((b, on) -> prefs.edit().putBoolean("autoStop", on).apply());
        options.addView(autoStop, spaced(4));
        CheckBox leaveVoice = check("Leave a voice message when nobody is on", prefs.getBoolean("voicemail", true));
        leaveVoice.setOnCheckedChangeListener((b, on) -> prefs.edit().putBoolean("voicemail", on).apply());
        options.addView(leaveVoice, spaced(4));
        CheckBox boost = check("Boost quiet voices", prefs.getBoolean("boost", true));
        boost.setOnCheckedChangeListener((b, on) -> prefs.edit().putBoolean("boost", on).apply());
        options.addView(boost, spaced(4));
        CheckBox funny = check("Funny sounds button", prefs.getBoolean("funnySounds", true));
        funny.setOnCheckedChangeListener((b, on) -> prefs.edit().putBoolean("funnySounds", on).apply());
        options.addView(funny, spaced(4));
        CheckBox rude = check("Include rude sounds", prefs.getBoolean("rudeSounds", true));
        rude.setOnCheckedChangeListener((b, on) -> prefs.edit().putBoolean("rudeSounds", on).apply());
        options.addView(rude, spaced(4));
        CheckBox clicks = check("Radio clicks when a voice starts and ends", prefs.getBoolean("radioClicks", true));
        clicks.setOnCheckedChangeListener((b, on) -> prefs.edit().putBoolean("radioClicks", on).apply());
        options.addView(clicks, spaced(4));
        Button voice = button("", false);
        voice.setTextSize(13);
        voice.setText(L.t("My voice") + ": " + L.t(Voice.NAMES[prefs.getInt("voice", 0)]));
        voice.setOnClickListener(v -> {
            int next = (prefs.getInt("voice", 0) + 1) % Voice.NAMES.length;
            prefs.edit().putInt("voice", next).apply();
            voice.setText(L.t("My voice") + ": " + L.t(Voice.NAMES[next]));
        });
        options.addView(voice, spaced(8));
        options.addView(text("Tap to try the next voice. Others hear it when you talk. Your own phone stays normal.",
                12, Theme.MUTED));
        Button quiet = button("", false);
        quiet.setTextSize(13);
        quiet.setText(L.t("Quiet hours") + ": " + L.t(Quiet.label(prefs.getInt("quiet", 0))));
        quiet.setOnClickListener(v -> {
            int next = (prefs.getInt("quiet", 0) + 1) % Quiet.CHOICES;
            prefs.edit().putInt("quiet", next).apply();
            quiet.setText(L.t("Quiet hours") + ": " + L.t(Quiet.label(next)));
        });
        options.addView(quiet, spaced(8));
        options.addView(text("Quiet hours: voices from others are kept for Replay and nothing buzzes.",
                12, Theme.MUTED));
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
        int lang = prefs.getInt("lang", 0);
        Button language = button("", false);
        language.setText("Language / Idioma: " + (lang == L.ENGLISH ? "English" : lang == L.SPANISH ? "Español" : L.t("Automatic")));
        language.setTextSize(13);
        language.setOnClickListener(v -> {
            saveFields();
            prefs.edit().putInt("lang", (prefs.getInt("lang", 0) + 1) % 3).apply();
            recreate();
        });
        options.addView(language, spaced(8));
        options.addView(text("Colour", 12, Theme.MUTED), spaced(8));
        LinearLayout skins = new LinearLayout(this);
        for (int i = 0; i < Theme.NAMES.length; i++) {
            int skin = i;
            boolean chosen = prefs.getInt("skin", 0) == i;
            Button b = button((chosen ? "● " : "○ ") + L.t(Theme.NAMES[i]), false);
            b.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13 * fontScale()); // names must not break mid-word
            b.setSingleLine(true);
            b.setPadding(dp(2), dp(10), dp(2), dp(10));
            b.setTextColor(Theme.accentOf(i));
            b.setContentDescription(L.t(Theme.NAMES[i] + (chosen ? " colour, selected" : " colour")));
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
        String version = "";
        try {
            version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException ignored) {
            // An app can always find itself.
        }
        Button update = button("Get the latest version", false);
        update.setTextSize(13);
        update.setOnClickListener(v -> showUpdateSteps());
        options.addView(update, spaced(8));
        CheckBox checkNew = check("Tell me when a newer Squawk is ready", prefs.getBoolean("checkUpdates", true));
        checkNew.setOnCheckedChangeListener((b, on) -> {
            prefs.edit().putBoolean("checkUpdates", on).apply();
            if (on) checkForUpdate();
            showUpgrade();
        });
        options.addView(checkNew, spaced(4));
        Button joke = button("Joke of the day", false);
        joke.setTextSize(13);
        joke.setOnClickListener(v -> showJoke((int) today()));
        options.addView(joke, spaced(8));
        Button privacy = button("Privacy", false);
        privacy.setTextSize(13);
        privacy.setOnClickListener(v -> showPrivacy());
        options.addView(privacy, spaced(8));
        Button forget = button("Forget the people I have met", false);
        forget.setTextSize(13);
        forget.setOnClickListener(v -> new Dlg(this)
                .setTitle("Forget everyone?")
                .setMessage("Removes the list of people and their pictures from this phone. They come back as you meet them again.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Forget", (d, w) -> {
                    friends = new Friends();
                    saveFriends();
                    shownRoster = null;
                    toast("Forgotten");
                })
                .show());
        options.addView(forget, spaced(8));
        Button soundCheck = button("Check my sound", false);
        soundCheck.setTextSize(13);
        soundCheck.setOnClickListener(v -> showSoundCheck());
        options.addView(soundCheck, spaced(8));
        Button report = button("Send a report", false);
        report.setTextSize(13);
        report.setOnClickListener(v -> askReport());
        options.addView(report, spaced(8));
        options.addView(text("You have version " + version + ". Long-press Replay for recent messages.",
                12, Theme.MUTED), spaced(4));

        advancedToggle = button("Advanced settings", false);
        advancedToggle.setTextSize(13);
        advancedToggle.setOnClickListener(v -> showAdvanced(advanced.getVisibility() != View.VISIBLE));
        form.addView(advancedToggle, spaced(14));

        LinearLayout more = column();
        advanced = more;
        Button paste = button("Paste invite", false);
        paste.setOnClickListener(v -> pasteInvite());
        more.addView(paste, spaced(14));
        field(card(more, "CHANNEL"), "channel");
        LinearLayout relay = card(more, "RELAY");
        field(relay, "host");
        field(relay, "user");
        ownPassword = check("Separate relay password", Vault.ownRelayPassword(prefs));
        ownPassword.setId(2000 + inputs.size());
        relay.addView(ownPassword, spaced(8));
        LinearLayout separate = column();
        field(separate, "password");
        relay.addView(separate);
        LinearLayout owner = column();
        Button copy = button("Copy relay password", false);
        copy.setTextSize(13);
        copy.setOnClickListener(v -> copyRelayPassword());
        owner.addView(copy, spaced(8));
        owner.addView(text("Only for whoever runs the relay: set the relay login's password to this, once.",
                12, Theme.MUTED), spaced(4));
        relay.addView(owner);
        form.addView(more);

        Runnable arrange = () -> {
            boolean own = ownPassword.isChecked();
            label.setText(L.t(own ? "Channel passphrase" : "Family password"));
            note.setVisibility(own ? View.GONE : View.VISIBLE);
            single.setVisibility(own ? View.VISIBLE : View.GONE);
            separate.setVisibility(own ? View.VISIBLE : View.GONE);
            owner.setVisibility(own ? View.GONE : View.VISIBLE);
        };
        ownPassword.setOnCheckedChangeListener((b, on) -> arrange.run());
        single.setOnClickListener(v -> {
            ownPassword.setChecked(false);
            inputs.get("passphrase").setText("");
            inputs.get("passphrase").requestFocus();
            toast("Type the family password everyone will use");
        });
        arrange.run();
        showAdvanced(false);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(form);
        return scroll;
    }

    private void showAdvanced(boolean open) {
        advanced.setVisibility(open ? View.VISIBLE : View.GONE);
        advancedToggle.setText(L.t(open ? "Hide advanced settings" : "Advanced settings"));
    }

    /** Adds a labelled box to a card and returns the label. */
    private TextView field(LinearLayout into, String key) {
        String[] f = null;
        for (String[] each : FIELDS) {
            if (each[0].equals(key)) f = each;
        }
        TextView label = text(f[1], 12, Theme.MUTED);
        into.addView(label, spaced(8));
        EditText e = new EditText(this);
        e.setHint(L.t(f[2]));
        e.setHintTextColor(Theme.OFF);
        e.setTextColor(Theme.TEXT);
        e.setSingleLine(true);
        e.setBackground(box(Theme.BACKGROUND, Theme.EDGE, 10));
        e.setPadding(dp(14), dp(12), dp(14), dp(12));
        e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        e.setInputType(inputType(key, false));
        e.setTypeface(Typeface.DEFAULT); // password fields default to a different font
        e.setId(1000 + inputs.size()); // a stable id lets Android keep typed text across rotation
        if (key.equals("name")) e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(20)});
        String saved = Vault.get(prefs, key);
        e.setText(saved.isEmpty() ? f[3] : saved);
        inputs.put(key, e);
        into.addView(e, new LinearLayout.LayoutParams(-1, -2));
        return label;
    }

    /** For setting up the relay: it is given a password made from the family one, never that one. */
    private void copyRelayPassword() {
        String typed = inputs.get("passphrase").getText().toString();
        if (Safety.familyKey(typed).length() < Safety.MIN_PASSPHRASE) {
            toast("First enter a password of " + Safety.MIN_PASSPHRASE + " or more characters");
            return;
        }
        new Thread(() -> {
            try {
                ClipData clip = ClipData.newPlainText("Relay password", Safety.relayPassword(typed));
                PersistableBundle hide = new PersistableBundle();
                hide.putBoolean("android.content.extra.IS_SENSITIVE", true);
                clip.getDescription().setExtras(hide);
                runOnUiThread(() -> {
                    getSystemService(ClipboardManager.class).setPrimaryClip(clip);
                    toast("Relay password copied. Paste it into your relay's login.");
                });
            } catch (GeneralSecurityException e) {
                runOnUiThread(() -> toast("This phone could not make the relay password"));
            }
        }).start();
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
        ownPassword.setChecked(true); // an invite carries both passwords
        if (Build.VERSION.SDK_INT >= 28) {
            clipboard.clearPrimaryClip();
        } else {
            clipboard.setPrimaryClip(ClipData.newPlainText("", ""));
        }
        toast("Invite loaded. Add your name and connect.");
    }

    private void shareInvite() {
        boolean own = Vault.ownRelayPassword(prefs);
        boolean standard = true;
        for (String[] f : FIELDS) {
            if (!f[3].isEmpty()) standard &= prefs.getString(f[0], "").equalsIgnoreCase(f[3]);
        }
        String family = Safety.familyKey(Vault.get(prefs, "passphrase"));
        if (!own && standard && family.length() >= Safety.MIN_PASSPHRASE) {
            new Dlg(this)
                    .setTitle("Share join link?")
                    .setMessage("Friends tap the link and are in, with nothing to type. The link holds the "
                            + "family password, so send it only to people you trust.")
                    .setNegativeButton("Cancel", null)
                    .setNeutralButton("New password", (d, w) -> askNewPassword())
                    .setPositiveButton("Share", (d, w) -> share("Join me on Squawk! Tap this link, "
                            + "it helps you install the app and sets up the password for you:\n\n"
                            + Invite.joinLink(family, Safety.relayBase(Vault.get(prefs, "relay"), family))))
                    .show();
            return;
        }
        if (!own && standard) { // no password yet: just the app
            share("Join me on Squawk.\n1. Install it: " + APP_LINK + "\n2. Enter your name and our family password.");
            return;
        }
        new Dlg(this)
                .setTitle("Share invite?")
                .setMessage("The invite holds your relay login and channel passphrase. "
                        + "Anyone who gets it can listen and talk, so send it only to people you trust.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Share", (d, w) -> new Thread(() -> {
                    String[] values = new String[Invite.KEYS.length];
                    for (int i = 0; i < values.length; i++) values[i] = Vault.get(prefs, Invite.KEYS[i]);
                    if (!own) {
                        try {
                            for (int i = 0; i < values.length; i++) {
                                if (Invite.KEYS[i].equals("password")) {
                                    String typed = Safety.familyKey(Vault.get(prefs, "passphrase"));
                                    values[i] = Safety.relayPassword(Safety.relayBase(Vault.get(prefs, "relay"), typed));
                                } else if (Invite.KEYS[i].equals("passphrase")) {
                                    values[i] = Safety.familyKey(values[i]);
                                }
                            }
                        } catch (GeneralSecurityException e) {
                            return;
                        }
                    }
                    String invite = "Join me on Squawk. Copy this whole message, open the app, "
                            + "tap Advanced settings, then Paste invite.\n\n" + Invite.encode(values);
                    runOnUiThread(() -> share(invite));
                }).start())
                .show();
    }

    private void share(String message) {
        Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, L.t(message));
        startActivity(Intent.createChooser(send, L.t("Share invite")));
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
        last.setOnClickListener(tap -> askReport()); // a tap here sends a report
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
            if (service != null) service.replay(0);
        });
        replay.setOnLongClickListener(b -> pickMessage());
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

        sounds = button("Funny sounds", false);
        sounds.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13 * fontScale());
        sounds.setOnClickListener(b -> pickSound());
        whereAmI = button("Send location", false);
        whereAmI.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13 * fontScale());
        whereAmI.setOnClickListener(b -> askToSendPlace());
        LinearLayout extras = new LinearLayout(this);
        extras.addView(sounds, new LinearLayout.LayoutParams(0, -1, 1));
        LinearLayout.LayoutParams second = new LinearLayout.LayoutParams(0, -1, 1);
        second.setMarginStart(dp(8));
        extras.addView(whereAmI, second);
        found = button("", true);
        found.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13 * fontScale());
        found.setVisibility(View.GONE);
        found.setOnClickListener(b -> pickPlace());
        upgrade = button("", true);
        upgrade.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13 * fontScale());
        upgrade.setVisibility(View.GONE);
        upgrade.setOnClickListener(b -> showUpdateSteps());
        upgrade.setOnLongClickListener(b -> { // hold to hide it until the next version
            prefs.edit().putString("hiddenFor", prefs.getString("newest", "")).apply();
            showUpgrade();
            toast("Hidden until the next version");
            return true;
        });

        LinearLayout reactions = buildReactions(compact ? 36 : 46);
        reactionRow = reactions;
        extrasRow = extras;
        inviteTile = invite;
        leaveTile = leave;
        callout = new TextView(this);
        callout.setGravity(Gravity.CENTER);
        callout.setTextColor(Theme.GREEN);
        callout.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        callout.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 26 * Math.min(1.6f, getResources().getConfiguration().fontScale));
        callout.setPadding(0, dp(6), 0, dp(6));
        callout.setVisibility(View.GONE);
        Button more = button("More", false);
        more.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18 * fontScale());
        more.setMinHeight(dp(64));
        more.setVisibility(View.GONE);
        more.setOnClickListener(b -> showMore());
        moreTile = more;
        LinearLayout.LayoutParams morePlace = new LinearLayout.LayoutParams(0, -1, 1);
        morePlace.setMarginStart(dp(8));
        bar.addView(more, morePlace);
        if (!sideways) {
            v.addView(panel, new LinearLayout.LayoutParams(-1, -2));
            v.addView(people, spaced(8));
            v.addView(found, spaced(6));
            v.addView(upgrade, spaced(6));
            v.addView(callout, new LinearLayout.LayoutParams(-1, -2));
            v.addView(talk, new LinearLayout.LayoutParams(-1, 0, 1));
            LinearLayout.LayoutParams above = new LinearLayout.LayoutParams(-1, -2);
            above.bottomMargin = dp(8);
            LinearLayout.LayoutParams reactSpace = new LinearLayout.LayoutParams(-1, -2);
            reactSpace.topMargin = dp(6);
            reactSpace.bottomMargin = dp(8);
            v.addView(reactions, reactSpace);
            v.addView(extras, above);
            v.addView(bar, new LinearLayout.LayoutParams(-1, -2));
            return withPop(v);
        }
        // Sideways the left column scrolls if it must, so no control is ever cut off.
        LinearLayout info = column();
        info.addView(panel, new LinearLayout.LayoutParams(-1, -2));
        info.addView(people, spaced(8));
        info.addView(found, spaced(6));
        info.addView(upgrade, spaced(6));
        info.addView(callout, new LinearLayout.LayoutParams(-1, -2));
        info.addView(new View(this), new LinearLayout.LayoutParams(-1, 0, 1));
        info.addView(bar, spaced(8));
        info.addView(reactions, spaced(8));
        info.addView(extras, spaced(8)); // last: if anything has to scroll, it is this
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(info);
        v.setOrientation(LinearLayout.HORIZONTAL);
        v.addView(scroll, new LinearLayout.LayoutParams(0, -1, 1));
        v.addView(talk, new LinearLayout.LayoutParams(0, -1, 1));
        return withPop(v);
    }

    /** A row of emoji that anyone on the channel sees pop up for a moment. */
    private LinearLayout buildReactions(int heightDp) {
        LinearLayout row = new LinearLayout(this);
        reactButtons.clear();
        for (int i = 0; i < Fun.REACTIONS.length; i++) {
            final int which = i;
            TextView r = new TextView(this);
            r.setText(Fun.REACTIONS[i]);
            r.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 22);
            r.setGravity(Gravity.CENTER);
            r.setBackground(box(Theme.PANEL, Theme.EDGE, 14));
            r.setContentDescription(L.t("Send reaction: " + REACTION_NAMES[i]));
            r.setOnClickListener(b -> {
                if (service != null) service.sendReaction(which);
            });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(heightDp), 1);
            if (i > 0) p.setMarginStart(dp(6));
            row.addView(r, p);
            reactButtons.add(r);
        }
        return row;
    }

    /** Lays the big reaction emoji over the radio screen. */
    private View withPop(View radioScreen) {
        popView = new TextView(this);
        popView.setGravity(Gravity.CENTER);
        popView.setTextColor(Theme.TEXT);
        popView.setShadowLayer(dp(8), 0, 0, 0xFF000000);
        popView.setBackground(box(0xD0101410, 0x00000000, 32)); // so the name stays readable over the button
        popView.setPadding(dp(26), dp(10), dp(26), dp(14));
        popView.setVisibility(View.GONE);
        popView.setClickable(false);
        android.widget.FrameLayout frame = new android.widget.FrameLayout(this);
        frame.addView(radioScreen, new android.widget.FrameLayout.LayoutParams(-1, -1));
        frame.addView(popView, new android.widget.FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        return frame;
    }

    private void showPop(String pop) {
        if (popView == null) return;
        if (pop.isEmpty()) {
            popView.setVisibility(View.GONE);
            shownPop = "";
            return;
        }
        if (!pop.equals(shownPop)) {
            shownPop = pop;
            int cut = pop.indexOf('\n');
            android.text.SpannableString s = new android.text.SpannableString(pop);
            s.setSpan(new android.text.style.AbsoluteSizeSpan(90, true), 0, cut, 0);
            s.setSpan(new android.text.style.AbsoluteSizeSpan(18, true), cut, pop.length(), 0);
            popView.setText(s);
        }
        popView.setVisibility(View.VISIBLE);
    }

    // ---- location ----

    private void askToSilence(String name) {
        if (service == null) return;
        boolean quiet = service.isSilenced(name);
        new Dlg(this)
                .setTitle(quiet ? "Hear " + name + " again?" : "Silence " + name + "?")
                .setMessage(quiet ? "Their voice and location will come through again."
                        : "Only on this phone. You will not hear them or get their location.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton(quiet ? "Hear them" : "Silence", (d, w) -> {
                    if (service != null) service.setSilenced(name, !quiet);
                })
                .show();
    }

    private void askToSendPlace() {
        boolean fine = checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
        boolean rough = checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
        if (!fine && !rough) {
            requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION}, 3);
            return;
        }
        new Dlg(this)
                .setTitle("Send your location?")
                .setMessage("Everyone on the channel gets where you are right now, once. "
                        + "Squawk does not keep following you.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Send", (d, w) -> findAndSend())
                .show();
    }

    @SuppressLint("MissingPermission") // asked for in askToSendPlace
    @SuppressWarnings("deprecation")
    private void findAndSend() {
        LocationManager lm = getSystemService(LocationManager.class);
        String provider = null;
        for (String each : new String[]{"fused", LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER}) {
            boolean precise = each.equals(LocationManager.GPS_PROVIDER)
                    && checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                    != PackageManager.PERMISSION_GRANTED;
            if (!precise && lm.getAllProviders().contains(each) && lm.isProviderEnabled(each)) {
                provider = each;
                break;
            }
        }
        if (provider == null) {
            toast("Turn on Location, then try again");
            return;
        }
        CancellationSignal search = new CancellationSignal();
        looking = search;
        refresh();
        Consumer<Location> done = where -> {
            if (looking != search) return;
            looking = null;
            if (where == null || service == null || !service.isConnected()) {
                toast("Could not send your location. Try again outdoors.");
            } else {
                service.sendPlace(where.getLatitude(), where.getLongitude(), where.getAccuracy());
            }
            refresh();
        };
        if (Build.VERSION.SDK_INT >= 31) {
            // Ask for the best fix: someone may be driving to it.
            LocationRequest best = new LocationRequest.Builder(0)
                    .setQuality(LocationRequest.QUALITY_HIGH_ACCURACY).setDurationMillis(25_000).build();
            lm.getCurrentLocation(provider, best, search, getMainExecutor(), done::accept);
        } else if (Build.VERSION.SDK_INT >= 30) {
            lm.getCurrentLocation(provider, search, getMainExecutor(), done::accept);
        } else {
            lm.requestSingleUpdate(provider, new LocationListener() {
                @Override
                public void onLocationChanged(Location where) {
                    done.accept(where);
                }

                @Override
                public void onStatusChanged(String p, int status, Bundle extras) {
                }

                @Override
                public void onProviderEnabled(String p) {
                }

                @Override
                public void onProviderDisabled(String p) {
                }
            }, Looper.getMainLooper());
        }
        ticker.postDelayed(() -> { // give up rather than search for ever
            if (looking != search) return;
            done.accept(null);
            search.cancel();
        }, 25_000);
    }

    private void pickPlace() {
        if (service == null) return;
        List<WalkieService.Place> places = service.places();
        if (places.size() == 1) {
            openPlace(places.get(0));
        } else if (!places.isEmpty()) {
            String[] lines = new String[places.size()];
            for (int i = 0; i < lines.length; i++) lines[i] = describe(places.get(i));
            new Dlg(this)
                    .setTitle("Shared locations")
                    .setItems(lines, (d, which) -> openPlace(places.get(which)))
                    .setNegativeButton("Cancel", null)
                    .show();
        }
    }

    private static String describe(WalkieService.Place place) {
        long minutes = (System.currentTimeMillis() - place.at) / 60_000;
        return place.name + (minutes < 1 ? L.t(", just now") : L.t(", " + minutes + " min ago"))
                + (place.accuracy > 0 ? L.t(" (within " + place.accuracy + " m)") : "");
    }

    private void openPlace(WalkieService.Place place) {
        // Built from numbers only, so nothing a sender types can end up in the link.
        String at = String.format(Locale.ROOT, "%.6f,%.6f", place.latitude, place.longitude);
        new Dlg(this)
                .setTitle(describe(place))
                .setItems(new String[]{"Drive there in Waze", "Open in another maps app"}, (d, which) -> view(
                        which == 0 ? "https://waze.com/ul?ll=" + at + "&navigate=yes" : "geo:" + at + "?q=" + at))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void view(String link) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(link)));
        } catch (ActivityNotFoundException e) {
            toast("No app on this phone can open that");
        }
    }

    /** Shown once, the first time someone connects. */
    private void showTour() {
        prefs.edit().putBoolean("toured", true).apply();
        tourShowing = true;
        new Dlg(this)
                .setTitle("You are on the air")
                .setMessage("Hold the big button and talk. Let go to send. Everyone with the same channel code "
                        + "hears you.\n\nInvite sends a link that sets up a friend.\nFunny sounds and Send location "
                        + "are below the button.\nLeave disconnects.\n\nIf something looks wrong, tap the small "
                        + "status line to send a report.")
                .setPositiveButton("Got it", null)
                .setOnDismissListener(d -> {
                    tourShowing = false;
                    askBattery(); // the next thing, once this is out of the way
                })
                .show();
    }

    /**
     * Android stops background apps from using the network when the screen has been off for a while,
     * so messages would stop arriving. This asks once, with one tap, to let Squawk keep running.
     */
    private void askBattery() {
        if (batteryAsking || prefs.getBoolean("batteryAsked", false) || isFinishing() || isDestroyed()) return;
        PowerManager power = getSystemService(PowerManager.class);
        if (power == null || power.isIgnoringBatteryOptimizations(getPackageName())) {
            prefs.edit().putBoolean("batteryAsked", true).apply();
            return;
        }
        batteryAsking = true;
        new Dlg(this)
                .setTitle("Keep Squawk listening")
                .setMessage("To hear your friends while the screen is off, allow Squawk to run in the background. "
                        + "Tap Continue, then Allow.")
                .setNegativeButton("Not now", null)
                .setPositiveButton("Continue", (d, w) -> {
                    try {
                        startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                Uri.parse("package:" + getPackageName())));
                    } catch (ActivityNotFoundException | SecurityException e) {
                        try {
                            startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
                        } catch (ActivityNotFoundException ignored) {
                            toast("Open Settings > Apps > Squawk > Battery");
                        }
                    }
                })
                .setOnDismissListener(d -> {
                    batteryAsking = false;
                    prefs.edit().putBoolean("batteryAsked", true).apply(); // only ever asked once
                })
                .show();
    }

    // ---- report ----

    /** Tap the status line on the radio screen, or Send a report under Options. */
    private void askReport() {
        new Dlg(this)
                .setTitle("Send a report?")
                .setMessage("It lists the app version, your phone model, the connection status, how many people "
                        + "and messages were seen, and a short log of connection events. It has no passwords, "
                        + "no voices and no locations. A screenshot of this screen can be added. You choose "
                        + "who gets it.")
                .setPositiveButton("With screenshot", (d, w) -> sendReport(true))
                .setNeutralButton("Text only", (d, w) -> sendReport(false))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private String reportText() {
        StringBuilder b = new StringBuilder("Squawk report\n");
        b.append("Version: ").append(appVersion()).append('\n');
        b.append("Phone: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
                .append(", Android ").append(Build.VERSION.RELEASE).append(" (API ").append(Build.VERSION.SDK_INT)
                .append(")\n");
        b.append("Time: ").append(new java.util.Date()).append('\n');
        b.append("Password mode: ").append(Vault.ownRelayPassword(prefs) ? "separate relay password" : "one password")
                .append('\n');
        PowerManager pm = getSystemService(PowerManager.class);
        b.append("Unrestricted battery: ").append(pm.isIgnoringBatteryOptimizations(getPackageName())).append('\n');
        if (service != null && service.isRunning()) {
            b.append("Status: ").append(service.status()).append('\n');
            b.append("Channel code: ").append(service.code()).append('\n');
            b.append("People on, counting me: ").append(service.online().size() + 1).append('\n');
            b.append("Messages: ").append(service.diagnostic()).append('\n');
        } else {
            b.append("Status: not connected\n");
        }
        b.append("\nEvents:\n").append(Diag.events());
        return b.toString();
    }

    private void sendReport(boolean withScreenshot) {
        String text = reportText();
        Bitmap bitmap = withScreenshot ? picture() : null;
        if (withScreenshot && bitmap == null) toast("Could not take a screenshot, sending text only");
        if (bitmap == null) {
            share(text, null);
            return;
        }
        // Writing the file can be slow, so keep it off the screen's thread.
        new Thread(() -> {
            Uri shot = save(bitmap);
            runOnUiThread(() -> {
                if (shot == null) toast("Could not take a screenshot, sending text only");
                share(text, shot);
            });
        }, "report").start();
    }

    private void share(String text, Uri shot) {
        Intent send = new Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_TEXT, text)
                .putExtra(Intent.EXTRA_SUBJECT, "Squawk report");
        send.setType("text/plain");
        if (shot != null) {
            send.setType("image/png").putExtra(Intent.EXTRA_STREAM, shot)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            send.setClipData(ClipData.newRawUri("", shot));
        }
        reportSent = true;
        startActivity(Intent.createChooser(send, L.t("Send report")));
    }

    /** A picture of this screen. */
    private Bitmap picture() {
        try {
            View root = getWindow().getDecorView();
            if (root.getWidth() <= 0 || root.getHeight() <= 0) return null;
            Bitmap bitmap = Bitmap.createBitmap(root.getWidth(), root.getHeight(), Bitmap.Config.ARGB_8888);
            root.draw(new Canvas(bitmap));
            return bitmap;
        } catch (RuntimeException | OutOfMemoryError e) {
            return null;
        }
    }

    /** Kept in our own cache folder and handed to the share sheet through ReportProvider. */
    private Uri save(Bitmap bitmap) {
        try {
            java.io.File dir = ReportProvider.folder(this);
            if (!dir.isDirectory() && !dir.mkdirs()) return null;
            try (java.io.FileOutputStream out = new java.io.FileOutputStream(new java.io.File(dir, "squawk.png"))) {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
            }
            return Uri.parse("content://" + ReportProvider.AUTHORITY + "/squawk.png");
        } catch (java.io.IOException e) {
            return null;
        }
    }

    private void showPrivacy() {
        new Dlg(this)
                .setTitle("How Squawk treats your privacy")
                .setMessage("Voices, call signs and locations are encrypted on your phone. Only people with the "
                        + "same password can read them.\n\nThe relay that passes messages on can see your internet "
                        + "address and when you talk, not what you say or where you are.\n\nYour location is sent "
                        + "only when you tap Send location and confirm.\n\nNothing you hear is recorded to storage. The last "
                        + "few messages stay in memory until you leave. The only recordings kept are the clips you "
                        + "make yourself in My clips.\n\nThe call signs you meet, the pictures you "
                        + "give them and the channels you save are kept on this phone only. Options > Forget the "
                        + "people I have met clears the list.\n\nA report is sent only when you tap Send a "
                        + "report and pick where it goes.\n\nMy clips are kept only on this phone, and sent "
                        + "only when you tap one.\n\nIf you talk when nobody else is on, a small encrypted note "
                        + "that you tried is left on the relay, so the next person to connect can be told. "
                        + "The relay cannot read it, and the next note replaces it. When they see it, a note goes "
                        + "back to you the same way.\n\nIt also keeps what you said, up to 20 seconds, encrypted on the "
                        + "relay. It is removed as soon as the other person hears it. You can turn this off in "
                        + "Options.\n\nSquawk asks GitHub now and then which version is newest. "
                        + "Nothing about you is sent. You can turn it off in Options.\n\nAnyone with the password can listen, talk "
                        + "and use any name. Share it only with people you trust.")
                .setPositiveButton("OK", null)
                .show();
    }

    private boolean pickMessage() {
        if (service == null || !service.canReplay()) return false;
        List<String> lines = service.history();
        new Dlg(this)
                .setTitle("Recent messages")
                .setItems(lines.toArray(new String[0]), (dialog, which) -> {
                    // A message that arrived meanwhile has pushed the others down.
                    int now = service == null ? -1 : service.history().indexOf(lines.get(which));
                    if (now >= 0) service.replay(now);
                })
                .setNegativeButton("Cancel", null)
                .show();
        return true;
    }

    /** Simple mode: the whole dark area around the button talks, not only the circle. */
    private boolean easyTap() {
        return simple() && prefs.getBoolean("easyTap", true);
    }

    private boolean tapToTalk() {
        return prefs.getBoolean("tapToTalk", false);
    }

    private void pickSound() {
        int count = prefs.getBoolean("rudeSounds", true) ? Sounds.NAMES.length : Sounds.FIRST_RUDE;
        String[] items = new String[count + 1];
        items[0] = "🎙 My clips...";
        System.arraycopy(Sounds.NAMES, 0, items, 1, count);
        new Dlg(this)
                .setTitle("Send a sound to everyone")
                .setItems(items, (dialog, which) -> {
                    if (which == 0) {
                        showClips();
                    } else if (service != null) {
                        service.sendSound(which - 1);
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    // ---- my clips ----

    private Clips clips() {
        return new Clips(new java.io.File(getFilesDir(), "clips"));
    }

    private void showClips() {
        Clips clips = clips();
        List<Integer> slots = clips.slots();
        List<String> items = new ArrayList<>();
        for (int slot : slots) items.add("▶ " + clips.name(slot));
        items.add(slots.size() >= Clips.MAX ? "Clips are full: delete some to record more" : "● Record a new clip (3 seconds)");
        if (!slots.isEmpty()) items.add("Delete clips...");
        new Dlg(this)
                .setTitle("My clips")
                .setItems(items.toArray(new String[0]), (dialog, which) -> {
                    if (which < slots.size()) {
                        if (service != null) service.sendClip(slots.get(which));
                    } else if (which == slots.size()) {
                        if (slots.size() >= Clips.MAX) {
                            toast("Clips are full: delete some first");
                        } else {
                            recordClip();
                        }
                    } else {
                        deleteClips();
                    }
                })
                .setNegativeButton("Close", null)
                .show();
    }

    /** Pick one clip to delete, or all of them. */
    private void deleteClips() {
        Clips clips = clips();
        List<Integer> slots = clips.slots();
        List<String> items = new ArrayList<>();
        for (int slot : slots) items.add(clips.name(slot));
        items.add("Delete all of them");
        new Dlg(this)
                .setTitle("Delete which clip?")
                .setItems(items.toArray(new String[0]), (dialog, which) -> {
                    if (which < slots.size()) {
                        clips().delete(slots.get(which));
                        toast("Clip deleted");
                    } else {
                        new Dlg(this)
                                .setTitle("Delete all your clips?")
                                .setMessage("They are only on this phone. This cannot be undone.")
                                .setNegativeButton("Cancel", null)
                                .setPositiveButton("Delete", (d, w) -> {
                                    clips().deleteAll();
                                    toast("Clips deleted");
                                })
                                .show();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** After recording: give the clip a name, so it is easy to find among the others. */
    private void askClipName(int slot) {
        EditText name = new EditText(this);
        name.setSingleLine(true);
        name.setHint(L.t("A name, e.g. Big laugh"));
        name.setFilters(new InputFilter[]{new InputFilter.LengthFilter(Clips.NAME_MAX)});
        LinearLayout box = column();
        box.setPadding(dp(22), dp(8), dp(22), 0);
        box.addView(name);
        AlertDialog dialog = new Dlg(this)
                .setTitle("Name your clip")
                .setView(box)
                .setNegativeButton("Skip", null)
                .setNeutralButton("Listen", null)
                .setPositiveButton("Save", (d, w) -> {
                    clips().setName(slot, name.getText().toString());
                    toast("Saved");
                })
                .show();
        // Listen plays it back here and keeps the dialog open.
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> Preview.play(clips().load(slot)));
    }

    /** Records three seconds from the microphone and keeps it as a clip. */
    @SuppressLint("MissingPermission")
    private void recordClip() {
        if (!hasMic()) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 2);
            toast("Allow the microphone, then try again");
            return;
        }
        if (recording || (service != null && service.isTalking())) return;
        recording = true;
        AlertDialog box = new Dlg(this)
                .setTitle("Recording...")
                .setMessage("Say something fun. It stops by itself after 3 seconds.")
                .setCancelable(false)
                .show();
        new Thread(() -> {
            short[] pcm = new short[Clips.SECONDS * Clips.RATE];
            int got = 0;
            android.media.AudioRecord mic = null;
            try {
                int min = android.media.AudioRecord.getMinBufferSize(Clips.RATE,
                        android.media.AudioFormat.CHANNEL_IN_MONO, android.media.AudioFormat.ENCODING_PCM_16BIT);
                mic = new android.media.AudioRecord(android.media.MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                        Clips.RATE, android.media.AudioFormat.CHANNEL_IN_MONO,
                        android.media.AudioFormat.ENCODING_PCM_16BIT, Math.max(min, Clips.RATE));
                mic.startRecording();
                while (got < pcm.length) {
                    int n = mic.read(pcm, got, pcm.length - got);
                    if (n <= 0) break;
                    got += n;
                }
            } catch (RuntimeException e) {
                got = 0;
            } finally {
                if (mic != null) mic.release();
            }
            int length = got;
            runOnUiThread(() -> {
                recording = false;
                if (!isDestroyed()) box.dismiss();
                if (length < Clips.RATE / 2) {
                    toast("The microphone did not work. Try again");
                    return;
                }
                int slot = clips().save(pcm, length);
                if (slot == Clips.SILENT) {
                    toast("That was too quiet. Try again, closer to the microphone");
                } else if (slot == Clips.FULL) {
                    toast("Could not save: clips are full");
                } else {
                    askClipName(slot);
                }
            });
        }, "squawk-clip").start();
    }

    // ---- jokes ----

    private void showJoke(int number) {
        new Dlg(this)
                .setTitle("Joke of the day")
                .setMessage(Jokes.get(number, L.isSpanish()))
                .setPositiveButton("Another one", (d, w) -> showJoke(new java.util.Random().nextInt(1000)))
                .setNegativeButton("Close", null)
                .show();
    }

    // ---- newer version ----

    private void openLatest() {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(APP_LINK)));
        } catch (ActivityNotFoundException e) {
            toast("Install a web browser to get the latest version");
        }
    }

    /** The steps for putting a new version on, in plain words, before sending anyone to the download. */
    private void showUpdateSteps() {
        new Dlg(this)
                .setTitle("Update Squawk")
                .setMessage("1. Tap Download.\n"
                        + "2. When it has finished, open the file called Squawk.apk from the notification, "
                        + "or from the Downloads app.\n"
                        + "3. If Android asks, allow installs from this browser, then tap Install.\n"
                        + "4. Open Squawk again. Your name, password and friends stay.")
                .setPositiveButton("Download", (d, w) -> openLatest())
                .setNegativeButton("Cancel", null)
                .show();
    }

    // ---- what's new ----

    private boolean newsChecked;

    /** After an update, shows what changed, once. A brand new install has just seen the tour instead. */
    private void maybeShowNews() {
        if (newsChecked || tourShowing || batteryAsking || isFinishing() || isDestroyed()) return;
        newsChecked = true;
        String version = appVersion();
        String seen = prefs.getString("seenVersion", "");
        boolean usedBefore = prefs.getBoolean("toured", false);
        prefs.edit().putString("seenVersion", version).apply();
        if (!WhatsNew.shouldShow(seen, version, usedBefore)) return;
        new Dlg(this)
                .setTitle("What's new in " + version)
                .setMessage(WhatsNew.notes(version))
                .setPositiveButton("Got it", null)
                .show();
    }

    // ---- check my sound ----

    /** A live microphone meter and a test tone, so it is quick to tell what is wrong. */
    @SuppressLint("MissingPermission")
    private void showSoundCheck() {
        if (recording || (service != null && service.isTalking())) {
            toast("Finish talking first");
            return;
        }
        if (!hasMic()) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 2);
            toast("Allow the microphone, then try again");
            return;
        }
        AudioManager audio = getSystemService(AudioManager.class);
        LinearLayout box = column();
        box.setPadding(dp(22), dp(8), dp(22), 0);
        TextView meter = text(SoundCheck.meter(0), 22, Theme.ACCENT);
        meter.setTypeface(android.graphics.Typeface.MONOSPACE);
        meter.setPadding(0, dp(6), 0, dp(6));
        TextView verdict = text("Say something. The bars should move.", 14, Theme.TEXT);
        TextView volume = text(SoundCheck.volumeLine(audio.getStreamVolume(AudioManager.STREAM_MUSIC),
                audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)), 13, Theme.MUTED);
        TextView link = text(service == null ? "Not connected" : service.status(), 13, Theme.MUTED);
        box.addView(meter);
        box.addView(verdict);
        box.addView(text("Speaker: tap Play a tone. You should hear a beep.", 13, Theme.MUTED), spaced(10));
        box.addView(volume);
        box.addView(link);
        recording = true;
        final boolean[] open = {true};
        AlertDialog dialog = new Dlg(this)
                .setTitle("Check my sound")
                .setView(box)
                .setPositiveButton("Close", null)
                .setNeutralButton("Play a tone", null)
                .setOnDismissListener(d -> open[0] = false)
                .show();
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
            Preview.play(SoundCheck.tone(800, 600));
            volume.setText(L.t(SoundCheck.volumeLine(audio.getStreamVolume(AudioManager.STREAM_MUSIC),
                    audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC))));
        });
        new Thread(() -> {
            android.media.AudioRecord mic = null;
            float peak = 0;
            int pieces = 0;
            try {
                int min = android.media.AudioRecord.getMinBufferSize(SoundCheck.RATE,
                        android.media.AudioFormat.CHANNEL_IN_MONO, android.media.AudioFormat.ENCODING_PCM_16BIT);
                mic = new android.media.AudioRecord(android.media.MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                        SoundCheck.RATE, android.media.AudioFormat.CHANNEL_IN_MONO,
                        android.media.AudioFormat.ENCODING_PCM_16BIT, Math.max(min, SoundCheck.RATE));
                mic.startRecording();
                short[] pcm = new short[SoundCheck.RATE / 10]; // a tenth of a second at a time
                while (open[0] && !isDestroyed()) {
                    int n = mic.read(pcm, 0, pcm.length);
                    if (n <= 0) break;
                    float level = SoundCheck.level(pcm, n);
                    peak = Math.max(peak, level);
                    pieces++;
                    String bars = SoundCheck.meter(SoundCheck.bars(level));
                    float seenPeak = peak;
                    boolean enough = pieces >= 15; // a second and a half
                    runOnUiThread(() -> {
                        meter.setText(bars);
                        if (enough) verdict.setText(L.t(SoundCheck.verdict(seenPeak)));
                    });
                }
            } catch (RuntimeException e) {
                runOnUiThread(() -> verdict.setText(L.t("The microphone did not work. Try again")));
            } finally {
                if (mic != null) mic.release();
                runOnUiThread(() -> recording = false);
            }
        }, "squawk-soundcheck").start();
    }

    /** Shows the "newer Squawk" button when the last check found a higher version than this one. */
    private void showUpgrade() {
        if (upgrade == null) return;
        String newest = prefs.getString("newest", "");
        boolean show = prefs.getBoolean("checkUpdates", true) && Update.isNewer(newest, appVersion())
                && !newest.equals(prefs.getString("hiddenFor", ""));
        upgrade.setVisibility(show ? View.VISIBLE : View.GONE);
        if (show) upgrade.setText(L.t("Squawk " + newest + " is ready: tap to get it"));
    }

    /** Asks GitHub which release is newest, at most every twelve hours. Nothing about you is sent. */
    private void checkForUpdate() {
        long now = System.currentTimeMillis();
        if (!prefs.getBoolean("checkUpdates", true) || now - updateTried < 10 * 60 * 1000L
                || now - prefs.getLong("updateChecked", 0) < 12 * 3600 * 1000L) {
            return;
        }
        updateTried = now;
        new Thread(() -> {
            java.net.HttpURLConnection c = null;
            try {
                c = (java.net.HttpURLConnection) new java.net.URL(
                        "https://api.github.com/repos/sean-nh/squawk/releases/latest").openConnection();
                c.setConnectTimeout(6000);
                c.setReadTimeout(6000);
                c.setRequestProperty("Accept", "application/vnd.github+json");
                c.setRequestProperty("User-Agent", "Squawk");
                if (c.getResponseCode() != 200) return;
                java.io.ByteArrayOutputStream body = new java.io.ByteArrayOutputStream();
                try (java.io.InputStream in = c.getInputStream()) {
                    byte[] buf = new byte[4096];
                    int n;
                    while ((n = in.read(buf)) > 0 && body.size() < 200_000) body.write(buf, 0, n);
                }
                String latest = Update.latest(body.toString("UTF-8"));
                if (latest.isEmpty()) return;
                prefs.edit().putString("newest", latest).putLong("updateChecked", System.currentTimeMillis()).apply();
                runOnUiThread(() -> {
                    if (!isDestroyed()) showUpgrade();
                });
            } catch (java.io.IOException | RuntimeException ignored) {
                // No internet right now: try again later.
            } finally {
                if (c != null) c.disconnect();
            }
        }, "squawk-update").start();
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
        b.setContentDescription(L.t(description));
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
                if (!easyTap() && !talk.hits(event.getX(), event.getY())) return false;
                if (tapToTalk() && service.isTalking() && !service.isSendingSound()) {
                    release();
                } else {
                    press();
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (!tapToTalk()) {
                    release();
                } else {
                    talk.setPressed(false);
                    talk.animate().scaleX(1f).scaleY(1f).setDuration(120).start();
                }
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
        return (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_HEADSETHOOK)
                && service != null && service.isRunning()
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
        if ((keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_HEADSETHOOK) && volumeHeld) {
            volumeHeld = false;
            release();
            return true;
        }
        return super.onKeyUp(keyCode, event);
    }

    private String appVersion() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            return "";
        }
    }

    private void refresh() {
        if (service == null) return;
        applySimple();
        if (!service.isRunning() && prefs.getBoolean("autoConnect", false) && !autoTried && !left
                && inputs.get("name").getText().length() > 0
                && inputs.get("passphrase").getText().length() > 0) {
            autoTried = true; // opening the app is enough: it connects by itself
            connect();
            return;
        }
        show(service.isRunning());
        if (!service.isRunning()) return;

        boolean connected = service.isConnected();
        if (connected && !prefs.getBoolean("toured", false)) {
            showTour();
        } else if (connected && !tourShowing) {
            askBattery();
        }
        status.setText(L.t(service.status()));
        channel.setText(prefs.getString("channel", "").toUpperCase(Locale.getDefault()));
        String heard = service.lastHeard();
        boolean muted = service.isMuted();
        if (muted) {
            heard = simple() ? "Muted: tap Mute to hear again" : "Muted: tap Replay to catch up";
        } else if (service.isQuiet() && (heard.isEmpty() || heard.startsWith("Last heard"))) {
            heard = simple() ? "Quiet hours: tap More, then Replay, to hear" : "Quiet hours: tap Replay to catch up";
        } else if (getSystemService(AudioManager.class).getStreamVolume(AudioManager.STREAM_MUSIC) == 0) {
            heard = "Media volume is off: turn it up";
        }
        String idle = simple() ? (tapToTalk() ? "Ready. Tap the big button, talk, then tap again."
                : "Ready. Hold the big button and talk.")
                : "Standing by (v" + appVersion() + ", " + service.diagnostic() + ")";
        int streak = streakNow();
        if (streak >= 2 && heard.isEmpty() && connected) {
            String days = "🔥 " + streak + (simple() ? " days in a row" : "d");
            idle = simple() ? idle + "\n" + days : days + " · " + idle;
        }
        last.setText(L.t(heard.isEmpty() ? (connected ? idle : "") : nicked(heard)));
        last.setTextColor(muted || heard.startsWith("Media volume") ? Theme.RED : Theme.MUTED);
        showMute(muted);
        showUpgrade();
        List<String> online = service.online();
        if (connected && !online.isEmpty()) bumpStreak();
        count.setText(connected ? L.t((online.size() + 1) + " ON") : "");
        count.setContentDescription(L.t((online.size() + 1) + " on this channel, counting you"));
        showCode(service.code());
        showRoster(online, service.speaker());
        sounds.setVisibility(prefs.getBoolean("funnySounds", true) ? View.VISIBLE : View.GONE);
        boolean canSend = connected && !service.isTalking();
        sounds.setEnabled(canSend);
        sounds.setAlpha(canSend ? 1f : 0.4f);
        for (TextView r : reactButtons) {
            r.setEnabled(canSend);
            r.setAlpha(canSend ? 1f : 0.4f);
        }
        showPop(service.pop());
        String talker = service.speaker();
        boolean bigName = simple() && talker != null && !service.isTalking();
        callout.setVisibility(bigName ? View.VISIBLE : View.GONE);
        if (bigName) {
            String shownTalker = friends.shown(talker);
            callout.setText(service.isReplaying() ? L.t("Replay") + ": " + shownTalker : shownTalker + " " + L.t("is talking"));
        }
        whereAmI.setEnabled(connected && looking == null);
        whereAmI.setAlpha(connected && looking == null ? 1f : 0.4f);
        whereAmI.setText(L.t(looking == null ? "Send location" : "Finding you..."));
        List<WalkieService.Place> places = service.places();
        found.setVisibility(places.isEmpty() ? View.GONE : View.VISIBLE);
        if (!places.isEmpty()) found.setText(L.t(places.get(0).name + "'s location: open"));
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
            talk.show(L.t("ON AIR"), String.format(Locale.ROOT, "%d:%02d / 1:00", s / 60, s % 60),
                    color, service.level(), true);
        } else if (speaker != null) {
            color = Theme.GREEN;
            live = true;
            talk.show(friends.shown(speaker), L.t(service.isReplaying() ? "replay" : "is talking"), color, service.level(), true);
        } else if (connected) {
            color = Theme.ACCENT;
            talk.show(L.t(tapToTalk() ? "TAP" : "HOLD"), L.t("to talk"), color, 0, false);
        } else {
            color = Theme.OFF;
            talk.show(L.t("WAIT"), "", color, 0, false);
        }
        led.setTextColor(connected ? (live ? color : Theme.GREEN) : Theme.OFF);
        scope.show(color, service.level(), live);
    }

    private long today() {
        long now = System.currentTimeMillis();
        return Streak.day(now, java.util.TimeZone.getDefault().getOffset(now));
    }

    /** Counts today if someone else is on the channel with us. Kept on this phone only. */
    private void bumpStreak() {
        long lastDay = prefs.getLong("streakDay", 0);
        int count = prefs.getInt("streak", 0);
        long[] next = Streak.next(lastDay, count, today());
        if (next[0] != lastDay || next[1] != count) {
            prefs.edit().putLong("streakDay", next[0]).putInt("streak", (int) next[1]).apply();
        }
    }

    /** Days in a row, if today already counts; otherwise 0. */
    private int streakNow() {
        return prefs.getLong("streakDay", 0) == today() ? prefs.getInt("streak", 0) : 0;
    }

    /** Simple mode: the big button, who is on, Mute and a More menu. Nothing else. */
    private void applySimple() {
        boolean on = simple();
        if (shownSimple != null && shownSimple == on) return;
        shownSimple = on;
        int rest = on ? View.GONE : View.VISIBLE;
        reactionRow.setVisibility(rest);
        extrasRow.setVisibility(rest);
        replay.setVisibility(rest);
        inviteTile.setVisibility(rest);
        leaveTile.setVisibility(rest);
        moreTile.setVisibility(on ? View.VISIBLE : View.GONE);
        mute.setMinHeight(dp(on ? 64 : 60));
        mute.setTextSize(TypedValue.COMPLEX_UNIT_DIP, (on ? 18 : 12) * fontScale());
        last.setTextSize(TypedValue.COMPLEX_UNIT_DIP, (on ? 17 : 12) * fontScale());
        last.setSingleLine(!on);
        status.setTextSize(TypedValue.COMPLEX_UNIT_DIP, (on ? 16 : 13) * fontScale());
    }

    /** For a phone propped up on a table: the screen stays lit, so the big button is always there. */
    private void applyKeepOn() {
        if (prefs.getBoolean("keepOn", false)) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
    }

    /** "Last heard: Pipi at 2:31 AM" with the nickname given to Pipi, if there is one. */
    private String nicked(String heard) {
        String lead = "Last heard: ";
        int at = heard.lastIndexOf(" at ");
        if (!heard.startsWith(lead) || at < lead.length()) return heard;
        String who = heard.substring(lead.length(), at);
        String shown = friends.shown(who);
        return shown.equals(who) ? heard : lead + shown + heard.substring(at);
    }

    private void showMore() {
        String[] items = {"Replay last message", "Invite a friend", "New password for everyone",
                "Joke of the day", "Check my sound", "Send a report", "Stop and leave", "Turn off Simple mode"};
        new Dlg(this)
                .setTitle("More")
                .setItems(items, (dialog, which) -> {
                    if (which == 0 && service != null) service.replay(0);
                    if (which == 1) shareInvite();
                    if (which == 2) askNewPassword();
                    if (which == 3) showJoke((int) today());
                    if (which == 4) showSoundCheck();
                    if (which == 5) askReport();
                    if (which == 6) askLeave();
                    if (which == 7) prefs.edit().putBoolean("simple", false).apply();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    /**
     * A new password for everyone: also how to remove someone. Only people who get the new link stay.
     * The relay login keeps coming from the old password, so the relay still lets everyone in.
     */
    private void askNewPassword() {
        if (service == null || !service.isConnected()) {
            toast("Connect first, then make a new password");
            return;
        }
        if (Vault.ownRelayPassword(prefs)) {
            toast("With a separate relay password, type a new passphrase on the setup screen and tell everyone");
            return;
        }
        new Dlg(this)
                .setTitle("New password for everyone?")
                .setMessage("This makes a new password and a new link. Only people who tap the new link stay "
                        + "with you. Anyone you do not send it to is left out. Everyone needs the newest "
                        + "Squawk (v" + appVersion() + ").")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Make new password", (d, w) -> makeNewPassword())
                .show();
    }

    private void makeNewPassword() {
        String old = Safety.familyKey(Vault.get(prefs, "passphrase"));
        String base = Safety.relayBase(Vault.get(prefs, "relay"), old);
        String fresh = Safety.familyKey(Safety.newPassphrase(new SecureRandom()));
        SharedPreferences.Editor edit = prefs.edit();
        Vault.put(edit, "passphrase", fresh);
        Vault.put(edit, "relay", Safety.relayPair(fresh, base));
        edit.apply();
        inputs.get("passphrase").setText(fresh);
        if (service != null) service.disconnect();
        ticker.postDelayed(() -> {
            if (isFinishing() || isDestroyed()) return;
            left = false;
            connect(); // back on the air with the new password
        }, 1500);
        new Dlg(this)
                .setTitle("New password ready")
                .setMessage("You are on the new password now. Send the new link to the people you want to keep. "
                        + "You can send it again later with Invite.")
                .setNegativeButton("Not now", null)
                .setPositiveButton("Share link", (d, w) -> shareInvite()) // the same sharing as Invite, now with the new password
                .show();
    }

    private void askLeave() {
        new Dlg(this)
                .setTitle("Stop listening?")
                .setMessage("You will not hear anyone until you open Squawk again.")
                .setPositiveButton("Stop and leave", (d, w) -> {
                    left = true;
                    if (service != null) service.disconnect();
                    show(false);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showMute(boolean muted) {
        if (shownMuted != null && shownMuted == muted) return;
        shownMuted = muted;
        Drawable icon = getDrawable(muted ? R.drawable.ic_mute : R.drawable.ic_sound).mutate();
        icon.setTint(muted ? Theme.RED : Theme.ACCENT);
        icon.setBounds(0, 0, dp(22), dp(22));
        mute.setCompoundDrawables(null, icon, null, null);
        mute.setText(L.t(muted ? "Muted" : "Mute"));
        mute.setTextColor(muted ? Theme.RED : Theme.ACCENT);
        mute.setContentDescription(L.t(muted ? "Muted. Tap to hear voices again" : "Mute incoming voices"));
    }

    private void showCode(String value) {
        code.setText(value.isEmpty() ? "" : L.t("CODE") + "\n" + value);
        // Spelled out, so a screen reader does not try to say it as a word.
        code.setContentDescription(L.t("Channel code " + String.join(" ", value.split(""))));
    }

    /** One badge per person on the channel, rebuilt only when something changes. */
    private void showRoster(List<String> online, String speaker) {
        String match = service.isConnected() ? service.code() : "";
        long now = System.currentTimeMillis();
        boolean met = false;
        for (String name : online) met |= friends.seen(name, now);
        if (met) saveFriends();
        List<Friends.Friend> away = friends.away(new java.util.HashSet<>(online), prefs.getString("name", ""), 6);
        StringBuilder muffled = new StringBuilder();
        for (String name : online) {
            muffled.append(service.isSilenced(name) ? 'x' : '.').append(friends.emoji(name)).append(friends.nick(name)).append('|');
        }
        StringBuilder gone = new StringBuilder();
        for (Friends.Friend f : away) gone.append(f.name).append(f.emoji).append(f.nick).append(f.seen / 60_000).append(',');
        String key = online + "|" + speaker + "|" + match + "|" + muffled + "|" + gone + "|" + now / 60_000;
        if (key.equals(shownRoster)) return;
        shownRoster = key;
        roster.removeAllViews();
        if (online.isEmpty()) {
            String lastOn = match.isEmpty() ? "" : friends.lastOnLine(new java.util.HashSet<>(online),
                    prefs.getString("name", ""), now);
            TextView alone = fixed(match.isEmpty() ? "No one else is on yet"
                    : "No one else is on yet." + (lastOn.isEmpty() ? "" : "\n" + lastOn)
                    + "\nTap here if you cannot see them.", 13, Theme.MUTED);
            alone.setPadding(dp(4), dp(8), dp(4), dp(8));
            alone.setOnClickListener(v -> showLonelyHelp());
            roster.addView(alone);
        }
        for (String name : online) {
            boolean quiet = service.isSilenced(name);
            View badge = chip(name, friends.shown(name), BADGES[Math.floorMod(name.hashCode(), BADGES.length)],
                    name.equals(speaker), friends.emoji(name));
            badge.setAlpha(quiet ? 0.4f : 1f);
            badge.setContentDescription(quiet ? L.t(name + ", silenced") : name);
            badge.setOnClickListener(v -> personMenu(name, true));
            roster.addView(badge);
        }
        // Friends who are not on right now, dimmed, with when they were last here.
        for (Friends.Friend f : away) {
            View badge = chip(f.name, friends.shown(f.name) + " · " + L.t(Friends.ago(now - f.seen)),
                    BADGES[Math.floorMod(f.name.hashCode(), BADGES.length)], false, f.emoji);
            badge.setAlpha(0.5f);
            badge.setContentDescription(L.t(f.name + ", not on now"));
            badge.setOnClickListener(v -> personMenu(f.name, false));
            roster.addView(badge);
        }
    }

    /** Why can't I see anyone? Says what this phone can know, and what the other person must check. */
    private void showLonelyHelp() {
        if (service == null || !service.isConnected()) return;
        String mine = service.code();
        StringBuilder m = new StringBuilder();
        int relay = service.relayState();
        if (relay == 1) {
            m.append(L.t("This phone is not getting through to the relay yet. Check the internet, then try Stop and leave and connect again."));
        } else if (service.unreadable() > 0) {
            m.append(L.t("Someone is on this code, but their Squawk could not be read. Ask them to install the newest Squawk."));
        } else {
            m.append(L.t("This phone is working. The other person just has to be on the same code."));
        }
        m.append("\n\n").append(L.t("Your code is")).append(" ").append(mine).append(". ")
                .append(L.t("Ask them to open Squawk and look at the CODE at the top. It must be the same."));
        m.append("\n\n").append(L.t("Both phones need the newest Squawk") + " (v" + appVersion() + ").");
        List<Friends.Friend> away = friends.away(new java.util.HashSet<String>(), prefs.getString("name", ""), 3);
        if (!away.isEmpty()) {
            long now = System.currentTimeMillis();
            m.append("\n\n").append(L.t("Last seen:"));
            for (Friends.Friend f : away) m.append("\n").append(f.name).append(" · ").append(L.t(Friends.ago(now - f.seen)));
        }
        new Dlg(this)
                .setTitle("Cannot see anyone?")
                .setMessage(m.toString())
                .setPositiveButton("OK", null)
                .setNeutralButton("Send a report", (d, w) -> askReport())
                .show();
    }

    private void saveFriends() {
        prefs.edit().putString("friends", friends.encode()).apply();
    }

    /** What to do with someone: give them a picture, silence them, or forget them. */
    private void personMenu(String name, boolean online) {
        List<String> items = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        items.add("Pick a picture");
        actions.add(() -> pickPicture(name));
        items.add("Give a nickname");
        actions.add(() -> askNick(name));
        if (online) {
            boolean quiet = service != null && service.isSilenced(name);
            items.add(quiet ? "Hear them again" : "Silence on this phone");
            actions.add(() -> askToSilence(name));
        }
        if (friends.knows(name)) {
            items.add("Forget this person");
            actions.add(() -> {
                friends.forget(name);
                saveFriends();
                shownRoster = null;
                refresh();
            });
        }
        new Dlg(this)
                .setTitle(name)
                .setItems(items.toArray(new String[0]), (d, which) -> actions.get(which).run())
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** A nickname for someone, kept on this phone only. Leaving it empty goes back to their own name. */
    private void askNick(String name) {
        EditText nick = new EditText(this);
        nick.setSingleLine(true);
        nick.setHint(L.t("A nickname, e.g. Grandpa"));
        nick.setFilters(new InputFilter[]{new InputFilter.LengthFilter(20)});
        nick.setText(friends.nick(name));
        nick.selectAll();
        LinearLayout box = column();
        box.setPadding(dp(22), dp(8), dp(22), 0);
        box.addView(nick);
        new Dlg(this)
                .setTitle("Nickname for " + name)
                .setMessage("Only you see it, on this phone. Leave it empty to use their own name.")
                .setView(box)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Save", (d, w) -> {
                    friends.setNick(name, nick.getText().toString());
                    saveFriends();
                    shownRoster = null;
                    refresh();
                })
                .show();
    }

    /** A grid of emoji to pick from. The choice is kept on this phone, next to the person's name. */
    private void pickPicture(String name) {
        LinearLayout grid = column();
        grid.setPadding(dp(12), dp(8), dp(12), 0);
        AlertDialog.Builder b = new Dlg(this).setTitle("Picture for " + name).setView(grid)
                .setNegativeButton("Cancel", null);
        final AlertDialog[] dialog = new AlertDialog[1];
        LinearLayout row = null;
        for (int i = 0; i < Fun.AVATARS.length; i++) {
            if (i % 6 == 0) {
                row = new LinearLayout(this);
                grid.addView(row, new LinearLayout.LayoutParams(-1, -2));
            }
            String emoji = Fun.AVATARS[i];
            TextView t = new TextView(this);
            t.setText(emoji);
            t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 28);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, dp(8), 0, dp(8));
            t.setContentDescription(L.t("Picture " + (i + 1)));
            t.setOnClickListener(v -> {
                friends.setEmoji(name, emoji);
                saveFriends();
                shownRoster = null;
                refresh();
                dialog[0].dismiss();
            });
            row.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        }
        if (friends.knows(name) && !friends.emoji(name).isEmpty()) {
            b.setNeutralButton("Remove picture", (d, w) -> {
                friends.setEmoji(name, "");
                saveFriends();
                shownRoster = null;
                refresh();
            });
        }
        dialog[0] = b.show();
    }

    private View chip(String name, String label, int color, boolean talking, String emoji) {
        boolean pictured = !emoji.isEmpty();
        TextView t = fixed(pictured ? emoji + "  " + label : label, 14, talking ? 0xFF08130C : Theme.TEXT);
        t.setText(pictured ? emoji + "  " + label : label); // a person's name is never translated
        t.setBackground(box(talking ? Theme.GREEN : Theme.PANEL, talking ? Theme.GREEN : Theme.EDGE, 22));
        t.setGravity(Gravity.CENTER_VERTICAL);
        if (pictured) {
            t.setPadding(dp(12), dp(5), dp(14), dp(5));
        } else {
            t.setCompoundDrawables(new Avatar(name, talking ? Theme.TEXT : color, dp(24)), null, null, null);
            t.setPadding(dp(5), dp(5), dp(14), dp(5));
        }
        t.setCompoundDrawablePadding(dp(8));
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
        edit.putBoolean("ownRelayPassword", ownPassword.isChecked());
        edit.apply();
    }

    private void connect() {
        SharedPreferences.Editor edit = prefs.edit();
        boolean own = ownPassword.isChecked();
        edit.putBoolean("ownRelayPassword", own);
        for (String[] f : FIELDS) {
            if (f[0].equals("password") && !own) continue; // made from the family password
            EditText input = inputs.get(f[0]);
            String value = input.getText().toString();
            if (!f[0].equals("password") && !f[0].equals("passphrase")) value = value.trim();
            if (value.isEmpty()) {
                toast("Fill in: " + (f[0].equals("passphrase") && own ? "Channel passphrase" : f[1]));
                if (!f[0].equals("name") && !f[0].equals("passphrase")) showAdvanced(true);
                input.requestFocus();
                return;
            }
            int length = own ? value.length() : Safety.familyKey(value).length();
            if (f[0].equals("passphrase") && length < Safety.MIN_PASSPHRASE) {
                toast("Password too short: use " + Safety.MIN_PASSPHRASE + " or more characters");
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
        if (code == 3) {
            boolean allowed = false;
            for (int result : results) allowed |= result == PackageManager.PERMISSION_GRANTED;
            if (allowed) {
                askToSendPlace();
            } else {
                toast("Allow Location for Squawk in your phone's Settings");
            }
            return;
        }
        if (code != 1) return;
        if (hasMic()) {
            start();
        } else {
            toast("Allow the microphone for Squawk in your phone's Settings");
        }
    }

    private void start() {
        startForegroundService(new Intent(this, WalkieService.class));
        show(true);
        status.setText(L.t("Connecting..."));
        channel.setText(prefs.getString("channel", "").toUpperCase(Locale.getDefault()));
        last.setText("");
        count.setText("");
        code.setText("");
        shownRoster = null;
        roster.removeAllViews();
        replay.setEnabled(false);
        replay.setAlpha(0.4f);
        talk.show(L.t("WAIT"), "", Theme.OFF, 0, false);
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
        applyKeepOn();
        checkForUpdate();
        ticker.postDelayed(this::maybeShowNews, 1200);
        if (reportSent) {
            reportSent = false;
            // Back from the share sheet: the service connection needs a moment to come back.
            ticker.postDelayed(this::askStopAfterReport, 700);
        }
    }

    /** Testing is usually over once a report is sent, so offer to stop listening instead of leaving it on. */
    private void askStopAfterReport() {
        if (isFinishing() || isDestroyed() || service == null || !service.isRunning()) return;
        new Dlg(this)
                .setTitle("Stop listening now?")
                .setMessage("Squawk is still connected and listening in the background. Stop it, or keep it on?")
                .setPositiveButton("Stop listening", (d, w) -> {
                    if (service != null) service.disconnect();
                    show(false);
                })
                .setNegativeButton("Keep it on", null)
                .show();
    }

    @Override
    protected void onPause() {
        ticker.removeCallbacks(tick);
        // In tap mode nothing is being held, so do not leave the microphone open out of sight.
        if (tapToTalk() && service != null && !service.isSendingSound()) service.stopTalking();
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
        t.setText(L.t(value));
        t.setTextSize(size);
        t.setTextColor(color);
        t.setPadding(0, dp(2), 0, dp(2));
        return t;
    }

    private CheckBox check(String label, boolean on) {
        CheckBox c = new CheckBox(this);
        c.setText(L.t(label));
        c.setTextColor(Theme.TEXT);
        c.setButtonTintList(ColorStateList.valueOf(Theme.ACCENT));
        c.setChecked(on);
        return c;
    }

    private Button button(String label, boolean primary) {
        Button b = new Button(this);
        b.setText(L.t(label));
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
        Toast.makeText(this, L.t(message), Toast.LENGTH_LONG).show();
    }
}
