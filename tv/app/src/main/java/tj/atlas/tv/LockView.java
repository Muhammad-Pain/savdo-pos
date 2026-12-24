package tj.atlas.tv;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.KeyEvent;
import android.view.View;

/** Экрани қулф ва менюи корманд (бо пулт). */
final class LockView extends View {
    private static final int GOLD = Color.rgb(255, 212, 121), DIM = Color.rgb(205, 226, 230), NORMAL = 0, PIN = 1, MENU = 2;
    private static final String[] KEYS = {"1", "2", "3", "4", "5", "6", "7", "8", "9", "⌫", "0", "OK"};
    private static final String[] ITEMS = {"Кушодан 15 дақиқа", "Танзимот", "Пӯшидани барнома", "Бозгашт"};
    private static int fails;
    private static long until;

    private final LockService app;
    private final TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Shader back;
    private int bw, bh, mode = NORMAL, sel, backs;
    private String pin = "", msg = "", qrText = "";
    private boolean[][] qr;
    private long lastKey, backAt, downAt;

    LockView(Context c, LockService a) {
        super(c);
        app = a;
        setFocusable(true);
        setFocusableInTouchMode(true);
    }

    private float text(Canvas g, String s, float px, boolean bold, int color, float x, float y, float w, Layout.Alignment al) {
        tp.setTextSize(px);
        tp.setColor(color);
        tp.setTypeface(Typeface.create(Typeface.SANS_SERIF, bold ? Typeface.BOLD : Typeface.NORMAL));
        StaticLayout l = new StaticLayout(s, tp, Math.max(1, (int) w), al, 1.05f, 0, false);
        g.save();
        g.translate(x, y);
        l.draw(g);
        g.restore();
        return l.getHeight();
    }

    private void box(Canvas g, float x, float y, float w, float h, float r, int color) {
        fill.setShader(null);
        fill.setColor(color);
        g.drawRoundRect(new RectF(x, y, x + w, y + h), r, r, fill);
    }

    @Override
    protected void onDraw(Canvas g) {
        float W = getWidth(), H = getHeight(), u = Math.min(W / 100f, H / 56f);
        if (back == null || bw != getWidth() || bh != getHeight()) {
            bw = getWidth();
            bh = getHeight();
            back = new LinearGradient(0, 0, W, H, Color.rgb(15, 86, 99), Color.rgb(4, 18, 22), Shader.TileMode.CLAMP);
        }
        fill.setShader(back);
        g.drawRect(0, 0, W, H, fill);
        fill.setShader(null);
        if (mode != NORMAL) {
            staff(g, W, H, u);
            return;
        }
        State s = app.s;
        // экран насӯзад: расм ҳар дақиқа каме ҷой иваз мекунад
        long mn = SystemClock.elapsedRealtime() / 60000;
        g.save();
        g.translate(((mn % 5) - 2) * .35f * u, ((mn / 5 % 5) - 2) * .3f * u);
        Layout.Alignment L = Layout.Alignment.ALIGN_NORMAL, C = Layout.Alignment.ALIGN_CENTER, E = Layout.Alignment.ALIGN_OPPOSITE;
        if (s == null) {
            text(g, "Атлас ТВ", 8 * u, true, Color.WHITE, 0, H * .36f, W, C);
            text(g, "Пайваст мешавем…", 2.6f * u, false, DIM, 0, H * .56f, W, C);
        } else if (!s.paired) {
            text(g, "Рамзи ин телевизор", 2.8f * u, false, DIM, 0, H * .24f, W, C);
            text(g, s.pin.length() == 6 ? s.pin.substring(0, 3) + " " + s.pin.substring(3) : s.pin, 14 * u, true, GOLD, 0, H * .32f, W, C);
            text(g, "Дар касса: Толор → Танзим → Экран. Ин рамзро он ҷо нависед.", 2.6f * u, false, DIM, W * .1f, H * .68f, W * .8f, C);
        } else if (s.session && s.paused) {
            text(g, "Таваққуф", 8 * u, true, Color.WHITE, 0, H * .36f, W, C);
            text(g, s.name, 2.8f * u, false, DIM, 0, H * .58f, W, C);
        } else if (s.off) {
            text(g, s.name, 7 * u, true, Color.WHITE, 0, H * .36f, W, C);
            text(g, "Ҳоло кор намекунад", 2.6f * u, false, DIM, 0, H * .56f, W, C);
        } else {
            float x = W / 2 - 43 * u, y = H / 2 - 21 * u;
            y += text(g, s.name, 2.8f * u, false, DIM, x, y, 50 * u, L) + 1 * u;
            y += text(g, s.self ? "Скан кунед\nва бозӣ кунед" : "Барои оғоз ба\nкасса гӯед", 5.6f * u, true, Color.WHITE, x, y, 52 * u, L) + 1.8f * u;
            for (String[] p : s.packs) {
                text(g, p[0], 2.1f * u, false, Color.WHITE, x, y, 20 * u, L);
                text(g, p[1], 2.1f * u, true, GOLD, x + 20 * u, y, 14 * u, E);
                y += 3.6f * u;
                fill.setColor(Color.argb(48, 255, 255, 255));
                g.drawRect(x, y, x + 34 * u, y + Math.max(1, .1f * u), fill);
                y += .8f * u;
            }
            if (s.note.length() > 0) {
                tp.setTextSize(2 * u);
                tp.setTypeface(Typeface.DEFAULT_BOLD);
                float nw = Math.min(46 * u, tp.measureText(s.note) + 1);
                box(g, x, y + 1.2f * u, nw + 3.4f * u, 4.6f * u, 1 * u, GOLD);
                text(g, s.note, 2 * u, true, Color.rgb(42, 28, 0), x + 1.7f * u, y + 2.2f * u, nw + u, L);
            }
            if (s.self && s.code.length() > 0) {
                String t = Cfg.SITE + "/play.html?c=" + s.code;
                if (!t.equals(qrText)) {
                    qr = Qr.make(t);
                    qrText = t;
                }
                int n = qr.length;
                float cell = Math.max(2, (float) Math.floor(29 * u / (n + 6))), qs = cell * (n + 6), qx = Math.round(W / 2 + 43 * u - qs), qy = Math.round(H / 2 - qs / 2 - 2 * u);
                box(g, qx, qy, qs, qs, 1.4f * u, Color.WHITE);
                fill.setColor(Color.BLACK);
                fill.setAntiAlias(false);
                for (int a = 0; a < n; a++) for (int b = 0; b < n; b++) if (qr[a][b]) g.drawRect(qx + (b + 3) * cell, qy + (a + 3) * cell, qx + (b + 4) * cell, qy + (a + 4) * cell, fill);
                fill.setAntiAlias(true);
                text(g, "Камераи телефонро ба QR нигоҳ доред", 1.8f * u, false, DIM, qx - 5 * u, qy + qs + 1.2f * u, qs + 10 * u, C);
            }
        }
        if (s != null && s.paired) {
            text(g, s.shop, 1.9f * u, false, DIM, W / 2 - 43 * u, H - 5.4f * u, 50 * u, L);
            text(g, State.hm(s.serverNow()), 1.9f * u, false, DIM, W / 2 + 23 * u, H - 5.4f * u, 20 * u, E);
        }
        g.restore();
        if (!app.net) {
            box(g, 0, 0, W, 4 * u, 0, Color.rgb(122, 31, 31));
            text(g, "Интернет нест — пайваст мешавем…", 1.8f * u, false, Color.WHITE, 0, .7f * u, W, C);
        }
    }

    private void staff(Canvas g, float W, float H, float u) {
        Layout.Alignment C = Layout.Alignment.ALIGN_CENTER;
        if (mode == PIN) {
            text(g, "Рамзи соҳибкор", 3 * u, true, Color.WHITE, 0, 5 * u, W, C);
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < pin.length(); i++) b.append("● ");
            text(g, b.length() == 0 ? "—" : b.toString().trim(), 3 * u, true, GOLD, 0, 10 * u, W, C);
            text(g, msg, 1.9f * u, false, Color.rgb(255, 170, 160), 0, 14.6f * u, W, C);
            float k = 7.4f * u, gap = 1 * u, x0 = W / 2 - (k * 3 + gap * 2) / 2, y0 = 18.5f * u;
            for (int i = 0; i < 12; i++) {
                float x = x0 + i % 3 * (k + gap), y = y0 + i / 3 * (k + gap);
                box(g, x, y, k, k, 1.4f * u, i == sel ? GOLD : Color.argb(40, 255, 255, 255));
                text(g, KEYS[i], 3 * u, true, i == sel ? Color.rgb(42, 28, 0) : Color.WHITE, x, y + 1.9f * u, k, C);
            }
        } else {
            text(g, "Корманд", 3.4f * u, true, Color.WHITE, 0, 9 * u, W, C);
            for (int i = 0; i < ITEMS.length; i++) {
                float w = 44 * u, x = W / 2 - w / 2, y = 17 * u + i * 7.4f * u;
                box(g, x, y, w, 6.2f * u, 1.4f * u, i == sel ? GOLD : Color.argb(40, 255, 255, 255));
                text(g, ITEMS[i], 2.4f * u, true, i == sel ? Color.rgb(42, 28, 0) : Color.WHITE, x, y + 1.5f * u, w, C);
            }
        }
    }

    /** 30 сония бе амал — боз ба экрани қулф. */
    void idle() {
        if (mode != NORMAL && SystemClock.elapsedRealtime() - lastKey > 30000) reset();
    }

    void reset() {
        mode = NORMAL;
        pin = "";
        msg = "";
        sel = 0;
        invalidate();
    }

    private void openPin() {
        mode = Cfg.hasPin(getContext()) ? PIN : MENU;
        pin = "";
        msg = "";
        sel = mode == PIN ? 4 : 0;
        invalidate();
    }

    private void digit(String d) {
        if (d.equals("⌫")) {
            if (pin.length() > 0) pin = pin.substring(0, pin.length() - 1);
        } else if (d.equals("OK")) {
            if (SystemClock.elapsedRealtime() < until) msg = "Бисёр хато шуд. Як дақиқа интизор шавед.";
            else if (Cfg.checkPin(getContext(), pin)) {
                fails = 0;
                mode = MENU;
                sel = 0;
                msg = "";
            } else {
                msg = "Рамз нодуруст аст.";
                if (++fails >= 5) {
                    fails = 0;
                    until = SystemClock.elapsedRealtime() + 60000;
                }
            }
            pin = "";
        } else if (pin.length() < 12) pin += d;
        invalidate();
    }

    /** Ҳамаи тугмаҳои пулт дар ҳолати қулф ин ҷо меоянд (аз равзана ё аз KeyService). */
    boolean key(KeyEvent e) {
        int k = e.getKeyCode();
        long now = SystemClock.elapsedRealtime();
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN, ok = k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER || k == KeyEvent.KEYCODE_BUTTON_A;
        if (mode == NORMAL) {
            // менюи корманд: OK-ро 1,5 сония дошта истодан, Menu ё се бор Back
            if (ok && down) {
                if (e.getRepeatCount() == 0) downAt = now;
                else if (downAt > 0 && now - downAt > 1500) {
                    downAt = 0;
                    lastKey = now;
                    openPin();
                }
            } else if (ok) {
                if (downAt > 0 && now - downAt > 1500) {
                    lastKey = now;
                    openPin();
                }
                downAt = 0;
            } else if (down && k == KeyEvent.KEYCODE_MENU) {
                lastKey = now;
                openPin();
            } else if (!down && k == KeyEvent.KEYCODE_BACK) {
                backs = now - backAt < 1500 ? backs + 1 : 1;
                backAt = now;
                if (backs >= 3) {
                    backs = 0;
                    lastKey = now;
                    openPin();
                }
            }
            return true;
        }
        if (!down || (e.getRepeatCount() > 0 && ok)) return true;
        lastKey = now;
        if (k == KeyEvent.KEYCODE_BACK) {
            reset();
            return true;
        }
        if (mode == PIN) {
            if (k >= KeyEvent.KEYCODE_0 && k <= KeyEvent.KEYCODE_9) digit(String.valueOf(k - KeyEvent.KEYCODE_0));
            else if (k >= KeyEvent.KEYCODE_NUMPAD_0 && k <= KeyEvent.KEYCODE_NUMPAD_9) digit(String.valueOf(k - KeyEvent.KEYCODE_NUMPAD_0));
            else if (k == KeyEvent.KEYCODE_DEL) digit("⌫");
            else if (ok) digit(KEYS[sel]);
            else if (k == KeyEvent.KEYCODE_DPAD_LEFT && sel % 3 > 0) sel--;
            else if (k == KeyEvent.KEYCODE_DPAD_RIGHT && sel % 3 < 2) sel++;
            else if (k == KeyEvent.KEYCODE_DPAD_UP && sel > 2) sel -= 3;
            else if (k == KeyEvent.KEYCODE_DPAD_DOWN && sel < 9) sel += 3;
        } else if (k == KeyEvent.KEYCODE_DPAD_UP) sel = Math.max(0, sel - 1);
        else if (k == KeyEvent.KEYCODE_DPAD_DOWN) sel = Math.min(ITEMS.length - 1, sel + 1);
        else if (ok) {
            int n = sel;
            reset();
            app.staff(n);
        }
        invalidate();
        return true;
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int k = e.getKeyCode();
        if (k == KeyEvent.KEYCODE_POWER || k == KeyEvent.KEYCODE_SLEEP || k == KeyEvent.KEYCODE_WAKEUP) return super.dispatchKeyEvent(e);
        return key(e);
    }
}
