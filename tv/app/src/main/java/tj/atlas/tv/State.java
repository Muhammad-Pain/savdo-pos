package tj.atlas.tv;

import android.os.SystemClock;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/** Ҳолати экран аз сервер. Вақт аз соати сервер ва elapsedRealtime ҳисоб мешавад, на аз соати телевизор. */
final class State {
    boolean paired, open, off, service, self, timed, paused, session;
    String pin = "", shop = "", name = "", code = "", note = "";
    long id, now, ends, runFrom, at = SystemClock.elapsedRealtime();
    double acc, amount;
    final List<String[]> packs = new ArrayList<>();

    private static final Pattern ISO = Pattern.compile("(\\d{4})-(\\d\\d)-(\\d\\d)[T ](\\d\\d):(\\d\\d):(\\d\\d)(?:\\.(\\d{1,9}))?(Z|[+-]\\d\\d(?::?\\d\\d)?)?");

    static long time(String v) {
        Matcher m = ISO.matcher(v == null ? "" : v);
        if (!m.find()) return 0;
        Calendar c = Calendar.getInstance(TimeZone.getTimeZone("GMT"), Locale.ROOT);
        c.clear();
        c.set(i(m.group(1)), i(m.group(2)) - 1, i(m.group(3)), i(m.group(4)), i(m.group(5)), i(m.group(6)));
        long t = c.getTimeInMillis();
        String f = m.group(7), z = m.group(8);
        if (f != null) t += i((f + "000").substring(0, 3));
        if (z != null && z.length() >= 3) {
            String d = z.replace(":", "");
            long o = (i(d.substring(1, 3)) * 60L + (d.length() >= 5 ? i(d.substring(3, 5)) : 0)) * 60000L;
            t += z.charAt(0) == '-' ? o : -o;
        }
        return t;
    }

    private static int i(String s) {
        return Integer.parseInt(s);
    }

    static String money(double v) {
        String s = String.format(Locale.ROOT, "%.2f", v).replaceAll("0+$", "").replaceAll("\\.$", "");
        return s.replace('.', ',') + " с.";
    }

    static String dur(int m) {
        int h = m / 60, r = m % 60;
        return h > 0 ? h + " соат" + (r > 0 ? " " + r + " дақ" : "") : r + " дақ";
    }

    static String clock(double sec) {
        int s = Math.max(0, (int) Math.floor(sec));
        return String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60);
    }

    static String hm(long t) {
        long m = t / 60000L + 300; // Душанбе, UTC+5
        return String.format(Locale.ROOT, "%02d:%02d", m / 60 % 24, m % 60);
    }

    private static String str(JSONObject o, String k) {
        return o == null || o.isNull(k) ? "" : o.optString(k, "");
    }

    static State parse(String json) throws Exception {
        JSONObject d = new JSONObject(json);
        if (!d.has("paired")) throw new Exception("json");
        State s = new State();
        s.paired = d.optBoolean("paired");
        s.open = d.optBoolean("open");
        s.off = d.optBoolean("off");
        s.service = d.optBoolean("service");
        s.pin = str(d, "pin");
        s.now = time(str(d, "now"));
        JSONObject st = d.optJSONObject("station"), o = d.optJSONObject("opts"), ss = d.optJSONObject("session"), p = d.optJSONObject("pending"), b = d.optJSONObject("booking");
        s.shop = str(d.optJSONObject("shop"), "name");
        s.name = str(st, "name");
        s.code = str(st, "code");
        s.self = o != null && o.optBoolean("self");
        if (ss != null) {
            s.session = true;
            s.id = ss.optLong("id");
            s.timed = "timed".equals(str(ss, "mode"));
            s.paused = "paused".equals(str(ss, "status"));
            s.ends = time(str(ss, "ends_at"));
            s.runFrom = time(str(ss, "run_from"));
            s.acc = ss.optDouble("acc_sec", 0);
            s.amount = ss.optDouble("amount", 0);
        }
        JSONArray a = d.optJSONArray("packs");
        for (int n = 0; a != null && n < a.length() && n < 5; n++) s.packs.add(new String[] {str(a.getJSONObject(n), "name"), money(a.getJSONObject(n).optDouble("price", 0))});
        if (s.packs.isEmpty() && st != null) s.packs.add(new String[] {"1 соат", money(hour(st, o, s.now))});
        if (p != null) s.note = "cash".equals(str(p, "method")) ? "Ба касса " + money(p.optDouble("amount", 0)) + " диҳед — " + dur(p.optInt("minutes")) : "Пардохт санҷида мешавад…";
        else if (b != null) s.note = "Брон: " + str(b, "name") + ", соати " + hm(time(str(b, "start_at")));
        return s;
    }

    private static int min(String v) {
        int n = v.indexOf(':');
        try {
            return n > 0 ? i(v.substring(0, n)) * 60 + i(v.substring(n + 1, n + 3)) : 0;
        } catch (Exception e) {
            return 0;
        }
    }

    /** Нархи як соати оянда бо назардошти нархи шабона. */
    private static double hour(JSONObject st, JSONObject o, long now) {
        double r = st.optDouble("rate", 0), e = st.isNull("rate_eve") ? r : st.optDouble("rate_eve", r), sum = 0, step = Math.max(o == null ? 0.01 : o.optDouble("money", 0.01), 0.01);
        int a = min(str(o, "eve_from")), z = min(str(o, "eve_to")), t = (int) ((now / 60000 + 300) % 1440);
        for (int n = 0; n < 60; n++) {
            int x = (t + n) % 1440;
            sum += (a <= z ? x >= a && x < z : x >= a || x < z) ? e : r;
        }
        return Math.round(sum / 60 / step) * step;
    }

    long serverNow() {
        return now + SystemClock.elapsedRealtime() - at;
    }

    double left() {
        return timed ? Math.max(0, (ends - serverNow()) / 1000.0) : -1;
    }

    double spent() {
        return acc + (runFrom > 0 ? Math.max(0, (serverNow() - runFrom) / 1000.0) : 0);
    }

    boolean isOpen() {
        return paired && open && (service || !(session && timed && left() <= 0));
    }
}
