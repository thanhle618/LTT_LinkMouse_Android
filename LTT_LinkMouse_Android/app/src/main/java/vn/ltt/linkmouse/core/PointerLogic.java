package vn.ltt.linkmouse.core;

import java.util.ArrayList;
import java.util.List;

/** Biến chuỗi sự kiện chuột của máy tính thành lệnh cảm ứng cho điện thoại (không phụ thuộc Android). */
public final class PointerLogic {
    public enum Kind { TAP, LONG_PRESS, SWIPE, SCROLL, BACK, HOME, RECENTS, DRAG_BEGIN, DRAG_MOVE, DRAG_END }

    public static final class Cmd {
        public final Kind kind;
        public final int[] xs, ys;
        public final long durationMs;

        Cmd(Kind kind, int[] xs, int[] ys, long durationMs) { this.kind = kind; this.xs = xs; this.ys = ys; this.durationMs = durationMs; }

        @Override public String toString() { return kind + (xs == null ? "" : " " + xs[0] + "," + ys[0] + (xs.length > 1 ? "->" + xs[xs.length - 1] + "," + ys[ys.length - 1] : "")) + " " + durationMs + "ms"; }
    }

    private static final int SLOP = 24;
    private static final int SAMPLE_STEP = 8;
    private static final int MAX_POINTS = 48;
    private static final long LONG_PRESS_MS = 500;

    private final int screenW, screenH;
    private int cx, cy;
    private boolean leftDown, live, liveActive;
    private long downTime;
    private final List<int[]> path = new ArrayList<>();

    public PointerLogic(int screenW, int screenH) { this.screenW = Math.max(1, screenW); this.screenH = Math.max(1, screenH); cx = this.screenW / 2; cy = this.screenH / 2; }

    public int x() { return cx; }
    public int y() { return cy; }
    public boolean dragging() { return leftDown; }

    /** Chế độ kéo trực tiếp: màn hình đi theo chuột ngay khi đang giữ nút trái (cần Android 8 trở lên). */
    public void setLive(boolean on) { live = on; }
    public boolean liveDragging() { return liveActive; }

    /**
     * Gọi khi nút trái đã giữ yên một lúc: bắt đầu nét chạm trực tiếp ngay tại điểm nhấn (chưa di chuyển), để ứng dụng thấy ngón
     * "đè" đủ lâu và tự nhận nhấn giữ (nhấc biểu tượng, sắp xếp lại...), rồi các lần rê sau đó kéo vật đi theo. Trả về null nếu không áp dụng.
     */
    public Cmd holdBegin() {
        if (!live || !leftDown || liveActive || path.isEmpty()) return null;
        int[] s0 = path.get(0);
        if (Math.abs(cx - s0[0]) >= SLOP || Math.abs(cy - s0[1]) >= SLOP) return null;
        liveActive = true;
        return new Cmd(Kind.DRAG_BEGIN, new int[]{s0[0]}, new int[]{s0[1]}, 0);
    }

    public void reset() { leftDown = false; liveActive = false; path.clear(); }

    private int clampX(int v) { return Math.max(0, Math.min(screenW - 1, v)); }
    private int clampY(int v) { return Math.max(0, Math.min(screenH - 1, v)); }

    /** Trả về lệnh cần thực hiện (có thể rỗng). msgW/msgH là kích thước màn hình mà máy tính dùng để tính toạ độ. */
    public List<Cmd> mouse(int x, int y, int code, boolean down, int msgW, int msgH, int wheel, long nowMs) {
        List<Cmd> out = new ArrayList<>(1);
        cx = clampX((int) ((long) x * screenW / Math.max(1, msgW)));
        cy = clampY((int) ((long) y * screenH / Math.max(1, msgH)));
        switch (code) {
            case 0:
                if (leftDown) {
                    addPoint(false);
                    if (live && liveActive) out.add(new Cmd(Kind.DRAG_MOVE, new int[]{cx}, new int[]{cy}, 0));
                    else if (live) {
                        int[] s0 = path.get(0);
                        if (Math.abs(cx - s0[0]) >= SLOP || Math.abs(cy - s0[1]) >= SLOP) {
                            liveActive = true;
                            out.add(new Cmd(Kind.DRAG_BEGIN, new int[]{s0[0], cx}, new int[]{s0[1], cy}, 0));
                        }
                    }
                }
                break;
            case 1:
                if (down && !leftDown) {
                    leftDown = true; downTime = nowMs; path.clear(); path.add(new int[]{cx, cy});
                } else if (!down && leftDown && liveActive) {
                    leftDown = false; liveActive = false; path.clear();
                    out.add(new Cmd(Kind.DRAG_END, new int[]{cx}, new int[]{cy}, 0));
                } else if (!down && leftDown) {
                    leftDown = false;
                    addPoint(true);
                    out.add(finishLeft(nowMs - downTime));
                    path.clear();
                }
                break;
            case 2: case 5: if (down) out.add(new Cmd(Kind.BACK, null, null, 0)); break;
            case 3: if (down) out.add(new Cmd(Kind.HOME, null, null, 0)); break;
            case 6: if (down) out.add(new Cmd(Kind.RECENTS, null, null, 0)); break;
            case 4: if (wheel != 0) out.add(scroll(0, wheel / 120.0)); break;
            case 7: if (wheel != 0) out.add(scroll(-wheel / 120.0, 0)); break;
            default: break;
        }
        return out;
    }

    /** Cuộn bằng phím (PageUp/PageDown/mũi tên): fx, fy tính theo tỷ lệ màn hình, dương = ngón tay kéo xuống/sang phải. */
    public Cmd scrollFraction(double fx, double fy) {
        int dx = (int) (fx * screenW), dy = (int) (fy * screenH);
        int sx = clampX(cx - dx / 2), sy = clampY(cy - dy / 2);
        int ex = clampX(sx + dx), ey = clampY(sy + dy);
        return new Cmd(Kind.SCROLL, new int[]{sx, ex}, new int[]{sy, ey}, 180);
    }

    private Cmd scroll(double notchesX, double notchesY) {
        return scrollFraction(notchesX * 0.18, notchesY * 0.18);
    }

    private void addPoint(boolean force) {
        if (path.isEmpty()) return;
        int[] last = path.get(path.size() - 1);
        int dx = cx - last[0], dy = cy - last[1];
        if (!force && dx * dx + dy * dy < SAMPLE_STEP * SAMPLE_STEP) return;
        if (force && dx == 0 && dy == 0) return;
        if (path.size() >= MAX_POINTS) path.remove(path.size() - 2 >= 1 ? path.size() - 2 : path.size() - 1);
        path.add(new int[]{cx, cy});
    }

    private Cmd finishLeft(long heldMs) {
        int[] start = path.get(0);
        int far = 0;
        for (int[] p : path) { int dx = p[0] - start[0], dy = p[1] - start[1]; far = Math.max(far, Math.max(Math.abs(dx), Math.abs(dy))); }
        if (far < SLOP) {
            if (heldMs >= LONG_PRESS_MS) return new Cmd(Kind.LONG_PRESS, new int[]{start[0]}, new int[]{start[1]}, Math.min(heldMs, 3000));
            return new Cmd(Kind.TAP, new int[]{start[0]}, new int[]{start[1]}, 50);
        }
        int n = path.size();
        int[] xs = new int[n], ys = new int[n];
        for (int i = 0; i < n; i++) { xs[i] = path.get(i)[0]; ys[i] = path.get(i)[1]; }
        return new Cmd(Kind.SWIPE, xs, ys, Math.max(80, Math.min(heldMs, 2000)));
    }
}
