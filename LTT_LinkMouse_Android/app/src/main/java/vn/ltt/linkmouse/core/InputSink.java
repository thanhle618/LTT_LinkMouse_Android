package vn.ltt.linkmouse.core;

/** Nơi nhận thao tác từ máy tính. code chuột: 0 di chuyển, 1 trái, 2 phải, 3 giữa, 4 cuộn dọc, 5/6 nút bên, 7 cuộn ngang. */
public interface InputSink {
    void onMouse(int x, int y, int code, boolean down, int width, int height, int wheel);

    /** Điều khiển từ thiết bị khác dạng chuột cảm ứng: dx, dy là độ dời (điểm ảnh), code như onMouse, wheel là số gia cuộn. */
    void onRelative(int dx, int dy, int code, boolean down, int wheel);

    /** vk là mã phím ảo Windows. */
    void onKey(int vk, boolean down);
    /** Chữ gõ từ máy điều khiển (đã là ký tự hoàn chỉnh, hỗ trợ tiếng Việt). */
    void onText(String text);

    void onReset();

    void onClipboard(String text);

    /** Tin nhắn ngắn gửi từ máy điều khiển, hiện lên thông báo của máy này (không phải gõ chữ vào ô nhập). */
    void onMessage(String text);

    void onConnected(String machine, String ip);

    void onDisconnected();
}
