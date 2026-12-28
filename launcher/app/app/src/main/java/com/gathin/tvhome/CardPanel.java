package com.gathin.tvhome;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.usage.UsageStats;
import android.app.usage.UsageStatsManager;
import android.bluetooth.BluetoothA2dp;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothClass;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothProfile;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** The cozy card layout between the clock and the app bar. */
final class CardPanel {
    private static final String CABLE = "com.mediatek.wwtv.tvcenter";
    private static final String WEATHER_URL = "https://api.open-meteo.com/v1/forecast?latitude=30.04"
            + "&longitude=31.24&current=temperature_2m,weather_code&daily=temperature_2m_max,temperature_2m_min"
            + "&timezone=Africa%2FCairo&forecast_days=1";

    private final Activity activity;
    private final float dp;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private LinearLayout panel;
    private TextView weatherTemp, weatherText, phonesKind, phonesName, phonesState, heroTitle;
    private ImageView heroArt;
    private View hero;
    private String heroPkg;
    private BluetoothProfile a2dp;
    private boolean openBluetoothSettings;
    private long weatherAt;

    CardPanel(Activity activity) {
        this.activity = activity;
        this.dp = activity.getResources().getDisplayMetrics().density;
    }

    void attach(ViewGroup root, View grid, View glass,
                View inputsButton, View... topButtons) {
        // Plain black behind the app's colour gradient, as the project ships it.
        root.setBackgroundColor(Color.BLACK);

        panel = new LinearLayout(activity);
        panel.setClipChildren(false);
        panel.setClipToPadding(false);

        LinearLayout left = column();
        View weather = card(0xFF3D6FA8, 0xFF2C4A7C, v -> { weatherAt = 0; loadWeather(); });
        LinearLayout w = inner(weather);
        w.addView(text("CAIRO", 11, 0xCCFFFFFF));
        weatherTemp = text("--°", 34, Color.WHITE);
        w.addView(weatherTemp);
        weatherText = text("Loading weather", 12, 0xDDFFFFFF);
        w.addView(weatherText);
        left.addView(weather, weighted(1.3f));

        View cable = card(0xFFF1F2F5, 0xFFDFE2E8, v -> openCable());
        LinearLayout c = inner(cable);
        c.addView(text("LIVE", 11, 0xFFC0392B));
        c.addView(text("Cable TV", 20, 0xFF17181D));
        left.addView(cable, weighted(1f));

        hero = card(0xFF3A3D47, 0xFF1E2027, v -> openHero());
        FrameLayout h = (FrameLayout) hero;
        heroArt = new ImageView(activity);
        heroArt.setScaleType(ImageView.ScaleType.CENTER_CROP);
        h.addView(heroArt, 0, new FrameLayout.LayoutParams(-1, -1));
        // Darkens the bottom of the picture so the words stay readable.
        View shade = new View(activity);
        shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP,
                new int[]{0xD9000000, 0x00000000, 0x00000000}));
        h.addView(shade, 1, new FrameLayout.LayoutParams(-1, -1));
        // Cut the picture to the card's round corners, and draw the focus outline on top of it.
        h.setClipToOutline(true);
        StateListDrawable ring = new StateListDrawable();
        GradientDrawable outline = new GradientDrawable();
        outline.setCornerRadius(20 * dp);
        outline.setStroke(px(3), 0xFFFFE3B8);
        ring.addState(new int[]{android.R.attr.state_focused}, outline);
        h.setForeground(ring);
        LinearLayout ht = inner(hero);
        ht.setGravity(Gravity.BOTTOM);
        ht.addView(text("JUMP BACK IN", 11, 0xDDFFFFFF));
        heroTitle = text("", 28, Color.WHITE);
        ht.addView(heroTitle);

        LinearLayout right = column();
        View phones = card(0xFF7A3FA0, 0xFF4B2468, v -> phonesClicked());
        LinearLayout p = inner(phones);
        phonesKind = text("BLUETOOTH", 11, 0xCCFFFFFF);
        p.addView(phonesKind);
        phonesName = text("", 17, Color.WHITE);
        p.addView(phonesName);
        phonesState = text("", 13, 0xFFFFD9A8);
        p.addView(phonesState);
        phones.setOnLongClickListener(v -> {
            chooseDevice(v);
            return true;
        });
        right.addView(phones, weighted(1.3f));

        View inputs = card(0xFF34363F, 0xFF23252C, v -> inputsButton.performClick());
        LinearLayout i = inner(inputs);
        i.addView(text("HDMI AND MORE", 11, 0xCCFFFFFF));
        i.addView(text("Inputs", 20, Color.WHITE));
        right.addView(inputs, weighted(1f));

        panel.addView(left, side(1f));
        panel.addView(hero, side(1.9f));
        panel.addView(right, side(1f));

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-1, px(220));
        lp.setMargins(px(62), px(108), px(62), 0);
        root.addView(panel, root.indexOfChild(glass), lp);

        hero.setId(View.generateViewId());
        for (View button : topButtons) button.setNextFocusDownId(hero.getId());

        // Fill the space between the header and the app bar, whatever the screen size.
        grid.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> grid.post(() -> {
            int[] g = new int[2];
            int[] base = new int[2];
            grid.getLocationInWindow(g);
            root.getLocationInWindow(base);
            int want = g[1] - base[1] + grid.getPaddingTop() - px(108) - px(14);
            ViewGroup.LayoutParams params = panel.getLayoutParams();
            if (want > px(120) && params.height != want) {
                params.height = want;
                panel.setLayoutParams(params);
            }
        }));
        // Update the card as soon as a device connects, drops or is renamed.
        BroadcastReceiver changes = new BroadcastReceiver() {
            @Override public void onReceive(Context context, Intent intent) {
                showPhones();
            }
        };
        IntentFilter filter = new IntentFilter(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED);
        filter.addAction("android.bluetooth.device.action.ALIAS_CHANGED");
        filter.addAction(BluetoothDevice.ACTION_NAME_CHANGED);
        filter.addAction(BluetoothAdapter.ACTION_STATE_CHANGED);
        activity.registerReceiver(changes, filter);
        panel.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) { }
            @Override public void onViewDetachedFromWindow(View v) {
                activity.unregisterReceiver(changes);
            }
        });
        refresh();
    }

    void refresh() {
        if (panel == null) return;
        showRecent();
        showPhones();
        loadWeather();
    }

    private void showRecent() {
        SharedPreferences prefs = activity.getSharedPreferences("last_opened", Context.MODE_PRIVATE);
        PackageManager pm = activity.getPackageManager();
        String best = null;
        long when = 0;
        for (Map.Entry<String, ?> e : prefs.getAll().entrySet()) {
            if (!(e.getValue() instanceof Long) || (Long) e.getValue() <= when) continue;
            if (skip(e.getKey()) || launchIntent(e.getKey()) == null) continue;
            best = e.getKey();
            when = (Long) e.getValue();
        }
        // Android's own usage record also covers apps started by remote buttons or casting.
        try {
            UsageStatsManager usage = (UsageStatsManager) activity.getSystemService(Context.USAGE_STATS_SERVICE);
            long now = System.currentTimeMillis();
            for (UsageStats s : usage.queryUsageStats(UsageStatsManager.INTERVAL_BEST, now - 3 * 86_400_000L, now)) {
                String pkg = s.getPackageName();
                if (s.getLastTimeUsed() <= when || skip(pkg) || pm.getLeanbackLaunchIntentForPackage(pkg) == null) continue;
                best = pkg;
                when = s.getLastTimeUsed();
            }
        } catch (RuntimeException ignored) {
            // without the permission, what was opened from Home still counts
        }
        if (best == null) best = launchIntent("com.spotify.tv.android") != null ? "com.spotify.tv.android" : "com.stremio.one";
        heroPkg = best;
        try {
            heroTitle.setText(pm.getApplicationLabel(pm.getApplicationInfo(best, 0)));
            Intent intent = launchIntent(best);
            ComponentName component = intent == null ? null : intent.getComponent();
            Drawable art = sharpBanner(best, component);
            if (art == null && component != null) art = pm.getActivityBanner(component);
            if (art == null) art = pm.getApplicationBanner(best);
            if (art == null) art = pm.getApplicationIcon(best);
            heroArt.setImageDrawable(art);
        } catch (PackageManager.NameNotFoundException e) {
            heroTitle.setText("Open an app");
            heroArt.setImageDrawable(null);
        }
    }

    private Drawable sharpBanner(String pkg, ComponentName component) {
        try {
            PackageManager pm = activity.getPackageManager();
            int id = component == null ? 0 : pm.getActivityInfo(component, 0).banner;
            if (id == 0) id = pm.getApplicationInfo(pkg, 0).banner;
            if (id == 0) return null;
            return pm.getResourcesForApplication(pkg)
                    .getDrawableForDensity(id, android.util.DisplayMetrics.DENSITY_XXXHIGH, null);
        } catch (PackageManager.NameNotFoundException | android.content.res.Resources.NotFoundException e) {
            return null;
        }
    }

    private boolean skip(String pkg) {
        return CABLE.equals(pkg) || pkg.equals(activity.getPackageName()) || pkg.contains("settings")
                || pkg.contains("tvlauncher");
    }

    private Intent launchIntent(String pkg) {
        PackageManager pm = activity.getPackageManager();
        Intent i = pm.getLeanbackLaunchIntentForPackage(pkg);
        return i != null ? i : pm.getLaunchIntentForPackage(pkg);
    }

    private void openHero() {
        if (heroPkg == null) return;
        LastOpened.record(activity, heroPkg);
        start(launchIntent(heroPkg));
    }

    private void openCable() {
        Intent i = launchIntent(CABLE);
        if (i == null) i = new Intent(Intent.ACTION_VIEW, Uri.parse("content://android.media.tv/channel"));
        start(i);
    }

    private void start(Intent intent) {
        if (intent == null) return;
        try {
            activity.startActivity(intent);
        } catch (RuntimeException e) {
            android.widget.Toast.makeText(activity, "Could not open it", android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    @SuppressLint("MissingPermission")
    private BluetoothDevice headphones() {
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        if (adapter == null || !adapter.isEnabled()) return null;
        String chosen = bluetoothPrefs().getString("device", "");
        BluetoothDevice first = null;
        for (BluetoothDevice d : audioDevices()) {
            if (d.getAddress().equals(chosen)) return d;
            if (first == null) first = d;
        }
        return first;
    }

    @SuppressLint("MissingPermission")
    private BluetoothDevice current() {
        if (a2dp != null) {
            List<BluetoothDevice> on = a2dp.getConnectedDevices();
            if (!on.isEmpty()) return on.get(0);
        }
        return headphones();
    }

    /** The name given in the TV's settings, else the device's own. */
    @SuppressLint("MissingPermission")
    private String name(BluetoothDevice d) {
        String alias = d.getAlias();
        return alias == null || alias.isEmpty() ? d.getName() : alias;
    }

    @SuppressLint("MissingPermission")
    private String kind(BluetoothDevice d) {
        BluetoothClass type = d == null ? null : d.getBluetoothClass();
        if (type == null) return "BLUETOOTH";
        switch (type.getDeviceClass()) {
            case BluetoothClass.Device.AUDIO_VIDEO_HEADPHONES:
            case BluetoothClass.Device.AUDIO_VIDEO_WEARABLE_HEADSET:
            case BluetoothClass.Device.AUDIO_VIDEO_HANDSFREE:
                return "HEADPHONES";
            case BluetoothClass.Device.AUDIO_VIDEO_LOUDSPEAKER:
            case BluetoothClass.Device.AUDIO_VIDEO_PORTABLE_AUDIO:
            case BluetoothClass.Device.AUDIO_VIDEO_HIFI_AUDIO:
                return "SPEAKER";
            case BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO:
                return "CAR AUDIO";
            default:
                return "BLUETOOTH";
        }
    }

    private SharedPreferences bluetoothPrefs() {
        return activity.getSharedPreferences("cards_bluetooth", Context.MODE_PRIVATE);
    }

    @SuppressLint("MissingPermission")
    private List<BluetoothDevice> audioDevices() {
        List<BluetoothDevice> found = new ArrayList<>();
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        if (adapter == null || !adapter.isEnabled()) return found;
        for (BluetoothDevice d : adapter.getBondedDevices()) {
            BluetoothClass type = d.getBluetoothClass();
            // Audio devices first, so a plain press picks headphones and not a remote.
            if (type != null && type.getMajorDeviceClass() == BluetoothClass.Device.Major.AUDIO_VIDEO) found.add(0, d);
            else found.add(d);
        }
        return found;
    }

    /** Hold OK on the headphones card: a list drops down with every paired audio device. */
    @SuppressLint("MissingPermission")
    private void chooseDevice(View anchor) {
        try {
            List<BluetoothDevice> devices = audioDevices();
            PopupMenu menu = new PopupMenu(activity, anchor);
            for (int n = 0; n < devices.size(); n++) {
                BluetoothDevice d = devices.get(n);
                boolean on = a2dp != null && a2dp.getConnectionState(d) == BluetoothProfile.STATE_CONNECTED;
                menu.getMenu().add(0, n, n, name(d) + (on ? "  (connected)" : ""));
            }
            if (devices.isEmpty()) menu.getMenu().add(0, 0, 0, "No paired devices found").setEnabled(false);
            menu.setOnMenuItemClickListener(item -> {
                BluetoothDevice d = devices.get(item.getItemId());
                bluetoothPrefs().edit().putString("device", d.getAddress()).apply();
                openBluetoothSettings = false;
                disconnectOthers(d);
                phonesKind.setText(kind(d));
                phonesName.setText(name(d));
                if (a2dp != null) connect(d);
                return true;
            });
            menu.show();
        } catch (RuntimeException e) {
            start(new Intent(Settings.ACTION_SETTINGS));
        }
    }

    /** So the sound moves to the chosen device. */
    @SuppressLint("MissingPermission")
    private void disconnectOthers(BluetoothDevice keep) {
        if (a2dp == null) return;
        for (BluetoothDevice d : a2dp.getConnectedDevices()) {
            if (d.equals(keep)) continue;
            try {
                a2dp.getClass().getMethod("disconnect", BluetoothDevice.class).invoke(a2dp, d);
            } catch (Exception ignored) {
                // Android drops it by itself when its limit of connected devices is reached
            }
        }
    }

    @SuppressLint("MissingPermission")
    private void showPhones() {
        try {
            BluetoothDevice d = current();
            phonesKind.setText(kind(d));
            if (d == null) {
                phonesName.setText("None paired");
                phonesState.setText("Press OK to pair");
                openBluetoothSettings = true;
                return;
            }
            phonesName.setText(name(d));
            if (a2dp == null) {
                phonesState.setText("Press OK to connect");
                BluetoothAdapter.getDefaultAdapter().getProfileProxy(activity.getApplicationContext(),
                        new BluetoothProfile.ServiceListener() {
                            @Override public void onServiceConnected(int profile, BluetoothProfile proxy) {
                                a2dp = proxy;
                                showPhones();
                            }
                            @Override public void onServiceDisconnected(int profile) {
                                a2dp = null;
                            }
                        }, BluetoothProfile.A2DP);
                return;
            }
            boolean on = a2dp.getConnectionState(d) == BluetoothProfile.STATE_CONNECTED;
            phonesState.setText(on ? "Connected" : openBluetoothSettings ? "Press OK for settings" : "Press OK to connect");
        } catch (RuntimeException e) {
            phonesName.setText("Bluetooth");
            phonesState.setText("Press OK for settings");
            openBluetoothSettings = true;
        }
    }

    private void phonesClicked() {
        BluetoothDevice d = null;
        try {
            d = current();
        } catch (RuntimeException ignored) {
            // fall through to the settings screen
        }
        if (d == null || a2dp == null || openBluetoothSettings) {
            openBluetoothSettings = false;
            start(new Intent(Settings.ACTION_SETTINGS));
            return;
        }
        connect(d);
    }

    private void connect(BluetoothDevice d) {
        try {
            // Android keeps connect() out of its public list; the install turns that restriction off.
            Object ok = a2dp.getClass().getMethod("connect", BluetoothDevice.class).invoke(a2dp, d);
            if (!Boolean.TRUE.equals(ok)) throw new IllegalStateException("refused");
            phonesState.setText("Connecting...");
            handler.postDelayed(this::showPhones, 4000);
            handler.postDelayed(this::showPhones, 10000);
        } catch (Exception e) {
            openBluetoothSettings = true;
            phonesState.setText("TV refused (" + e.getClass().getSimpleName() + ")");
        }
    }

    private void loadWeather() {
        if (System.currentTimeMillis() - weatherAt < 30 * 60_000L) return;
        weatherAt = System.currentTimeMillis();
        new Thread(() -> {
            try {
                HttpURLConnection conn = (HttpURLConnection) new URL(WEATHER_URL).openConnection();
                conn.setConnectTimeout(8000);
                conn.setReadTimeout(8000);
                StringBuilder body = new StringBuilder();
                try (BufferedReader in = new BufferedReader(new InputStreamReader(conn.getInputStream(), "UTF-8"))) {
                    String line;
                    while ((line = in.readLine()) != null) body.append(line);
                }
                JSONObject json = new JSONObject(body.toString());
                JSONObject now = json.getJSONObject("current");
                JSONObject day = json.getJSONObject("daily");
                long temp = Math.round(now.getDouble("temperature_2m"));
                long high = Math.round(day.getJSONArray("temperature_2m_max").getDouble(0));
                long low = Math.round(day.getJSONArray("temperature_2m_min").getDouble(0));
                String sky = describe(now.getInt("weather_code"));
                handler.post(() -> {
                    weatherTemp.setText(temp + "°");
                    weatherText.setText(sky + "  ·  " + high + "° / " + low + "°");
                });
            } catch (Exception e) {
                weatherAt = 0;
                handler.post(() -> weatherText.setText("No weather right now"));
            }
        }).start();
    }

    private static String describe(int code) {
        if (code == 0) return "Clear";
        if (code <= 3) return "Cloudy";
        if (code <= 48) return "Foggy";
        if (code <= 82) return "Rain";
        if (code <= 86) return "Snow";
        return "Storm";
    }

    private int px(int value) {
        return Math.round(value * dp);
    }

    private LinearLayout column() {
        LinearLayout c = new LinearLayout(activity);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setClipChildren(false);
        return c;
    }

    private LinearLayout.LayoutParams side(float weight) {
        return new LinearLayout.LayoutParams(0, -1, weight);
    }

    private LinearLayout.LayoutParams weighted(float weight) {
        return new LinearLayout.LayoutParams(-1, 0, weight);
    }

    private GradientDrawable fill(int top, int bottom, boolean focused) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(top);
        g.setCornerRadius(20 * dp);
        if (focused) g.setStroke(px(3), 0xFFFFE3B8);
        return g;
    }

    /** A rounded card with a text column; it grows and gets a warm outline when the remote is on it. */
    private View card(int top, int bottom, View.OnClickListener click) {
        FrameLayout card = new FrameLayout(activity);
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_focused}, fill(top, bottom, true));
        states.addState(new int[]{}, fill(top, bottom, false));
        card.setBackground(states);
        card.setFocusable(true);
        card.setClickable(true);
        card.setOnClickListener(click);
        card.setOnFocusChangeListener((v, has) ->
                v.animate().scaleX(has ? 1.05f : 1f).scaleY(has ? 1.05f : 1f).setDuration(120).start());
        LinearLayout text = column();
        text.setGravity(Gravity.CENTER_VERTICAL);
        text.setPadding(px(16), px(10), px(12), px(12));
        card.addView(text, new FrameLayout.LayoutParams(-1, -1));
        // A margin on every side keeps neighbours apart, also when one grows.
        card.setTag(text);
        card.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) {
                ViewGroup.MarginLayoutParams m = (ViewGroup.MarginLayoutParams) v.getLayoutParams();
                m.setMargins(px(6), px(6), px(6), px(6));
                v.setLayoutParams(m);
            }
            @Override public void onViewDetachedFromWindow(View v) { }
        });
        return card;
    }

    private LinearLayout inner(View card) {
        return (LinearLayout) card.getTag();
    }

    private TextView text(String value, int sp, int color) {
        TextView t = new TextView(activity);
        t.setText(value);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        return t;
    }
}
