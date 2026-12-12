package vn.ltt.linkmouse;

import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/** Ô nhanh "LTT_LinkMouse" trong bảng Cài đặt nhanh: bấm để bật/tắt kết nối mà không cần mở ứng dụng. */
public class LttTileService extends TileService {

    /** Gọi từ LinkService mỗi khi trạng thái chạy thay đổi, để ô tự đổi màu. */
    private static volatile LttTileService live;
    private static volatile int pending; // 1 = vừa bấm bật (sáng ngay), -1 = vừa bấm tắt

    static void refresh(final Context c) {
        if (Build.VERSION.SDK_INT < 24) return;
        pending = 0;
        final LttTileService t = live;
        if (t != null) { // bảng cài đặt nhanh đang mở: vẽ lại ngay, requestListeningState không có tác dụng lúc này
            new android.os.Handler(android.os.Looper.getMainLooper()).post(new Runnable() { public void run() { t.paint(); } });
            return;
        }
        try { TileService.requestListeningState(c, new ComponentName(c, LttTileService.class)); }
        catch (RuntimeException ignored) { }
    }

    @Override public void onStartListening() { live = this; paint(); }

    @Override public void onStopListening() { if (live == this) live = null; }

    @Override public void onTileAdded() { paint(); }

    private void paint() {
        Tile t = getQsTile();
        if (t == null) return;
        boolean on = pending != 0 ? pending > 0 : LinkService.running;
        t.setState(on ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        t.setLabel("LTT_LinkMouse");
        try { t.setIcon(Icon.createWithResource(this, R.drawable.ic_tile)); } catch (RuntimeException ignored) { }
        if (Build.VERSION.SDK_INT >= 29) {
            String who = LinkService.connectedMachine;
            t.setSubtitle(on ? (who != null ? "Đang điều khiển bởi " + who : "Đang mở") : "Đang tắt");
        }
        t.updateTile();
    }

    @Override public void onClick() {
        if (LinkService.running) {
            new Prefs(this).wantRunning(false);
            startService(new Intent(this, LinkService.class).setAction("STOP"));
            pending = -1;
            paint();
            final LttTileService self0 = this;
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(new Runnable() { public void run() { if (pending != 0) { pending = 0; self0.paint(); } } }, 4000);
            return;
        }
        Prefs p = new Prefs(this);
        boolean ready = AppLicense.allowed(this)
                && PhoneInputService.instance != null
                && p.pin().length() >= vn.ltt.linkmouse.core.Crypto.MIN_PIN
                && batteryOk();
        if (!ready) { openApp(); return; }
        p.wantRunning(true);
        if (!LinkService.hasProjection()) {
            // Chưa có quyền chia sẻ màn hình: hiện thẳng hộp thoại hệ thống ngay từ ô nhanh (không mở giao diện app).
            // ProjectionActivity trong suốt, cấp xong sẽ tự bật dịch vụ; từ chối thì vẫn bật dịch vụ không có hình.
            if (launchProjection()) { pending = 1; paint(); scheduleClearPending(); return; }
        }
        Intent i = new Intent(this, LinkService.class);
        try {
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(i); else startService(i);
        } catch (RuntimeException e) { pending = 0; openApp(); return; }
        pending = 1; // sáng ngay khi bấm, dịch vụ khởi động xong sẽ cập nhật lại
        paint();
        final LttTileService self = this;
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(new Runnable() { public void run() { if (pending != 0) { pending = 0; self.paint(); } } }, 4000);
    }

    private void scheduleClearPending() {
        final LttTileService self = this;
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(new Runnable() { public void run() { if (pending != 0) { pending = 0; self.paint(); } } }, 15000);
    }

    private boolean launchProjection() {
        Intent i = new Intent(this, ProjectionActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                startActivityAndCollapse(PendingIntent.getActivity(this, 3, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
            } else {
                startActivityAndCollapse(i);
            }
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    private boolean batteryOk() {
        if (Build.VERSION.SDK_INT < 23) return true;
        try { return ((android.os.PowerManager) getSystemService(POWER_SERVICE)).isIgnoringBatteryOptimizations(getPackageName()); }
        catch (RuntimeException e) { return true; }
    }

    /** Thiếu điều kiện (Trợ năng, mã bảo mật, pin, bản quyền): mở màn Bị điều khiển để người dùng hoàn tất. */
    private void openApp() {
        Intent i = new Intent(this, ControlledActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                startActivityAndCollapse(PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
            } else {
                startActivityAndCollapse(i);
            }
        } catch (RuntimeException e) {
            try { startActivity(i); } catch (RuntimeException ignored) { }
        }
    }
}
