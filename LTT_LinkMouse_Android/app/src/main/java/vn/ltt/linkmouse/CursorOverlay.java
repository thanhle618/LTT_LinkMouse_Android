package vn.ltt.linkmouse;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/** Con trỏ chuột vẽ đè lên màn hình điện thoại (không nhận chạm). */
final class CursorOverlay extends View {
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path arrow = new Path();
    private float px, py;
    private final float scale;

    CursorOverlay(Context c) {
        super(c);
        scale = c.getResources().getDisplayMetrics().density;
        fill.setColor(0xFFFFFFFF);
        stroke.setColor(0xFF0B1626);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(1.5f * scale);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        float u = scale;
        arrow.moveTo(0, 0);
        arrow.lineTo(0, 17 * u);
        arrow.lineTo(4.5f * u, 13 * u);
        arrow.lineTo(7.5f * u, 20 * u);
        arrow.lineTo(10 * u, 19 * u);
        arrow.lineTo(7 * u, 12 * u);
        arrow.lineTo(12.5f * u, 12 * u);
        arrow.close();
    }

    void moveTo(int x, int y) {
        float oldX = px, oldY = py;
        px = x; py = y;
        int pad = (int) (6 * scale), size = (int) (26 * scale);
        int l = (int) Math.min(oldX, x) - pad, t = (int) Math.min(oldY, y) - pad;
        int r = (int) Math.max(oldX, x) + size + pad, b = (int) Math.max(oldY, y) + size + pad;
        invalidate(l, t, r, b);
    }

    @Override protected void onDraw(Canvas canvas) {
        canvas.save();
        canvas.translate(px, py);
        canvas.drawPath(arrow, fill);
        canvas.drawPath(arrow, stroke);
        canvas.restore();
    }
}
