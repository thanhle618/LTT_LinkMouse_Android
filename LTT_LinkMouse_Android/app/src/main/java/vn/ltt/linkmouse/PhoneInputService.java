package vn.ltt.linkmouse;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import vn.ltt.linkmouse.core.InputSink;
import vn.ltt.linkmouse.core.KeyMap;
import vn.ltt.linkmouse.core.PointerLogic;

/** Thực hiện chuột/phím từ máy tính thành chạm, vuốt, cuộn và gõ chữ trên điện thoại. */
public class PhoneInputService extends AccessibilityService implements InputSink {
    static volatile PhoneInputService instance;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Set<Integer> held = new HashSet<>();
    private WindowManager wm;
    private CursorOverlay overlay;
    private PointerLogic logic;
    private int screenW, screenH;
    private boolean caps;
    private boolean gestureBusy;
    private PointerLogic.Cmd pendingScroll;

    @Override protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        rebuildLogic();
    }

    @Override public boolean onUnbind(android.content.Intent intent) {
        keepAwake(false);
        instance = null;
        main.post(new Runnable() { public void run() { hideOverlay(); hideDot(); setDim(false); } });
        return super.onUnbind(intent);
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) { }

    @Override public void onInterrupt() { }

    int[] screenSize() {
        DisplayMetrics dm = new DisplayMetrics();
        WindowManager w = wm != null ? wm : (WindowManager) getSystemService(WINDOW_SERVICE);
        w.getDefaultDisplay().getRealMetrics(dm);
        return new int[]{dm.widthPixels, dm.heightPixels};
    }

    private void rebuildLogic() {
        int[] s = screenSize();
        screenW = s[0]; screenH = s[1];
        logic = new PointerLogic(screenW, screenH);
        logic.setLive(Build.VERSION.SDK_INT >= 26);
    }

    /** Khi đang chia sẻ màn hình cho máy điều khiển bằng cảm ứng thì không vẽ con trỏ chuột. */
    void cursorForStreaming(final boolean on) {
        main.post(new Runnable() { public void run() {
            keepAwake(on);
            if (on) hideOverlay();
            else if (LinkService.connectedMachine != null) { showOverlay(); if (overlay != null && logic != null) overlay.moveTo(logic.x(), logic.y()); }
        } });
    }

    /** Mở ứng dụng/đường dẫn theo lệnh từ máy điều khiển (chỉ nhận "app:" và "url:" http/https). */
    static void open(final String text) {
        final PhoneInputService s = instance;
        if (s == null || text == null) return;
        s.main.post(new Runnable() { public void run() { s.doOpen(text); } });
    }

    private void doOpen(String text) {
        try {
            android.content.Intent i = null;
            if (text.startsWith("app:")) {
                String pkg = text.substring(4).trim();
                if (pkg.isEmpty() || pkg.length() > 200) return;
                i = getPackageManager().getLaunchIntentForPackage(pkg);
            } else if (text.startsWith("url:")) {
                android.net.Uri u = android.net.Uri.parse(text.substring(4).trim());
                String sc = u.getScheme();
                if (sc == null || !(sc.equalsIgnoreCase("http") || sc.equalsIgnoreCase("https"))) return;
                i = new android.content.Intent(android.content.Intent.ACTION_VIEW, u);
            }
            if (i == null) return;
            i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (RuntimeException ignored) { }
    }

    // ---- Chấm sáng nơi máy điều khiển chạm (cài đặt "touchDot" ở màn hình Bị điều khiển, mặc định bật) ----

    private TouchDot dot;
    private Prefs dotPrefs;
    private boolean dotPressed;

    private boolean dotEnabled() {
        if (dotPrefs == null) dotPrefs = new Prefs(this);
        return dotPrefs.bool("touchDot", true);
    }

    private void showDot() {
        if (dot != null || wm == null || !dotEnabled()) return;
        try {
            dot = new TouchDot(this);
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT);
            wm.addView(dot, lp);
        } catch (RuntimeException e) {
            dot = null;
        }
    }

    private void hideDot() {
        if (dot == null || wm == null) return;
        try { wm.removeView(dot); } catch (RuntimeException ignored) { }
        dot = null;
    }

    private void dotAt(float x, float y) {
        if (dot == null) { if (!dotEnabled()) return; showDot(); }
        else if (!dotEnabled()) { hideDot(); return; }
        if (dot != null) dot.point(x, y, dotPressed);
    }

    private void showOverlay() {
        if (overlay != null || wm == null || LinkService.streaming) return;
        try {
            overlay = new CursorOverlay(this);
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT);
            wm.addView(overlay, lp);
        } catch (RuntimeException e) {
            overlay = null;
        }
    }

    private android.view.View dimView;

    /** Tối màn hình thật: lớp trong suốt không chạm được, ép độ sáng về mức thấp nhất. Không che hình đang chia sẻ cho máy điều khiển. */
    private void setDim(boolean on) {
        if (wm == null) return;
        if (!on) {
            if (dimView != null) { try { wm.removeView(dimView); } catch (RuntimeException ignored) { } dimView = null; }
            return;
        }
        if (dimView != null) return;
        try {
            android.view.View v = new android.view.View(this);
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT);
            lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_OFF;
            wm.addView(v, lp);
            dimView = v;
        } catch (RuntimeException e) {
            dimView = null;
        }
    }

    private void hideOverlay() {
        if (overlay == null || wm == null) return;
        try { wm.removeView(overlay); } catch (RuntimeException ignored) { }
        overlay = null;
    }

    // ---- InputSink (gọi từ luồng mạng, chuyển sang luồng chính) ----

    @Override public void onConnected(String machine, String ip) {
        main.post(new Runnable() { public void run() { rebuildLogic(); showOverlay(); showDot(); if (overlay != null) overlay.moveTo(logic.x(), logic.y()); } });
    }

    @Override public void onDisconnected() {
        main.post(new Runnable() { public void run() { main.removeCallbacks(holdRun); liveAbort(); hideOverlay(); hideDot(); setDim(false); held.clear(); pendingScroll = null; } });
    }

    @Override public void onReset() {
        main.post(new Runnable() { public void run() { main.removeCallbacks(holdRun); liveAbort(); if (logic != null) logic.reset(); held.clear(); } });
    }

    @Override public void onClipboard(String text) { }

    @Override public void onMessage(String text) { }

    private final java.util.concurrent.atomic.AtomicReference<int[]> latestMove = new java.util.concurrent.atomic.AtomicReference<>();
    private long lastSizeCheck;

    private void applyMouse(int x, int y, int code, boolean down, int w, int h, int wheel, long now) {
        if (now - lastSizeCheck > 1000 || logic == null) {
            lastSizeCheck = now;
            int[] s = screenSize();
            if (logic == null || s[0] != screenW || s[1] != screenH) rebuildLogic();
        }
        List<PointerLogic.Cmd> cmds = logic.mouse(x, y, code, down, w, h, wheel, now);
        if (overlay != null) overlay.moveTo(logic.x(), logic.y());
        if (code == 1 || code == 2) dotPressed = down;
        dotAt(logic.x(), logic.y());
        for (PointerLogic.Cmd c : cmds) execute(c);
        if (code == 1) {
            // Giữ nút trái yên hơn ~150 ms: bắt đầu "đè" ngón trên màn hình ngay, để nhấn giữ + kéo (di chuyển biểu tượng...) hoạt động.
            main.removeCallbacks(holdRun);
            if (down && logic.dragging()) main.postDelayed(holdRun, HOLD_START_MS);
        }
    }

    private static final long HOLD_START_MS = 150;
    private final Runnable holdRun = new Runnable() { public void run() {
        if (logic == null) return;
        PointerLogic.Cmd c = logic.holdBegin();
        if (c != null) execute(c);
    } };

    private final java.util.concurrent.atomic.AtomicInteger relX = new java.util.concurrent.atomic.AtomicInteger(), relY = new java.util.concurrent.atomic.AtomicInteger();
    private final java.util.concurrent.atomic.AtomicBoolean relScheduled = new java.util.concurrent.atomic.AtomicBoolean();

    private void applyRelative(int dx, int dy, int code, boolean down, int wheel) {
        long now = android.os.SystemClock.uptimeMillis();
        if (logic == null) rebuildLogic();
        int x = Math.max(0, Math.min(screenW - 1, logic.x() + dx)), y = Math.max(0, Math.min(screenH - 1, logic.y() + dy));
        applyMouse(x, y, code, down, screenW, screenH, wheel, now);
    }

    /** Thiết bị khác điều khiển như chuột cảm ứng: gộp các độ dời, giữ đúng thứ tự với nhấp và cuộn. */
    @Override public void onRelative(final int dx, final int dy, final int code, final boolean down, final int wheel) {
        if (code == 0 && !down && wheel == 0) {
            relX.addAndGet(dx); relY.addAndGet(dy);
            if (relScheduled.compareAndSet(false, true)) {
                main.post(new Runnable() {
                    public void run() {
                        relScheduled.set(false);
                        int mx = relX.getAndSet(0), my = relY.getAndSet(0);
                        if (mx != 0 || my != 0) applyRelative(mx, my, 0, false, 0);
                    }
                });
            }
            return;
        }
        main.post(new Runnable() {
            public void run() {
                int mx = relX.getAndSet(0), my = relY.getAndSet(0);
                if (mx != 0 || my != 0) applyRelative(mx, my, 0, false, 0);
                applyRelative(dx, dy, code, down, wheel);
            }
        });
    }

    /** Di chuyển được gộp: chỉ giữ vị trí mới nhất, mỗi lần vẽ một lần, tránh dồn hàng đợi gây giật. */
    @Override public void onMouse(final int x, final int y, final int code, final boolean down, final int w, final int h, final int wheel) {
        if (code == 0 && !down && wheel == 0) {
            boolean idle = latestMove.getAndSet(new int[]{x, y, w, h}) == null;
            if (idle) {
                main.post(new Runnable() {
                    public void run() {
                        int[] m = latestMove.getAndSet(null);
                        if (m != null) applyMouse(m[0], m[1], 0, false, m[2], m[3], 0, android.os.SystemClock.uptimeMillis());
                    }
                });
            }
            return;
        }
        final long now = android.os.SystemClock.uptimeMillis();
        main.post(new Runnable() {
            public void run() {
                int[] m = latestMove.getAndSet(null);
                if (m != null) applyMouse(m[0], m[1], 0, false, m[2], m[3], 0, now);
                applyMouse(x, y, code, down, w, h, wheel, now);
            }
        });
    }

    @Override public void onText(final String text) {
        main.post(new Runnable() { public void run() {
            AccessibilityNodeInfo field = focusedInput();
            if (field == null) return;
            try {
                CharSequence raw = field.getText();
                boolean hint = Build.VERSION.SDK_INT >= 26 && field.isShowingHintText();
                String cur = (raw == null || hint) ? "" : raw.toString();
                int st = field.getTextSelectionStart(), en = field.getTextSelectionEnd();
                if (st < 0 || en < 0 || hint) { st = cur.length(); en = st; }
                if (st > en) { int t = st; st = en; en = t; }
                replace(field, cur, Math.min(st, cur.length()), Math.min(en, cur.length()), text);
            } finally { recycle(field); }
        } });
    }

    @Override public void onKey(final int vk, final boolean down) {
        main.post(new Runnable() { public void run() { handleKey(vk, down); } });
    }

    // ---- Thực thi lệnh ----

    // Kéo trực tiếp: một nét chạm liên tục được nối dài từng đoạn ngắn, màn hình đi theo chuột ngay lập tức.
    private GestureDescription.StrokeDescription liveStroke;
    private boolean liveBusy, liveEnding, liveFinal;
    private int liveX, liveY, liveTx, liveTy;

    private void liveBegin(PointerLogic.Cmd c) {
        liveStroke = null; liveBusy = false; liveEnding = false; liveFinal = false;
        try {
            Path p = new Path();
            p.moveTo(c.xs[0], c.ys[0]);
            int last = c.xs.length - 1;
            if (last > 0) p.lineTo(c.xs[last], c.ys[last]);
            liveStroke = new GestureDescription.StrokeDescription(p, 0, 30, true);
            liveX = c.xs[last]; liveY = c.ys[last]; liveTx = liveX; liveTy = liveY;
            liveSend(liveStroke);
        } catch (RuntimeException e) { liveStroke = null; liveBusy = false; }
    }

    private void liveSend(GestureDescription.StrokeDescription s) {
        boolean ok = dispatchGesture(new GestureDescription.Builder().addStroke(s).build(), new GestureResultCallback() {
            @Override public void onCompleted(GestureDescription d) {
                liveBusy = false;
                if (liveFinal) { liveStroke = null; liveEnding = false; liveFinal = false; } else livePump();
            }
            @Override public void onCancelled(GestureDescription d) { liveBusy = false; liveStroke = null; liveEnding = false; liveFinal = false; }
        }, main);
        liveBusy = ok;
        if (!ok) { liveStroke = null; liveEnding = false; liveFinal = false; }
    }

    /** Kết thúc nét kéo đang dở (mất kết nối, reset, hoặc PC im quá lâu) để màn hình không bị "kẹt tay". */
    private void liveAbort() {
        main.removeCallbacks(liveWatch);
        if (liveStroke == null) return;
        liveEnding = true;
        livePump();
    }

    private final Runnable liveWatch = new Runnable() { public void run() { liveAbort(); } };

    private boolean liveMore() { return liveX != liveTx || liveY != liveTy; }

    private void livePump() {
        if (liveStroke == null || liveBusy) return;
        boolean more = liveMore();
        if (!more && !liveEnding) return;
        try {
            Path p = new Path();
            p.moveTo(liveX, liveY);
            if (more) p.lineTo(liveTx, liveTy);
            liveFinal = liveEnding;
            liveStroke = liveStroke.continueStroke(p, 0, 24, !liveEnding);
            liveX = liveTx; liveY = liveTy;
            liveSend(liveStroke);
        } catch (RuntimeException e) { liveStroke = null; liveEnding = false; liveBusy = false; liveFinal = false; }
    }

    private void execute(PointerLogic.Cmd c) {
        switch (c.kind) {
            case DRAG_BEGIN: liveBegin(c); main.removeCallbacks(liveWatch); main.postDelayed(liveWatch, 20000); return;
            case DRAG_MOVE: liveTx = c.xs[0]; liveTy = c.ys[0]; main.removeCallbacks(liveWatch); main.postDelayed(liveWatch, 20000); livePump(); return;
            case DRAG_END: main.removeCallbacks(liveWatch); liveTx = c.xs[0]; liveTy = c.ys[0]; liveEnding = true; if (liveStroke != null) livePump(); return;
            default: break;
        }
        if (liveStroke != null) return; // đang kéo: bỏ qua các lệnh khác để không làm đứt nét chạm
        switch (c.kind) {
            case BACK: performGlobalAction(GLOBAL_ACTION_BACK); break;
            case HOME: performGlobalAction(GLOBAL_ACTION_HOME); break;
            case RECENTS: performGlobalAction(GLOBAL_ACTION_RECENTS); break;
            case SCROLL:
                if (gestureBusy) { pendingScroll = c; return; }
                dispatch(c);
                break;
            default: dispatch(c);
        }
    }

    private void dispatch(PointerLogic.Cmd c) {
        try {
            Path p = new Path();
            p.moveTo(c.xs[0], c.ys[0]);
            for (int i = 1; i < c.xs.length; i++) p.lineTo(c.xs[i], c.ys[i]);
            GestureDescription g = new GestureDescription.Builder()
                    .addStroke(new GestureDescription.StrokeDescription(p, 0, Math.max(1, c.durationMs)))
                    .build();
            gestureBusy = true;
            boolean ok = dispatchGesture(g, new GestureResultCallback() {
                @Override public void onCompleted(GestureDescription d) { finished(); }
                @Override public void onCancelled(GestureDescription d) { finished(); }
            }, main);
            if (!ok) gestureBusy = false;
        } catch (RuntimeException e) {
            gestureBusy = false;
        }
    }

    private int[] pendingTouch2;

    /** Hai ngón từ máy điều khiển: mỗi ngón đi từ vị trí đầu tới vị trí cuối trong khung w x h (phóng to/thu nhỏ, vuốt hai ngón). */
    void onTouch2(final int[] s, final int w, final int h) {
        main.post(new Runnable() { public void run() { touch2(s, w, h); } });
    }

    private float clampTo(float v, int max) { return Math.max(0, Math.min(max, v)); }

    private void touch2(int[] s, int w, int h) {
        if (logic == null) rebuildLogic();
        if (liveStroke != null) return;
        if (gestureBusy) { int[] p = new int[10]; System.arraycopy(s, 0, p, 0, 8); p[8] = w; p[9] = h; pendingTouch2 = p; return; }
        float fx = screenW / (float) Math.max(1, w), fy = screenH / (float) Math.max(1, h);
        if (dotEnabled()) {
            if (dot == null) showDot();
            if (dot != null) dot.points(clampTo(s[0] * fx, screenW - 1), clampTo(s[1] * fy, screenH - 1), clampTo(s[2] * fx, screenW - 1), clampTo(s[3] * fy, screenH - 1));
        }
        try {
            Path a = new Path(), b = new Path();
            a.moveTo(clampTo(s[0] * fx, screenW - 1), clampTo(s[1] * fy, screenH - 1));
            a.lineTo(clampTo(s[4] * fx, screenW - 1), clampTo(s[5] * fy, screenH - 1));
            b.moveTo(clampTo(s[2] * fx, screenW - 1), clampTo(s[3] * fy, screenH - 1));
            b.lineTo(clampTo(s[6] * fx, screenW - 1), clampTo(s[7] * fy, screenH - 1));
            GestureDescription.Builder gb = new GestureDescription.Builder();
            gb.addStroke(new GestureDescription.StrokeDescription(a, 0, 180));
            gb.addStroke(new GestureDescription.StrokeDescription(b, 0, 180));
            gestureBusy = true;
            boolean ok = dispatchGesture(gb.build(), new GestureResultCallback() {
                @Override public void onCompleted(GestureDescription d) { finished(); }
                @Override public void onCancelled(GestureDescription d) { finished(); }
            }, main);
            if (!ok) gestureBusy = false;
        } catch (RuntimeException e) { gestureBusy = false; }
    }

    private void finished() {
        gestureBusy = false;
        int[] p2 = pendingTouch2;
        pendingTouch2 = null;
        if (p2 != null) { touch2(p2, p2[8], p2[9]); return; }
        PointerLogic.Cmd next = pendingScroll;
        pendingScroll = null;
        if (next != null) dispatch(next);
    }

    // ---- Bàn phím ----

    private boolean shift() { return held.contains(0x10) || held.contains(0xA0) || held.contains(0xA1); }
    private boolean ctrl() { return held.contains(0x11) || held.contains(0xA2) || held.contains(0xA3); }
    private boolean alt() { return held.contains(0x12) || held.contains(0xA4) || held.contains(0xA5); }

    private void handleKey(int vk, boolean down) {
        if (!down) { held.remove(vk); return; }
        boolean repeat = !held.add(vk);
        if (KeyMap.isShift(vk) || KeyMap.isCtrl(vk) || KeyMap.isAlt(vk)) return;
        if (!repeat && systemKey(vk)) return;
        if (alt() && vk == 0x09) { if (!repeat) performGlobalAction(GLOBAL_ACTION_RECENTS); return; } // Alt+Tab = Ứng dụng gần đây
        if (vk == KeyMap.CAPS) { if (!repeat) caps = !caps; return; }
        if (vk == KeyMap.LWIN || vk == KeyMap.RWIN) { if (!repeat) performGlobalAction(GLOBAL_ACTION_HOME); return; }
        if (vk == KeyMap.ESC) { if (!repeat) performGlobalAction(GLOBAL_ACTION_BACK); return; }
        if (alt() && vk == KeyMap.LEFT) { if (!repeat) performGlobalAction(GLOBAL_ACTION_BACK); return; }
        if (vk == KeyMap.HOME && !alt()) { if (!repeat) performGlobalAction(GLOBAL_ACTION_HOME); return; }
        if (ctrl()) { if (!repeat) shortcut(vk); return; }

        AccessibilityNodeInfo field = focusedInput();
        if (field != null) {
            try { if (editText(field, vk)) return; } finally { recycle(field); }
        }
        if (logic == null) return;
        switch (vk) {
            case KeyMap.PGUP: execute(logic.scrollFraction(0, 0.6)); break;
            case KeyMap.PGDN: case KeyMap.SPACE: execute(logic.scrollFraction(0, -0.6)); break;
            case KeyMap.UP: execute(logic.scrollFraction(0, 0.2)); break;
            case KeyMap.DOWN: execute(logic.scrollFraction(0, -0.2)); break;
            case KeyMap.LEFT: execute(logic.scrollFraction(0.3, 0)); break;
            case KeyMap.RIGHT: execute(logic.scrollFraction(-0.3, 0)); break;
            default: break;
        }
    }

    /** Các nút remote: nhận ứng dụng gần đây, thông báo, âm lượng, khóa màn hình... Trả về true nếu đã xử lý. */
    private boolean systemKey(int vk) {
        switch (vk) {
            case KeyMap.RECENTS: performGlobalAction(GLOBAL_ACTION_RECENTS); return true;
            case KeyMap.NOTIFICATIONS: performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS); return true;
            case KeyMap.QUICK_SETTINGS: performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS); return true;
            case KeyMap.POWER_MENU: performGlobalAction(GLOBAL_ACTION_POWER_DIALOG); return true;
            case KeyMap.POWER_TOGGLE: powerToggle(); return true;
            case KeyMap.UNLOCK: unlockSwipe(); return true;
            case KeyMap.DIM_TOGGLE: setDim(dimView == null); return true;
            case KeyMap.LOCK_SCREEN: if (Build.VERSION.SDK_INT >= 28) performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN); return true;
            case KeyMap.SCREENSHOT: if (Build.VERSION.SDK_INT >= 28) performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT); return true;
            case KeyMap.VOL_UP: case KeyMap.VOL_DOWN: case KeyMap.VOL_MUTE: {
                try {
                    android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
                    int dir = vk == KeyMap.VOL_UP ? android.media.AudioManager.ADJUST_RAISE : vk == KeyMap.VOL_DOWN ? android.media.AudioManager.ADJUST_LOWER : android.media.AudioManager.ADJUST_TOGGLE_MUTE;
                    am.adjustStreamVolume(android.media.AudioManager.STREAM_MUSIC, dir, android.media.AudioManager.FLAG_SHOW_UI);
                } catch (RuntimeException ignored) { }
                return true;
            }
            default: return false;
        }
    }

    // ---- Nút nguồn: tắt màn hình khi đang sáng, bật và mở khóa khi đang tắt ----

    private android.os.PowerManager.WakeLock awakeLock;

    private void powerToggle() {
        android.os.PowerManager pm = (android.os.PowerManager) getSystemService(POWER_SERVICE);
        boolean on = pm == null || pm.isInteractive();
        if (on) {
            // Một lần bấm nút nguồn = tắt màn hình. Android 9+ khóa bằng Trợ năng; Android 8 trở xuống cần quyền quản trị "khóa màn hình".
            if (Build.VERSION.SDK_INT >= 28) performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN);
            else if (!LockAdmin.lockNow(this)) performGlobalAction(GLOBAL_ACTION_POWER_DIALOG);
        } else {
            wakeScreen();
            main.postDelayed(new Runnable() { public void run() { unlockSwipe(); } }, 900);
        }
    }

    @SuppressWarnings("deprecation")
    private void wakeScreen() {
        try {
            android.os.PowerManager pm = (android.os.PowerManager) getSystemService(POWER_SERVICE);
            android.os.PowerManager.WakeLock w = pm.newWakeLock(android.os.PowerManager.FULL_WAKE_LOCK
                    | android.os.PowerManager.ACQUIRE_CAUSES_WAKEUP | android.os.PowerManager.ON_AFTER_RELEASE, "ltt:wake");
            w.acquire(5000);
        } catch (RuntimeException ignored) { }
    }

    /** Vuốt từ dưới lên giữa màn hình để gạt màn hình khóa (kiểu vuốt). Nếu máy có mã PIN/hình mở khóa thì hiện bàn nhập, chạm trực tiếp trên hình để nhập. */
    private void unlockSwipe() {
        try {
            android.app.KeyguardManager km = (android.app.KeyguardManager) getSystemService(KEYGUARD_SERVICE);
            if (km != null && !km.isKeyguardLocked()) return; // không có màn hình khóa
            try {
                startActivity(new android.content.Intent(this, UnlockActivity.class).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (RuntimeException ignored) { }
        } catch (RuntimeException ignored) { }
        main.postDelayed(new Runnable() { public void run() { swipeUp(); } }, 500);
    }

    private void swipeUp() {
        try {
            int[] s = screenSize();
            Path p = new Path();
            p.moveTo(s[0] / 2f, s[1] * 0.88f);
            p.lineTo(s[0] / 2f, s[1] * 0.18f);
            dispatchGesture(new GestureDescription.Builder().addStroke(new GestureDescription.StrokeDescription(p, 0, 280)).build(), null, null);
        } catch (RuntimeException ignored) { }
    }

    /** Giữ màn hình luôn sáng khi máy kia đang xem, để không bị đen vì tự tắt màn hình. */
    @SuppressWarnings("deprecation")
    private void keepAwake(boolean on) {
        try {
            if (on) {
                if (awakeLock == null) {
                    android.os.PowerManager pm = (android.os.PowerManager) getSystemService(POWER_SERVICE);
                    awakeLock = pm.newWakeLock(android.os.PowerManager.SCREEN_DIM_WAKE_LOCK, "ltt:view");
                    awakeLock.setReferenceCounted(false);
                }
                if (!awakeLock.isHeld()) awakeLock.acquire(4 * 60 * 60 * 1000L);
            } else if (awakeLock != null && awakeLock.isHeld()) awakeLock.release();
        } catch (RuntimeException ignored) { }
    }

    /**
     * Tìm ô nhập chữ trên máy này. Nhiều ứng dụng (trình duyệt, ô tìm kiếm, ứng dụng tự vẽ) không báo "focus nhập" đúng,
     * nên thử lần lượt: focus nhập, focus trợ năng, ô soạn thảo đang focus, cuối cùng là ô soạn thảo hiện ra đầu tiên.
     */
    private AccessibilityNodeInfo focusedInput() {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return null;
        try {
            AccessibilityNodeInfo f = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
            if (f != null && f.isEditable()) return f;
            recycle(f);
            f = root.findFocus(AccessibilityNodeInfo.FOCUS_ACCESSIBILITY);
            if (f != null && f.isEditable()) return f;
            recycle(f);
            AccessibilityNodeInfo[] firstEditable = new AccessibilityNodeInfo[1];
            AccessibilityNodeInfo hit = findEditable(root, true, firstEditable, 0);
            if (hit != null) { recycle(firstEditable[0]); return hit; }
            return firstEditable[0];
        } finally { recycle(root); }
    }

    private AccessibilityNodeInfo findEditable(AccessibilityNodeInfo n, boolean needFocus, AccessibilityNodeInfo[] first, int depth) {
        if (n == null || depth > 40) return null;
        if (n.isEditable() && n.isVisibleToUser()) {
            if (n.isFocused()) return AccessibilityNodeInfo.obtain(n);
            if (first[0] == null) first[0] = AccessibilityNodeInfo.obtain(n);
        }
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo c = n.getChild(i);
            if (c == null) continue;
            AccessibilityNodeInfo r = findEditable(c, needFocus, first, depth + 1);
            recycle(c);
            if (r != null) return r;
        }
        return null;
    }

    @SuppressWarnings("deprecation")
    private static void recycle(AccessibilityNodeInfo n) {
        if (n != null && Build.VERSION.SDK_INT < 33) n.recycle();
    }

    private boolean editText(AccessibilityNodeInfo n, int vk) {
        CharSequence raw = n.getText();
        boolean hint = Build.VERSION.SDK_INT >= 26 && n.isShowingHintText();
        String cur = (raw == null || hint) ? "" : raw.toString();
        int st = n.getTextSelectionStart(), en = n.getTextSelectionEnd();
        if (st < 0 || en < 0 || hint) { st = cur.length(); en = st; }
        if (st > en) { int t = st; st = en; en = t; }
        st = Math.min(st, cur.length()); en = Math.min(en, cur.length());

        if (vk == KeyMap.ENTER) {
            if (Build.VERSION.SDK_INT >= 30 && n.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.getId())) return true;
            return replace(n, cur, st, en, "\n");
        }
        if (vk == KeyMap.BACK) {
            if (st == en) { if (st == 0) return true; st--; }
            return replace(n, cur, st, en, "");
        }
        if (vk == KeyMap.DELETE) {
            if (st == en) { if (en >= cur.length()) return true; en++; }
            return replace(n, cur, st, en, "");
        }
        if (vk == KeyMap.LEFT || vk == KeyMap.RIGHT || vk == KeyMap.HOME || vk == KeyMap.END) {
            int pos = vk == KeyMap.LEFT ? Math.max(0, st - 1) : vk == KeyMap.RIGHT ? Math.min(cur.length(), en + 1) : vk == KeyMap.HOME ? 0 : cur.length();
            select(n, pos, pos);
            return true;
        }
        String ch = KeyMap.charFor(vk, shift(), caps);
        if (ch == null) return false;
        return replace(n, cur, st, en, ch);
    }

    private boolean replace(AccessibilityNodeInfo n, String cur, int st, int en, String insert) {
        String next = cur.substring(0, st) + insert + cur.substring(en);
        Bundle args = new Bundle();
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, next);
        boolean ok = n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
        if (ok) { select(n, st + insert.length(), st + insert.length()); return true; }
        // Ô nhập không cho ghi trực tiếp: dán qua clipboard.
        if (!insert.isEmpty()) {
            try {
                android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                cm.setPrimaryClip(android.content.ClipData.newPlainText("ltt", insert));
                n.performAction(AccessibilityNodeInfo.ACTION_PASTE);
            } catch (RuntimeException ignored) { }
        }
        return true;
    }

    private void select(AccessibilityNodeInfo n, int start, int end) {
        Bundle sel = new Bundle();
        sel.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, start);
        sel.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, end);
        n.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, sel);
    }

    private void shortcut(int vk) {
        AccessibilityNodeInfo n = focusedInput();
        if (n == null) return;
        try {
            switch (vk) {
                case 0x41: {
                    CharSequence t = n.getText();
                    select(n, 0, t == null ? 0 : t.length());
                    break;
                }
                case 0x43: n.performAction(AccessibilityNodeInfo.ACTION_COPY); break;
                case 0x56: n.performAction(AccessibilityNodeInfo.ACTION_PASTE); break;
                case 0x58: n.performAction(AccessibilityNodeInfo.ACTION_CUT); break;
                default: break;
            }
        } finally { recycle(n); }
    }
}
