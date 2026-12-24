package tj.atlas.tv;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Телевизор фурӯзон ё барнома нав шуд — қулф худаш оғоз мешавад. */
public final class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        if (Cfg.on(c)) LockService.start(c);
    }
}
