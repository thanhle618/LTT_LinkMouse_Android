package vn.ltt.linkmouse;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;

import java.util.ArrayList;
import java.util.List;

/** Mục "LTT LinkMouse" trong menu Chia sẻ của Android: gửi ảnh, tệp hoặc văn bản sang máy đang kết nối. */
public class ShareActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Transfers.Sender s = LinkService.sender();
        if (s == null) {
            Transfers.toast(this, "Chưa có máy nào đang kết nối. Bật Bị điều khiển và kết nối trước.");
            finish();
            return;
        }
        Intent i = getIntent();
        List<Uri> uris = new ArrayList<>();
        if (Intent.ACTION_SEND.equals(i.getAction())) {
            Uri u = i.getParcelableExtra(Intent.EXTRA_STREAM);
            if (u != null) uris.add(u);
        } else if (Intent.ACTION_SEND_MULTIPLE.equals(i.getAction())) {
            ArrayList<Uri> l = i.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
            if (l != null) uris.addAll(l);
        }
        if (uris.isEmpty()) {
            CharSequence t = i.getCharSequenceExtra(Intent.EXTRA_TEXT);
            if (t != null && t.length() > 0) Transfers.sendClipboardAsync(this, s, t.toString());
            else Transfers.toast(this, "Không có gì để gửi.");
            finish();
            return;
        }
        Transfers.toast(this, "Đang gửi " + uris.size() + " tệp…");
        // Giữ màn hình này đến khi gửi xong để quyền đọc tệp tạm thời không bị thu hồi.
        Transfers.sendUrisAsync(this, s, uris, new Runnable() { public void run() { finish(); } });
    }
}
