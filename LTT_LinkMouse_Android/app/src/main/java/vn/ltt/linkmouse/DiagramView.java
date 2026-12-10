package vn.ltt.linkmouse;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/** Hình minh họa vẽ bằng mã (không cần ảnh). Mỗi loại hình ứng với đúng một thao tác trong phần Hướng dẫn. */
final class DiagramView extends View {
    static final int SWIPE = 0, TAP1 = 1, TAP2 = 2, TAP3 = 3, SCROLL2 = 4, DRAG = 5, EDGE = 6, PADBTN = 7, STEP = 8,
            PHONES = 9, SPEED3 = 10, HOLD3 = 11, PINCH = 12, AUDIO = 13, CLIP = 14, FILE = 15, NAVBAR = 16, QUICK = 17,
            TILE = 18, LOCK = 19, WIFI = 20, KEYBOARD = 21, SCREEN = 22, ACCESS = 23, BLACK = 24, FOLDER = 25, VOLUME = 26, SIGNAL = 27;

    private static final int CY = Color.rgb(103, 232, 249), AMBER = Color.rgb(255, 196, 86), DARK = Color.rgb(6, 10, 16);

    private final int type, number;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), stroke = new Paint(Paint.ANTI_ALIAS_FLAG), text = new Paint(Paint.ANTI_ALIAS_FLAG);

    DiagramView(Context c, int type, int number) {
        super(c);
        this.type = type; this.number = number;
        stroke.setStyle(Paint.Style.STROKE); stroke.setStrokeWidth(Ui.dp(c, 2)); stroke.setStrokeCap(Paint.Cap.ROUND); stroke.setStrokeJoin(Paint.Join.ROUND);
        text.setTextAlign(Paint.Align.CENTER); text.setFakeBoldText(true);
    }

    @Override protected void onMeasure(int w, int h) { setMeasuredDimension(Ui.dp(getContext(), 92), Ui.dp(getContext(), 70)); }

    private float dp(float v) { return Ui.dp(getContext(), 1) * v; }

    private void finger(Canvas c, float x, float y, boolean ripple) {
        float r = dp(6);
        fill.setStyle(Paint.Style.FILL); fill.setColor(Color.argb(215, 103, 232, 249));
        c.drawCircle(x, y, r, fill);
        if (ripple) {
            stroke.setColor(Color.argb(150, 103, 232, 249)); stroke.setStrokeWidth(dp(1.5f));
            c.drawCircle(x, y, r * 1.8f, stroke);
            c.drawCircle(x, y, r * 2.6f, stroke);
            stroke.setStrokeWidth(dp(2));
        }
    }

    private void arrow(Canvas c, float x1, float y1, float x2, float y2) {
        stroke.setColor(AMBER);
        c.drawLine(x1, y1, x2, y2, stroke);
        double a = Math.atan2(y2 - y1, x2 - x1);
        float h = dp(6);
        Path p = new Path();
        p.moveTo(x2, y2);
        p.lineTo((float) (x2 - h * Math.cos(a - 0.5)), (float) (y2 - h * Math.sin(a - 0.5)));
        p.moveTo(x2, y2);
        p.lineTo((float) (x2 - h * Math.cos(a + 0.5)), (float) (y2 - h * Math.sin(a + 0.5)));
        c.drawPath(p, stroke);
    }

    private void box(Canvas c, RectF r, float rad, int bg, int line) {
        fill.setStyle(Paint.Style.FILL); fill.setColor(bg);
        c.drawRoundRect(r, rad, rad, fill);
        stroke.setColor(line); c.drawRoundRect(r, rad, rad, stroke);
    }

    private void label(Canvas c, String s, float x, float y, float size, int color) {
        text.setColor(color); text.setTextSize(dp(size)); c.drawText(s, x, y, text);
    }

    /** Ngôi sao 5 cánh, dùng để minh họa nút ★ (Thêm) trong các sơ đồ. */
    private void star(Canvas c, float cx, float cy, float r, Paint paint) {
        Path p = new Path();
        float inner = r * 0.44f;
        for (int i = 0; i < 10; i++) {
            double a = Math.PI / 2 + i * Math.PI / 5;
            float rad = (i % 2 == 0) ? r : inner;
            float x = cx - (float) (Math.cos(a) * rad), y = cy - (float) (Math.sin(a) * rad);
            if (i == 0) p.moveTo(x, y); else p.lineTo(x, y);
        }
        p.close();
        c.drawPath(p, paint);
    }

    private void phone(Canvas c, float l, float t, float r, float b, int color, boolean mirrored) {
        stroke.setColor(color);
        RectF rect = new RectF(l, t, r, b);
        box(c, rect, dp(7), Color.rgb(10, 16, 26), color);
        if (mirrored) {
            RectF in = new RectF(l + dp(4), t + dp(6), r - dp(4), b - dp(10));
            fill.setColor(Color.argb(90, 103, 232, 249)); c.drawRoundRect(in, dp(2), dp(2), fill);
            fill.setColor(Color.argb(150, 255, 255, 255));
            for (int i = 0; i < 3; i++) c.drawCircle(in.left + dp(5) + i * dp(7), in.top + dp(6), dp(2), fill);
        }
    }

    private void speaker(Canvas c, float x, float y) {
        fill.setStyle(Paint.Style.FILL); fill.setColor(Color.WHITE);
        Path p = new Path();
        p.moveTo(x - dp(10), y - dp(5)); p.lineTo(x - dp(4), y - dp(5)); p.lineTo(x + dp(3), y - dp(11));
        p.lineTo(x + dp(3), y + dp(11)); p.lineTo(x - dp(4), y + dp(5)); p.lineTo(x - dp(10), y + dp(5)); p.close();
        c.drawPath(p, fill);
        stroke.setColor(AMBER);
        c.drawArc(new RectF(x + dp(2), y - dp(6), x + dp(12), y + dp(6)), -50, 100, false, stroke);
        c.drawArc(new RectF(x - dp(2), y - dp(12), x + dp(18), y + dp(12)), -50, 100, false, stroke);
    }

    private void page(Canvas c, float x, float y, float w, float h, boolean image) {
        RectF r = new RectF(x, y, x + w, y + h);
        box(c, r, dp(3), Color.WHITE, Color.rgb(160, 170, 185));
        fill.setColor(image ? Color.rgb(80, 170, 120) : Color.rgb(160, 170, 185));
        if (image) { c.drawCircle(x + w * 0.35f, y + h * 0.35f, dp(3), fill); Path p = new Path(); p.moveTo(x + dp(3), y + h - dp(4)); p.lineTo(x + w * 0.45f, y + h * 0.5f); p.lineTo(x + w - dp(3), y + h - dp(4)); p.close(); c.drawPath(p, fill); }
        else for (int i = 0; i < 4; i++) c.drawRect(x + dp(4), y + dp(5) + i * dp(5), x + w - dp(4) - (i == 3 ? dp(6) : 0), y + dp(7) + i * dp(5), fill);
    }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), pad = dp(2);
        float cx = w / 2, cy = h / 2;
        stroke.setStrokeWidth(dp(2));
        switch (type) {
            case STEP:
                fill.setStyle(Paint.Style.FILL); fill.setColor(Ui.BLUE);
                c.drawCircle(cx, cy, Math.min(w, h) / 2 - pad - dp(8), fill);
                label(c, String.valueOf(number), cx, cy + dp(8), 24, Color.WHITE);
                return;
            case PHONES:
                phone(c, w * 0.10f, h * 0.12f, w * 0.40f, h * 0.88f, Ui.CYAN, true);
                phone(c, w * 0.60f, h * 0.12f, w * 0.90f, h * 0.88f, Ui.GREEN, false);
                arrow(c, w * 0.56f, h * 0.5f, w * 0.44f, h * 0.5f);
                return;
            case SCREEN:
                phone(c, w * 0.30f, h * 0.06f, w * 0.70f, h * 0.94f, Ui.CYAN, true);
                finger(c, cx, cy + dp(8), true);
                return;
            case AUDIO:
                speaker(c, cx - dp(6), cy);
                return;
            case CLIP: {
                RectF b = new RectF(cx - dp(16), cy - dp(20), cx + dp(16), cy + dp(20));
                box(c, b, dp(4), Color.rgb(230, 235, 245), Color.rgb(160, 170, 185));
                fill.setColor(Ui.BLUE); c.drawRoundRect(new RectF(cx - dp(8), cy - dp(24), cx + dp(8), cy - dp(16)), dp(3), dp(3), fill);
                fill.setColor(Color.rgb(120, 130, 150));
                for (int i = 0; i < 3; i++) c.drawRect(cx - dp(10), cy - dp(8) + i * dp(9), cx + dp(10), cy - dp(5) + i * dp(9), fill);
                return;
            }
            case FILE:
                page(c, w * 0.12f, h * 0.2f, dp(24), dp(32), false);
                page(c, w * 0.12f + dp(12), h * 0.12f, dp(24), dp(32), true);
                arrow(c, w * 0.58f, cy, w * 0.9f, cy);
                return;
            case FOLDER: {
                fill.setStyle(Paint.Style.FILL); fill.setColor(AMBER);
                c.drawRoundRect(new RectF(cx - dp(24), cy - dp(14), cx - dp(2), cy - dp(8)), dp(3), dp(3), fill);
                c.drawRoundRect(new RectF(cx - dp(24), cy - dp(10), cx + dp(24), cy + dp(16)), dp(4), dp(4), fill);
                label(c, "Tải xuống", cx, cy + dp(9), 8, DARK);
                return;
            }
            case NAVBAR: {
                RectF r = new RectF(pad, cy - dp(16), w - pad, cy + dp(16));
                box(c, r, dp(16), DARK, Ui.LINE);
                fill.setColor(Color.WHITE); stroke.setColor(Color.WHITE); stroke.setStrokeWidth(dp(1.8f));
                float x1 = w * 0.16f, x2 = w * 0.38f, x3 = w * 0.60f, x4 = w * 0.84f;
                Path t = new Path(); t.moveTo(x1 + dp(5), cy - dp(7)); t.lineTo(x1 - dp(5), cy); t.lineTo(x1 + dp(5), cy + dp(7)); t.close();
                stroke.setStyle(Paint.Style.STROKE); c.drawPath(t, stroke);
                c.drawCircle(x2, cy, dp(7), stroke);
                c.drawRoundRect(new RectF(x3 - dp(6), cy - dp(6), x3 + dp(6), cy + dp(6)), dp(2), dp(2), stroke);
                star(c, x4, cy, dp(8), stroke);
                stroke.setStrokeWidth(dp(2));
                return;
            }
            case QUICK: {
                fill.setColor(Color.WHITE);
                star(c, cx, cy, dp(13), fill);
                label(c, "Thêm", cx, cy + dp(26), 9, Ui.MUTED);
                return;
            }
            case TILE: {
                float tw = dp(26), th = dp(20), gap = dp(4), x0 = cx - (3 * tw + 2 * gap) / 2, y0 = cy - th / 2;
                for (int i = 0; i < 3; i++) {
                    RectF r = new RectF(x0 + i * (tw + gap), y0, x0 + i * (tw + gap) + tw, y0 + th);
                    boolean mine = i == 2;
                    box(c, r, dp(10), mine ? Ui.BLUE : Color.rgb(60, 70, 88), mine ? Ui.BLUE : Color.rgb(60, 70, 88));
                    label(c, i == 0 ? "Wi" : i == 1 ? "BT" : "L", r.centerX(), r.centerY() + dp(3.5f), 9, Color.WHITE);
                }
                label(c, "Cài đặt nhanh", cx, y0 + th + dp(14), 8, Ui.MUTED);
                return;
            }
            case LOCK: {
                fill.setStyle(Paint.Style.FILL); fill.setColor(AMBER);
                c.drawRoundRect(new RectF(cx - dp(13), cy - dp(2), cx + dp(13), cy + dp(18)), dp(4), dp(4), fill);
                stroke.setColor(AMBER); c.drawArc(new RectF(cx - dp(9), cy - dp(18), cx + dp(9), cy + dp(4)), 180, 180, false, stroke);
                c.drawLine(cx - dp(9), cy - dp(7), cx - dp(9), cy - dp(2), stroke); c.drawLine(cx + dp(9), cy - dp(7), cx + dp(9), cy - dp(2), stroke);
                fill.setColor(DARK); c.drawCircle(cx, cy + dp(8), dp(2.5f), fill);
                return;
            }
            case WIFI: {
                stroke.setColor(CY); stroke.setStyle(Paint.Style.STROKE);
                for (int i = 1; i <= 3; i++) c.drawArc(new RectF(cx - dp(9) * i, cy + dp(12) - dp(9) * i, cx + dp(9) * i, cy + dp(12) + dp(9) * i), 225, 90, false, stroke);
                fill.setStyle(Paint.Style.FILL); fill.setColor(CY); c.drawCircle(cx, cy + dp(12), dp(2.5f), fill);
                return;
            }
            case KEYBOARD: {
                RectF r = new RectF(pad + dp(4), cy - dp(15), w - pad - dp(4), cy + dp(15));
                box(c, r, dp(6), DARK, Ui.LINE);
                fill.setColor(Color.rgb(120, 140, 165));
                for (int row = 0; row < 2; row++) for (int i = 0; i < 6; i++)
                    c.drawRoundRect(new RectF(r.left + dp(5) + i * dp(11), r.top + dp(5) + row * dp(10), r.left + dp(5) + i * dp(11) + dp(8), r.top + dp(11) + row * dp(10)), dp(1), dp(1), fill);
                c.drawRoundRect(new RectF(r.left + dp(14), r.bottom - dp(9), r.right - dp(14), r.bottom - dp(4)), dp(1), dp(1), fill);
                return;
            }
            case ACCESS: {
                RectF r = new RectF(cx - dp(24), cy - dp(11), cx + dp(24), cy + dp(11));
                box(c, r, dp(11), Ui.OK, Ui.OK);
                fill.setColor(Color.WHITE); c.drawCircle(cx + dp(13), cy, dp(8), fill);
                return;
            }
            case BLACK: {
                phone(c, w * 0.30f, h * 0.06f, w * 0.70f, h * 0.94f, Ui.LINE, false);
                fill.setStyle(Paint.Style.FILL); fill.setColor(Color.BLACK);
                c.drawRoundRect(new RectF(w * 0.30f + dp(4), h * 0.06f + dp(6), w * 0.70f - dp(4), h * 0.94f - dp(10)), dp(2), dp(2), fill);
                stroke.setColor(Ui.ERR); c.drawLine(cx - dp(7), cy - dp(7), cx + dp(7), cy + dp(7), stroke); c.drawLine(cx + dp(7), cy - dp(7), cx - dp(7), cy + dp(7), stroke);
                return;
            }
            case VOLUME: {
                speaker(c, cx, cy + dp(2));
                stroke.setColor(Color.WHITE); stroke.setStrokeWidth(dp(1.8f));
                arrow(c, cx - dp(30), cy - dp(2), cx - dp(17), cy - dp(2));
                arrow(c, cx + dp(17), cy - dp(2), cx + dp(30), cy - dp(2));
                label(c, "−", cx - dp(34), cy - dp(2), 11, Ui.MUTED);
                label(c, "+", cx + dp(34), cy - dp(2), 11, Ui.MUTED);
                stroke.setStrokeWidth(dp(2));
                return;
            }
            case SIGNAL: {
                int[] cols = {Color.parseColor("#2E7D32"), Color.parseColor("#66BB6A"), Color.parseColor("#FBC02D"), Color.parseColor("#EF6C00"), Color.parseColor("#D32F2F")};
                float sw = dp(9), gap = dp(3), total = 5 * sw + 4 * gap, x0 = cx - total / 2, y0 = cy - dp(14);
                fill.setStyle(Paint.Style.FILL);
                for (int i = 0; i < 5; i++) { fill.setColor(cols[i]); c.drawRoundRect(new RectF(x0 + i * (sw + gap), y0, x0 + i * (sw + gap) + sw, y0 + dp(16)), dp(2), dp(2), fill); }
                label(c, "Tín hiệu", cx, y0 + dp(30), 8, Ui.MUTED);
                return;
            }
            default: break;
        }
        // Các hình còn lại vẽ trong khung bàn di chuột.
        RectF pad0 = new RectF(pad, pad, w - pad, h - pad);
        float btnH = type == PADBTN ? h * 0.26f : 0;
        RectF area = new RectF(pad0.left, pad0.top, pad0.right, pad0.bottom - btnH - (btnH > 0 ? dp(4) : 0));
        box(c, area, dp(10), DARK, Ui.LINE);
        float ax = area.centerX(), ay = area.centerY(), aw = area.width(), ah = area.height();
        switch (type) {
            case SWIPE:
                arrow(c, area.left + aw * 0.28f, area.bottom - ah * 0.28f, area.right - aw * 0.26f, area.top + ah * 0.3f);
                finger(c, area.left + aw * 0.28f, area.bottom - ah * 0.28f, false);
                break;
            case TAP1: finger(c, ax, ay, true); break;
            case TAP2: finger(c, ax - aw * 0.17f, ay, true); finger(c, ax + aw * 0.17f, ay, true); break;
            case TAP3: finger(c, ax - aw * 0.25f, ay, true); finger(c, ax, ay, true); finger(c, ax + aw * 0.25f, ay, true); break;
            case SCROLL2:
                arrow(c, ax, ay - dp(2), ax, area.top + ah * 0.1f);
                arrow(c, ax, ay + dp(2), ax, area.bottom - ah * 0.1f);
                finger(c, ax - aw * 0.15f, ay, false); finger(c, ax + aw * 0.15f, ay, false);
                break;
            case SPEED3:
                arrow(c, ax + aw * 0.3f, ay - dp(2), ax + aw * 0.3f, area.top + ah * 0.1f);
                arrow(c, ax + aw * 0.3f, ay + dp(2), ax + aw * 0.3f, area.bottom - ah * 0.1f);
                finger(c, ax - aw * 0.34f, ay, false); finger(c, ax - aw * 0.14f, ay, false); finger(c, ax + aw * 0.06f, ay, false);
                break;
            case HOLD3:
                finger(c, ax - aw * 0.27f, ay + dp(5), true); finger(c, ax, ay + dp(5), true); finger(c, ax + aw * 0.27f, ay + dp(5), true);
                label(c, "5 giây", ax, area.top + dp(12), 10, AMBER);
                break;
            case PINCH:
                arrow(c, ax - dp(4), ay + dp(4), area.left + aw * 0.16f, area.bottom - ah * 0.14f);
                arrow(c, ax + dp(4), ay - dp(4), area.right - aw * 0.16f, area.top + ah * 0.14f);
                finger(c, ax - dp(8), ay + dp(8), false); finger(c, ax + dp(8), ay - dp(8), false);
                break;
            case DRAG:
                finger(c, area.left + aw * 0.22f, ay, true);
                arrow(c, area.left + aw * 0.38f, ay, area.right - aw * 0.12f, ay);
                label(c, "chạm, chạm giữ", ax, area.top + dp(12), 8, Ui.MUTED);
                break;
            case EDGE: {
                float sx = area.right - aw * 0.2f;
                fill.setColor(Color.argb(60, 103, 232, 249));
                c.drawRoundRect(new RectF(sx, area.top + dp(4), area.right - dp(4), area.bottom - dp(4)), dp(6), dp(6), fill);
                float fx = (sx + area.right) / 2;
                arrow(c, fx, ay + ah * 0.05f, fx, area.top + ah * 0.18f);
                finger(c, fx, ay + ah * 0.12f, false);
                break;
            }
            case PADBTN: {
                float top = area.bottom + dp(4), mid = pad0.centerX();
                RectF l = new RectF(pad0.left, top, mid - dp(2), pad0.bottom), r = new RectF(mid + dp(2), top, pad0.right, pad0.bottom);
                box(c, l, dp(6), DARK, Ui.LINE); box(c, r, dp(6), DARK, Ui.LINE);
                label(c, "TRÁI", l.centerX(), l.centerY() + dp(3), 9, Ui.MUTED);
                label(c, "PHẢI", r.centerX(), r.centerY() + dp(3), 9, Ui.MUTED);
                label(c, "vùng di chuột", ax, ay + dp(3), 9, Ui.MUTED);
                break;
            }
            default: break;
        }
    }
}
