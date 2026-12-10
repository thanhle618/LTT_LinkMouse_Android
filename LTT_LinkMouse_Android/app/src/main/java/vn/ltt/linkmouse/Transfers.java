package vn.ltt.linkmouse;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URLConnection;
import java.util.List;

import vn.ltt.linkmouse.core.FileTransfer;

/** Gửi và nhận tệp, clipboard giữa điện thoại này và máy đang kết nối. */
final class Transfers {
    private Transfers() { }

    static final String FOLDER = "LTT_LinkMouse";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    /** Cách gửi dữ liệu sang máy kia (máy chủ khi bị điều khiển, máy khách khi điều khiển). */
    interface Sender {
        void file(String name, long length, InputStream in, FileTransfer.Progress p) throws IOException;
        void clip(String text) throws IOException;
    }

    /** Lưu ảnh chụp màn hình máy kia: Ảnh/LTT_LinkMouse (Android 10+) hoặc thư mục riêng của ứng dụng (Android 7-9). Trả về nơi lưu, null nếu lỗi. */
    static String saveImage(Context ctx, android.graphics.Bitmap bm) {
        Context c = ctx.getApplicationContext();
        String name = "LTT_" + new java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US).format(new java.util.Date()) + ".png";
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues v = new ContentValues();
                v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
                v.put(MediaStore.MediaColumns.MIME_TYPE, "image/png");
                v.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/" + FOLDER);
                v.put(MediaStore.MediaColumns.IS_PENDING, 1);
                ContentResolver cr = c.getContentResolver();
                Uri uri = cr.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
                if (uri == null) return null;
                OutputStream os = cr.openOutputStream(uri);
                if (os == null) return null;
                try { bm.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, os); } finally { os.close(); }
                ContentValues done = new ContentValues(); done.put(MediaStore.MediaColumns.IS_PENDING, 0);
                cr.update(uri, done, null, null);
                return "Ảnh/" + FOLDER;
            }
            File base = c.getExternalFilesDir(Environment.DIRECTORY_PICTURES);
            if (base == null) base = c.getFilesDir();
            File dir = new File(base, FOLDER);
            if (!dir.isDirectory() && !dir.mkdirs()) return null;
            FileOutputStream os = new FileOutputStream(new File(dir, name));
            try { bm.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, os); } finally { os.close(); }
            return "Android/data/" + c.getPackageName() + "/files/Pictures/" + FOLDER;
        } catch (IOException | RuntimeException e) { return null; }
    }

    static void toast(final Context c, final String s) {
        MAIN.post(new Runnable() { public void run() { try { Toast.makeText(c.getApplicationContext(), s, Toast.LENGTH_LONG).show(); } catch (RuntimeException ignored) { } } });
    }

    // ---- Nhận ----

    private static final class Out extends FilterOutputStream {
        final Uri uri; final File file;
        Out(OutputStream o, Uri u, File f) { super(o); uri = u; file = f; }
        @Override public void write(byte[] b, int off, int len) throws IOException { out.write(b, off, len); }
        @Override public void close() throws IOException { try { out.flush(); } catch (IOException ignored) { } out.close(); }
    }

    /** Lưu tệp nhận được vào Tải xuống/LTT_LinkMouse (Android 10+) hoặc thư mục riêng của ứng dụng (Android 7-9). */
    static FileTransfer.Receiver receiver(final Context ctx) {
        final Context c = ctx.getApplicationContext();
        return new FileTransfer.Receiver() {
            @Override public OutputStream open(String name, long length) throws IOException {
                if (Build.VERSION.SDK_INT >= 29) {
                    String mime = URLConnection.guessContentTypeFromName(name);
                    ContentValues v = new ContentValues();
                    v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
                    v.put(MediaStore.MediaColumns.MIME_TYPE, mime == null ? "application/octet-stream" : mime);
                    v.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + FOLDER);
                    v.put(MediaStore.MediaColumns.IS_PENDING, 1);
                    ContentResolver cr = c.getContentResolver();
                    Uri uri = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
                    if (uri == null) throw new IOException("Không tạo được tệp trong Tải xuống.");
                    OutputStream os = cr.openOutputStream(uri);
                    if (os == null) throw new IOException("Không ghi được tệp.");
                    return new Out(os, uri, null);
                }
                File base = c.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
                if (base == null) base = c.getFilesDir();
                File dir = new File(base, FOLDER);
                if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Không tạo được thư mục lưu.");
                File f = new File(dir, name);
                for (int i = 1; f.exists() && i < 1000; i++) {
                    int dot = name.lastIndexOf('.');
                    f = new File(dir, dot > 0 ? name.substring(0, dot) + " (" + i + ")" + name.substring(dot) : name + " (" + i + ")");
                }
                return new Out(new FileOutputStream(f), null, f);
            }

            @Override public void finished(OutputStream os, String name, long length, boolean complete) {
                Out o = (Out) os;
                try {
                    if (o.uri != null) {
                        ContentResolver cr = c.getContentResolver();
                        if (complete) { ContentValues v = new ContentValues(); v.put(MediaStore.MediaColumns.IS_PENDING, 0); cr.update(o.uri, v, null, null); }
                        else cr.delete(o.uri, null, null);
                    } else if (!complete && o.file != null) o.file.delete();
                } catch (RuntimeException ignored) { }
                String where = Build.VERSION.SDK_INT >= 29 ? "Tải xuống/" + FOLDER : "Android/data/" + c.getPackageName() + "/files/Download/" + FOLDER;
                String msg = complete ? "Đã nhận tệp " + name + " (" + where + ")" : "!Nhận tệp " + name + " không đầy đủ, đã bỏ.";
                LinkService.addLog(msg);
                toast(c, complete ? "Đã nhận: " + name : "Nhận tệp không đầy đủ: " + name);
            }
        };
    }

    /** Nội dung clipboard vừa đồng bộ (gửi đi hoặc nhận về), để không gửi lặp và không gửi ngược lại. */
    static volatile String lastSynced;

    static boolean autoClip(Context c) { return new Prefs(c).bool("autoClip", true); }

    /** Tự gửi clipboard nếu có nội dung mới và đọc được (Android 10+ chỉ cho đọc khi ứng dụng đang hiện). */
    static void autoSend(Context c, Sender s) {
        if (s == null || !autoClip(c)) return;
        String t = readClipboard(c);
        if (t == null || t.isEmpty() || t.equals(lastSynced)) return;
        lastSynced = t;
        sendClipboardAsync(c, s, t);
    }

    /** Ghi văn bản nhận được vào clipboard (luôn chạy trên luồng chính). */
    static void setClipboard(final Context ctx, final String text) {
        lastSynced = text;
        MAIN.post(new Runnable() { public void run() {
            try {
                ((ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("LTT LinkMouse", text));
                LinkService.addLog("Đã nhận clipboard (" + text.length() + " ký tự)");
            } catch (RuntimeException ignored) { }
        } });
    }

    // ---- Gửi ----

    /** Đọc văn bản trong clipboard; phải gọi khi ứng dụng đang hiện trên màn hình (Android 10+ chặn đọc nền). */
    static String readClipboard(Context c) {
        try {
            ClipData d = ((ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE)).getPrimaryClip();
            if (d == null || d.getItemCount() == 0) return null;
            CharSequence t = d.getItemAt(0).coerceToText(c);
            return t == null ? null : t.toString();
        } catch (RuntimeException e) { return null; }
    }

    static void sendClipboardAsync(final Context c, final Sender s, final String text) {
        new Thread(new Runnable() { public void run() {
            try { s.clip(text); toast(c, "Đã gửi clipboard (" + text.length() + " ký tự)"); }
            catch (IOException e) { toast(c, "Gửi clipboard lỗi: " + e.getMessage()); }
        } }, "ltt-send-clip").start();
    }

    /** Gửi lần lượt các tệp (đọc qua ContentResolver). done chạy trên luồng chính sau khi xong. */
    static void sendUrisAsync(final Activity a, final Sender s, final List<Uri> uris, final Runnable done) {
        final Context c = a.getApplicationContext();
        new Thread(new Runnable() { public void run() {
            int ok = 0;
            for (Uri u : uris) {
                String name = "tep.bin";
                long size = -1;
                File temp = null;
                try {
                    ContentResolver cr = a.getContentResolver();
                    Cursor cur = cr.query(u, new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE}, null, null, null);
                    if (cur != null) {
                        try { if (cur.moveToFirst()) { if (!cur.isNull(0)) name = cur.getString(0); if (!cur.isNull(1)) size = cur.getLong(1); } }
                        finally { cur.close(); }
                    } else if (u.getLastPathSegment() != null) name = u.getLastPathSegment();
                    InputStream in = cr.openInputStream(u);
                    if (in == null) throw new IOException("Không mở được tệp.");
                    try {
                        if (size < 0) { // không biết kích thước: chép ra bộ nhớ đệm để đếm
                            temp = File.createTempFile("send", ".tmp", c.getCacheDir());
                            FileOutputStream fo = new FileOutputStream(temp);
                            byte[] buf = new byte[64 * 1024]; int n; long total = 0;
                            while ((n = in.read(buf)) > 0) { fo.write(buf, 0, n); total += n; if (total > FileTransfer.MAX_FILE) throw new IOException("Tệp vượt giới hạn 512 MB."); }
                            fo.close(); in.close();
                            size = total; in = new FileInputStream(temp);
                        }
                        LinkService.addLog("Đang gửi tệp " + name);
                        s.file(name, size, in, null);
                    } finally { try { in.close(); } catch (IOException ignored) { } }
                    ok++;
                    LinkService.addLog("Đã gửi tệp " + name);
                } catch (IOException | RuntimeException e) {
                    LinkService.addLog("!Gửi " + name + " lỗi: " + e.getMessage());
                    toast(c, "Gửi " + name + " lỗi: " + e.getMessage());
                } finally { if (temp != null) temp.delete(); }
            }
            final int n = ok;
            toast(c, n == uris.size() ? "Đã gửi " + n + " tệp" : "Đã gửi " + n + "/" + uris.size() + " tệp");
            if (done != null) MAIN.post(done);
        } }, "ltt-send-file").start();
    }
}
