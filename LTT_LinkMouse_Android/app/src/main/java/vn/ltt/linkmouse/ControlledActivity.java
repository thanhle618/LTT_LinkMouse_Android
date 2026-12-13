package vn.ltt.linkmouse;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.Toast;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.Collections;

import vn.ltt.linkmouse.core.Crypto;

/** Chế độ Bị điều khiển: cho máy khác điều khiển thiết bị này. */
public class ControlledActivity extends Activity {
    private final Handler ui = new Handler(Looper.getMainLooper());
    private Prefs prefs;
    private EditText name, port;
    private SecretField pin;
    private TextView status, accessState, batteryState, notice, log;
    private Button toggle, accessButton, batteryButton, screenButton, autoClipButton;
    private TextView screenState, audioState, adminState;
    private Button adminButton;
    private Button audioButton;
    private LinearLayout screenCard, shareCard;
    private static final int REQ_FILES = 31;
    private static final int REQ_PROJ = 32;
    private ScrollView logScroll;

    private final Runnable tick = new Runnable() {
        @Override public void run() { refresh(); ui.postDelayed(this, 1000); }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = new Prefs(this);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Ui.BG);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(28), dp(20), dp(24));
        scroll.addView(root);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.addView(Ui.text(this, "BỊ ĐIỀU KHIỂN", 22, Ui.CYAN, true));
        titles.addView(Ui.text(this, "Cho máy khác điều khiển máy này.", 13, Ui.MUTED, false));
        head.addView(titles, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView help = Ui.text(this, "Hướng dẫn", 13, Ui.CYAN, true);
        help.setPadding(dp(14), dp(8), dp(14), dp(8));
        help.setBackground(Ui.pressable(this, Ui.round(this, Ui.PANEL, 18, Ui.LINE)));
        help.setOnClickListener(Ui.once(new Runnable() { public void run() { startActivity(new Intent(ControlledActivity.this, HelpActivity.class)); } }));
        head.addView(help);
        root.addView(head);

        root.addView(Ui.label(this, "TÊN THIẾT BỊ"));
        name = Ui.field(this, prefs.name(), InputType.TYPE_CLASS_TEXT);
        root.addView(name);

        root.addView(Ui.label(this, "MÃ BẢO MẬT (tối thiểu " + Crypto.MIN_PIN + " ký tự)"));
        pin = new SecretField(this, prefs.pin());
        root.addView(pin);
        TextView gen = Ui.text(this, "Tạo mã ngẫu nhiên", 13, Ui.CYAN, true);
        gen.setPadding(dp(2), dp(10), dp(2), dp(4));
        gen.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { pin.setText(Crypto.randomPin()); pin.setShown(true); } });
        root.addView(gen);

        root.addView(Ui.label(this, "CỔNG"));
        port = Ui.field(this, String.valueOf(prefs.port()), InputType.TYPE_CLASS_NUMBER);
        root.addView(port);

        LinearLayout access = new LinearLayout(this);
        access.setOrientation(LinearLayout.VERTICAL);
        access.setPadding(dp(14), dp(12), dp(14), dp(14));
        access.setBackground(Ui.round(this, Ui.PANEL, 14, Ui.LINE));
        accessState = Ui.text(this, "", 14, Color.WHITE, true);
        access.addView(accessState);
        TextView why = Ui.text(this, "Trợ năng cho phép ứng dụng thực hiện chạm, vuốt và gõ phím theo máy kia.", 12, Ui.MUTED, false);
        why.setPadding(0, dp(2), 0, 0);
        access.addView(why);
        accessButton = Ui.button(this, "MỞ CÀI ĐẶT TRỢ NĂNG", Ui.BLUE);
        accessButton.setOnClickListener(Ui.once(new Runnable() { public void run() { openAccessibility(); } }));
        access.addView(accessButton);
        LinearLayout.LayoutParams lpAccess = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpAccess.topMargin = dp(18);
        root.addView(access, lpAccess);

        LinearLayout battery = new LinearLayout(this);
        battery.setOrientation(LinearLayout.VERTICAL);
        battery.setPadding(dp(14), dp(12), dp(14), dp(14));
        battery.setBackground(Ui.round(this, Ui.PANEL, 14, Ui.LINE));
        batteryState = Ui.text(this, "", 14, Color.WHITE, true);
        battery.addView(batteryState);
        TextView whyBattery = Ui.text(this, "Nếu không tắt, hệ thống sẽ làm chậm Wi-Fi khi tắt màn hình nên chuột bị giật.", 12, Ui.MUTED, false);
        whyBattery.setPadding(0, dp(2), 0, 0);
        battery.addView(whyBattery);
        batteryButton = Ui.button(this, "TẮT TỐI ƯU PIN", Ui.BLUE);
        batteryButton.setOnClickListener(Ui.once(new Runnable() { public void run() { openBattery(); } }));
        battery.addView(batteryButton);
        LinearLayout.LayoutParams lpBattery = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpBattery.topMargin = dp(12);
        root.addView(battery, lpBattery);

        screenCard = new LinearLayout(this);
        screenCard.setOrientation(LinearLayout.VERTICAL);
        screenCard.setPadding(dp(14), dp(12), dp(14), dp(14));
        screenCard.setBackground(Ui.round(this, Ui.PANEL, 14, Ui.LINE));
        screenState = Ui.text(this, "", 14, Color.WHITE, true);
        screenCard.addView(screenState);
        TextView whyScreen = Ui.text(this, "Cho phép máy kia xem màn hình này như TeamViewer. Chọn \"Toàn bộ màn hình\" khi hệ thống hỏi. Ứng dụng chặn quay màn hình (ngân hàng, nhập mật khẩu) sẽ hiện đen.", 12, Ui.MUTED, false);
        whyScreen.setPadding(0, dp(2), 0, 0);
        screenCard.addView(whyScreen);
        screenButton = Ui.button(this, "CHO PHÉP CHIA SẺ MÀN HÌNH", Ui.BLUE);
        screenButton.setOnClickListener(Ui.once(new Runnable() { public void run() { startActivity(new Intent(ControlledActivity.this, ProjectionActivity.class)); } }));
        screenCard.addView(screenButton);
        audioState = Ui.text(this, "", 14, Color.WHITE, true);
        audioState.setPadding(0, dp(12), 0, 0);
        screenCard.addView(audioState);
        TextView whyAudio = Ui.text(this, "Giao tiếp: máy kia nghe được âm thanh và tiếng nói quanh máy này, và nói chuyện lại được. Android 10 trở lên gửi được cả âm thanh trong máy (nhạc, video); máy đời thấp chỉ gửi bằng micro nên đặt hai máy xa nhau để khỏi bị hú.", 12, Ui.MUTED, false);
        whyAudio.setPadding(0, dp(2), 0, 0);
        screenCard.addView(whyAudio);
        audioButton = Ui.button(this, "CHO PHÉP GIAO TIẾP (MICRO)", Ui.BLUE);
        audioButton.setOnClickListener(Ui.once(new Runnable() { public void run() { if (Build.VERSION.SDK_INT >= 23) requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 2); } }));
        screenCard.addView(audioButton);
        if (Build.VERSION.SDK_INT < 28) {
            adminState = Ui.text(this, "", 14, Color.WHITE, true);
            adminState.setPadding(0, dp(12), 0, 0);
            screenCard.addView(adminState);
            TextView whyAdmin = Ui.text(this, "Để máy kia bấm nút nguồn tắt được màn hình máy này (Android 8 trở xuống). Muốn gỡ ứng dụng thì tắt quyền này trước trong Cài đặt > Bảo mật > Ứng dụng quản trị thiết bị.", 12, Ui.MUTED, false);
            whyAdmin.setPadding(0, dp(2), 0, 0);
            screenCard.addView(whyAdmin);
            adminButton = Ui.button(this, "CHO PHÉP KHÓA MÀN HÌNH TỪ XA", Ui.BLUE);
            adminButton.setOnClickListener(Ui.once(new Runnable() { public void run() {
                Intent i = new Intent(android.app.admin.DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN);
                i.putExtra(android.app.admin.DevicePolicyManager.EXTRA_DEVICE_ADMIN, LockAdmin.name(ControlledActivity.this));
                i.putExtra(android.app.admin.DevicePolicyManager.EXTRA_ADD_EXPLANATION, "Cho phép máy điều khiển tắt màn hình máy này bằng nút nguồn.");
                try { startActivity(i); } catch (RuntimeException e) { Toast.makeText(ControlledActivity.this, "Máy không hỗ trợ.", Toast.LENGTH_SHORT).show(); }
            } }));
            screenCard.addView(adminButton);
        }
        LinearLayout.LayoutParams lpScreen = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpScreen.topMargin = dp(12);
        root.addView(screenCard, lpScreen);

        shareCard = new LinearLayout(this);
        shareCard.setOrientation(LinearLayout.VERTICAL);
        shareCard.setPadding(dp(14), dp(12), dp(14), dp(14));
        shareCard.setBackground(Ui.round(this, Ui.PANEL, 14, Ui.LINE));
        shareCard.addView(Ui.text(this, "CHIA SẺ VỚI MÁY ĐANG KẾT NỐI", 13, Ui.CYAN, true));
        TextView whyShare = Ui.text(this, "Máy kia gửi gì sang đây sẽ nằm trong Tải xuống/LTT_LinkMouse; clipboard tự cập nhật. Gửi nhanh ảnh hoặc tệp từ Thư viện/Tệp bằng nút Chia sẻ > LTT LinkMouse.", 12, Ui.MUTED, false);
        whyShare.setPadding(0, dp(2), 0, 0);
        shareCard.addView(whyShare);
        Button sendClip = Ui.button(this, "GỬI CLIPBOARD", Ui.BLUE);
        sendClip.setOnClickListener(Ui.once(new Runnable() { public void run() { shareClipboard(); } }));
        shareCard.addView(sendClip);
        autoClipButton = Ui.button(this, "", Ui.BLUE);
        autoClipButton.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            Prefs p = new Prefs(ControlledActivity.this);
            p.setBool("autoClip", !p.bool("autoClip", true));
            autoClipButton.setText(autoClipLabel());
        } });
        autoClipButton.setText(autoClipLabel());
        shareCard.addView(autoClipButton);
        Button sendFiles = Ui.button(this, "GỬI TỆP…", Ui.BLUE);
        sendFiles.setOnClickListener(Ui.once(new Runnable() { public void run() { pickFiles(); } }));
        shareCard.addView(sendFiles);
        LinearLayout.LayoutParams lpShare = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpShare.topMargin = dp(12);
        root.addView(shareCard, lpShare);

        toggle = Ui.button(this, "BẬT KẾT NỐI", Ui.GREEN);
        toggle.setOnClickListener(Ui.once(new Runnable() { public void run() { toggleService(); } }));
        final Button dotButton = Ui.button(this, "", Ui.BLUE);
        dotButton.setText(dotLabel());
        dotButton.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            Prefs p = new Prefs(ControlledActivity.this);
            p.setBool("touchDot", !p.bool("touchDot", true));
            dotButton.setText(dotLabel());
        } });
        root.addView(dotButton);
        root.addView(toggle);
        Button qrButton = Ui.button(this, "HIỆN MÃ QR ĐỂ GHÉP MÁY", Ui.BLUE);
        qrButton.setOnClickListener(Ui.once(new Runnable() { public void run() { showQr(); } }));
        root.addView(qrButton);

        notice = Ui.text(this, "", 13, Ui.ERR, true);
        notice.setVisibility(View.GONE);
        notice.setPadding(dp(2), dp(10), dp(2), 0);
        root.addView(notice);

        root.addView(Ui.label(this, "TRẠNG THÁI"));
        status = Ui.text(this, "", 14, Color.WHITE, false);
        status.setBackground(Ui.round(this, Ui.PANEL, 12, Ui.LINE));
        status.setPadding(dp(14), dp(12), dp(14), dp(12));
        root.addView(status);

        root.addView(Ui.label(this, "NHẬT KÝ HOẠT ĐỘNG"));
        logScroll = new ScrollView(this);
        logScroll.setBackground(Ui.round(this, Color.rgb(5, 11, 22), 12, Ui.CYAN));
        logScroll.setPadding(dp(12), dp(10), dp(12), dp(10));
        log = Ui.text(this, "", 12, Ui.MUTED, false);
        log.setTypeface(Typeface.MONOSPACE);
        logScroll.addView(log);
        root.addView(logScroll, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(170)));
        setContentView(scroll);
        Ui.autoFit(this);
        Ui.noAutoFocus(this, scroll);

        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        if (Build.VERSION.SDK_INT >= 23 && Build.VERSION.SDK_INT < 29
                && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, 3);
    }

    @Override protected void onResume() { super.onResume(); ui.post(tick); }

    @Override protected void onPause() { super.onPause(); ui.removeCallbacks(tick); }

    @Override public void onRequestPermissionsResult(int req, String[] perms, int[] results) {
        super.onRequestPermissionsResult(req, perms, results);
        if (req == 2 && results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED && LinkService.running) {
            // Cập nhật loại dịch vụ nền để có quyền thu âm khi ứng dụng chạy nền.
            Intent i = new Intent(this, LinkService.class).setAction("TYPES");
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(i); else startService(i);
        }
    }

    private String dotLabel() { return "CHẤM SÁNG NƠI MÁY KIA CHẠM: " + (new Prefs(this).bool("touchDot", true) ? "BẬT" : "TẮT"); }

    private String autoClipLabel() { return "TỰ ĐỘNG GỬI CLIPBOARD: " + (Transfers.autoClip(this) ? "BẬT" : "TẮT"); }

    /** Android 10+ chỉ cho đọc clipboard khi cửa sổ đang có tiêu điểm: sao chép ở app khác rồi quay lại đây là tự gửi. */
    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) Transfers.autoSend(this, LinkService.sender());
    }

    private void shareClipboard() {
        Transfers.Sender s = LinkService.sender();
        if (s == null) { showNotice("Chưa có máy nào đang kết nối.", true); return; }
        String t = Transfers.readClipboard(this);
        if (t == null || t.isEmpty()) { showNotice("Clipboard đang trống. Hãy sao chép chữ trước.", true); return; }
        notice.setVisibility(View.GONE);
        Transfers.sendClipboardAsync(this, s, t);
    }

    private void pickFiles() {
        if (LinkService.sender() == null) { showNotice("Chưa có máy nào đang kết nối.", true); return; }
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        try { startActivityForResult(i, REQ_FILES); } catch (RuntimeException e) { showNotice("Không mở được bộ chọn tệp.", true); }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_PROJ) {
            if (res != RESULT_OK) {
                // Từ chối cấp quyền: vẫn bật kết nối (chuột/phím vẫn dùng được), chỉ không có hình màn hình.
                showNotice("Chưa cấp quyền chia sẻ màn hình: đã bật kết nối nhưng chưa xem được màn hình. Cấp lại bằng nút trên thông báo.", true);
            }
            return;
        }
        if (req != REQ_FILES || res != RESULT_OK || data == null) return;
        java.util.List<android.net.Uri> uris = new java.util.ArrayList<>();
        if (data.getClipData() != null) { for (int k = 0; k < data.getClipData().getItemCount(); k++) uris.add(data.getClipData().getItemAt(k).getUri()); }
        else if (data.getData() != null) uris.add(data.getData());
        Transfers.Sender s = LinkService.sender();
        if (uris.isEmpty() || s == null) return;
        Transfers.sendUrisAsync(this, s, uris, null);
    }

    private boolean accessEnabled() { return PhoneInputService.instance != null; }

    private void openAccessibility() {
        try { startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); }
        catch (RuntimeException e) { showNotice("Không mở được cài đặt. Hãy vào Cài đặt > Hỗ trợ tiếp cận.", true); }
    }

    private boolean batteryOk() {
        if (Build.VERSION.SDK_INT < 23) return true;
        try { return ((android.os.PowerManager) getSystemService(POWER_SERVICE)).isIgnoringBatteryOptimizations(getPackageName()); }
        catch (RuntimeException e) { return true; }
    }

    private void openBattery() {
        try { startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, android.net.Uri.parse("package:" + getPackageName()))); }
        catch (RuntimeException e) {
            try { startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)); }
            catch (RuntimeException e2) { showNotice("Không mở được cài đặt pin. Hãy vào Cài đặt > Pin > Ứng dụng.", true); }
        }
    }

    private void showNotice(String s, boolean error) {
        notice.setText(s);
        notice.setTextColor(error ? Ui.ERR : Ui.OK);
        notice.setVisibility(View.VISIBLE);
    }

    private void toggleService() {
        if (LinkService.running) {
            prefs.wantRunning(false);
            startService(new Intent(this, LinkService.class).setAction("STOP"));
            notice.setVisibility(View.GONE);
            return;
        }
        if (!AppLicense.allowed(this)) { showNotice("Hết thời gian dùng thử. Hãy kích hoạt bản quyền.", true); startActivity(new Intent(this, LicenseActivity.class)); return; }
        if (!batteryOk()) { showNotice("Cần tắt tối ưu pin trước khi bật kết nối.", true); openBattery(); return; }
        if (!accessEnabled()) {
            showNotice("Cần bật Trợ năng trước khi bật kết nối.", true);
            new AlertDialog.Builder(this)
                    .setTitle("Cần bật Trợ năng")
                    .setMessage("Vào Cài đặt, chọn LTT LinkMouse rồi bật công tắc. Sau đó quay lại đây.")
                    .setPositiveButton("Mở cài đặt", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) { openAccessibility(); } })
                    .setNegativeButton("Để sau", null).show();
            return;
        }
        String p = pin.getText().trim();
        if (p.length() < Crypto.MIN_PIN) { showNotice("Mã bảo mật cần ít nhất " + Crypto.MIN_PIN + " ký tự.", true); return; }
        int portNumber;
        try { portNumber = Integer.parseInt(port.getText().toString().trim()); } catch (NumberFormatException e) { portNumber = 0; }
        if (portNumber < 1024 || portNumber > 65534) { showNotice("Cổng phải từ 1024 đến 65534.", true); return; }
        notice.setVisibility(View.GONE);
        prefs.pin(p); prefs.port(portNumber); prefs.name(name.getText().toString());
        prefs.wantRunning(true);
        if (!LinkService.hasProjection()) {
            // Chưa có quyền chia sẻ màn hình: hiện hộp thoại hệ thống ngay; ProjectionActivity tự bật dịch vụ kèm quyền vừa cấp.
            try { startActivityForResult(new Intent(this, ProjectionActivity.class), REQ_PROJ); return; }
            catch (RuntimeException e) { showNotice("Máy này không hỗ trợ chia sẻ màn hình, vẫn bật kết nối không có hình.", true); }
        }
        Intent i = new Intent(this, LinkService.class);
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(i); else startService(i);
    }

    private void refresh() {
        boolean run = LinkService.running;
        boolean access = accessEnabled();
        accessState.setText(access ? "\u2713\uFE0E Trợ năng đã bật" : "✘ Trợ năng chưa bật");
        accessState.setTextColor(access ? Ui.OK : Ui.ERR);
        accessButton.setVisibility(access ? View.GONE : View.VISIBLE);
        boolean battery = batteryOk();
        batteryState.setText(battery ? "\u2713\uFE0E Đã tắt tối ưu pin" : "✘ Chưa tắt tối ưu pin");
        batteryState.setTextColor(battery ? Ui.OK : Ui.ERR);
        batteryButton.setVisibility(battery ? View.GONE : View.VISIBLE);
        screenCard.setVisibility(run ? View.VISIBLE : View.GONE);
        shareCard.setVisibility(run && LinkService.connectedMachine != null ? View.VISIBLE : View.GONE);
        boolean proj = LinkService.hasProjection();
        screenState.setText(LinkService.streaming ? "● Đang chia sẻ màn hình" : proj ? "\u2713\uFE0E Đã cho phép chia sẻ màn hình" : "✘ Chưa cho phép chia sẻ màn hình");
        screenState.setTextColor(proj ? Ui.OK : Ui.ERR);
        screenButton.setVisibility(proj ? View.GONE : View.VISIBLE);
        boolean mic = AudioStreamer.permitted(this);
        audioState.setText(mic ? "\u2713\uFE0E Đã cho phép giao tiếp" : "✘ Chưa cho phép giao tiếp");
        audioState.setTextColor(mic ? Ui.OK : Ui.ERR);
        audioButton.setVisibility(mic ? View.GONE : View.VISIBLE);
        if (adminState != null) {
            boolean adm = LockAdmin.active(this);
            adminState.setText(adm ? "\u2713\uFE0E Đã cho phép khóa màn hình từ xa" : "✘ Chưa cho phép khóa màn hình từ xa");
            adminState.setTextColor(adm ? Ui.OK : Ui.ERR);
            adminButton.setVisibility(adm ? View.GONE : View.VISIBLE);
        }
        // Chưa đủ điều kiện thì ẩn nút bật, người dùng làm theo hai mục phía trên.
        toggle.setVisibility(run || (access && battery) ? View.VISIBLE : View.GONE);
        if (run) { toggle.setText("TẮT KẾT NỐI"); Ui.recolor(toggle, Ui.RED); }
        else { toggle.setText("BẬT KẾT NỐI"); Ui.recolor(toggle, Ui.GREEN); }

        StringBuilder sb = new StringBuilder();
        sb.append(run ? "● Đang chạy" : "○ Đang tắt");
        String ip = localIp();
        if (run) sb.append("  •  ").append(ip == null ? "chưa có Wi-Fi" : ip + ":" + prefs.port());
        String m = LinkService.connectedMachine;
        if (m != null) sb.append("\n⇄ Đang bị điều khiển bởi ").append(m);
        status.setText(sb.toString());
        status.setTextColor(run && ip == null ? Ui.WARN : Color.WHITE);

        SpannableStringBuilder l = new SpannableStringBuilder();
        java.util.List<String> lines = LinkService.logLines();
        if (lines.isEmpty()) l.append("Chưa có hoạt động.");
        for (String s : lines) {
            int start = l.length();
            boolean err = s.contains("  !");
            l.append(err ? s.replace("  !", "  ") : s).append('\n');
            if (err) l.setSpan(new ForegroundColorSpan(Ui.ERR), start, l.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        String before = log.getText().toString();
        log.setText(l);
        if (!before.equals(log.getText().toString())) logScroll.post(new Runnable() { public void run() { logScroll.fullScroll(View.FOCUS_DOWN); } });
        if (LinkService.error != null) showNotice(LinkService.error, true);
    }

    /** Hiện mã QR chứa IP, cổng, mã bảo mật, tên máy này để máy điều khiển quét là kết nối. */
    private void showQr() {
        String ip = localIp();
        String p = pin.getText().trim();
        int portNumber;
        try { portNumber = Integer.parseInt(port.getText().toString().trim()); } catch (NumberFormatException e) { portNumber = prefs.port(); }
        if (ip == null) { showNotice("Chưa có Wi-Fi nên chưa tạo được mã QR.", true); return; }
        if (p.length() < Crypto.MIN_PIN) { showNotice("Hãy nhập mã bảo mật (ít nhất " + Crypto.MIN_PIN + " ký tự) rồi hiện mã QR.", true); return; }
        String nm = name.getText().toString().trim();
        android.graphics.Bitmap bm = QrPair.bitmap(QrPair.build(ip, portNumber, p, nm.isEmpty() ? android.os.Build.MODEL : nm), 720);
        if (bm == null) { showNotice("Không tạo được mã QR.", true); return; }
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(android.view.Gravity.CENTER_HORIZONTAL);
        box.setPadding(dp(16), dp(16), dp(16), dp(8));
        android.widget.ImageView iv = new android.widget.ImageView(this);
        iv.setImageBitmap(bm);
        iv.setBackgroundColor(Color.WHITE);
        box.addView(iv, new LinearLayout.LayoutParams(dp(260), dp(260)));
        TextView tip = Ui.text(this, ip + ":" + portNumber + "\nMở Chuột cảm ứng ở máy kia, bấm QUÉT QR GHÉP MÁY.\nMã chứa cả mã bảo mật nên chỉ cho người tin cậy quét.", 12, Color.DKGRAY, false);
        tip.setGravity(android.view.Gravity.CENTER);
        tip.setPadding(0, dp(10), 0, 0);
        box.addView(tip);
        new AlertDialog.Builder(this).setTitle("Mã QR ghép máy").setView(box).setPositiveButton("Đóng", null).show();
    }

    private static String localIp() {
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback()) continue;
                for (InetAddress a : Collections.list(ni.getInetAddresses())) {
                    if (a instanceof Inet4Address && a.isSiteLocalAddress()) return a.getHostAddress();
                }
            }
        } catch (Exception ignored) { }
        return null;
    }

    private int dp(int v) { return Ui.dp(this, v); }
}
