package vn.ltt.linkmouse;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

/** Cài đặt chuột cảm ứng. Mọi thay đổi được lưu ngay và áp dụng khi quay lại bàn di chuột. */
public class PadSettingsActivity extends Activity {
    private Prefs prefs;
    private LinearLayout root;
    private TextView brightValue;
    private SeekBar brightBar;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = new Prefs(this);
        build();
    }

    private void build() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Ui.BG);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Ui.dp(this, 18), Ui.dp(this, 26), Ui.dp(this, 18), Ui.dp(this, 30));
        scroll.addView(root);
        root.addView(Ui.text(this, "CÀI ĐẶT CHUỘT CẢM ỨNG", 21, Ui.CYAN, true));

        section("MÀN HÌNH");
        choice("Hướng màn hình", null, PadSettings.ORIENT, 0, "Tự động", "Dọc", "Ngang");
        toggle("Giảm độ sáng khi dùng", "Nền đen và sáng thấp giúp tiết kiệm pin.", PadSettings.BRIGHT_LOW, false);
        brightness();
        toggle("Luôn sáng màn hình", "Không tự tắt màn hình khi đang dùng.", PadSettings.KEEP_ON, true);
        toggle("Ẩn thanh trạng thái và điều hướng", null, PadSettings.IMMERSIVE, true);
        toggle("Hiện gợi ý trên bàn di chuột", null, PadSettings.HINTS, true);
        toggle("Hiện viền bàn di chuột", null, PadSettings.BORDER, true);

        section("CHỐNG BẤM NHẦM");
        toggle("Ghim màn hình (khuyên bật)", "Khóa hẳn nút Quay lại, Home, Đa nhiệm. Android hỏi xác nhận một lần khi vào. Thoát: giữ 3 ngón 5 giây.", PadSettings.PIN_SCREEN, true);
        toggle("Chặn vuốt từ cạnh màn hình", "Tránh vô tình vuốt thoát ứng dụng.", PadSettings.EDGE_BLOCK, true);
        toggle("Hỏi trước khi thoát", null, PadSettings.CONFIRM_EXIT, false);

        section("CON TRỎ");
        slider("Tốc độ", PadSettings.class.getName(), "padSens", 5, 50, 15, "×", 10f);
        slider("Tăng tốc khi vuốt nhanh", null, PadSettings.ACCEL, 0, 20, 10, "×", 10f);
        toggle("Chạm để nhấp", null, PadSettings.TAP_CLICK, true);
        toggle("Chạm hai lần rồi kéo để kéo thả", null, PadSettings.TAP_DRAG, true);

        section("CUỘN");
        toggle("Hai ngón để cuộn", null, PadSettings.TWO_SCROLL, true);
        toggle("Cuộn bằng mép phải", "Trượt một ngón dọc mép phải bàn di chuột.", PadSettings.EDGE_SCROLL, false);
        toggle("Cuộn tự nhiên", "Nội dung đi theo chiều ngón tay như trên điện thoại.", "natural", false);
        slider("Tốc độ cuộn", null, PadSettings.SCROLL_SPEED, 3, 30, 10, "×", 10f);

        section("NÚT BẤM");
        toggle("Hiện nút chuột ở đáy", null, PadSettings.SHOW_BTN, true);
        choice("Cỡ nút", null, PadSettings.BTN_SIZE, 1, "Nhỏ", "Vừa", "Lớn");
        choice("Vị trí nút", null, PadSettings.BTN_POS, 0, "Dưới", "Trên");
        toggle("Đổi chỗ nút trái và phải", "Dành cho người thuận tay trái.", PadSettings.SWAP, false);
        toggle("Thêm nút giữa", null, PadSettings.MID_BTN, false);
        toggle("Chạm hai ngón để nhấp phải", null, PadSettings.TWO_TAP, true);

        section("4 NÚT ĐIỀU KHIỂN MÁY KIA (▲ ⬤ ■ ★)");
        choice("Vị trí 4 nút", null, PadSettings.REMOTE_BAR_POS, 0, "Dưới", "Trên");
        choice("Cỡ 4 nút", null, PadSettings.REMOTE_BAR_SIZE, 1, "Nhỏ", "Vừa", "Lớn");
        TextView orderHint = Ui.text(this, "Tự chọn nút nào nằm ở vị trí nào (có thể chọn trùng nhau nếu muốn).", 12, Ui.MUTED, false);
        orderHint.setPadding(Ui.dp(this, 2), Ui.dp(this, 2), 0, Ui.dp(this, 2));
        root.addView(orderHint);
        String[] icons = {"▲", "⬤", "■", "★"};
        choice("Vị trí 1 (trái/trên)", null, PadSettings.REMOTE_SLOT0, 0, icons);
        choice("Vị trí 2", null, PadSettings.REMOTE_SLOT1, 1, icons);
        choice("Vị trí 3", null, PadSettings.REMOTE_SLOT2, 2, icons);
        choice("Vị trí 4 (phải/dưới)", null, PadSettings.REMOTE_SLOT3, 3, icons);
        toggle("Viền màu theo tín hiệu mạng", "Khung 1px quanh phần hiển thị: đỏ = mạng yếu, xanh lá = mạng tốt.", PadSettings.SIGNAL_BORDER, true);
        toggle("Hiện độ trễ và băng thông", "Dòng chữ nhỏ ở góc trên trái: ms, khung/giây, Mb/s. Đỏ/cam = mạng yếu, nên hạ chất lượng.", PadSettings.HUD, true);

        section("KHÁC");
        choice("Tạm dừng hình khi không chạm", "Dừng nhận hình và hạ sáng máy này để tiết kiệm pin và mạng; chạm một lần để tiếp tục. Không áp dụng khi đang bật Giao tiếp. Khi chỉ ngồi xem video mà không chạm thì nên để Tắt.", PadSettings.IDLE, 0, "Tắt", "30 giây", "1 phút", "2 phút", "5 phút");
        toggle("Rung khi nhấp", null, PadSettings.HAPTIC, true);
        toggle("Tự kết nối lại khi mất mạng", null, PadSettings.RECONNECT, true);
        toggle("Tự kết nối máy gần nhất khi mở", "Mở Chuột cảm ứng là tự nối vào máy dùng lần trước. Bấm Ngắt kết nối thì không tự nối lại ngay.", PadSettings.AUTO_OPEN, true);

        TextView reset = Ui.text(this, "KHÔI PHỤC MẶC ĐỊNH", 13, Ui.ERR, true);
        reset.setGravity(Gravity.CENTER);
        reset.setPadding(0, Ui.dp(this, 14), 0, Ui.dp(this, 14));
        reset.setBackground(Ui.pressable(this, Ui.round(this, Ui.PANEL, 12, Ui.ERR)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, 26);
        reset.setOnClickListener(Ui.once(new Runnable() {
            public void run() {
                new AlertDialog.Builder(PadSettingsActivity.this).setTitle("Khôi phục mặc định?").setMessage("Mọi cài đặt chuột cảm ứng sẽ về ban đầu.")
                        .setPositiveButton("Khôi phục", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) { prefs.resetPad(); build(); } })
                        .setNegativeButton("Hủy", null).show();
            }
        }));
        root.addView(reset, lp);
        setContentView(scroll);
        Ui.autoFit(this);
    }

    private void section(String s) {
        TextView t = Ui.text(this, s, 12, Color.rgb(135, 206, 250), true);
        t.setLetterSpacing(0.08f);
        t.setPadding(Ui.dp(this, 2), Ui.dp(this, 24), 0, Ui.dp(this, 6));
        root.addView(t);
    }

    private LinearLayout box() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 10));
        l.setBackground(Ui.round(this, Ui.PANEL, 14, Ui.LINE));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(this, 8);
        root.addView(l, lp);
        return l;
    }

    private void toggle(String title, String desc, final String key, boolean def) {
        LinearLayout b = box();
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(Ui.text(this, title, 15, Color.WHITE, true));
        if (desc != null) {
            TextView d = Ui.text(this, desc, 12, Ui.MUTED, false);
            d.setPadding(0, Ui.dp(this, 2), 0, 0);
            texts.addView(d);
        }
        row.addView(texts, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        Switch sw = new Switch(this);
        boolean current = key.equals("natural") ? prefs.naturalScroll() : prefs.bool(key, def);
        sw.setChecked(current);
        sw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton c, boolean on) {
                if (key.equals("natural")) prefs.naturalScroll(on); else prefs.setBool(key, on);
                if (key.equals(PadSettings.BRIGHT_LOW)) updateBrightEnabled();
            }
        });
        row.addView(sw);
        b.addView(row);
    }

    private void choice(String title, String desc, final String key, int def, String... options) {
        LinearLayout b = box();
        b.addView(Ui.text(this, title, 15, Color.WHITE, true));
        LinearLayout seg = Ui.segmented(this, options, prefs.num(key, def), new java.util.function.IntConsumer() {
            public void accept(int i) { prefs.setNum(key, i); }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, 8);
        b.addView(seg, lp);
    }

    private void slider(String title, String unused, final String key, final int min, final int max, final int def, final String unit, final float divisor) {
        LinearLayout b = box();
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.addView(Ui.text(this, title, 15, Color.WHITE, true), new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        final TextView value = Ui.text(this, "", 14, Ui.CYAN, true);
        head.addView(value);
        b.addView(head);
        final boolean sens = key.equals("padSens");
        int cur = sens ? prefs.padSensitivity() : prefs.num(key, def);
        final SeekBar bar = new SeekBar(this);
        bar.setMax(max - min);
        bar.setProgress(Math.max(0, Math.min(max - min, cur - min)));
        value.setText(format(cur, unit, divisor));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean user) { value.setText(format(p + min, unit, divisor)); }
            public void onStartTrackingTouch(SeekBar s) { }
            public void onStopTrackingTouch(SeekBar s) { int v = s.getProgress() + min; if (sens) prefs.padSensitivity(v); else prefs.setNum(key, v); }
        });
        b.addView(bar);
    }

    private static String format(int v, String unit, float divisor) { return String.format(java.util.Locale.US, "%.1f%s", v / divisor, unit); }

    private void brightness() {
        LinearLayout b = box();
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.addView(Ui.text(this, "Độ sáng khi dùng", 15, Color.WHITE, true), new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        brightValue = Ui.text(this, "", 14, Ui.CYAN, true);
        head.addView(brightValue);
        b.addView(head);
        brightBar = new SeekBar(this);
        brightBar.setMax(99);
        brightBar.setProgress(Math.max(0, Math.min(99, prefs.num(PadSettings.BRIGHT, 1) - 1)));
        brightValue.setText((brightBar.getProgress() + 1) + "%");
        brightBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean user) {
                brightValue.setText((p + 1) + "%");
                android.view.WindowManager.LayoutParams lp = getWindow().getAttributes();
                lp.screenBrightness = (p + 1) / 100f;
                getWindow().setAttributes(lp);
            }
            public void onStartTrackingTouch(SeekBar s) { }
            public void onStopTrackingTouch(SeekBar s) { prefs.setNum(PadSettings.BRIGHT, s.getProgress() + 1); }
        });
        b.addView(brightBar);
        updateBrightEnabled();
    }

    private void updateBrightEnabled() {
        if (brightBar == null) return;
        boolean on = prefs.bool(PadSettings.BRIGHT_LOW, false);
        brightBar.setEnabled(on);
        brightBar.setAlpha(on ? 1f : 0.35f);
    }

    @Override protected void onPause() {
        super.onPause();
        android.view.WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.screenBrightness = android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
        getWindow().setAttributes(lp);
    }
}
