package vn.ltt.linkmouse.core;

import java.util.HashMap;
import java.util.Map;

/** Chuyển thao tác chạm thành thao tác chuột cảm ứng kiểu laptop. Không phụ thuộc Android để kiểm thử được. */
public final class TouchpadGestures {
    public interface Out {
        void move(int dx, int dy);
        void button(int code, boolean down);
        void wheel(int code, int delta);
        /** Gọi khi một cú nhấp được phát đi (để rung phản hồi). */
        void clicked();
    }

    private static final long TAP_MS = 220, DOUBLE_TAP_MS = 280;

    private final Out out;
    private final float density;
    private final float slop;
    private final float notch;

    public volatile float sensitivity = 1.5f;
    public volatile float accel = 1f;
    public volatile float scrollSpeed = 1f;
    public volatile boolean naturalScroll;
    public volatile boolean tapToClick = true;
    public volatile boolean twoFingerTap = true;
    public volatile boolean tapDrag = true;
    public volatile boolean edgeScroll;
    public volatile boolean twoFingerScroll = true;
    private volatile float padWidth;

    private final Map<Integer, float[]> pointers = new HashMap<>();
    private int maxPointers, edgeId = -1;
    private long startTime, lastTapUp = -100000;
    private float moved;
    private boolean suppressMove, dragArmed, dragging;
    private float remX, remY, scrollX, scrollY;

    /** density: số điểm ảnh trên mỗi dp. */
    public TouchpadGestures(Out out, float density) {
        this.out = out;
        this.density = density;
        this.slop = 8 * density;
        this.notch = 22 * density;
    }

    public void setPadWidth(float w) { padWidth = w; }

    private boolean isEdge(float x) { return edgeScroll && padWidth > 0 && x >= padWidth - 36 * density; }

    public void down(int id, float x, float y, long t) {
        if (pointers.isEmpty()) {
            startTime = t; moved = 0; maxPointers = 0; suppressMove = false; remX = remY = scrollX = scrollY = 0;
            dragArmed = tapDrag && t - lastTapUp < DOUBLE_TAP_MS; dragging = false;
            edgeId = isEdge(x) ? id : -1;
        } else {
            dragArmed = false;
            suppressMove = true;
            if (edgeId >= 0) edgeId = -1;
        }
        pointers.put(id, new float[]{x, y});
        maxPointers = Math.max(maxPointers, pointers.size());
    }

    public void move(int id, float x, float y, long t) {
        float[] p = pointers.get(id);
        if (p == null) return;
        float dx = x - p[0], dy = y - p[1];
        p[0] = x; p[1] = y;
        moved += Math.abs(dx) + Math.abs(dy);
        int n = pointers.size();
        if (n == 1 && id == edgeId) {
            scrollY += dy;
            emitVertical();
        } else if (n == 1 && !suppressMove) {
            if (dragArmed && !dragging) {
                if (moved < slop) return;
                dragging = true; out.button(1, true);
            }
            if (!dragArmed && moved < 2) return;
            float d = (float) Math.sqrt(dx * dx + dy * dy);
            float speedBoost = 1f + accel * Math.min(d / (6f * density), 15f) / 15f;
            float k = sensitivity * speedBoost;
            remX += dx * k; remY += dy * k;
            int ix = (int) remX, iy = (int) remY;
            remX -= ix; remY -= iy;
            if (ix != 0 || iy != 0) out.move(ix, iy);
        } else if (n == 2 && twoFingerScroll) {
            scrollX += dx / 2f; scrollY += dy / 2f;
            emitVertical();
            int vx = (int) (scrollX * 120f * scrollSpeed / notch);
            if (Math.abs(vx) >= 12) { scrollX -= vx * notch / (120f * scrollSpeed); out.wheel(7, naturalScroll ? -vx : vx); }
        }
    }

    private void emitVertical() {
        int vy = (int) (scrollY * 120f * scrollSpeed / notch);
        if (Math.abs(vy) >= 12) { scrollY -= vy * notch / (120f * scrollSpeed); out.wheel(4, naturalScroll ? vy : -vy); }
    }

    public void up(int id, long t) {
        if (pointers.remove(id) == null) return;
        if (!pointers.isEmpty()) return;
        boolean wasEdge = edgeId >= 0;
        edgeId = -1;
        if (dragging) { out.button(1, false); dragging = false; lastTapUp = -100000; return; }
        if (wasEdge) return;
        boolean tap = t - startTime < TAP_MS && moved < slop;
        if (!tap) return;
        if (maxPointers == 1) { if (tapToClick) { click(1); lastTapUp = t; } }
        else if (maxPointers == 2) { if (twoFingerTap) click(2); }
        else if (maxPointers >= 3) { if (twoFingerTap) click(3); }
    }

    public void cancel() {
        if (dragging) out.button(1, false);
        dragging = false; edgeId = -1; pointers.clear();
    }

    private void click(int code) { out.button(code, true); out.button(code, false); out.clicked(); }
}
