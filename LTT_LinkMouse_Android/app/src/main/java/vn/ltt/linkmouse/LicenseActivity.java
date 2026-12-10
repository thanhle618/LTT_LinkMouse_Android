package vn.ltt.linkmouse;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import vn.ltt.linkmouse.core.LicenseCore;

/** Màn BẢN QUYỀN: dùng thử, mã thiết bị, nhập key. */
public class LicenseActivity extends Activity {
    private TextView status, details, error;
    private EditText key;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Ui.BG);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dp(this, 20), Ui.dp(this, 26), Ui.dp(this, 20), Ui.dp(this, 24));
        scroll.addView(col);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        left.addView(Ui.text(this, "BẢN QUYỀN", 22, Ui.CYAN, true));
        TextView sub = Ui.text(this, "Lần đầu cài đặt được dùng thử miễn phí " + LicenseCore.TRIAL_DAYS + " ngày.", 13, Ui.MUTED, false);
        sub.setPadding(0, Ui.dp(this, 4), 0, 0);
        left.addView(sub);
        status = Ui.text(this, "", 15, Ui.OK, true);
        status.setPadding(0, Ui.dp(this, 14), 0, 0);
        left.addView(status);
        head.addView(left, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        ImageView qr = new ImageView(this);
        qr.setImageResource(R.drawable.qr_contact);
        qr.setBackgroundColor(Color.WHITE);
        qr.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams lpQr = new LinearLayout.LayoutParams(Ui.dp(this, 108), Ui.dp(this, 108));
        lpQr.leftMargin = Ui.dp(this, 10);
        head.addView(qr, lpQr);
        col.addView(head);

        details = Ui.text(this, "", 13, Color.rgb(190, 210, 232), false);
        details.setPadding(Ui.dp(this, 2), Ui.dp(this, 10), 0, 0);
        col.addView(details);

        col.addView(Ui.label(this, "MÃ CỦA BẠN (gửi cho tác giả để nhận key)"));
        LinearLayout codeRow = new LinearLayout(this);
        codeRow.setOrientation(LinearLayout.HORIZONTAL);
        codeRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView code = Ui.text(this, AppLicense.code(this), 13, Color.WHITE, true);
        code.setTypeface(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD);
        code.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));
        code.setBackground(Ui.round(this, Ui.PANEL, 10, Ui.LINE));
        code.setTextIsSelectable(true);
        codeRow.addView(code, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        Button copy = Ui.button(this, "SAO CHÉP", Ui.SLATE);
        LinearLayout.LayoutParams lpCopy = new LinearLayout.LayoutParams(Ui.dp(this, 104), LinearLayout.LayoutParams.WRAP_CONTENT);
        lpCopy.leftMargin = Ui.dp(this, 8);
        copy.setLayoutParams(lpCopy);
        copy.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { copyText(AppLicense.code(LicenseActivity.this)); } });
        codeRow.addView(copy);
        col.addView(codeRow);

        col.addView(Ui.label(this, "KEY BẢN QUYỀN (dán toàn bộ nội dung)"));
        key = Ui.field(this, "", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        key.setSingleLine(false);
        key.setMinLines(5);
        key.setGravity(Gravity.TOP);
        key.setTypeface(android.graphics.Typeface.MONOSPACE);
        key.setTextSize(11);
        col.addView(key);

        error = Ui.text(this, "", 13, Ui.ERR, true);
        error.setPadding(Ui.dp(this, 2), Ui.dp(this, 10), 0, 0);
        error.setVisibility(View.GONE);
        col.addView(error);

        Button paste = Ui.button(this, "DÁN TỪ BỘ NHỚ TẠM", Ui.SLATE);
        paste.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { key.setText(clipboard()); } });
        col.addView(paste);
        Button activate = Ui.button(this, "KÍCH HOẠT", Ui.GREEN);
        activate.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { activate(); } });
        col.addView(activate);

        TextView buy = Ui.text(this, "Mua key hoặc hỗ trợ:", 12, Ui.MUTED, false);
        buy.setPadding(Ui.dp(this, 2), Ui.dp(this, 22), 0, 0);
        col.addView(buy);
        TextView who = Ui.text(this, "Lê Tiến Thành • 0345.618.571", 18, Color.rgb(80, 230, 130), true);
        who.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { try { startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:0345618571"))); } catch (RuntimeException ignored) { } }
        });
        col.addView(who);
        setContentView(scroll);
        Ui.autoFit(this);
        Ui.noAutoFocus(this, scroll);
    }

    @Override protected void onResume() { super.onResume(); refresh(); }

    private void refresh() {
        LicenseCore.Status st = AppLicense.status(this);
        status.setText(st.message);
        status.setTextColor(st.allowed() ? Ui.OK : Ui.ERR);
        if (st.payload != null) {
            LicenseCore.Payload p = st.payload;
            details.setText("Gói: " + p.editionName() + "\nNgười dùng: " + (p.licensee.length() > 0 ? p.licensee : "-") + "\nMã key: " + p.keyIdHex()
                    + (p.bound() ? "  •  gắn máy" : "") + "\nHết hạn: " + (p.perpetual() ? "vĩnh viễn" : new java.text.SimpleDateFormat("dd/MM/yyyy").format(new java.util.Date(p.expiryMillis()))));
        } else {
            details.setText(st.state == LicenseCore.State.TRIAL ? "Toàn bộ tính năng đều dùng được trong thời gian dùng thử." : "");
        }
    }

    private String clipboard() {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            ClipData d = cm.getPrimaryClip();
            if (d != null && d.getItemCount() > 0 && d.getItemAt(0).getText() != null) return d.getItemAt(0).getText().toString();
        } catch (RuntimeException ignored) { }
        return "";
    }

    private void copyText(String s) {
        try {
            ((ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("LTT", s));
            Toast.makeText(this, "Đã sao chép.", Toast.LENGTH_SHORT).show();
        } catch (RuntimeException ignored) { }
    }

    private void activate() {
        String err = AppLicense.activate(this, key.getText().toString());
        if (err != null) { error.setText(err); error.setVisibility(View.VISIBLE); refresh(); return; }
        error.setVisibility(View.GONE);
        key.setText("");
        refresh();
        Toast.makeText(this, "Kích hoạt thành công.", Toast.LENGTH_LONG).show();
    }
}
