package tj.atlas.tv;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;
import java.security.SecureRandom;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/** Танзимот: калиди экран, рамзи соҳибкор, баромади HDMI. */
final class Cfg {
    static final String SITE = "https://atlas-kassa.vercel.app";
    static final String API = "https://etekwzujmwnvawlamyip.supabase.co";
    static final String KEY = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6ImV0ZWt3enVqbXdudmF3bGFteWlwIiwicm9sZSI6ImFub24iLCJpYXQiOjE3OTQ1Nzg5NDQsImV4cCI6MjExMDE1NDk0NH0.bck1xwHLQYeBJs9YqWAhSUQ3KjtUVsw-OmyYUn4UUeU";

    private Cfg() {}

    static SharedPreferences p(Context c) {
        return c.getApplicationContext().getSharedPreferences("atlas", Context.MODE_PRIVATE);
    }

    static String api(Context c) {
        return BuildConfig.DEBUG ? p(c).getString("api", API) : API;
    }

    static synchronized String screenKey(Context c) {
        String k = p(c).getString("key", "");
        if (k.length() >= 24) return k;
        byte[] b = new byte[24];
        new SecureRandom().nextBytes(b);
        StringBuilder s = new StringBuilder();
        for (byte x : b) s.append(String.format("%02x", x & 255));
        p(c).edit().putString("key", s.toString()).commit();
        return s.toString();
    }

    private static byte[] hash(String pin, byte[] salt) throws Exception {
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(new PBEKeySpec(pin.toCharArray(), salt, 8000, 256)).getEncoded();
    }

    static void setPin(Context c, String pin) {
        try {
            byte[] salt = new byte[16];
            new SecureRandom().nextBytes(salt);
            p(c).edit().putString("pin", Base64.encodeToString(salt, Base64.NO_WRAP) + ":" + Base64.encodeToString(hash(pin, salt), Base64.NO_WRAP)).commit();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    static boolean hasPin(Context c) {
        return p(c).getString("pin", "").indexOf(':') > 0;
    }

    static boolean checkPin(Context c, String pin) {
        String v = p(c).getString("pin", "");
        int i = v.indexOf(':');
        if (i < 1) return true;
        try {
            return java.security.MessageDigest.isEqual(hash(pin, Base64.decode(v.substring(0, i), Base64.NO_WRAP)), Base64.decode(v.substring(i + 1), Base64.NO_WRAP));
        } catch (Exception e) {
            return false;
        }
    }

    static boolean on(Context c) {
        return p(c).getBoolean("on", false);
    }
}
