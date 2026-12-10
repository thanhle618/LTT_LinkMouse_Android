package vn.ltt.linkmouse;

import android.app.admin.DeviceAdminReceiver;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;

/** Quyền "khóa màn hình" cho Android 8 trở xuống (từ Android 9 Trợ năng tự khóa được nên không cần). */
public class LockAdmin extends DeviceAdminReceiver {
    static ComponentName name(Context c) { return new ComponentName(c, LockAdmin.class); }

    static boolean active(Context c) {
        try { return ((DevicePolicyManager) c.getSystemService(Context.DEVICE_POLICY_SERVICE)).isAdminActive(name(c)); }
        catch (RuntimeException e) { return false; }
    }

    static boolean lockNow(Context c) {
        try {
            if (!active(c)) return false;
            ((DevicePolicyManager) c.getSystemService(Context.DEVICE_POLICY_SERVICE)).lockNow();
            return true;
        } catch (RuntimeException e) { return false; }
    }
}
