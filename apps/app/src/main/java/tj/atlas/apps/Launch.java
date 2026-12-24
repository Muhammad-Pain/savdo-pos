package tj.atlas.apps;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import com.google.androidbrowserhelper.trusted.LauncherActivity;

/**
 * Китобхона то анҷоми аниматсияи кушодашавӣ мунтазир мешавад; агар дар телефон аниматсия хомӯш бошад,
 * Android онро хабар намедиҳад ва барнома дар саҳифаи аввал мемонад. Мо худамон хабар медиҳем,
 * ва агар Chrome боз ҳам ҷавоб надиҳад — сайтро дар браузери оддӣ мекушоем.
 */
public class Launch extends LauncherActivity {
    private final Handler ui = new Handler(Looper.getMainLooper());
    private boolean front;
    private final Runnable nudge = () -> { if (front && !isFinishing()) onEnterAnimationComplete(); };
    private final Runnable rescue = () -> {
        if (!front || isFinishing()) return;
        Uri u = getIntent().getData();
        if (u == null) u = Uri.parse(getString(R.string.home));
        Intent i = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_BROWSER);
        i.setData(u);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try { startActivity(i); finish(); } catch (ActivityNotFoundException ignored) { }
    };

    @Override
    protected void onResume() {
        super.onResume();
        front = true;
        ui.postDelayed(nudge, 900);
        ui.postDelayed(nudge, 2500);
        ui.postDelayed(nudge, 5000);
        ui.postDelayed(rescue, 15000);
    }

    @Override
    protected void onPause() {
        front = false;
        ui.removeCallbacksAndMessages(null);
        super.onPause();
    }

    // Кор анҷом шуд: Chrome дар ҳамин равзана кушода аст. Агар ин саҳифа зери он монад, баъди навшавии Chrome
    // пахши аввали нишон барномаро танҳо мепӯшад.
    @Override
    protected void onStop() {
        super.onStop();
        if (!isChangingConfigurations() && !isFinishing()) finish();
    }
}
