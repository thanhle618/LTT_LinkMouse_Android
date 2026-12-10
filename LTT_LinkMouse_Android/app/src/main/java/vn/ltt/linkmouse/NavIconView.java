package vn.ltt.linkmouse;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/** Bốn biểu tượng: tam giác (Quay lại), tròn (Màn hình chính), vuông (Gần đây) giống thật của Android, và ngôi sao (Thêm). */
final class NavIconView extends View {
    static final int BACK = 0, HOME = 1, RECENTS = 2, STAR = 3;
    private final int kind;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path tri = new Path();
    private final RectF box = new RectF();

    NavIconView(Context c, int kind) {
        super(c);
        this.kind = kind;
        fill.setStyle(Paint.Style.FILL);
        setContentDescription(kind == BACK ? "Quay lại" : kind == HOME ? "Màn hình chính" : kind == RECENTS ? "Ứng dụng gần đây" : "Thêm");
    }

    @Override protected void onDraw(Canvas c) {
        fill.setColor(isPressed() ? Color.WHITE : Color.rgb(150, 160, 172));
        float cx = getWidth() / 2f, cy = getHeight() / 2f, r = Math.min(getWidth(), getHeight()) * 0.2f;
        if (kind == BACK) {
            // Tam giác hướng sang trái, các góc hơi bo tròn như nút Back của Android.
            tri.reset();
            tri.moveTo(cx + r * 0.85f, cy - r * 1.05f);
            tri.lineTo(cx - r * 0.95f, cy);
            tri.lineTo(cx + r * 0.85f, cy + r * 1.05f);
            tri.close();
            fill.setStrokeJoin(Paint.Join.ROUND);
            fill.setStyle(Paint.Style.FILL_AND_STROKE);
            fill.setStrokeWidth(r * 0.35f);
            c.drawPath(tri, fill);
            fill.setStyle(Paint.Style.FILL);
        } else if (kind == HOME) {
            c.drawCircle(cx, cy, r * 1.08f, fill);
        } else if (kind == RECENTS) {
            box.set(cx - r, cy - r, cx + r, cy + r);
            c.drawRoundRect(box, r * 0.28f, r * 0.28f, fill);
        } else {
            drawStar(c, cx, cy, r * 1.15f);
        }
    }

    /** Ngôi sao 5 cánh, dùng cho nút "Thêm". */
    private void drawStar(Canvas c, float cx, float cy, float r) {
        tri.reset();
        float inner = r * 0.44f;
        for (int i = 0; i < 10; i++) {
            double a = Math.PI / 2 + i * Math.PI / 5;
            float rad = (i % 2 == 0) ? r : inner;
            float x = cx - (float) (Math.cos(a) * rad), y = cy - (float) (Math.sin(a) * rad);
            if (i == 0) tri.moveTo(x, y); else tri.lineTo(x, y);
        }
        tri.close();
        c.drawPath(tri, fill);
    }

    @Override public void setPressed(boolean p) { super.setPressed(p); invalidate(); }
}
