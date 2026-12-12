package vn.ltt.linkmouse;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.EnumMap;
import java.util.Map;

/** Mã QR ghép máy: máy bị điều khiển hiện QR chứa IP, cổng, mã bảo mật và tên; máy điều khiển quét là điền sẵn và kết nối. */
final class QrPair {
    private QrPair() { }

    private static final String PREFIX = "lttlink://pair?";

    static final class Data { String ip, pin, name; int port; }

    static String build(String ip, int port, String pin, String name) {
        return PREFIX + "ip=" + enc(ip) + "&port=" + port + "&pin=" + enc(pin) + "&name=" + enc(name);
    }

    /** Trả null nếu nội dung quét được không phải mã ghép máy của app này. */
    static Data parse(String s) {
        if (s == null || !s.startsWith(PREFIX)) return null;
        try {
            Uri u = Uri.parse(s);
            Data d = new Data();
            d.ip = u.getQueryParameter("ip");
            d.pin = u.getQueryParameter("pin");
            d.name = u.getQueryParameter("name");
            String p = u.getQueryParameter("port");
            d.port = p == null ? 51000 : Integer.parseInt(p);
            if (d.ip == null || d.ip.isEmpty() || d.port < 1024 || d.port > 65534) return null;
            if (d.pin == null) d.pin = "";
            if (d.name == null || d.name.isEmpty()) d.name = d.ip;
            return d;
        } catch (RuntimeException e) { return null; }
    }

    static Bitmap bitmap(String text, int size) {
        try {
            Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
            hints.put(EncodeHintType.MARGIN, 1);
            hints.put(EncodeHintType.CHARACTER_SET, "UTF-8");
            hints.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M);
            BitMatrix m = new QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, hints);
            int w = m.getWidth(), h = m.getHeight();
            int[] px = new int[w * h];
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) px[y * w + x] = m.get(x, y) ? Color.BLACK : Color.WHITE;
            Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            b.setPixels(px, 0, w, 0, 0, w, h);
            return b;
        } catch (WriterException e) { return null; }
    }

    private static String enc(String s) {
        try { return URLEncoder.encode(s == null ? "" : s, "UTF-8"); }
        catch (UnsupportedEncodingException e) { return ""; }
    }
}
