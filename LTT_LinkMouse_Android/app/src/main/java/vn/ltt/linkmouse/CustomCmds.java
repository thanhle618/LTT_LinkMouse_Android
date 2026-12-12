package vn.ltt.linkmouse;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

import vn.ltt.linkmouse.core.KeyMap;

/**
 * Nút lệnh do người dùng tự tạo (hiện trong menu ★): mỗi nút có tên và một chuỗi bước, mỗi dòng một bước:
 * app:gói, url:https://..., key:TÊN, text:chữ, wait:mili-giây. Lưu JSON trong Prefs, tối đa 20 nút.
 */
final class CustomCmds {
    static final class Entry { String name = "", steps = ""; }

    private static final int MAX = 20, MAX_STEPS = 20;
    private final Prefs prefs;

    CustomCmds(Prefs prefs) { this.prefs = prefs; }

    List<Entry> list() {
        List<Entry> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(prefs.customCmdsJson());
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Entry e = new Entry();
                e.name = o.optString("name", "");
                e.steps = o.optString("steps", "");
                if (!e.name.isEmpty()) out.add(e);
            }
        } catch (JSONException ignored) { }
        return out;
    }

    /** index < 0: thêm mới; ngược lại thay thế nút ở vị trí đó. */
    void put(int index, Entry e) {
        List<Entry> cur = list();
        if (index >= 0 && index < cur.size()) cur.set(index, e);
        else if (cur.size() < MAX) cur.add(e);
        save(cur);
    }

    void remove(int index) {
        List<Entry> cur = list();
        if (index >= 0 && index < cur.size()) { cur.remove(index); save(cur); }
    }

    private void save(List<Entry> list) {
        JSONArray a = new JSONArray();
        try {
            for (Entry e : list) {
                JSONObject o = new JSONObject();
                o.put("name", e.name);
                o.put("steps", e.steps);
                a.put(o);
            }
        } catch (JSONException ignored) { }
        prefs.customCmdsJson(a.toString());
    }

    static List<String> lines(String steps) {
        List<String> out = new ArrayList<>();
        if (steps == null) return out;
        for (String s : steps.split("\n")) { String t = s.trim(); if (!t.isEmpty()) out.add(t); }
        return out;
    }

    /** Mã phím gửi sang máy kia theo tên, -1 nếu tên không có. */
    static int keyCode(String name) {
        switch (name.trim().toUpperCase(java.util.Locale.US)) {
            case "VOL_UP": return KeyMap.VOL_UP;
            case "VOL_DOWN": return KeyMap.VOL_DOWN;
            case "VOL_MUTE": return KeyMap.VOL_MUTE;
            case "HOME": return KeyMap.LWIN;
            case "BACK": return KeyMap.ESC;
            case "RECENTS": return KeyMap.RECENTS;
            case "NOTIFICATIONS": return KeyMap.NOTIFICATIONS;
            case "QUICK_SETTINGS": return KeyMap.QUICK_SETTINGS;
            case "LOCK": return KeyMap.LOCK_SCREEN;
            case "SCREENSHOT": return KeyMap.SCREENSHOT;
            case "POWER": return KeyMap.POWER_TOGGLE;
            case "POWER_MENU": return KeyMap.POWER_MENU;
            case "UNLOCK": return KeyMap.UNLOCK;
            case "DIM": return KeyMap.DIM_TOGGLE;
            case "ENTER": return KeyMap.ENTER;
            default: return -1;
        }
    }

    /** Trả về lý do lỗi (tiếng Việt) hoặc null nếu hợp lệ. */
    static String validate(String steps) {
        List<String> ls = lines(steps);
        if (ls.isEmpty()) return "Chưa có bước nào.";
        if (ls.size() > MAX_STEPS) return "Tối đa " + MAX_STEPS + " bước.";
        for (String s : ls) {
            if (s.startsWith("app:")) {
                if (!s.substring(4).trim().matches("[A-Za-z0-9._]{3,200}")) return "Tên gói ứng dụng không hợp lệ: " + s;
            } else if (s.startsWith("url:")) {
                String u = s.substring(4).trim().toLowerCase(java.util.Locale.US);
                if (!(u.startsWith("http://") || u.startsWith("https://")) || u.length() < 9 || u.length() > 900) return "Chỉ nhận đường dẫn http:// hoặc https://: " + s;
            } else if (s.startsWith("key:")) {
                if (keyCode(s.substring(4)) < 0) return "Tên phím không có: " + s;
            } else if (s.startsWith("text:")) {
                if (s.substring(5).isEmpty()) return "Dòng text: đang trống.";
            } else if (s.startsWith("wait:")) {
                try { int w = Integer.parseInt(s.substring(5).trim()); if (w < 0 || w > 10000) return "wait: từ 0 đến 10000 mili-giây."; }
                catch (NumberFormatException e) { return "wait: cần một số: " + s; }
            } else return "Bước không hiểu (cần app:, url:, key:, text:, wait:): " + s;
        }
        return null;
    }
}
