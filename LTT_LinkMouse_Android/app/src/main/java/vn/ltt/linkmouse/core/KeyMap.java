package vn.ltt.linkmouse.core;

/** Đổi mã phím ảo Windows (bố cục US) thành ký tự để gõ vào ô văn bản trên điện thoại. */
public final class KeyMap {
    public static final int BACK = 0x08, ENTER = 0x0D, ESC = 0x1B, SPACE = 0x20, PGUP = 0x21, PGDN = 0x22, END = 0x23, HOME = 0x24,
            LEFT = 0x25, UP = 0x26, RIGHT = 0x27, DOWN = 0x28, DELETE = 0x2E, LWIN = 0x5B, RWIN = 0x5C, CAPS = 0x14;

    /** Phím riêng của Android (nằm trong vùng mã Windows không dùng) để máy điều khiển gọi chức năng hệ thống. */
    public static final int VOL_MUTE = 0xAD, VOL_DOWN = 0xAE, VOL_UP = 0xAF,
            RECENTS = 0xE9, NOTIFICATIONS = 0xEA, QUICK_SETTINGS = 0xEB, POWER_MENU = 0xEC, LOCK_SCREEN = 0xED, SCREENSHOT = 0xEE,
            POWER_TOGGLE = 0xEF, UNLOCK = 0xF0, DIM_TOGGLE = 0xF1;

    private KeyMap() { }

    public static boolean isShift(int vk) { return vk == 0x10 || vk == 0xA0 || vk == 0xA1; }
    public static boolean isCtrl(int vk) { return vk == 0x11 || vk == 0xA2 || vk == 0xA3; }
    public static boolean isAlt(int vk) { return vk == 0x12 || vk == 0xA4 || vk == 0xA5; }

    /** Trả về null nếu phím không sinh ký tự. */
    public static String charFor(int vk, boolean shift, boolean caps) {
        if (vk >= 0x41 && vk <= 0x5A) {
            char c = (char) vk;
            return String.valueOf((shift ^ caps) ? c : Character.toLowerCase(c));
        }
        if (vk >= 0x30 && vk <= 0x39) return shift ? String.valueOf(")!@#$%^&*(".charAt(vk - 0x30)) : String.valueOf((char) vk);
        if (vk >= 0x60 && vk <= 0x69) return String.valueOf((char) ('0' + (vk - 0x60)));
        switch (vk) {
            case SPACE: return " ";
            case 0x6A: return "*";
            case 0x6B: return "+";
            case 0x6D: return "-";
            case 0x6E: return ".";
            case 0x6F: return "/";
            case 0xBA: return shift ? ":" : ";";
            case 0xBB: return shift ? "+" : "=";
            case 0xBC: return shift ? "<" : ",";
            case 0xBD: return shift ? "_" : "-";
            case 0xBE: return shift ? ">" : ".";
            case 0xBF: return shift ? "?" : "/";
            case 0xC0: return shift ? "~" : "`";
            case 0xDB: return shift ? "{" : "[";
            case 0xDC: return shift ? "|" : "\\";
            case 0xDD: return shift ? "}" : "]";
            case 0xDE: return shift ? "\"" : "'";
            default: return null;
        }
    }
}
