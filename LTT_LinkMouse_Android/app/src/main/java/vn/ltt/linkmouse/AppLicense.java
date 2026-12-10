package vn.ltt.linkmouse;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Environment;
import android.provider.Settings;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.Charset;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;

import vn.ltt.linkmouse.core.LicenseCore;

/**
 * Cầu nối giữa lõi bản quyền (Java thuần) và Android: nơi lưu, mã thiết bị, kiểm tra quyền dùng.
 *
 * Mọi tên tệp/thư mục ở đây được đặt giả làm rác hệ thống (kiểu cache ảnh thu nhỏ mà máy Android
 * nào cũng có sẵn), không mang chữ nào liên quan tới tên ứng dụng, để người dùng rà bằng trình quản
 * lý tệp thông thường khó nhận ra đây là nơi lưu bản quyền. Các bản ghi đặt trong thư mục ảnh dùng
 * chung (không phải thư mục riêng của app) nên gỡ cài đặt rồi cài lại vẫn còn.
 */
final class AppLicense {
    private AppLicense() { }

    private static final Charset UTF8 = Charset.forName("UTF-8");

    /** Thư mục giả danh cache ảnh thu nhỏ, nằm trong Hình ảnh dùng chung của máy. */
    private static final String PUBLIC_DIR = ".thumbnails";

    /** Ánh xạ ô dữ liệu nội bộ ("state", "key") sang tên tệp trông như rác hệ thống, không suy ra được ý nghĩa. */
    private static String maskedName(String slot) {
        if ("key".equals(slot)) return ".thumbdata3--1773212004";
        if ("state".equals(slot)) return ".thumbdata4--1773212005";
        int h = Math.abs(slot.hashCode());
        return ".thumbdata9--" + h;
    }

    private static final class PrefsStore implements LicenseCore.Store {
        private final SharedPreferences sp;
        PrefsStore(Context c) { sp = c.getSharedPreferences("sysdata_cfg", Context.MODE_PRIVATE); }
        public String read(String slot) { return sp.getString(maskedName(slot), null); }
        public void write(String slot, String v) { sp.edit().putString(maskedName(slot), v == null ? "" : v).commit(); }
    }

    private static final class FileStore implements LicenseCore.Store {
        private final File dir;
        FileStore(File dir) { this.dir = dir; }
        private File f(String slot) { return new File(dir, maskedName(slot)); }
        public String read(String slot) {
            try {
                File file = f(slot);
                if (!file.exists()) return null;
                FileInputStream in = new FileInputStream(file);
                try { byte[] b = new byte[(int) Math.min(file.length(), 16384)]; int n = in.read(b); return n <= 0 ? "" : new String(b, 0, n, UTF8); }
                finally { in.close(); }
            } catch (Exception e) { return null; }
        }
        public void write(String slot, String v) {
            try {
                dir.mkdirs();
                FileOutputStream out = new FileOutputStream(f(slot));
                try { out.write((v == null ? "" : v).getBytes(UTF8)); } finally { out.close(); }
            } catch (Exception ignored) { }
        }
    }

    /**
     * Android 10 trở lên: lưu một bản ghi vào bộ nhớ dùng chung của máy qua MediaStore, tên và
     * thư mục giả làm cache ảnh thu nhỏ (".thumbnails"). Tệp nằm trong bộ nhớ dùng chung, không
     * phải thư mục riêng của app, nên gỡ app rồi cài lại vẫn đọc được ngày bắt đầu dùng thử mà
     * không cần máy chủ. Mọi lỗi đều bị bỏ qua.
     *
     * Dùng bộ sưu tập MediaStore.Downloads (không phải Images): tệp này không phải ảnh thật, mà chỉ
     * để giống rác cache. Trước đây dùng MediaStore.Images.Media nhưng nhiều máy (đặc biệt sau khi
     * quét lại thư viện ảnh) coi tệp không phải ảnh thật trong bộ sưu tập Images là rác và tự xóa
     * hoặc không chèn được (insert() âm thầm thất bại) — đây chính là lý do bản ghi dùng thử không
     * còn sống sót qua gỡ cài đặt/cài lại dù đã lưu vào bộ nhớ dùng chung. Downloads chấp nhận mọi
     * kiểu tệp nên không bị vấn đề này.
     */
    private static final class MediaStore implements LicenseCore.Store {
        private final Context c;
        MediaStore(Context c) { this.c = c.getApplicationContext(); }

        private android.net.Uri collection() { return android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI; }

        private android.net.Uri find(String name) {
            android.database.Cursor cur = null;
            try {
                android.net.Uri base = collection();
                cur = c.getContentResolver().query(base, new String[]{android.provider.MediaStore.MediaColumns._ID},
                        android.provider.MediaStore.MediaColumns.DISPLAY_NAME + "=?", new String[]{name}, null);
                if (cur != null && cur.moveToFirst()) return android.content.ContentUris.withAppendedId(base, cur.getLong(0));
            } catch (Exception ignored) {
            } finally { if (cur != null) cur.close(); }
            return null;
        }

        public String read(String slot) {
            try {
                android.net.Uri u = find(maskedName(slot));
                if (u == null) return null;
                java.io.InputStream in = c.getContentResolver().openInputStream(u);
                if (in == null) return null;
                try { byte[] b = new byte[16384]; int n = in.read(b); return n <= 0 ? "" : new String(b, 0, n, UTF8); } finally { in.close(); }
            } catch (Exception e) { return null; }
        }

        public void write(String slot, String v) {
            try {
                String name = maskedName(slot);
                android.net.Uri u = find(name);
                if (u == null) {
                    android.content.ContentValues cv = new android.content.ContentValues();
                    cv.put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, name);
                    cv.put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream");
                    cv.put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + PUBLIC_DIR);
                    u = c.getContentResolver().insert(collection(), cv);
                }
                if (u == null) return;
                java.io.OutputStream out = c.getContentResolver().openOutputStream(u, "wt");
                if (out == null) return;
                try { out.write((v == null ? "" : v).getBytes(UTF8)); } finally { out.close(); }
            } catch (Exception ignored) { }
        }
    }

    /**
     * Android 9 trở xuống (chưa có bộ nhớ phân vùng - scoped storage): ghi thẳng tệp vào thư mục
     * Hình ảnh dùng chung của máy bằng API tệp thường. Thư mục này KHÔNG bị xóa khi gỡ app (khác
     * với getExternalFilesDir, nằm trong Android/data/<gói> và bị xóa cùng app), nên vẫn cần có
     * quyền WRITE_EXTERNAL_STORAGE được cấp thì mới ghi/đọc được.
     */
    private static final class LegacyPublicStore implements LicenseCore.Store {
        private File dir() {
            try { return new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), PUBLIC_DIR); }
            catch (Exception e) { return null; }
        }
        public String read(String slot) {
            try {
                File d = dir(); if (d == null) return null;
                File file = new File(d, maskedName(slot));
                if (!file.exists()) return null;
                FileInputStream in = new FileInputStream(file);
                try { byte[] b = new byte[(int) Math.min(file.length(), 16384)]; int n = in.read(b); return n <= 0 ? "" : new String(b, 0, n, UTF8); }
                finally { in.close(); }
            } catch (Exception e) { return null; }
        }
        public void write(String slot, String v) {
            try {
                File d = dir(); if (d == null) return;
                d.mkdirs();
                FileOutputStream out = new FileOutputStream(new File(d, maskedName(slot)));
                try { out.write((v == null ? "" : v).getBytes(UTF8)); } finally { out.close(); }
            } catch (Exception ignored) { }
        }
    }

    private static boolean legacyWritable(Context c) {
        if (Build.VERSION.SDK_INT >= 29 || Build.VERSION.SDK_INT < 23) return true;
        return c.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) == android.content.pm.PackageManager.PERMISSION_GRANTED;
    }

    private static List<LicenseCore.Store> stores(Context c) {
        List<LicenseCore.Store> list = new ArrayList<>();
        list.add(new PrefsStore(c));
        list.add(new FileStore(c.getFilesDir()));
        if (Build.VERSION.SDK_INT >= 21) list.add(new FileStore(c.getNoBackupFilesDir()));
        File ext = c.getExternalFilesDir(null);
        if (ext != null) list.add(new FileStore(ext));
        if (Build.VERSION.SDK_INT >= 29) list.add(new MediaStore(c));
        else if (legacyWritable(c)) list.add(new LegacyPublicStore());
        return list;
    }

    private static String androidId(Context c) {
        try { String id = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ANDROID_ID); return id == null ? "" : id; }
        catch (RuntimeException e) { return ""; }
    }

    private static byte[] secret(Context c) {
        try { return MessageDigest.getInstance("SHA-256").digest(("LTT4.secret|" + androidId(c) + "|" + Build.MODEL).getBytes(UTF8)); }
        catch (Exception e) { return new byte[32]; }
    }

    /** Ba thành phần: mã Android, dòng máy, bản hệ điều hành. Key gắn máy chỉ cần khớp 2 trên 3. */
    static long[] hardware(Context c) {
        return new long[]{
                LicenseCore.hash32("id|" + androidId(c)),
                LicenseCore.hash32("dev|" + Build.MANUFACTURER + "|" + Build.MODEL + "|" + Build.BOARD + "|" + Build.HARDWARE),
                LicenseCore.hash32("os|" + Build.FINGERPRINT)
        };
    }

    static String code(Context c) { return LicenseCore.formatHardware(hardware(c)); }

    static LicenseCore.Status status(Context c) {
        return LicenseCore.evaluate(stores(c), secret(c), System.currentTimeMillis(), hardware(c));
    }

    static boolean allowed(Context c) { return status(c).allowed(); }

    /** Trả về null nếu thành công. */
    static String activate(Context c, String text) {
        if (text == null || text.trim().length() == 0) return "Hãy dán key bản quyền vào ô bên trên.";
        String err = LicenseCore.activate(stores(c), text, hardware(c));
        if (err == null) status(c);
        return err;
    }

    static void removeKey(Context c) { LicenseCore.clearKey(stores(c)); }

    /** Dòng ngắn cho màn chính. */
    static String shortLine(LicenseCore.Status s) {
        switch (s.state) {
            case TRIAL: return "Dùng thử, còn " + (s.daysLeft >= 1 ? (long) Math.ceil(s.daysLeft) + " ngày" : Math.max(1, (long) Math.ceil(s.daysLeft * 24)) + " giờ");
            case LICENSED: return "Đã kích hoạt";
            default: return "Cần kích hoạt";
        }
    }
}
