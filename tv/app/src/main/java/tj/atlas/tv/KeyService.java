package tj.atlas.tv;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;

/** Қулфи пулт: дар ҳолати баста тугмаҳо танҳо ба экрани Атлас мераванд. Матни экранро намехонад. */
public final class KeyService extends AccessibilityService {
    static KeyService me;

    @Override
    protected void onServiceConnected() {
        me = this;
        if (LockService.me != null) LockService.me.rebind();
        else if (Cfg.on(this)) LockService.start(this);
    }

    @Override
    protected boolean onKeyEvent(KeyEvent e) {
        LockService l = LockService.me;
        int k = e.getKeyCode();
        if (l == null || !l.isLocked() || k == KeyEvent.KEYCODE_POWER || k == KeyEvent.KEYCODE_SLEEP || k == KeyEvent.KEYCODE_WAKEUP) return false;
        LockView v = l.view();
        return v != null && v.key(e);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent e) {}

    @Override
    public void onInterrupt() {}

    @Override
    public boolean onUnbind(Intent i) {
        me = null;
        if (LockService.me != null) LockService.me.rebind();
        return super.onUnbind(i);
    }
}
