package tj.atlas.tv;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.media.tv.TvInputInfo;
import android.media.tv.TvInputManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.List;

/** Танзими аввал: рамз, иҷозатҳо, HDMI, оғоз. */
public final class MainActivity extends Activity {
    static long okUntil;
    private boolean ok;
    private Button bPin, bDraw, bKeys, bHdmi, bGo;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Intent i = getIntent();
        if (BuildConfig.DEBUG && i.hasExtra("api")) { // санҷиши худкор
            Cfg.p(this).edit().putString("api", i.getStringExtra("api")).putBoolean("on", true).commit();
            if (i.hasExtra("pin")) Cfg.setPin(this, i.getStringExtra("pin"));
            LockService.start(this);
            ok = true;
        }
        if (SystemClock.elapsedRealtime() < okUntil || !Cfg.hasPin(this)) ok = true;
        build();
        if (!ok) ask();
    }

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    private TextView label(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(t.getTypeface(), android.graphics.Typeface.BOLD);
        return t;
    }

    private Button row(LinearLayout to, View.OnClickListener l) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        b.setPadding(dp(20), dp(10), dp(20), dp(10));
        StateListDrawable d = new StateListDrawable();
        GradientDrawable f = new GradientDrawable(), n = new GradientDrawable();
        f.setCornerRadius(dp(12));
        f.setColor(Color.rgb(255, 212, 121));
        n.setCornerRadius(dp(12));
        n.setColor(Color.argb(40, 255, 255, 255));
        d.addState(new int[] {android.R.attr.state_focused}, f);
        d.addState(new int[] {android.R.attr.state_pressed}, f);
        d.addState(new int[] {}, n);
        b.setBackground(d);
        b.setTextColor(new android.content.res.ColorStateList(new int[][] {{android.R.attr.state_focused}, {}}, new int[] {Color.rgb(42, 28, 0), Color.WHITE}));
        b.setOnClickListener(l);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(8);
        to.addView(b, p);
        return b;
    }

    private void build() {
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setPadding(dp(56), dp(28), dp(56), dp(28));
        v.addView(label("Атлас ТВ", 28, Color.WHITE, true));
        v.addView(label("Қулфи вақт барои PlayStation: мизоҷ QR-ро скан мекунад, пардохт мекунад ва экран кушода мешавад.", 15, Color.rgb(205, 226, 230), false));
        bPin = row(v, x -> newPin());
        bDraw = row(v, x -> open(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())), new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)));
        bKeys = row(v, x -> open(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS), null));
        bHdmi = row(v, x -> pickHdmi());
        bGo = row(v, x -> go());
        ScrollView s = new ScrollView(this);
        s.setFillViewport(true);
        s.addView(v);
        getWindow().setBackgroundDrawable(new ColorDrawable(Color.rgb(8, 44, 52)));
        setContentView(s);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    private void refresh() {
        boolean pin = Cfg.hasPin(this), draw = Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(this), keys = KeyService.me != null;
        String h = Cfg.p(this).getString("hdmiName", "");
        bPin.setText((pin ? "✓  " : "1.  ") + "Рамзи соҳибкор" + (pin ? " — гузошта шуд" : " — гузоред"));
        bDraw.setText((draw ? "✓  " : keys ? "—  " : "2.  ") + "Иҷозати намоиш аз болои барномаҳо" + (draw ? " — ҳаст" : keys ? " — лозим нест" : " — «Атлас ТВ»-ро фаъол кунед"));
        bKeys.setText((keys ? "✓  " : "3.  ") + "Қулфи пулт (Махсус имконият / Accessibility)" + (keys ? " — фаъол" : " — «Атлас ТВ»-ро фаъол кунед"));
        bHdmi.setText((h.length() > 0 ? "✓  " : "4.  ") + "PlayStation ба куҷо пайваст аст" + (h.length() > 0 ? " — " + h : " — интихоб кунед"));
        bGo.setText(LockService.me != null && Cfg.on(this) ? "Экранро ҳозир қулф кардан" : "Оғоз");
        View f = !pin ? bPin : !draw && !keys ? bDraw : !keys ? bKeys : bGo;
        f.requestFocus();
    }

    private void open(Intent a, Intent b) {
        try {
            startActivity(a);
        } catch (Exception e) {
            try {
                startActivity(b != null ? b : new Intent(Settings.ACTION_SETTINGS));
            } catch (Exception e2) {
                toast("Дар ин телевизор ин саҳифа нест. Қадами дигарро истифода баред.");
            }
        }
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }

    private EditText field() {
        EditText e = new EditText(this);
        e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        e.setImeOptions(EditorInfo.IME_ACTION_DONE);
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        return e;
    }

    private void newPin() {
        final EditText e = field();
        new AlertDialog.Builder(this).setTitle("Рамзи нав: аз 4 то 12 рақам").setMessage("Бо ин рамз корманд қулфро мекушояд. Ба мизоҷон нагӯед.").setView(e)
                .setPositiveButton("Нигоҳ доштан", (d, w) -> {
                    String p = e.getText().toString();
                    if (!p.matches("\\d{4,12}")) toast("Рамз аз 4 рақам кам набошад.");
                    else Cfg.setPin(this, p);
                    refresh();
                }).setNegativeButton("Бекор", null).show();
    }

    private void ask() {
        final EditText e = field();
        final AlertDialog a = new AlertDialog.Builder(this).setTitle("Рамзи соҳибкор").setView(e).setPositiveButton("Кушодан", null).setNegativeButton("Пӯшидан", (d, w) -> finish()).setCancelable(false).create();
        a.show();
        a.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(x -> {
            if (Cfg.checkPin(this, e.getText().toString())) {
                ok = true;
                a.dismiss();
            } else {
                e.setText("");
                a.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
                e.postDelayed(() -> a.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true), 3000);
                toast("Рамз нодуруст аст.");
            }
        });
    }

    private void pickHdmi() {
        final List<String> ids = new ArrayList<>(), names = new ArrayList<>();
        ids.add("");
        names.add("Худам бо пулт иваз мекунам");
        try {
            TvInputManager m = (TvInputManager) getSystemService(TV_INPUT_SERVICE);
            for (TvInputInfo i : m.getTvInputList()) {
                if (!i.isPassthroughInput() || i.getType() != TvInputInfo.TYPE_HDMI) continue;
                ids.add(i.getId());
                names.add(String.valueOf(i.loadLabel(this)));
            }
        } catch (Exception ignored) {
        }
        if (ids.size() == 1) toast("Ин телевизор рӯйхати HDMI-ро намедиҳад. HDMI-ро бо пулт иваз кунед.");
        new AlertDialog.Builder(this).setTitle("PlayStation ба кадом баромад пайваст аст?").setItems(names.toArray(new String[0]), (d, n) -> {
            Cfg.p(this).edit().putString("hdmi", ids.get(n)).putString("hdmiName", names.get(n)).commit();
            refresh();
        }).show();
    }

    private void go() {
        if (!Cfg.hasPin(this)) {
            toast("Аввал рамзи соҳибкорро гузоред.");
            newPin();
            return;
        }
        if (!LockService.canDraw(this)) {
            toast("Аввал иҷозати 2 ё 3-ро диҳед.");
            bDraw.requestFocus();
            return;
        }
        Cfg.p(this).edit().putBoolean("on", true).commit();
        if (LockService.me != null) LockService.me.lockNow();
        else LockService.start(this);
        finish();
    }
}
