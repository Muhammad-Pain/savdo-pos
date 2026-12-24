package tj.atlas.tv;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;

/** Вақти боқимонда дар гӯшаи экран. */
final class PillView extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    String text = "", sub = "";
    boolean warn;

    PillView(Context c) {
        super(c);
    }

    @Override
    protected void onDraw(Canvas g) {
        float w = getWidth(), h = getHeight(), r = Math.min(h / 2, w / 12);
        p.setColor(warn ? Color.argb(230, 138, 75, 6) : Color.argb(215, 10, 40, 47));
        g.drawRoundRect(new RectF(0, 0, w, h), r, r, p);
        p.setColor(Color.WHITE);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(Typeface.DEFAULT_BOLD);
        if (sub.length() == 0) {
            p.setTextSize(h * .56f);
            g.drawText(text, w / 2, h * .7f, p);
        } else {
            p.setTextSize(h * .36f);
            g.drawText(text, w / 2, h * .44f, p);
            p.setTypeface(Typeface.DEFAULT);
            float z = h * .23f;
            p.setTextSize(z);
            float m = p.measureText(sub);
            if (m > w * .94f) p.setTextSize(z * w * .94f / m);
            g.drawText(sub, w / 2, h * .8f, p);
        }
    }
}
