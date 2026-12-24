package tj.atlas.tv;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.media.tv.TvContract;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;
import android.view.Gravity;
import android.view.WindowManager;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import org.json.JSONObject;

/** Дили барнома: ҳолатро мепурсад, қулфро мегузорад ва мебардорад. Равзанаҳо аз болои ҳама барнома ва HDMI меистанд. */
public final class LockService extends Service {
    static LockService me;
    static final String TAG = "AtlasTV";

    State s;
    boolean net = true;
    private int bad;
    private Boolean locked;
    private boolean quiet;
    private long staffUntil, showUntil, noteUntil;
    private String warned = "", drawn = "", note = "";
    private LockView lock;
    private PillView pill;
    private Context host;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Object wake = new Object();
    private volatile boolean stop;

    static void start(Context c) {
        Intent i = new Intent(c, LockService.class);
        try {
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i);
            else c.startService(i);
        } catch (Exception e) {
            Log.w(TAG, "start", e);
        }
    }

    static boolean canDraw(Context c) {
        return KeyService.me != null || Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(c);
    }

    private final BroadcastReceiver screen = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            poke();
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        me = this;
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            nm.createNotificationChannel(new NotificationChannel("lock", "Атлас ТВ", NotificationManager.IMPORTANCE_LOW));
            b = new Notification.Builder(this, "lock");
        } else b = new Notification.Builder(this);
        startForeground(1, b.setSmallIcon(R.mipmap.ic_launcher).setContentTitle("Атлас ТВ").setContentText("Қулфи вақт кор мекунад").setOngoing(true).build());
        registerReceiver(screen, new IntentFilter(Intent.ACTION_SCREEN_ON));
        Thread t = new Thread(this::poll, "poll");
        t.setDaemon(true);
        t.start();
        h.post(tick);
    }

    @Override
    public int onStartCommand(Intent i, int f, int id) {
        poke();
        return START_STICKY;
    }

    @Override
    public IBinder onBind(Intent i) {
        return null;
    }

    @Override
    public void onDestroy() {
        stop = true;
        me = null;
        poke();
        h.removeCallbacksAndMessages(null);
        try {
            unregisterReceiver(screen);
        } catch (Exception ignored) {
        }
        drop();
        mute(false);
        super.onDestroy();
    }

    private void poke() {
        synchronized (wake) {
            wake.notifyAll();
        }
    }

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            apply();
            h.postDelayed(this, 500);
        }
    };

    private void poll() {
        while (!stop) {
            State n = null;
            HttpURLConnection c = null;
            try {
                c = (HttpURLConnection) new URL(Cfg.api(this) + "/rest/v1/rpc/club_screen_state").openConnection();
                c.setConnectTimeout(12000);
                c.setReadTimeout(12000);
                c.setRequestMethod("POST");
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/json");
                c.setRequestProperty("apikey", Cfg.KEY);
                c.setRequestProperty("Authorization", "Bearer " + Cfg.KEY);
                JSONObject o = new JSONObject().put("p_key", Cfg.screenKey(this)).put("p_kind", "tv").put("p_ua", "AtlasTV/" + BuildConfig.VERSION_NAME + " Android " + Build.VERSION.RELEASE + " " + Build.MANUFACTURER + " " + Build.MODEL);
                OutputStream w = c.getOutputStream();
                w.write(o.toString().getBytes("UTF-8"));
                w.close();
                if (c.getResponseCode() == 200) {
                    InputStream in = c.getInputStream();
                    ByteArrayOutputStream b = new ByteArrayOutputStream();
                    byte[] buf = new byte[4096];
                    for (int k; (k = in.read(buf)) > 0 && b.size() < 200000; ) b.write(buf, 0, k);
                    in.close();
                    n = State.parse(b.toString("UTF-8"));
                }
            } catch (Exception e) {
                Log.w(TAG, "poll " + e);
            } finally {
                if (c != null) c.disconnect();
            }
            final State r = n;
            h.post(() -> {
                if (r != null) {
                    s = r;
                    bad = 0;
                } else bad++;
                net = bad < 3;
                apply();
            });
            synchronized (wake) {
                try {
                    wake.wait(n == null ? 5000 : 3500);
                } catch (InterruptedException ignored) {
                }
            }
        }
    }

    // ---- равзанаҳо
    private WindowManager.LayoutParams params(boolean full) {
        int type = host instanceof KeyService ? 2032 /* TYPE_ACCESSIBILITY_OVERLAY */ : Build.VERSION.SDK_INT >= 26 ? 2038 /* TYPE_APPLICATION_OVERLAY */ : WindowManager.LayoutParams.TYPE_SYSTEM_ERROR;
        int fl = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED;
        fl |= full ? WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_FULLSCREEN : WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(-1, -1, type, fl, full ? PixelFormat.OPAQUE : PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.TOP | Gravity.LEFT;
        p.setTitle("AtlasTV");
        return p;
    }

    private WindowManager wm() {
        return (WindowManager) host.getSystemService(WINDOW_SERVICE);
    }

    private Point size() {
        Point z = new Point();
        wm().getDefaultDisplay().getRealSize(z);
        return z;
    }

    private void drop() {
        if (host == null) return;
        try {
            if (lock != null) wm().removeViewImmediate(lock);
        } catch (Exception ignored) {
        }
        try {
            if (pill != null) wm().removeViewImmediate(pill);
        } catch (Exception ignored) {
        }
        lock = null;
        pill = null;
    }

    /** KeyService пайваст ё ҷудо шуд: равзанаҳоро аз нав месозем. */
    void rebind() {
        drop();
        locked = null;
        quiet = true;
        apply();
    }

    boolean isLocked() {
        return lock != null;
    }

    LockView view() {
        return lock;
    }

    private void showLock() {
        if (pill != null) hidePill();
        if (lock != null) return;
        host = KeyService.me != null ? KeyService.me : this;
        LockView v = new LockView(host, this);
        try {
            Point z = size();
            WindowManager.LayoutParams p = params(true);
            p.width = z.x;
            p.height = z.y;
            wm().addView(v, p);
            lock = v;
            v.requestFocus();
        } catch (Exception e) {
            Log.w(TAG, "lock window", e);
        }
    }

    private void hidePill() {
        try {
            wm().removeViewImmediate(pill);
        } catch (Exception ignored) {
        }
        pill = null;
    }

    private void showPill(String t, String sub, boolean warn) {
        if (host == null) host = KeyService.me != null ? KeyService.me : this;
        Point z = size();
        float u = Math.min(z.x / 100f, z.y / 56f);
        int w = (int) ((sub.length() == 0 ? 12 : 42) * u), hh = (int) ((sub.length() == 0 ? 4.2f : 8.4f) * u);
        try {
            WindowManager.LayoutParams p = params(false);
            p.width = w;
            p.height = hh;
            p.x = (int) (z.x - w - 2.5f * u);
            p.y = (int) (2.5f * u);
            if (pill == null) {
                pill = new PillView(host);
                wm().addView(pill, p);
            } else if (!pill.sub.equals(sub)) wm().updateViewLayout(pill, p);
            pill.text = t;
            pill.sub = sub;
            pill.warn = warn;
            pill.invalidate();
        } catch (Exception e) {
            Log.w(TAG, "pill", e);
        }
    }

    // ---- овоз: дар ҳолати қулф хомӯш
    private void mute(boolean on) {
        if (!on && !Cfg.p(this).getBoolean("muted", false)) return;
        AudioManager a = (AudioManager) getSystemService(AUDIO_SERVICE);
        try {
            if (Build.VERSION.SDK_INT >= 23) a.adjustStreamVolume(AudioManager.STREAM_MUSIC, on ? AudioManager.ADJUST_MUTE : AudioManager.ADJUST_UNMUTE, 0);
            else a.setStreamMute(AudioManager.STREAM_MUSIC, on);
            Cfg.p(this).edit().putBoolean("muted", on).apply();
        } catch (Exception e) {
            Log.w(TAG, "mute", e);
        }
    }

    private void beep() {
        try {
            final ToneGenerator t = new ToneGenerator(AudioManager.STREAM_MUSIC, 80);
            t.startTone(ToneGenerator.TONE_PROP_BEEP2, 400);
            h.postDelayed(t::release, 900);
        } catch (Exception ignored) {
        }
    }

    /** Телевизорро ба баромади PlayStation мегузаронад. */
    private void hdmi() {
        String id = Cfg.p(this).getString("hdmi", "");
        if (id.length() == 0) return;
        try {
            Uri u = TvContract.buildChannelUriForPassthroughInput(id);
            startActivity(new Intent(Intent.ACTION_VIEW, u).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) {
            Log.w(TAG, "hdmi", e);
        }
    }

    // ---- мантиқ
    private void apply() {
        if (stop) return;
        long now = SystemClock.elapsedRealtime();
        boolean staff = staffUntil > now, lk = !(s != null && s.isOpen()) && !staff;
        if (!canDraw(this)) return;
        if (locked == null || lk != locked) {
            boolean q = quiet;
            quiet = false;
            locked = lk;
            Log.i(TAG, lk ? "LOCK" : "OPEN");
            drawn = "";
            if (lk) {
                showLock();
                mute(true);
            } else {
                if (lock != null) {
                    try {
                        wm().removeViewImmediate(lock);
                    } catch (Exception ignored) {
                    }
                    lock = null;
                }
                mute(false);
                showUntil = now + 10000;
                if (!q && !staff && s != null && s.session) hdmi();
            }
        }
        if (lk) {
            if (lock == null) showLock();
            if (lock == null) return;
            lock.idle();
            String d = s == null ? "-" : s.paired + s.pin + s.name + s.code + s.self + s.note + s.off + s.paused + s.packs.size() + (s.packs.isEmpty() ? "" : s.packs.get(0)[1]) + State.hm(s.serverNow());
            d += net;
            if (!d.equals(drawn)) {
                drawn = d;
                lock.invalidate();
            }
            return;
        }
        if (s == null || !s.session) {
            if (staff) showPill(State.clock((staffUntil - now) / 1000.0).substring(2), "", false);
            else if (pill != null) hidePill();
            return;
        }
        double left = s.left();
        String w = s.id + ":" + s.ends;
        if (!w.equals(warned.split("#")[0])) {
            if (warned.length() > 0) showUntil = now + 10000; // вақт дароз шуд
            warned = w + "#";
        }
        if (s.timed && left <= 300 && left > 60 && !warned.contains("5m")) {
            warned += "5m";
            say("5 дақиқа монд. Бо телефон дароз кунед.");
        }
        if (s.timed && left <= 60 && !warned.contains("1m")) {
            warned += "1m";
            say("1 дақиқа монд! Бозиро нигоҳ доред.");
        }
        boolean n = noteUntil > now;
        if (n || showUntil > now || s.timed && left <= 300) showPill(s.timed ? State.clock(left) : State.clock(s.spent()), n ? note : "", s.timed && left <= 300);
        else if (pill != null) hidePill();
    }

    private void say(String t) {
        note = t;
        noteUntil = SystemClock.elapsedRealtime() + 12000;
        beep();
    }

    /** Менюи корманд: 0 кушодан, 1 танзимот, 2 пӯшидан, 3 бозгашт. */
    void staff(int n) {
        if (n == 0) staffUntil = SystemClock.elapsedRealtime() + 15 * 60000;
        else if (n == 1) {
            staffUntil = SystemClock.elapsedRealtime() + 15 * 60000;
            MainActivity.okUntil = SystemClock.elapsedRealtime() + 60000;
            startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } else if (n == 2) {
            Cfg.p(this).edit().putBoolean("on", false).commit();
            stopSelf();
            return;
        }
        apply();
        if (n == 0) hdmi();
    }

    void lockNow() {
        staffUntil = 0;
        apply();
    }
}
