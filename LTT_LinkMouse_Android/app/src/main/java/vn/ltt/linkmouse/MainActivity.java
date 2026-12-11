package vn.ltt.linkmouse;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Màn hình chính: chọn chế độ Bị điều khiển hoặc Chuột cảm ứng. Bình thường màn hình đứng yên (không cuộn);
 * chỉ khi máy quá nhỏ/chữ hệ thống phóng to khiến nội dung dài hơn màn hình, cho phép cuộn một chút để
 * không bị mất chữ ở cuối (dòng tác giả/phiên bản) thay vì cắt mất như trước. */
public class MainActivity extends Activity {
    private final Handler ui = new Handler(Looper.getMainLooper());
    private TextView controlledStatus, controlledWho;
    private Button licenseBtn;
    private final Runnable tick = new Runnable() {
        @Override public void run() { refreshFast(); ui.postDelayed(this, 1000); }
    };
    /** Việc kiểm tra bản quyền đọc nhiều nơi lưu (có cả MediaStore) nên hơi tốn thời gian — không làm liên tục mỗi giây trên luồng chính (gây giật/đứng khi đang bấm nút), chỉ làm mỗi ít giây và chạy nền. */
    private final Runnable licenseTick = new Runnable() {
        @Override public void run() { refreshLicenseAsync(); ui.postDelayed(this, 15000); }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout root = new LinearLayout(this);
        root.setBackgroundColor(Ui.BG);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Ui.dp(this, 20), Ui.dp(this, 30), Ui.dp(this, 20), Ui.dp(this, 20));

        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.logo);
        logo.setAdjustViewBounds(true);
        LinearLayout.LayoutParams lpLogo = new LinearLayout.LayoutParams(Ui.dp(this, 112), Ui.dp(this, 112));
        lpLogo.gravity = Gravity.CENTER_HORIZONTAL;
        root.addView(logo, lpLogo);

        TextView title = Ui.text(this, "LTT LINK MOUSE", 26, Ui.CYAN, true);
        title.setGravity(Gravity.CENTER);
        title.setLetterSpacing(0.08f);
        title.setPadding(0, Ui.dp(this, 8), 0, 0);
        root.addView(title);

        LinearLayout controlled = Ui.card(this, Color.rgb(27, 78, 130), Color.rgb(17, 48, 84));
        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        titleRow.addView(Ui.text(this, "BỊ ĐIỀU KHIỂN", 18, Color.WHITE, true), new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        controlledStatus = Ui.text(this, "", 13, Ui.ERR, true);
        titleRow.addView(controlledStatus);
        controlled.addView(titleRow);
        TextView d1 = Ui.text(this, "Cho máy khác điều khiển máy này qua Wi-Fi.", 13, Color.rgb(190, 210, 232), false);
        d1.setPadding(0, Ui.dp(this, 4), 0, 0);
        controlled.addView(d1);
        controlledWho = Ui.text(this, "", 12, Ui.CYAN, true);
        controlledWho.setPadding(0, Ui.dp(this, 6), 0, 0);
        controlledWho.setVisibility(View.GONE);
        controlled.addView(controlledWho);
        controlled.setOnClickListener(Ui.once(new Runnable() { public void run() { startActivity(new Intent(MainActivity.this, ControlledActivity.class)); } }));
        root.addView(controlled);

        LinearLayout pad = Ui.card(this, Color.rgb(20, 110, 96), Color.rgb(12, 66, 70));
        pad.addView(Ui.text(this, "CHUỘT CẢM ỨNG", 18, Color.WHITE, true));
        TextView d2 = Ui.text(this, "Dùng như bàn di chuột để điều khiển máy khác.", 13, Color.rgb(190, 232, 222), false);
        d2.setPadding(0, Ui.dp(this, 4), 0, 0);
        pad.addView(d2);
        pad.setOnClickListener(Ui.once(new Runnable() { public void run() { startActivity(new Intent(MainActivity.this, TouchpadActivity.class)); } }));
        root.addView(pad);

        licenseBtn = Ui.button(this, "BẢN QUYỀN", Ui.SLATE);
        licenseBtn.setOnClickListener(Ui.once(new Runnable() { public void run() { startActivity(new Intent(MainActivity.this, LicenseActivity.class)); } }));
        root.addView(licenseBtn);

        Button help = Ui.button(this, "HƯỚNG DẪN", Ui.SLATE);
        help.setOnClickListener(Ui.once(new Runnable() { public void run() { startActivity(new Intent(MainActivity.this, HelpActivity.class)); } }));
        root.addView(help);

        View filler = new View(this);
        root.addView(filler, new LinearLayout.LayoutParams(1, 0, 1f));

        View line = new View(this);
        line.setBackgroundColor(Ui.LINE);
        LinearLayout.LayoutParams lpLine = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1);
        lpLine.topMargin = Ui.dp(this, 26);
        root.addView(line, lpLine);
        TextView by = Ui.text(this, "Thiết kế và phát triển bởi", 11, Ui.MUTED, false);
        by.setGravity(Gravity.CENTER);
        by.setPadding(0, Ui.dp(this, 14), 0, 0);
        root.addView(by);
        TextView author = Ui.text(this, "Lê Tiến Thành", 17, Color.WHITE, true);
        author.setGravity(Gravity.CENTER);
        root.addView(author);
        TextView phone = Ui.text(this, "0345.618.571", 13, Ui.CYAN, false);
        phone.setGravity(Gravity.CENTER);
        root.addView(phone);
        TextView ver = Ui.text(this, "Phiên bản " + versionName(), 11, Color.rgb(90, 110, 135), false);
        ver.setGravity(Gravity.CENTER);
        ver.setPadding(0, Ui.dp(this, 6), 0, 0);
        root.addView(ver);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Ui.BG);
        scroll.setFillViewport(true); // đủ chỗ thì nội dung đứng yên như màn cố định, không có cảm giác cuộn
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(root, new ScrollView.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        setContentView(scroll);
        Ui.autoFit(this);
    }

    private String versionName() {
        try { PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0); return pi.versionName; }
        catch (Exception e) { return ""; }
    }

    @Override protected void onResume() { super.onResume(); ui.post(tick); ui.post(licenseTick); }

    @Override protected void onPause() { super.onPause(); ui.removeCallbacks(tick); ui.removeCallbacks(licenseTick); }

    /** Chạy mỗi giây: chỉ đọc 2 biến tĩnh có sẵn trong bộ nhớ, không đụng tới đĩa/MediaStore nên không làm giật máy khi đang thao tác. */
    private void refreshFast() {
        String m = LinkService.connectedMachine;
        boolean on = LinkService.running;
        controlledStatus.setText(on ? "\u2713\uFE0E Đang mở" : "✘ Đang tắt");
        controlledStatus.setTextColor(on ? Ui.OK : Ui.ERR);
        controlledWho.setText(m == null ? "" : "⇄ Đang bị điều khiển bởi " + m);
        controlledWho.setVisibility(m == null ? View.GONE : View.VISIBLE);
    }

    /** Kiểm tra bản quyền (có thể phải đọc file/MediaStore) chạy ở luồng nền, chỉ cập nhật giao diện khi xong. */
    private void refreshLicenseAsync() {
        final android.content.Context app = getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() {
                final vn.ltt.linkmouse.core.LicenseCore.Status ls = AppLicense.status(app);
                ui.post(new Runnable() {
                    @Override public void run() {
                        if (isFinishing() || isDestroyed()) return;
                        licenseBtn.setText("BẢN QUYỀN");
                        licenseBtn.setTextColor(ls.allowed() ? Color.WHITE : Ui.ERR);
                    }
                });
            }
        }, "ltt-license-check").start();
    }
}
