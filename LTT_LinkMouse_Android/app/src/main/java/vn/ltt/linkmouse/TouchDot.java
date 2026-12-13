package vn.ltt.linkmouse;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Handler;
import android.os.Looper;
import android.view.View;

/** Chấm sáng nhỏ vẽ đè lên màn hình máy bị điều khiển, chỉ nơi máy điều khiển đang rê/chạm (không nhận chạm). Tự tắt sau 1,5 giây đứng yên. */
final class TouchDot extends View {
    private final Paint halo = new Paint(Paint.ANTI_ALIAS_FLAG), core = new Paint(Paint.ANTI_ALIAS_FLAG), ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float d;
    private final Handler h = new Handler(Looper.getMainLooper());
    private float x1, y1, x2, y2;
    private boolean shown, two, pressed;
    private final Runnable hide = new Runnable() { public void run() { shown = false; invalidate(); } };

    TouchDot(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(1.5f * d);
    }

    /** Một điểm; pressed = đang nhấn giữ (đổi sang màu cam, to hơn). */
    void point(float x, float y, boolean pressed) {
        x1 = x; y1 = y; two = false; this.pressed = pressed;
        wake();
    }

    /** Hai ngón (chụm/mở, cuộn hai ngón). */
    void points(float ax, float ay, float bx, float by) {
        x1 = ax; y1 = ay; x2 = bx; y2 = by; two = true; pressed = true;
        wake();
    }

    private void wake() {
        shown = true;
        invalidate();
        h.removeCallbacks(hide);
        h.postDelayed(hide, 1500);
    }

    @Override protected void onDraw(Canvas canvas) {
        if (!shown) return;
        dot(canvas, x1, y1);
        if (two) dot(canvas, x2, y2);
    }

    private void dot(Canvas c, float x, float y) {
        int col = pressed ? 0xFFFF9800 : 0xFF22D3EE;
        float r = (pressed ? 11 : 8) * d;
        halo.setColor(col);
        halo.setAlpha(70);
        c.drawCircle(x, y, r * 2f, halo);
        core.setColor(col);
        c.drawCircle(x, y, r * 0.6f, core);
        ring.setColor(0xFFFFFFFF);
        c.drawCircle(x, y, r, ring);
    }
}
