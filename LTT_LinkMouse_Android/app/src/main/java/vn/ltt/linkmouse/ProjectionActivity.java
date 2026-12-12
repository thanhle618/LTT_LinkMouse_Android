package vn.ltt.linkmouse;

import android.app.Activity;
import android.content.Intent;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Bundle;
import android.widget.Toast;

/** Không có giao diện riêng: hiện hộp thoại hệ thống xin quyền chia sẻ màn hình rồi chuyển kết quả cho dịch vụ. */
public class ProjectionActivity extends Activity {
    private static final int REQ = 77;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        try {
            MediaProjectionManager m = (MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);
            startActivityForResult(m.createScreenCaptureIntent(), REQ);
        } catch (RuntimeException e) {
            Toast.makeText(this, "Máy này không hỗ trợ chia sẻ màn hình.", Toast.LENGTH_LONG).show();
            finish();
        }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == REQ && result == RESULT_OK && data != null) {
            Intent i = new Intent(this, LinkService.class).setAction("PROJECTION").putExtra("code", result).putExtra("data", data);
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(i); else startService(i);
            setResult(RESULT_OK); // báo cho màn hình đã gọi activity này (nếu có) biết là đã cấp quyền xong
        } else {
            Toast.makeText(this, "Chưa cho phép chia sẻ màn hình.", Toast.LENGTH_SHORT).show();
            // Người dùng đã bấm bật kết nối (ô nhanh hoặc nút trong app) mà từ chối quyền: vẫn bật để dùng chuột/phím.
            if (new Prefs(this).wantRunning() && !LinkService.running) {
                Intent i = new Intent(this, LinkService.class);
                try { if (Build.VERSION.SDK_INT >= 26) startForegroundService(i); else startService(i); } catch (RuntimeException ignored) { }
            }
            setResult(RESULT_CANCELED);
        }
        finish();
    }
}
