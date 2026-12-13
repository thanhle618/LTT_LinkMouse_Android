package vn.ltt.linkmouse;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import vn.ltt.linkmouse.core.KeyMap;
import vn.ltt.linkmouse.core.LinkClient;
import vn.ltt.linkmouse.core.PcFinder;
import vn.ltt.linkmouse.core.TouchpadGestures;

/** Chế độ chuột cảm ứng: điện thoại là bàn di chuột điều khiển máy tính hoặc điện thoại khác. */
public class TouchpadActivity extends Activity {
    private static final int PAD_LINE = Color.rgb(34, 40, 48), PAD_TEXT = Color.rgb(58, 66, 78), STALE_MS = 3500;

    private static final class Device {
        String name, ip; boolean phone; long seen;
    }

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Map<String, Device> found = new LinkedHashMap<>();
    private static final int REQ_SCAN = 52;
    private Prefs prefs;
    private PadSettings ps;
    private SavedDevices savedDevices;
    private FrameLayout root;
    private ScrollView setup;
    private LinearLayout pcList, savedList, padPanel;
    private android.widget.EditText host;
    private SecretField pin;
    private TextView status;
    private Button connect;
    private PadView pad;
    private RemoteScreen screenView;
    private boolean screenMode = true;
    private PcFinder finder;
    private LinkClient client;
    private TouchpadGestures gestures;
    private boolean connecting, reconnecting, remoteOpen, typerOpen, typerMute, targetPhone;
    private final Runnable menuRun = new Runnable() { public void run() { exitByHold(); } };
    private String typerPrev = "";
    private String lastIp = "", lastPin = "";
    // Máy thứ hai (chia đôi màn hình): kết nối riêng, chạm vào nửa nào thì gửi cho máy đó; nút ▲⬤■★ luôn là của máy chính.
    private CustomCmds customCmds;
    private int cmdRun;
    private boolean idle, swallowTouch;
    private final Runnable idleRun = new Runnable() { public void run() { goIdle(); } };
    private LinkClient client2;
    private RemoteScreen screenView2;
    private String ip2 = "", pin2 = "", name2 = "";
    private boolean connecting2;
    private WifiManager.MulticastLock multicast;

    private final Runnable sweep = new Runnable() {
        @Override public void run() {
            long now = SystemClock.elapsedRealtime();
            boolean changed = false;
            for (Iterator<Device> it = found.values().iterator(); it.hasNext(); ) {
                if (now - it.next().seen > STALE_MS) { it.remove(); changed = true; }
            }
            if (changed) renderList();
            ui.postDelayed(this, 1000);
        }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = new Prefs(this);
        ps = new PadSettings(prefs);
        savedDevices = new SavedDevices(prefs);
        customCmds = new CustomCmds(prefs);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        root = new FrameLayout(this);
        root.setBackgroundColor(Ui.BG);
        buildSetup();
        setContentView(root);
        Ui.autoFit(this);
        // Mở lần đầu: tự nối vào máy dùng gần nhất (Ngắt kết nối chủ động thì không tự nối lại).
        if (b == null && ps.autoOpen() && !prefs.lastHost().isEmpty()) {
            ui.postDelayed(new Runnable() { public void run() { if (pad == null && !connecting && !isFinishing()) startConnect(); } }, 400);
        }
    }

    // ---------- Màn hình kết nối ----------

    private void buildSetup() {
        setup = new ScrollView(this);
        setup.setBackgroundColor(Ui.BG);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dp(this, 20), Ui.dp(this, 28), Ui.dp(this, 20), Ui.dp(this, 24));
        setup.addView(col);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.addView(Ui.text(this, "CHUỘT CẢM ỨNG", 22, Ui.CYAN, true));
        titles.addView(Ui.text(this, "Chọn máy cần điều khiển.", 13, Ui.MUTED, false));
        head.addView(titles, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(chip("Hướng dẫn", new View.OnClickListener() { public void onClick(View v) { startActivity(new Intent(TouchpadActivity.this, HelpActivity.class)); } }));
        col.addView(head);

        col.addView(Ui.label(this, "MÁY ĐÃ LƯU (chạm để chuyển nhanh)"));
        savedList = new LinearLayout(this);
        savedList.setOrientation(LinearLayout.VERTICAL);
        col.addView(savedList);
        renderSaved();

        col.addView(Ui.label(this, "THIẾT BỊ TRONG MẠNG"));
        pcList = new LinearLayout(this);
        pcList.setOrientation(LinearLayout.VERTICAL);
        col.addView(pcList);
        renderList();

        col.addView(Ui.label(this, "ĐỊA CHỈ IP"));
        host = Ui.field(this, prefs.lastHost(), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        host.setHint("Ví dụ 192.168.1.20");
        host.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(android.text.Editable e) { renderList(); renderSaved(); }
        });
        col.addView(host);

        col.addView(Ui.label(this, "MÃ BẢO MẬT (nếu máy kia có đặt)"));
        pin = new SecretField(this, prefs.padPin());
        col.addView(pin);

        connect = Ui.button(this, "KẾT NỐI", Ui.GREEN);
        connect.setOnClickListener(Ui.once(new Runnable() { public void run() { startConnect(); } }));
        col.addView(connect);

        Button scan = Ui.button(this, "QUÉT QR GHÉP MÁY", Ui.BLUE);
        scan.setOnClickListener(Ui.once(new Runnable() { public void run() { startActivityForResult(new Intent(TouchpadActivity.this, ScanActivity.class), REQ_SCAN); } }));
        col.addView(scan);

        Button settings = Ui.button(this, "CÀI ĐẶT", Ui.SLATE);
        settings.setOnClickListener(Ui.once(new Runnable() { public void run() { startActivity(new Intent(TouchpadActivity.this, PadSettingsActivity.class)); } }));
        col.addView(settings);

        status = Ui.text(this, "", 14, Color.WHITE, true);
        status.setPadding(Ui.dp(this, 2), Ui.dp(this, 14), 0, 0);
        status.setVisibility(View.GONE);
        col.addView(status);

        root.addView(setup, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        Ui.noAutoFocus(this, setup);
    }

    private TextView chip(String s, View.OnClickListener l) {
        TextView t = Ui.text(this, s, 13, Ui.CYAN, true);
        t.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 8));
        t.setBackground(Ui.pressable(this, Ui.round(this, Ui.PANEL, 18, Ui.LINE)));
        t.setOnClickListener(l);
        return t;
    }

    private void renderList() {
        if (pcList == null) return;
        pcList.removeAllViews();
        if (found.isEmpty()) {
            TextView none = Ui.text(this, "Đang tìm máy... Nếu không thấy, hãy nhập địa chỉ IP.", 13, Ui.MUTED, false);
            none.setPadding(Ui.dp(this, 2), Ui.dp(this, 4), 0, Ui.dp(this, 4));
            pcList.addView(none);
            return;
        }
        String selected = host == null ? "" : host.getText().toString().trim();
        List<Device> list = new ArrayList<>(found.values());
        Collections.sort(list, new java.util.Comparator<Device>() { public int compare(Device a, Device b) { return a.name.compareToIgnoreCase(b.name); } });
        for (final Device d : list) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 10));
            boolean sel = d.ip.equals(selected);
            row.setBackground(Ui.pressable(this, Ui.round(this, sel ? Color.rgb(24, 52, 84) : Ui.CARD, 12, sel ? Ui.CYAN : Ui.LINE)));
            row.addView(Ui.text(this, d.name, 15, Color.WHITE, true));
            row.addView(Ui.text(this, (d.phone ? "Điện thoại" : "Máy tính") + "  •  " + d.ip, 12, Ui.MUTED, false));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = Ui.dp(this, 6);
            row.setLayoutParams(lp);
            row.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { host.setText(d.ip); } });
            pcList.addView(row);
        }
    }

    /** Danh sách máy đã kết nối thành công trước đây: chạm vào là điền sẵn IP/mã rồi kết nối luôn (đổi máy nhanh,
     * kể cả khi đang điều khiển máy khác — vào Thêm → Ngắt kết nối rồi chạm máy khác ở đây là chuyển ngay). */
    private void renderSaved() {
        if (savedList == null) return;
        savedList.removeAllViews();
        List<SavedDevices.Entry> list = savedDevices.list();
        if (list.isEmpty()) {
            TextView none = Ui.text(this, "Chưa có máy nào. Kết nối thành công lần đầu sẽ tự lưu vào đây.", 13, Ui.MUTED, false);
            none.setPadding(Ui.dp(this, 2), Ui.dp(this, 4), 0, Ui.dp(this, 4));
            savedList.addView(none);
            return;
        }
        String selected = host == null ? "" : host.getText().toString().trim();
        for (final SavedDevices.Entry e : list) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 10));
            boolean sel = e.ip.equals(selected);
            row.setBackground(Ui.pressable(this, Ui.round(this, sel ? Color.rgb(24, 52, 84) : Ui.CARD, 12, sel ? Ui.CYAN : Ui.LINE)));
            row.addView(Ui.text(this, e.name, 15, Color.WHITE, true));
            row.addView(Ui.text(this, e.ip, 12, Ui.MUTED, false));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = Ui.dp(this, 6);
            row.setLayoutParams(lp);
            row.setOnClickListener(Ui.once(new Runnable() { public void run() {
                host.setText(e.ip);
                pin.setText(e.pin);
                startConnect();
            } }));
            row.setOnLongClickListener(new View.OnLongClickListener() {
                @Override public boolean onLongClick(View v) { savedDeviceMenu(e); return true; }
            });
            savedList.addView(row);
        }
    }

    /** Giữ một máy đã lưu để đổi tên hoặc xóa khỏi danh sách. */
    private void savedDeviceMenu(final SavedDevices.Entry e) {
        new AlertDialog.Builder(this).setTitle(e.name)
                .setItems(new CharSequence[]{"Đổi tên", "Xóa khỏi danh sách"}, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        if (which == 0) renameSavedDevice(e); else { savedDevices.remove(e.ip); renderSaved(); }
                    }
                }).setNegativeButton("Đóng", null).show();
    }

    private void renameSavedDevice(final SavedDevices.Entry e) {
        final android.widget.EditText field = Ui.field(this, e.name, InputType.TYPE_CLASS_TEXT);
        new AlertDialog.Builder(this).setTitle("Đổi tên máy").setView(field)
                .setPositiveButton("Lưu", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        String n = field.getText().toString().trim();
                        if (!n.isEmpty()) { savedDevices.rename(e.ip, n); renderSaved(); }
                    }
                }).setNegativeButton("Hủy", null).show();
    }

    private void startFinder() {
        stopFinder();
        try {
            WifiManager wm = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if (wm != null) { multicast = wm.createMulticastLock("ltt-pad"); multicast.setReferenceCounted(false); multicast.acquire(); }
        } catch (RuntimeException ignored) { }
        try {
            finder = new PcFinder(prefs.port(), prefs.name(), new PcFinder.Listener() {
                public void onFound(final String name, final String ip, final boolean phone) {
                    ui.post(new Runnable() { public void run() {
                        Device d = found.get(ip);
                        boolean changed = d == null || !d.name.equals(name) || d.phone != phone;
                        if (d == null) { d = new Device(); d.ip = ip; found.put(ip, d); }
                        d.name = name; d.phone = phone; d.seen = SystemClock.elapsedRealtime();
                        if (changed) renderList();
                    } });
                }
                public void onGone(final String ip) {
                    ui.post(new Runnable() { public void run() { if (found.remove(ip) != null) renderList(); } });
                }
            });
            finder.start();
        } catch (IOException e) { finder = null; }
    }

    private void stopFinder() {
        if (finder != null) { finder.stop(); finder = null; }
        try { if (multicast != null && multicast.isHeld()) multicast.release(); } catch (RuntimeException ignored) { }
        multicast = null;
    }

    /** Xoay màn hình: chia đôi hai máy đổi giữa trên/dưới và trái/phải. */
    @Override public void onConfigurationChanged(android.content.res.Configuration c) {
        super.onConfigurationChanged(c);
        if (pad != null && client2 != null) { buildPad(); applyBars(); }
    }

    @Override protected void onResume() {
        super.onResume();
        if (pad == null) { startFinder(); ui.removeCallbacks(sweep); ui.postDelayed(sweep, 1000); }
        else { buildPad(); applySettings(); }
    }

    @Override protected void onPause() { super.onPause(); stopFinder(); ui.removeCallbacks(sweep); }

    @Override protected void onDestroy() {
        super.onDestroy();
        if (client != null) client.close();
        if (client2 != null) client2.close();
    }

    // ---------- Kết nối ----------

    private void setStatus(String s, int color) {
        status.setText(s); status.setTextColor(color); status.setVisibility(s == null || s.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void startConnect() {
        if (connecting) return;
        final String ip = host.getText().toString().trim();
        if (ip.isEmpty()) { setStatus("Hãy chọn máy hoặc nhập địa chỉ IP.", Ui.ERR); return; }
        if (!AppLicense.allowed(this)) { setStatus("Hết thời gian dùng thử. Hãy kích hoạt bản quyền.", Ui.ERR); startActivity(new Intent(this, LicenseActivity.class)); return; }
        final String secret = pin.getText();
        prefs.lastHost(ip); prefs.padPin(secret);
        lastIp = ip; lastPin = secret;
        connecting = true;
        connect.setEnabled(false);
        setStatus("Đang kết nối tới " + ip + "...", Ui.CYAN);
        new Thread(new Runnable() {
            public void run() {
                try {
                    final LinkClient c = openClient(ip, secret);
                    ui.post(new Runnable() { public void run() {
                        connecting = false;
                        // Kết nối thành công: tự lưu (hoặc cập nhật) vào "MÁY ĐÃ LƯU" để lần sau chuyển nhanh.
                        Device found2 = found.get(ip);
                        String nm = found2 != null ? found2.name : savedDevices.existingName(ip);
                        savedDevices.upsert(nm == null ? ip : nm, ip, secret);
                        renderSaved();
                        showPad(c);
                    } });
                } catch (final IOException e) {
                    ui.post(new Runnable() { public void run() {
                        connecting = false; connect.setEnabled(true);
                        setStatus(e.getMessage(), Ui.ERR);
                    } });
                }
            }
        }, "ltt-connect").start();
    }

    private LinkClient openClient(String ip, String secret) throws IOException {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        LinkClient c = new LinkClient();
        final LinkClient[] ref = new LinkClient[1];
        ref[0] = c;
        c.connect(ip, prefs.port(), secret, prefs.name(), dm.widthPixels, dm.heightPixels, new LinkClient.Listener() {
            public void onClosed(final String reason) { ui.post(new Runnable() { public void run() {
                if (client2 != null && ref[0] == client2) dropSecond("Máy thứ hai mất kết nối: " + reason);
                else if (ref[0] == client || client == null) onLost(reason);
            } }); }
        });
        return c;
    }

    private void onLost(String reason) {
        if (pad == null || reconnecting) return;
        if (ps.reconnect()) { startReconnect(reason); return; }
        leavePad();
        setStatus(reason, Ui.ERR);
    }

    private void startReconnect(final String reason) {
        reconnecting = true;
        if (pad != null) pad.banner = "Mất kết nối, đang kết nối lại...";
        if (pad != null) pad.invalidate();
        new Thread(new Runnable() {
            public void run() {
                for (int i = 0; i < 6; i++) {
                    try { Thread.sleep(2000); } catch (InterruptedException e) { return; }
                    if (pad == null) { reconnecting = false; return; }
                    try {
                        final LinkClient c = openClient(lastIp, lastPin);
                        ui.post(new Runnable() { public void run() {
                            reconnecting = false;
                            if (pad == null) { c.close(); return; }
                            client = c;
                            hookTransfers(c);
                            if (screenView != null) screenView.attach(c);
                            pad.banner = null; pad.invalidate();
                        } });
                        return;
                    } catch (IOException ignored) { }
                }
                ui.post(new Runnable() { public void run() { reconnecting = false; if (pad != null) { leavePad(); setStatus(reason + " Không kết nối lại được.", Ui.ERR); } } });
            }
        }, "ltt-reconnect").start();
    }

    // ---------- Kéo thả tệp/chữ từ ứng dụng khác (chế độ nhiều cửa sổ) vào nửa màn hình ----------

    /** Thả tệp (hoặc chữ) lên màn hình nào thì gửi cho máy ở màn hình đó. */
    private void hookDrop(final RemoteScreen v, final boolean second) {
        v.setOnDragListener(new View.OnDragListener() {
            public boolean onDrag(View view, android.view.DragEvent e) {
                switch (e.getAction()) {
                    case android.view.DragEvent.ACTION_DRAG_STARTED: return e.getClipDescription() != null;
                    case android.view.DragEvent.ACTION_DRAG_ENTERED: v.setDropHighlight(true); return true;
                    case android.view.DragEvent.ACTION_DRAG_EXITED: case android.view.DragEvent.ACTION_DRAG_ENDED: v.setDropHighlight(false); return true;
                    case android.view.DragEvent.ACTION_DROP: {
                        v.setDropHighlight(false);
                        LinkClient target = second ? client2 : client;
                        Transfers.Sender s = senderFor(target);
                        android.content.ClipData cd = e.getClipData();
                        if (s == null || cd == null) { Toast.makeText(TouchpadActivity.this, "Chưa kết nối máy này.", Toast.LENGTH_SHORT).show(); return false; }
                        List<android.net.Uri> uris = new ArrayList<>();
                        StringBuilder text = new StringBuilder();
                        for (int k = 0; k < cd.getItemCount(); k++) {
                            android.content.ClipData.Item it = cd.getItemAt(k);
                            if (it.getUri() != null) uris.add(it.getUri());
                            else if (it.getText() != null) text.append(it.getText());
                        }
                        if (!uris.isEmpty()) {
                            try { dropPerm = requestDragAndDropPermissions(e); } catch (RuntimeException ignored) { dropPerm = null; }
                            Transfers.sendUrisAsync(TouchpadActivity.this, s, uris, new Runnable() { public void run() {
                                if (dropPerm != null) { try { dropPerm.release(); } catch (RuntimeException ignored) { } dropPerm = null; }
                            } });
                            return true;
                        }
                        if (text.length() > 0) { Transfers.sendClipboardAsync(TouchpadActivity.this, s, text.toString()); return true; }
                        return false;
                    }
                    default: return true;
                }
            }
        });
    }

    // ---------- Nút lệnh tự tạo ----------

    private void cmdItem(LinearLayout parent, final AlertDialog dialog, final int index, final CustomCmds.Entry e) {
        TextView t = Ui.text(this, "▶ " + e.name + "   (giữ để sửa)", 15, COL_REMOTE, false);
        t.setPadding(Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12));
        t.setBackground(Ui.pressable(this, new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)));
        t.setOnClickListener(Ui.once(new Runnable() { public void run() { dialog.dismiss(); runCommand(e); } }));
        t.setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) { dialog.dismiss(); editCmd(index); return true; } });
        parent.addView(t);
    }

    private void runCommand(CustomCmds.Entry e) {
        List<String> steps = CustomCmds.lines(e.steps);
        runStep(steps, 0, ++cmdRun);
    }

    private void runStep(final List<String> steps, final int i, final int token) {
        if (token != cmdRun || i >= steps.size() || pad == null) return;
        LinkClient l = client;
        String s = steps.get(i);
        long delay = 250;
        if (l != null) {
            if (s.startsWith("app:") || s.startsWith("url:")) { l.sendOpen(s); delay = 1200; }
            else if (s.startsWith("key:")) { int vk = CustomCmds.keyCode(s.substring(4)); if (vk > 0) l.tapKey(vk); }
            else if (s.startsWith("text:")) l.text(s.substring(5));
            else if (s.startsWith("wait:")) { try { delay = Math.max(0, Math.min(10000, Integer.parseInt(s.substring(5).trim()))); } catch (NumberFormatException ignored) { } }
        }
        ui.postDelayed(new Runnable() { public void run() { runStep(steps, i + 1, token); } }, delay);
    }

    /** index < 0: tạo nút mới; ngược lại sửa/xóa nút đó. */
    private void editCmd(final int index) {
        final List<CustomCmds.Entry> all = customCmds.list();
        final CustomCmds.Entry cur = index >= 0 && index < all.size() ? all.get(index) : null;
        ScrollView sv = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 4));
        sv.addView(box);
        final android.widget.EditText name = new android.widget.EditText(this);
        name.setHint("Tên nút (vd: Mở YouTube)");
        name.setSingleLine(true);
        final android.widget.EditText steps = new android.widget.EditText(this);
        steps.setHint("Mỗi dòng một bước");
        steps.setMinLines(4);
        steps.setGravity(android.view.Gravity.TOP);
        steps.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        if (cur != null) { name.setText(cur.name); steps.setText(cur.steps); }
        box.addView(name);
        box.addView(steps);
        box.addView(Ui.text(this, "Các bước (mỗi dòng một bước):\napp:com.google.android.youtube\napp:com.android.chrome\nurl:https://www.google.com\nkey:VOL_UP  (HOME, BACK, RECENTS, VOL_DOWN, VOL_MUTE, POWER, UNLOCK, LOCK, SCREENSHOT, NOTIFICATIONS, QUICK_SETTINGS, DIM, ENTER)\ntext:chữ cần gõ\nwait:1500  (đợi, mili-giây)", 12, Ui.MUTED, false));
        AlertDialog.Builder bd = new AlertDialog.Builder(this).setTitle(cur == null ? "Nút lệnh mới" : "Sửa nút lệnh").setView(sv)
                .setPositiveButton("Lưu", null).setNegativeButton("Hủy", null);
        if (cur != null) bd.setNeutralButton("Xóa", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) { customCmds.remove(index); } });
        final AlertDialog dlg = bd.create();
        dlg.show();
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            String n = name.getText().toString().trim();
            String st = steps.getText().toString();
            if (n.isEmpty()) { Toast.makeText(TouchpadActivity.this, "Hãy đặt tên cho nút.", Toast.LENGTH_SHORT).show(); return; }
            String err = CustomCmds.validate(st);
            if (err != null) { Toast.makeText(TouchpadActivity.this, err, Toast.LENGTH_LONG).show(); return; }
            CustomCmds.Entry e = new CustomCmds.Entry();
            e.name = n.length() > 40 ? n.substring(0, 40) : n; e.steps = st;
            customCmds.put(index, e);
            dlg.dismiss();
        } });
    }

    // ---------- Tạm dừng khi không chạm ----------

    private void armIdle() {
        ui.removeCallbacks(idleRun);
        int s = ps.idleSeconds();
        if (s <= 0 || pad == null || screenView == null || screenView.audioOn()) return;
        ui.postDelayed(idleRun, s * 1000L);
    }

    private void goIdle() {
        if (pad == null || screenView == null || idle) return;
        if (screenView.audioOn()) { armIdle(); return; }
        idle = true;
        screenView.pauseStream();
        if (screenView2 != null) screenView2.pauseStream();
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.screenBrightness = 0.01f;
        getWindow().setAttributes(lp);
    }

    private void wakeIdle() {
        idle = false;
        if (screenView != null) screenView.resumeStream();
        if (screenView2 != null) screenView2.resumeStream();
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.screenBrightness = ps.brightLow() ? Math.max(0.01f, ps.bright() / 100f) : WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
        getWindow().setAttributes(lp);
        armIdle();
    }

    /** Khi đang tạm dừng: lần chạm đầu chỉ để đánh thức, không gửi thao tác sang máy kia. */
    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        if (pad != null) {
            int a = e.getActionMasked();
            if (idle) {
                if (a == MotionEvent.ACTION_DOWN) { swallowTouch = true; wakeIdle(); }
                if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) swallowTouch = false;
                return true;
            }
            if (swallowTouch) { if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) swallowTouch = false; return true; }
            if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_UP) armIdle();
        }
        return super.dispatchTouchEvent(e);
    }

    // ---------- Máy thứ hai (chia đôi) ----------

    private void pickSecond() {
        if (client == null) return;
        final List<SavedDevices.Entry> all = new ArrayList<>();
        for (SavedDevices.Entry e : savedDevices.list()) if (!e.ip.equals(lastIp)) all.add(e);
        if (all.isEmpty()) { Toast.makeText(this, "Chưa có máy nào khác trong danh sách đã lưu. Hãy kết nối máy đó một lần ở màn hình đầu.", Toast.LENGTH_LONG).show(); return; }
        String[] names = new String[all.size()];
        for (int i = 0; i < names.length; i++) names[i] = all.get(i).name + "  (" + all.get(i).ip + ")";
        new AlertDialog.Builder(this).setTitle("Chọn máy thứ hai")
                .setItems(names, new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int which) { addSecond(all.get(which)); } })
                .setNegativeButton("Hủy", null).show();
    }

    private void addSecond(final SavedDevices.Entry e) {
        if (connecting2 || client2 != null) return;
        connecting2 = true;
        Toast.makeText(this, "Đang kết nối máy thứ hai...", Toast.LENGTH_SHORT).show();
        new Thread(new Runnable() { public void run() {
            try {
                final LinkClient c = openClient(e.ip, e.pin);
                ui.post(new Runnable() { public void run() {
                    connecting2 = false;
                    if (pad == null) { c.close(); return; }
                    if (!c.peerIsPhone()) { c.close(); Toast.makeText(TouchpadActivity.this, "Máy thứ hai phải là điện thoại.", Toast.LENGTH_LONG).show(); return; }
                    client2 = c; ip2 = e.ip; pin2 = e.pin; name2 = e.name;
                    buildPad(); applyBars();
                } });
            } catch (final IOException ex) {
                ui.post(new Runnable() { public void run() { connecting2 = false; Toast.makeText(TouchpadActivity.this, "Không kết nối được máy thứ hai: " + ex.getMessage(), Toast.LENGTH_LONG).show(); } });
            }
        } }, "ltt-connect2").start();
    }

    /** Tắt máy thứ hai (reason != null: do mất kết nối). */
    private void dropSecond(String reason) {
        LinkClient c = client2;
        client2 = null;
        if (screenView2 != null) { screenView2.release(); screenView2 = null; }
        if (c != null) c.close();
        if (reason != null) Toast.makeText(this, reason, Toast.LENGTH_LONG).show();
        if (pad != null) { buildPad(); applyBars(); }
    }

    private void swapScreens() {
        if (client2 == null) return;
        LinkClient tc = client; client = client2; client2 = tc;
        String ti = lastIp, tp = lastPin, tn = name2;
        lastIp = ip2; lastPin = pin2; ip2 = ti; pin2 = tp;
        name2 = savedDevices.existingName(ip2) == null ? ip2 : savedDevices.existingName(ip2);
        hookTransfers(client);
        buildPad(); applyBars();
    }

    // ---------- Bàn di chuột ----------

    private void showPad(LinkClient c) {
        stopFinder();
        ui.removeCallbacks(sweep);
        client = c;
        hookTransfers(c);
        targetPhone = c.peerIsPhone();
        gestures = new TouchpadGestures(new TouchpadGestures.Out() {
            public void move(int dx, int dy) { LinkClient l = client; if (l != null) l.move(dx, dy); }
            public void button(int code, boolean down) { LinkClient l = client; if (l != null) l.button(code, down); }
            public void wheel(int code, int delta) { LinkClient l = client; if (l != null) l.wheel(code, delta); }
            public void clicked() { buzz(); }
        }, getResources().getDisplayMetrics().density);
        buildPad();
        setup.setVisibility(View.GONE);
        applySettings();
    }

    private void buzz() {
        if (ps.haptic() && pad != null) pad.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
    }

    private void buildPad() {
        if (padPanel != null) root.removeView(padPanel);
        idle = false; swallowTouch = false;
        padPanel = new LinearLayout(this);
        padPanel.setOrientation(LinearLayout.VERTICAL);
        padPanel.setBackgroundColor(Color.BLACK);

        pad = new PadView(this);
        // Máy tính: vùng di chuột + nút trái/phải. Điện thoại: vùng di chuột + 4 nút Remote.
        View strip = !targetPhone && ps.showButtons() ? buttonStrip() : null;
        boolean stripTop = ps.buttonPos() == 1;
        if (strip != null && stripTop) padPanel.addView(strip);
        if (screenView != null) { screenView.release(); screenView = null; }
        if (screenView2 != null) { screenView2.release(); screenView2 = null; }
        View remoteBar = targetPhone ? remotePanel() : null;
        boolean remoteBarTop = ps.remoteBarPos() == 1;
        if (remoteBar != null && remoteBarTop) padPanel.addView(remoteBar);
        if (targetPhone && screenMode && client != null) {
            // Điều khiển điện thoại khác: xem màn hình thật và chạm trực tiếp, chiếm hết phần còn lại theo đúng tỉ lệ.
            // PadView vẫn tồn tại (không gắn vào bố cục) để giữ trạng thái chế độ.
            final String tierIp = lastIp;
            screenView = new RemoteScreen(this, client, new RemoteScreenView.Events() {
                public void onDenied(String reason) { buzz(); }
                public void onFirstFrame() { }
                public void onNotice(String text) { Toast.makeText(TouchpadActivity.this, text, text.length() < 70 ? Toast.LENGTH_SHORT : Toast.LENGTH_LONG).show(); }
            }, savedDevices.tierFor(tierIp), false);
            screenView.setTierListener(new RemoteScreenView.TierListener() { public void onAutoTier(int t) { savedDevices.setTier(tierIp, t); } });
            screenView.setSignalBorderEnabled(ps.signalBorder());
            screenView.setHudEnabled(ps.hud());
            hookDrop(screenView, false);
            if (client2 != null && client2.isOpen()) {
                // Chia đôi: dọc thì trên/dưới, ngang thì trái/phải. Máy phụ ghim 720 cho nhẹ.
                boolean land = getResources().getConfiguration().orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
                LinearLayout screens = new LinearLayout(this);
                screens.setOrientation(land ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
                screenView2 = new RemoteScreen(this, client2, new RemoteScreenView.Events() {
                    public void onDenied(String reason) { buzz(); }
                    public void onFirstFrame() { }
                    public void onNotice(String text) { Toast.makeText(TouchpadActivity.this, "Máy 2: " + text, Toast.LENGTH_SHORT).show(); }
                }, 1, true);
                screenView2.setSignalBorderEnabled(ps.signalBorder());
                screenView2.setHudEnabled(ps.hud());
                hookDrop(screenView2, true);
                int gap = Ui.dp(this, 2);
                LinearLayout.LayoutParams p1 = land ? new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f) : new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
                LinearLayout.LayoutParams p2 = land ? new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f) : new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
                View divider = new View(this);
                divider.setBackgroundColor(COL_DIVIDER);
                screens.addView(screenView, p1);
                screens.addView(divider, land ? new LinearLayout.LayoutParams(gap, LinearLayout.LayoutParams.MATCH_PARENT) : new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, gap));
                screens.addView(screenView2, p2);
                padPanel.addView(screens, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
            } else padPanel.addView(screenView, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        } else padPanel.addView(pad, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        if (remoteBar != null && !remoteBarTop) padPanel.addView(remoteBar);
        if (strip != null && !stripTop) padPanel.addView(strip);
        root.addView(padPanel, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        armIdle();
    }

    private View buttonStrip() {
        int[] heights = {48, 64, 88};
        int h = Ui.dp(this, heights[Math.max(0, Math.min(2, ps.buttonSize()))]);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 10));
        boolean swap = ps.swap();
        List<View> buttons = new ArrayList<>();
        buttons.add(mouseButton(swap ? "PHẢI" : "TRÁI", swap ? 2 : 1));
        if (ps.middle()) buttons.add(mouseButton("GIỮA", 3));
        buttons.add(mouseButton(swap ? "TRÁI" : "PHẢI", swap ? 1 : 2));
        for (int i = 0; i < buttons.size(); i++) {
            if (i > 0) row.addView(new View(this), new LinearLayout.LayoutParams(Ui.dp(this, 10), 1));
            row.addView(buttons.get(i), new LinearLayout.LayoutParams(0, h, 1f));
        }
        return row;
    }

    // ---------- Remote (khi điều khiển điện thoại khác): 4 nút ▲ ⬤ ■ ★, cố định trên/dưới "Phần hiển thị" ----------

    private View remotePanel() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundColor(Color.BLACK);
        box.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 10));
        int[] heights = {40, 52, 66};
        int h = heights[Math.max(0, Math.min(2, ps.remoteBarSize()))];
        RemoteBar bar = new RemoteBar(this);
        View[] four = new View[4];
        for (int i = 0; i < 4; i++) four[i] = remoteButton(ps.remoteSlot(i));
        for (int i = 0; i < four.length; i++) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(this, h), 1f);
            lp.setMargins(i == 0 ? 0 : Ui.dp(this, 6), 0, 0, 0);
            bar.addView(four[i], lp);
        }
        box.addView(bar);
        if (typerOpen) box.addView(typerRow());
        return box;
    }

    /** Vuốt ngang trên dải 4 nút = tăng/giảm âm lượng máy kia (trái→phải: tăng, phải→trái: giảm); chạm thường vẫn bấm được từng nút. */
    private final class RemoteBar extends LinearLayout {
        private float downX, downY;
        private boolean intercepting, fired;
        RemoteBar(Context c) { super(c); setOrientation(HORIZONTAL); }
        @Override public boolean onInterceptTouchEvent(MotionEvent e) {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) { downX = e.getX(); downY = e.getY(); intercepting = false; fired = false; }
            else if (a == MotionEvent.ACTION_MOVE && !intercepting) {
                float dx = e.getX() - downX, dy = e.getY() - downY;
                if (Math.abs(dx) > Ui.dp(getContext(), 26) && Math.abs(dx) > Math.abs(dy) * 1.5f) intercepting = true;
            }
            return intercepting;
        }
        @Override public boolean onTouchEvent(MotionEvent e) {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) { downX = e.getX(); return true; }
            if (a == MotionEvent.ACTION_MOVE && !fired) {
                float dx = e.getX() - downX;
                if (Math.abs(dx) > Ui.dp(getContext(), 26)) {
                    fired = true;
                    LinkClient l = client;
                    if (l != null) l.tapKey(dx > 0 ? KeyMap.VOL_UP : KeyMap.VOL_DOWN);
                    buzz();
                }
            } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) intercepting = false;
            return true;
        }
    }

    private static final int REQ_MIC = 42;

    /** Chụp hình máy kia đang hiển thị và lưu vào Ảnh của máy này (không phụ thuộc đời Android của máy kia). */
    private void saveRemoteShot() {
        if (screenView == null) { Toast.makeText(this, "Hãy bật Xem màn hình máy kia trước.", Toast.LENGTH_SHORT).show(); return; }
        screenView.snapshot(getWindow(), new RemoteScreen.SnapshotCallback() { public void done(final android.graphics.Bitmap bm) {
            if (bm == null) { ui.post(new Runnable() { public void run() { Toast.makeText(TouchpadActivity.this, "Chưa chụp được: hình máy kia chưa hiện ra.", Toast.LENGTH_SHORT).show(); } }); return; }
            new Thread(new Runnable() { public void run() {
                final String where = Transfers.saveImage(TouchpadActivity.this, bm);
                ui.post(new Runnable() { public void run() { Toast.makeText(TouchpadActivity.this, where != null ? "Đã lưu ảnh vào " + where : "Không lưu được ảnh.", Toast.LENGTH_LONG).show(); } });
            } }).start();
        } });
    }

    private static final int COL_REMOTE = Color.rgb(103, 232, 249), COL_LOCAL = Color.rgb(255, 196, 86), COL_DIVIDER = Color.rgb(255, 145, 0);

    /**
     * Menu ★: 7 mục đầu là màu cho MÁY KIA (cyan), sau vạch ngang màu cam là các mục còn lại cho MÁY NÀY (vàng).
     * Không còn chữ tiêu đề "CÁC NÚT CHO MÁY KIA/MÁY NÀY" — chỉ phân biệt bằng màu chữ và vạch ngang.
     */
    private void showMore() {
        ScrollView scroll = new ScrollView(this);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 6));
        scroll.addView(content);
        final AlertDialog dialog = new AlertDialog.Builder(this).setView(scroll).create();

        // 7 nút đầu: điều khiển máy kia.
        menuItem(content, dialog, COL_REMOTE, "Tắt tiếng máy kia", keyAction(KeyMap.VOL_MUTE));
        menuItem(content, dialog, COL_REMOTE, "Thông báo", keyAction(KeyMap.NOTIFICATIONS));
        menuItem(content, dialog, COL_REMOTE, "Cài đặt nhanh", keyAction(KeyMap.QUICK_SETTINGS));
        menuItem(content, dialog, COL_REMOTE, "Nút nguồn (tắt/bật màn hình)", keyAction(KeyMap.POWER_TOGGLE));
        menuItem(content, dialog, COL_REMOTE, "Mở khóa (vuốt lên)", keyAction(KeyMap.UNLOCK));
        menuItem(content, dialog, COL_REMOTE, "Tối/sáng màn hình máy kia (tiết kiệm pin)", keyAction(KeyMap.DIM_TOGGLE));
        menuItem(content, dialog, COL_REMOTE, "Menu nguồn (tắt máy, khởi động lại)", keyAction(KeyMap.POWER_MENU));
        if (targetPhone) {
            List<CustomCmds.Entry> cmds = customCmds.list();
            for (int i = 0; i < cmds.size(); i++) cmdItem(content, dialog, i, cmds.get(i));
            menuItem(content, dialog, COL_REMOTE, "+ Thêm nút lệnh…", new Runnable() { public void run() { editCmd(-1); } });
        }

        content.addView(menuDivider());

        // Các mục còn lại: máy này.
        menuItem(content, dialog, COL_LOCAL, screenMode ? "Chuyển sang bàn di chuột" : "Xem màn hình máy kia", new Runnable() { public void run() { screenMode = !screenMode; buildPad(); applyBars(); } });
        if (screenMode && targetPhone) {
            if (client2 == null) menuItem(content, dialog, COL_LOCAL, "Xem thêm máy thứ hai (chia đôi màn hình)", new Runnable() { public void run() { pickSecond(); } });
            else {
                menuItem(content, dialog, COL_LOCAL, "Đổi máy chính ↔ máy phụ (nút ▲⬤■★ theo máy chính)", new Runnable() { public void run() { swapScreens(); } });
                menuItem(content, dialog, COL_LOCAL, "Tắt máy thứ hai (" + name2 + ")", new Runnable() { public void run() { dropSecond(null); } });
            }
        }
        menuItem(content, dialog, COL_LOCAL, ps.hud() ? "Độ trễ/băng thông trên màn hình: đang bật" : "Độ trễ/băng thông trên màn hình: đang tắt", new Runnable() { public void run() {
            boolean on = !ps.hud();
            prefs.setBool(PadSettings.HUD, on);
            if (screenView != null) screenView.setHudEnabled(on);
            if (screenView2 != null) screenView2.setHudEnabled(on); } });
        menuItem(content, dialog, COL_LOCAL, "Chụp màn hình máy kia (lưu vào máy này)", new Runnable() { public void run() { saveRemoteShot(); } });
        menuItem(content, dialog, COL_LOCAL, typerOpen ? "Gõ chữ: đang mở (bấm để đóng)" : "Gõ chữ", new Runnable() { public void run() { typerOpen = !typerOpen; buildPad(); applyBars(); } });
        menuItem(content, dialog, COL_LOCAL, "Gửi tin (hiện ở thông báo máy kia)", new Runnable() { public void run() { promptSendMessage(); } });
        menuItem(content, dialog, COL_LOCAL, screenView != null && screenView.audioOn() ? "Giao tiếp: đang bật (bấm để tắt)" : "Giao tiếp: nghe và nói với máy kia", new Runnable() { public void run() { toggleTalk(); } });
        content.addView(qualityBlock(dialog));
        menuItem(content, dialog, COL_LOCAL, "Thông tin hình (để báo lỗi)", new Runnable() { public void run() {
            new AlertDialog.Builder(TouchpadActivity.this).setMessage(screenView == null ? "Chưa bật Xem màn hình máy kia." : screenView.info()).setPositiveButton("Đóng", null).show(); } });
        menuItem(content, dialog, COL_LOCAL, Transfers.autoClip(this) ? "Tự gửi clipboard: đang bật" : "Tự gửi clipboard: đang tắt", new Runnable() { public void run() {
            Prefs p = new Prefs(TouchpadActivity.this); p.setBool("autoClip", !p.bool("autoClip", true));
            Toast.makeText(TouchpadActivity.this, p.bool("autoClip", true) ? "Đã bật tự gửi clipboard." : "Đã tắt tự gửi clipboard.", Toast.LENGTH_SHORT).show(); } });
        menuItem(content, dialog, COL_LOCAL, "Gửi clipboard", new Runnable() { public void run() { sendClipboardNow(); } });
        menuItem(content, dialog, COL_LOCAL, "Gửi tệp…", new Runnable() { public void run() { pickFilesToSend(); } });
        menuItem(content, dialog, COL_LOCAL, "Ngắt kết nối", new Runnable() { public void run() { quit(); } });

        dialog.show();
        applyBars();
    }

    private View menuDivider() {
        View v = new View(this);
        v.setBackgroundColor(COL_DIVIDER);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 2));
        lp.topMargin = Ui.dp(this, 10); lp.bottomMargin = Ui.dp(this, 2);
        v.setLayoutParams(lp);
        return v;
    }

    private void menuItem(LinearLayout parent, final AlertDialog dialog, int color, String label, final Runnable action) {
        TextView t = Ui.text(this, label, 15, color, false);
        t.setPadding(Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12));
        t.setBackground(Ui.pressable(this, new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)));
        t.setOnClickListener(Ui.once(new Runnable() { public void run() { dialog.dismiss(); action.run(); } }));
        parent.addView(t);
    }

    /** "Chế độ": video/ảnh tự nhảy độ phân giải theo mạng; 3 hàng dưới: ghim hẳn một độ phân giải + kiểu hình. */
    private View qualityBlock(final AlertDialog dialog) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 4));
        boolean h264Now = screenView == null || screenView.allowH264();
        col.addView(qualityRow(dialog, "Chế độ:", "Hình ảnh", "Video H.264", !h264Now,
                new Runnable() { public void run() { if (screenView != null) screenView.chooseMode(false); } },
                new Runnable() { public void run() { if (screenView != null) screenView.chooseMode(true); } }));
        int curTier = screenView == null ? -1 : (screenView.pinnedQuality() ? screenView.tier() : -1);
        boolean curH264 = screenView != null && screenView.allowH264();
        col.addView(qualityRow(dialog, null, "Hình 480", "Video 480", curTier == 0 ? !curH264 : null,
                new Runnable() { public void run() { if (screenView != null) screenView.choosePreset(0, false); } },
                new Runnable() { public void run() { if (screenView != null) screenView.choosePreset(0, true); } }));
        col.addView(qualityRow(dialog, null, "Hình 720", "Video 720", curTier == 1 ? !curH264 : null,
                new Runnable() { public void run() { if (screenView != null) screenView.choosePreset(1, false); } },
                new Runnable() { public void run() { if (screenView != null) screenView.choosePreset(1, true); } }));
        col.addView(qualityRow(dialog, null, "Hình 1080", "Video 1080", curTier == 2 ? !curH264 : null,
                new Runnable() { public void run() { if (screenView != null) screenView.choosePreset(2, false); } },
                new Runnable() { public void run() { if (screenView != null) screenView.choosePreset(2, true); } }));
        col.addView(qualityRow(dialog, null, "Hình 1440", "Video 1440", curTier == 3 ? !curH264 : null,
                new Runnable() { public void run() { if (screenView != null) screenView.choosePreset(3, false); } },
                new Runnable() { public void run() { if (screenView != null) screenView.choosePreset(3, true); } }));
        return col;
    }

    /** Một hàng chất lượng: nhãn (có thể null) + 2 lựa chọn (optA = ảnh/video thấp hơn, optB = cao hơn hoặc video). selA: true nếu A đang chọn, false nếu B đang chọn, null nếu chưa áp dụng được. */
    private LinearLayout qualityRow(AlertDialog dialog, String label, String optA, String optB, Boolean selA, final Runnable actA, final Runnable actB) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rowLp.topMargin = Ui.dp(this, 6);
        row.setLayoutParams(rowLp);
        if (label != null) {
            TextView l = Ui.text(this, label, 13, Ui.MUTED, true);
            row.addView(l, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.6f));
        }
        row.addView(qualityChip(dialog, optA, selA != null && selA, actA), chipLp(label == null));
        row.addView(Ui.space(this, 0), new LinearLayout.LayoutParams(Ui.dp(this, 8), 1));
        row.addView(qualityChip(dialog, optB, selA != null && !selA, actB), chipLp(label == null));
        return row;
    }

    private LinearLayout.LayoutParams chipLp(boolean equalWeight) {
        return new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, equalWeight ? 1f : 0.7f);
    }

    private TextView qualityChip(final AlertDialog dialog, String label, boolean selected, final Runnable action) {
        TextView t = Ui.text(this, label, 13, selected ? Color.BLACK : Color.WHITE, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(Ui.dp(this, 6), Ui.dp(this, 8), Ui.dp(this, 6), Ui.dp(this, 8));
        t.setBackground(Ui.pressable(this, Ui.round(this, selected ? Ui.CYAN : Color.rgb(22, 30, 42), 10, Ui.LINE)));
        t.setOnClickListener(Ui.once(new Runnable() { public void run() {
            if (screenView == null) { Toast.makeText(TouchpadActivity.this, "Hãy bật Xem màn hình máy kia trước.", Toast.LENGTH_SHORT).show(); dialog.dismiss(); return; }
            action.run();
            dialog.dismiss();
        } }));
        return t;
    }

    private Runnable keyAction(final int vk) {
        return new Runnable() { public void run() { LinkClient l = client; if (l != null) l.tapKey(vk); } };
    }

    /** "Gửi tin": gửi một đoạn chữ ngắn để hiện như tin nhắn trong thông báo của máy kia (khác với gõ chữ vào ô nhập). */
    private void promptSendMessage() {
        if (client == null) { Toast.makeText(this, "Chưa kết nối.", Toast.LENGTH_SHORT).show(); return; }
        final android.widget.EditText input = new android.widget.EditText(this);
        input.setHint("Nhập tin nhắn…");
        input.setMaxLines(4);
        int pad = Ui.dp(this, 18);
        input.setPadding(pad, pad, pad, pad);
        new AlertDialog.Builder(this).setTitle("Gửi tin cho máy kia").setView(input)
                .setPositiveButton("Gửi", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
                    String text = input.getText().toString().trim();
                    LinkClient l = client;
                    if (text.isEmpty() || l == null) return;
                    l.sendMessage(text);
                    Toast.makeText(TouchpadActivity.this, "Đã gửi.", Toast.LENGTH_SHORT).show();
                } })
                .setNegativeButton("Hủy", null).show();
    }

    /** Giao tiếp: nghe âm thanh máy kia và nói sang máy kia bằng micro của máy này. */
    private void toggleTalk() {
        if (screenView == null) { Toast.makeText(this, "Hãy bật Xem màn hình máy kia trước.", Toast.LENGTH_SHORT).show(); return; }
        if (screenView.audioOn()) { screenView.setAudio(false); Toast.makeText(this, "Đã tắt giao tiếp.", Toast.LENGTH_SHORT).show(); return; }
        if (!AudioStreamer.permitted(this) && Build.VERSION.SDK_INT >= 23) {
            requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, REQ_MIC);
            return;
        }
        startTalk();
    }

    private void startTalk() {
        if (screenView == null) return;
        screenView.setAudio(true);
        Toast.makeText(this, screenView.talkOn() ? "Giao tiếp bật: nghe và nói được với máy kia." : "Chỉ nghe được (micro máy này không mở được).", Toast.LENGTH_LONG).show();
    }

    @Override public void onRequestPermissionsResult(int req, String[] perms, int[] results) {
        super.onRequestPermissionsResult(req, perms, results);
        if (req == REQ_MIC) startTalk(); // nếu từ chối thì vẫn nghe được máy kia, chỉ không nói được
    }

    // ---------- Clipboard và tệp ----------

    private static final int REQ_SEND_FILES = 41;

    private void hookTransfers(final LinkClient c) {
        c.setTransferHandlers(Transfers.receiver(this), new LinkClient.ClipListener() {
            public void onClipboard(String text) { Transfers.setClipboard(TouchpadActivity.this, text); }
        });
    }

    private Transfers.Sender clientSender() { return senderFor(client); }

    private Transfers.Sender senderFor(final LinkClient c) {
        if (c == null || !c.isOpen()) return null;
        return new Transfers.Sender() {
            public void file(String name, long length, java.io.InputStream in, vn.ltt.linkmouse.core.FileTransfer.Progress p) throws IOException { c.sendFile(name, length, in, p); }
            public void clip(String text) throws IOException { c.sendClipboard(text); }
        };
    }

    private void sendClipboardNow() {
        Transfers.Sender s = clientSender();
        String t = Transfers.readClipboard(this);
        if (s == null) { Toast.makeText(this, "Chưa kết nối.", Toast.LENGTH_SHORT).show(); return; }
        if (t == null || t.isEmpty()) { Toast.makeText(this, "Clipboard đang trống. Hãy sao chép chữ trước.", Toast.LENGTH_SHORT).show(); return; }
        Transfers.sendClipboardAsync(this, s, t);
    }

    private LinkClient fileTarget;
    private android.view.DragAndDropPermissions dropPerm;

    private void pickFilesToSend() {
        if (clientSender() == null) { Toast.makeText(this, "Chưa kết nối.", Toast.LENGTH_SHORT).show(); return; }
        if (client2 != null && client2.isOpen()) {
            // Chia đôi: hỏi gửi cho máy nào.
            String n1 = savedDevices.existingName(lastIp) == null ? lastIp : savedDevices.existingName(lastIp);
            new AlertDialog.Builder(this).setTitle("Gửi tệp cho máy nào?")
                    .setItems(new String[]{"Máy chính: " + n1, "Máy phụ: " + name2}, new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int which) {
                        fileTarget = which == 0 ? client : client2;
                        openFilePicker();
                    } }).setNegativeButton("Hủy", null).show();
            return;
        }
        fileTarget = client;
        openFilePicker();
    }

    private void openFilePicker() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        try { startActivityForResult(i, REQ_SEND_FILES); } catch (RuntimeException e) { Toast.makeText(this, "Không mở được bộ chọn tệp.", Toast.LENGTH_SHORT).show(); }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_SCAN) {
            if (res == RESULT_OK && data != null && pad == null) {
                // Quét được mã ghép máy: điền sẵn rồi kết nối luôn.
                final String ip = data.getStringExtra("ip");
                if (ip == null || ip.isEmpty()) return;
                final int qport = data.getIntExtra("port", prefs.port());
                final String nm = data.getStringExtra("name");
                final String qpin = data.getStringExtra("pin") == null ? "" : data.getStringExtra("pin");
                // Hỏi lại trước khi nối: một mã QR lạ không được tự nối và tự gửi clipboard cho máy lạ.
                new AlertDialog.Builder(this).setTitle("Kết nối máy này?")
                        .setMessage((nm == null || nm.isEmpty() ? ip : nm) + "\n" + ip + ":" + qport)
                        .setPositiveButton("Kết nối", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
                            prefs.port(qport);
                            if (nm != null && !nm.isEmpty() && savedDevices.existingName(ip) == null) savedDevices.upsert(nm, ip, qpin);
                            host.setText(ip);
                            pin.setText(qpin);
                            startConnect();
                        } })
                        .setNegativeButton("Hủy", null).show();
            }
            return;
        }
        if (req != REQ_SEND_FILES || res != RESULT_OK || data == null) return;
        List<android.net.Uri> uris = new ArrayList<>();
        if (data.getClipData() != null) { for (int k = 0; k < data.getClipData().getItemCount(); k++) uris.add(data.getClipData().getItemAt(k).getUri()); }
        else if (data.getData() != null) uris.add(data.getData());
        Transfers.Sender s = senderFor(fileTarget != null ? fileTarget : client);
        fileTarget = null;
        if (!uris.isEmpty() && s != null) Transfers.sendUrisAsync(this, s, uris, null);
    }

    /** Dựng nút theo lựa chọn sắp xếp trong Cài đặt: 0=▲ Quay lại, 1=⬤ Home, 2=■ Đa nhiệm, 3=★ Thêm. */
    private View remoteButton(int kind) {
        switch (kind) {
            case 0: return navButton(NavIconView.BACK, KeyMap.ESC);
            case 1: return navButton(NavIconView.HOME, KeyMap.LWIN);
            case 2: return navButton(NavIconView.RECENTS, KeyMap.RECENTS);
            default: return starButton();
        }
    }

    private View navButton(int kind, final int vk) {
        NavIconView v = new NavIconView(this, kind);
        v.setBackground(Ui.pressable(this, new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)));
        v.setClickable(true);
        v.setOnClickListener(new View.OnClickListener() { public void onClick(View x) { LinkClient l = client; if (l != null) l.tapKey(vk); buzz(); } });
        return v;
    }

    /** Nút ★ thứ 4: mở menu Thêm. */
    private View starButton() {
        NavIconView v = new NavIconView(this, NavIconView.STAR);
        v.setBackground(Ui.pressable(this, new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)));
        v.setClickable(true);
        v.setOnClickListener(Ui.once(new Runnable() { public void run() { buzz(); showMore(); } }));
        return v;
    }

    private LinearLayout remoteRow(int heightDp, View... items) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < items.length; i++) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(this, heightDp), 1f);
            lp.setMargins(i == 0 ? 0 : Ui.dp(this, 6), Ui.dp(this, 4), 0, 0);
            row.addView(items[i], lp);
        }
        return row;
    }

    private TextView rtext(String label, View.OnClickListener l) {
        TextView t = Ui.text(this, label, 11, Color.rgb(120, 134, 150), true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(Ui.dp(this, 4), 0, Ui.dp(this, 4), 0);
        t.setBackground(Ui.pressable(this, Ui.round(this, Color.rgb(10, 14, 20), 10, PAD_LINE)));
        t.setOnClickListener(l);
        return t;
    }

    private TextView rbtn(String label, final int vk) {
        return rtext(label, new View.OnClickListener() { public void onClick(View v) { LinkClient l = client; if (l != null) l.tapKey(vk); buzz(); } });
    }

    private View typerRow() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        final android.widget.EditText typer = new android.widget.EditText(this);
        typer.setHint("Gõ ở đây, chữ hiện trên máy kia");
        typer.setHintTextColor(Color.rgb(70, 82, 96));
        typer.setTextColor(Color.rgb(200, 210, 222));
        typer.setTextSize(15 * Ui.scale(this));
        typer.setSingleLine(true);
        typer.setInputType(InputType.TYPE_CLASS_TEXT);
        typer.setBackground(Ui.round(this, Color.rgb(10, 14, 20), 10, PAD_LINE));
        typer.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8));
        typerPrev = "";
        typer.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(android.text.Editable e) {
                if (typerMute) return;
                String now = e.toString(), prev = typerPrev;
                int p = 0, max = Math.min(now.length(), prev.length());
                while (p < max && now.charAt(p) == prev.charAt(p)) p++;
                LinkClient l = client;
                if (l != null) {
                    for (int i = p; i < prev.length(); i++) l.tapKey(KeyMap.BACK);
                    if (now.length() > p) l.text(now.substring(p));
                }
                typerPrev = now;
            }
        });
        col.addView(typer, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        View.OnClickListener enter = new View.OnClickListener() { public void onClick(View v) {
            LinkClient l = client; if (l != null) l.tapKey(KeyMap.ENTER);
            typerMute = true; typer.setText(""); typerMute = false; typerPrev = "";
        } };
        col.addView(remoteRow(40, rtext("Enter", enter), rbtn("←", KeyMap.LEFT), rbtn("→", KeyMap.RIGHT), rbtn("Xóa", KeyMap.BACK)));
        return col;
    }

    private TextView dim(String s, View.OnClickListener l) {
        TextView t = Ui.text(this, s, 12, PAD_TEXT, true);
        t.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 8));
        t.setOnClickListener(l);
        return t;
    }

    /** Giữ 3 ngón 5 giây để thoát bàn di chuột. */
    private void exitByHold() {
        if (pad == null) return;
        buzz();
        doQuit();
    }

    private void adjustSens(int step) {
        int v = Math.max(5, Math.min(50, ps.sensitivity() + step * 2));
        prefs.padSensitivity(v);
        if (gestures != null) gestures.sensitivity = v / 10f;
        Toast.makeText(this, "Tốc độ " + (v / 10f) + "×", Toast.LENGTH_SHORT).show();
    }

    private View mouseButton(String label, final int code) {
        final TextView t = Ui.text(this, label, 12, PAD_TEXT, true);
        t.setGravity(Gravity.CENTER);
        t.setBackground(Ui.round(this, Color.BLACK, 14, PAD_LINE));
        t.setOnTouchListener(new View.OnTouchListener() {
            public boolean onTouch(View v, MotionEvent e) {
                int a = e.getActionMasked();
                if (a == MotionEvent.ACTION_DOWN) {
                    LinkClient l = client; if (l != null) l.button(code, true);
                    v.setBackground(Ui.round(TouchpadActivity.this, Color.rgb(18, 22, 30), 14, PAD_LINE));
                    buzz();
                } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                    LinkClient l = client; if (l != null) l.button(code, false);
                    v.setBackground(Ui.round(TouchpadActivity.this, Color.BLACK, 14, PAD_LINE));
                }
                return true;
            }
        });
        return t;
    }

    /** Áp dụng toàn bộ cài đặt màn hình và cử chỉ. */
    private void applySettings() {
        if (gestures != null) {
            gestures.sensitivity = ps.sensitivity() / 10f;
            gestures.accel = ps.accel() / 10f;
            gestures.scrollSpeed = ps.scrollSpeed() / 10f;
            gestures.naturalScroll = ps.natural();
            gestures.tapToClick = ps.tapClick();
            gestures.twoFingerTap = ps.twoTap();
            gestures.tapDrag = ps.tapDrag();
            gestures.twoFingerScroll = ps.twoScroll();
            gestures.edgeScroll = ps.edgeScroll();
        }
        int[] orient = {ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE};
        setRequestedOrientation(orient[Math.max(0, Math.min(2, ps.orient()))]);
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.screenBrightness = ps.brightLow() ? Math.max(0.01f, ps.bright() / 100f) : WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
        getWindow().setAttributes(lp);
        if (ps.keepOn()) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        applyBars();
        try { if (ps.pinScreen()) startLockTask(); else stopLockTask(); } catch (RuntimeException ignored) { }
    }

    @SuppressWarnings("deprecation")
    private void applyBars() {
        if (pad == null) return;
        getWindow().getDecorView().setSystemUiVisibility(ps.immersive()
                ? View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                : View.SYSTEM_UI_FLAG_VISIBLE);
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && pad != null) applyBars();
        // Sao chép ở app khác rồi quay lại: tự gửi clipboard sang máy kia (Android 10+ chỉ cho đọc khi cửa sổ có tiêu điểm).
        if (hasFocus && client != null) Transfers.autoSend(this, clientSender());
    }

    private void leavePad() {
        LinkClient c = client;
        client = null;
        if (c != null) c.close();
        if (screenView2 != null) { screenView2.release(); screenView2 = null; }
        if (client2 != null) { client2.close(); client2 = null; }
        cmdRun++; idle = false; swallowTouch = false; ui.removeCallbacks(idleRun);
        gestures = null;
        if (padPanel != null) { root.removeView(padPanel); padPanel = null; }
        pad = null;
        if (screenView != null) { screenView.release(); screenView = null; }
        try { stopLockTask(); } catch (RuntimeException ignored) { }
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
        getWindow().setAttributes(lp);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);
        setup.setVisibility(View.VISIBLE);
        connect.setEnabled(true);
        startFinder();
        ui.removeCallbacks(sweep);
        ui.postDelayed(sweep, 1000);
    }

    private void quit() {
        if (!ps.confirmExit()) { doQuit(); return; }
        new AlertDialog.Builder(this).setTitle("Thoát chuột cảm ứng?")
                .setPositiveButton("Thoát", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) { doQuit(); } })
                .setNegativeButton("Ở lại", null).show();
    }

    private void doQuit() {
        leavePad();
        setStatus("Đã ngắt kết nối.", Ui.MUTED);
    }

    @Override public void onBackPressed() {
        if (pad == null) { super.onBackPressed(); return; }
        Toast.makeText(this, screenView != null ? "Thoát: Thêm → Ngắt kết nối." : "Giữ 3 ngón 5 giây để thoát.", Toast.LENGTH_SHORT).show();
    }

    /** Vùng cảm ứng: viền và gợi ý rất tối để giữ nền đen. */
    private final class PadView extends View {
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG), txt = new Paint(Paint.ANTI_ALIAS_FLAG), strip = new Paint(Paint.ANTI_ALIAS_FLAG);
        String banner;

        PadView(Context c) {
            super(c);
            line.setColor(PAD_LINE); line.setStyle(Paint.Style.STROKE); line.setStrokeWidth(Ui.dp(c, 1));
            txt.setColor(PAD_TEXT); txt.setTextSize(Ui.dp(c, 12)); txt.setTextAlign(Paint.Align.CENTER);
            strip.setColor(Color.rgb(12, 16, 22)); strip.setStyle(Paint.Style.FILL);
        }

        @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            if (gestures != null) gestures.setPadWidth(w);
            if (Build.VERSION.SDK_INT >= 29) {
                setSystemGestureExclusionRects(ps.edgeBlock() ? Collections.singletonList(new Rect(0, 0, w, h)) : Collections.<Rect>emptyList());
            }
        }

        @Override protected void onDraw(Canvas canvas) {
            Context c = getContext();
            float m = Ui.dp(c, 10);
            if (ps.border()) canvas.drawRoundRect(m, m / 2, getWidth() - m, getHeight() - m / 2, Ui.dp(c, 18), Ui.dp(c, 18), line);
            if (ps.edgeScroll()) canvas.drawRoundRect(getWidth() - m - Ui.dp(c, 34), m, getWidth() - m, getHeight() - m, Ui.dp(c, 10), Ui.dp(c, 10), strip);
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            if (banner != null) { txt.setColor(Ui.WARN); canvas.drawText(banner, cx, cy, txt); txt.setColor(PAD_TEXT); return; }
            if (ps.hints()) {
                canvas.drawText("1 ngón: di chuyển  •  chạm: nhấp trái", cx, cy - Ui.dp(c, 20), txt);
                canvas.drawText("2 ngón: chạm = nhấp phải  •  vuốt = cuộn", cx, cy, txt);
                canvas.drawText("3 ngón: vuốt lên/xuống = tốc độ  •  giữ 5 giây = thoát", cx, cy + Ui.dp(c, 20), txt);
            }
        }

        private boolean three, threeMoved;
        private float threeY;
        private long threeStart;

        private float avgY(MotionEvent e) { float y = 0; for (int i = 0; i < e.getPointerCount(); i++) y += e.getY(i); return y / e.getPointerCount(); }

        @Override public boolean onTouchEvent(MotionEvent e) {
            TouchpadGestures g = gestures;
            if (g == null) return false;
            int a = e.getActionMasked();
            long t = e.getEventTime();
            // Ba ngón: giữ yên = mở menu, vuốt lên/xuống = tăng/giảm tốc độ. Không gửi gì sang máy kia.
            if (three) {
                if (a == MotionEvent.ACTION_MOVE) {
                    float y = avgY(e);
                    if (Math.abs(y - threeY) > Ui.dp(getContext(), 56)) {
                        threeMoved = true; ui.removeCallbacks(menuRun);
                        adjustSens(y < threeY ? 1 : -1);
                        threeY = y;
                    }
                } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                    three = false; ui.removeCallbacks(menuRun);
                    // Chạm nhanh 3 ngón = nhấp giữa.
                    if (a == MotionEvent.ACTION_UP && !threeMoved && t - threeStart < 350) {
                        LinkClient l = client;
                        if (l != null) { l.button(3, true); l.button(3, false); buzz(); }
                    }
                }
                return true;
            }
            if (a == MotionEvent.ACTION_POINTER_DOWN && e.getPointerCount() >= 3) {
                g.cancel();
                three = true; threeMoved = false; threeY = avgY(e); threeStart = t;
                ui.postDelayed(menuRun, 5000);
                return true;
            }
            switch (a) {
                case MotionEvent.ACTION_DOWN:
                case MotionEvent.ACTION_POINTER_DOWN: {
                    int i = e.getActionIndex();
                    g.down(e.getPointerId(i), e.getX(i), e.getY(i), t);
                    break;
                }
                case MotionEvent.ACTION_MOVE:
                    for (int i = 0; i < e.getPointerCount(); i++) g.move(e.getPointerId(i), e.getX(i), e.getY(i), t);
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_POINTER_UP:
                    g.up(e.getPointerId(e.getActionIndex()), t);
                    break;
                case MotionEvent.ACTION_CANCEL:
                    g.cancel();
                    break;
                default: break;
            }
            return true;
        }
    }
}
