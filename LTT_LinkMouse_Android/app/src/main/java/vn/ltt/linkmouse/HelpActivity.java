package vn.ltt.linkmouse;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Hướng dẫn sử dụng, mỗi ý một dòng kèm hình minh họa. */
public class HelpActivity extends Activity {
    private LinearLayout root;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Ui.BG);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Ui.dp(this, 18), Ui.dp(this, 26), Ui.dp(this, 18), Ui.dp(this, 28));
        scroll.addView(root);
        root.addView(Ui.text(this, "HƯỚNG DẪN", 22, Ui.CYAN, true));

        section("BẮT ĐẦU NHANH");
        row(DiagramView.WIFI, 0, "Cùng Wi-Fi", "Hai máy phải ở chung một mạng Wi-Fi (hoặc cùng mạng LAN).");
        row(DiagramView.ACCESS, 0, "Máy bị điều khiển", "Điện thoại: bật Trợ năng, đặt mã bảo mật, bấm BẬT KẾT NỐI. Máy tính: mở LTT LinkMouse.");
        row(DiagramView.PADBTN, 0, "Máy điều khiển", "Điện thoại: vào Chuột cảm ứng, chọn máy cần điều khiển, nhập mã rồi bấm Kết nối.");

        section("CHUỘT CẢM ỨNG (ĐIỀU KHIỂN MÁY TÍNH)");
        row(DiagramView.PADBTN, 0, "Màn hình", "Vùng di chuột ở trên, hai nút TRÁI và PHẢI ở đáy. Bấm nút để nhấp, giữ nút để kéo.");
        row(DiagramView.SWIPE, 0, "Di chuyển", "Trượt 1 ngón trên bàn di chuột.");
        row(DiagramView.TAP1, 0, "Nhấp trái", "Chạm nhanh 1 ngón.");
        row(DiagramView.TAP2, 0, "Nhấp phải", "Chạm nhanh 2 ngón.");
        row(DiagramView.TAP3, 0, "Nhấp giữa", "Chạm nhanh 3 ngón.");
        row(DiagramView.SCROLL2, 0, "Cuộn", "Trượt 2 ngón lên hoặc xuống.");
        row(DiagramView.DRAG, 0, "Kéo thả", "Chạm một lần, chạm lại rồi giữ và trượt. Thả tay là thả chuột.");
        row(DiagramView.EDGE, 0, "Cuộn ở mép", "Bật trong Cài đặt, rồi trượt 1 ngón dọc mép phải của vùng di chuột.");
        row(DiagramView.SPEED3, 0, "Đổi tốc độ", "Vuốt 3 ngón lên để tăng, xuống để giảm tốc độ chuột.");
        row(DiagramView.KEYBOARD, 0, "Gõ chữ", "Bấm Gõ chữ rồi gõ trên điện thoại, chữ hiện ở ô đang chọn trên máy kia (có tiếng Việt).");
        row(DiagramView.LOCK, 0, "Chống bấm nhầm", "Bật \"Ghim màn hình\" trong Cài đặt để khóa Quay lại, Home, Đa nhiệm khi đang dùng.");
        row(DiagramView.HOLD3, 0, "Thoát", "Giữ yên 3 ngón trong 5 giây để thoát khỏi Chuột cảm ứng (kể cả khi đã ghim màn hình).");

        section("ĐIỆN THOẠI ĐIỀU KHIỂN ĐIỆN THOẠI");
        row(DiagramView.STEP, 1, "Máy bị điều khiển", "Bật BẬT KẾT NỐI, rồi bấm CHO PHÉP CHIA SẺ MÀN HÌNH và chọn Toàn bộ màn hình. Mỗi lần bật lại phải cho phép lại.");
        row(DiagramView.STEP, 2, "Máy điều khiển", "Vào Chuột cảm ứng, chọn máy kia, nhập mã. Màn hình máy kia hiện ra trên máy này.");
        row(DiagramView.SCREEN, 0, "Chạm trực tiếp", "Chạm là nhấp, giữ là nhấn giữ, kéo là vuốt, y như đang cầm máy kia.");
        row(DiagramView.PINCH, 0, "Hai ngón", "Chụm hoặc mở 2 ngón để thu/phóng, vuốt 2 ngón song song để cuộn. Thao tác gửi theo từng đoạn nên có thể hơi giật.");
        row(DiagramView.NAVBAR, 0, "4 nút cố định", "Tam giác = Quay lại, tròn = Màn hình chính, vuông = Ứng dụng gần đây, ★ = Thêm. Vị trí (trên/dưới) và cỡ nút đổi được trong Cài đặt.");
        row(DiagramView.QUICK, 0, "Nút ★ (Thêm)", "Thông báo, Gõ chữ, Gửi tin (hiện như tin nhắn ở máy kia), Giao tiếp, đổi chất lượng hình, chụp màn hình máy kia, nút nguồn, mở khóa, bàn di chuột, ngắt kết nối — chia rõ 2 màu: nút cho máy kia và nút cho máy này.");
        row(DiagramView.VOLUME, 0, "Âm lượng", "Vuốt ngang trên dải 4 nút: trái→phải để tăng âm, phải→trái để giảm âm máy kia.");
        row(DiagramView.AUDIO, 0, "Giao tiếp", "★ > Giao tiếp: nghe âm thanh máy kia và nói sang máy kia bằng micro. Máy kia (Android 10 trở lên) gửi được cả âm thanh trong máy; máy đời thấp chỉ gửi bằng micro. Máy kia phải bấm CHO PHÉP GIAO TIẾP.");
        row(DiagramView.BLACK, 0, "Hình đen?", "Ứng dụng chặn quay màn hình (ngân hàng, nhập mật khẩu) sẽ hiện đen; bấm ★ để chuyển sang chế độ ảnh nếu muốn. Đó là giới hạn của Android.");
        row(DiagramView.SIGNAL, 0, "Chất lượng tự động", "Mặc định dùng video chất lượng cao (1080), tự giảm xuống 720/480 khi mạng yếu và tự tăng lại khi mạng ổn định. Trong ★ có thể ghim hẳn một mức. Viền quanh màn hình đổi màu theo tín hiệu mạng (bật/tắt trong Cài đặt).");

        section("CLIPBOARD VÀ TỆP");
        row(DiagramView.CLIP, 0, "Clipboard", "Sao chép chữ rồi bấm Gửi clipboard. Bật \"Tự gửi clipboard\" để máy kia nhận ngay khi bạn sao chép. Máy tính gửi sang thì điện thoại tự cập nhật.");
        row(DiagramView.FILE, 0, "Gửi tệp, ảnh", "Bấm Gửi tệp, hoặc mở Thư viện/Tệp, bấm Chia sẻ rồi chọn LTT LinkMouse.");
        row(DiagramView.FOLDER, 0, "Nơi lưu", "Tệp nhận được nằm trong Tải xuống/LTT_LinkMouse (Android 10 trở lên). Tệp từ máy tính gửi sang cũng vào đó.");

        section("MÁY NÀY BỊ ĐIỀU KHIỂN");
        row(DiagramView.LOCK, 0, "Khóa từ xa (Android 8 trở xuống)", "Bấm CHO PHÉP KHÓA MÀN HÌNH TỪ XA để máy kia tắt được màn hình bằng nút nguồn. Muốn gỡ ứng dụng thì tắt quyền này trước trong Cài đặt > Bảo mật > Ứng dụng quản trị thiết bị.");
        row(DiagramView.ACCESS, 0, "Bật Trợ năng", "Bắt buộc. Vào Cài đặt, chọn LTT LinkMouse rồi bật công tắc.");
        row(DiagramView.LOCK, 0, "Mã bảo mật", "Từ 8 ký tự. Máy kia nhập đúng mã này mới điều khiển được.");
        row(DiagramView.STEP, 3, "Bật kết nối", "Cần tắt tối ưu pin. Khi chạy sẽ có thông báo trên thanh trạng thái, bấm TẮT KẾT NỐI để dừng.");

        section("Ô NHANH LTT_LINKMOUSE");
        row(DiagramView.TILE, 0, "Thêm ô nhanh", "Kéo thanh thông báo xuống hết cỡ, bấm biểu tượng bút chì, kéo ô LTT_LinkMouse lên hàng đầu, cạnh Wi-Fi và Bluetooth.");
        row(DiagramView.TILE, 0, "Bật/tắt", "Bấm ô để bật hoặc tắt kết nối mà không cần mở ứng dụng. Ô sáng màu là đang bật, tối là đang tắt.");
        row(DiagramView.ACCESS, 0, "Chưa sẵn sàng?", "Nếu còn thiếu Trợ năng, mã bảo mật hoặc tối ưu pin, bấm ô sẽ mở ứng dụng để hoàn tất một lần.");

        section("BẢN QUYỀN");
        row(DiagramView.LOCK, 0, "Dùng thử và key", "Dùng thử 7 ngày đủ tính năng. Bấm BẢN QUYỀN ở màn hình chính để xem mã máy, nhập key và biết ngày hết hạn.");

        section("MẸO VÀ SỰ CỐ");
        tip("Nút Trợ năng bị mờ: Cài đặt > Ứng dụng > LTT LinkMouse > menu ⋮ > Cho phép cài đặt bị hạn chế.");
        tip("Không thấy máy trong danh sách? Nhập địa chỉ IP, hoặc kiểm tra tường lửa và cổng 51000.");
        tip("Máy bị điều khiển tự tắt kết nối: tắt tối ưu pin, và không vuốt tắt ứng dụng khi đang dùng.");
        setContentView(scroll);
        Ui.autoFit(this);
    }

    private void section(String s) {
        TextView t = Ui.text(this, s, 12, Color.rgb(135, 206, 250), true);
        t.setLetterSpacing(0.08f);
        t.setPadding(Ui.dp(this, 2), Ui.dp(this, 22), 0, Ui.dp(this, 8));
        root.addView(t);
    }

    private void row(int type, int number, String title, String desc) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8));
        r.setBackground(Ui.round(this, Ui.PANEL, 14, Ui.LINE));
        r.addView(new DiagramView(this, type, number));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dp(this, 12), 0, 0, 0);
        col.addView(Ui.text(this, title, 15, Color.WHITE, true));
        TextView d = Ui.text(this, desc, 13, Ui.MUTED, false);
        d.setPadding(0, Ui.dp(this, 2), 0, 0);
        col.addView(d);
        r.addView(col, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(this, 8);
        root.addView(r, lp);
    }

    private void tip(String s) {
        TextView t = Ui.text(this, "•  " + s, 13, Ui.MUTED, false);
        t.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), 0, Ui.dp(this, 4));
        root.addView(t);
    }
}
