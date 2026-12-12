package vn.ltt.linkmouse;

/** Khóa và giá trị mặc định cho cài đặt chuột cảm ứng. */
final class PadSettings {
    static final String ORIENT = "pad_orient", BRIGHT_LOW = "pad_bright_low", BRIGHT = "pad_bright", KEEP_ON = "pad_keep_on", IMMERSIVE = "pad_immersive",
            HINTS = "pad_hints", BORDER = "pad_border", IGNORE_BACK = "pad_ignore_back", PIN_SCREEN = "pad_pin_screen", EDGE_BLOCK = "pad_edge_block",
            CONFIRM_EXIT = "pad_confirm_exit", ACCEL = "pad_accel", TAP_CLICK = "pad_tap_click", TAP_DRAG = "pad_tap_drag", TWO_SCROLL = "pad_two_scroll",
            EDGE_SCROLL = "pad_edge_scroll", SCROLL_SPEED = "pad_scroll_speed", SHOW_BTN = "pad_show_btn", BTN_SIZE = "pad_btn_size", BTN_POS = "pad_btn_pos",
            SWAP = "pad_swap", MID_BTN = "pad_mid_btn", TWO_TAP = "pad_two_tap", HAPTIC = "pad_haptic", RECONNECT = "pad_reconnect", AUTO_OPEN = "pad_auto_open", TOP_BAR = "pad_top_bar",
            REMOTE_BAR_POS = "pad_remote_bar_pos", REMOTE_BAR_SIZE = "pad_remote_bar_size", SIGNAL_BORDER = "pad_signal_border", HUD = "pad_hud", IDLE = "pad_idle",
            REMOTE_SLOT0 = "pad_remote_slot0", REMOTE_SLOT1 = "pad_remote_slot1", REMOTE_SLOT2 = "pad_remote_slot2", REMOTE_SLOT3 = "pad_remote_slot3";

    private final Prefs p;

    PadSettings(Prefs p) { this.p = p; }

    int orient() { return p.num(ORIENT, 0); }
    boolean brightLow() { return p.bool(BRIGHT_LOW, false); }
    int bright() { return p.num(BRIGHT, 1); }
    boolean keepOn() { return p.bool(KEEP_ON, true); }
    boolean immersive() { return p.bool(IMMERSIVE, true); }
    boolean hints() { return p.bool(HINTS, true); }
    boolean border() { return p.bool(BORDER, true); }
    boolean ignoreBack() { return p.bool(IGNORE_BACK, true); }
    boolean pinScreen() { return p.bool(PIN_SCREEN, true); }
    boolean edgeBlock() { return p.bool(EDGE_BLOCK, true); }
    boolean confirmExit() { return p.bool(CONFIRM_EXIT, false); }
    int sensitivity() { return p.padSensitivity(); }
    int accel() { return p.num(ACCEL, 10); }
    boolean tapClick() { return p.bool(TAP_CLICK, true); }
    boolean tapDrag() { return p.bool(TAP_DRAG, true); }
    boolean twoScroll() { return p.bool(TWO_SCROLL, true); }
    boolean edgeScroll() { return p.bool(EDGE_SCROLL, false); }
    boolean natural() { return p.naturalScroll(); }
    int scrollSpeed() { return p.num(SCROLL_SPEED, 10); }
    boolean showButtons() { return p.bool(SHOW_BTN, true); }
    int buttonSize() { return p.num(BTN_SIZE, 1); }
    int buttonPos() { return p.num(BTN_POS, 0); }
    boolean swap() { return p.bool(SWAP, false); }
    boolean middle() { return p.bool(MID_BTN, false); }
    boolean twoTap() { return p.bool(TWO_TAP, true); }
    boolean haptic() { return p.bool(HAPTIC, true); }
    boolean reconnect() { return p.bool(RECONNECT, true); }
    boolean autoOpen() { return p.bool(AUTO_OPEN, true); }
    boolean topBar() { return p.bool(TOP_BAR, true); }

    /** 4 nút (tam giác/tròn/vuông/sao) khi điều khiển điện thoại khác: 0 = dưới (mặc định), 1 = trên. */
    int remoteBarPos() { return p.num(REMOTE_BAR_POS, 0); }
    /** Cỡ 4 nút: 0 nhỏ, 1 vừa (mặc định), 2 lớn. */
    int remoteBarSize() { return p.num(REMOTE_BAR_SIZE, 1); }
    /** Viền 1px quanh Phần hiển thị đổi màu theo mức tín hiệu mạng. */
    boolean signalBorder() { return p.bool(SIGNAL_BORDER, true); }

    /** Dòng chữ độ trễ/fps/băng thông trên màn hình máy kia. */
    /** Số giây không chạm thì tạm dừng hình và hạ sáng máy này; 0 = tắt. */
    int idleSeconds() { int[] t = {0, 30, 60, 120, 300}; return t[Math.max(0, Math.min(4, p.num(IDLE, 0)))]; }

    boolean hud() { return p.bool(HUD, true); }

    private static final String[] SLOT_KEY = {REMOTE_SLOT0, REMOTE_SLOT1, REMOTE_SLOT2, REMOTE_SLOT3};

    /** Icon đặt ở vị trí thứ i (0..3, trái/trên → phải/dưới) trong dải 4 nút: 0=▲ Quay lại, 1=⬤ Home, 2=■ Đa nhiệm, 3=★ Thêm. Mặc định giữ đúng thứ tự cũ. */
    int remoteSlot(int i) { return Math.max(0, Math.min(3, p.num(SLOT_KEY[Math.max(0, Math.min(3, i))], i))); }
}
