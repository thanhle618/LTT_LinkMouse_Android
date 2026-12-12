package vn.ltt.linkmouse;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Danh sách máy đã kết nối thành công trước đây (tên, địa chỉ IP, mã bảo mật), lưu trong Prefs dạng JSON,
 * để người dùng chạm một cái là chuyển sang điều khiển máy khác, không phải gõ lại IP/mã mỗi lần.
 * Máy mới kết nối thành công được tự thêm/đưa lên đầu; giới hạn 12 máy gần nhất.
 */
final class SavedDevices {
    static final class Entry {
        String name, ip, pin;
    }

    private static final int MAX = 12;
    private final Prefs prefs;

    SavedDevices(Prefs prefs) { this.prefs = prefs; }

    List<Entry> list() {
        List<Entry> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(prefs.savedDevicesJson());
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                String ip = o.optString("ip", "");
                if (ip.isEmpty()) continue;
                Entry e = new Entry();
                e.ip = ip;
                e.name = o.optString("name", ip);
                e.pin = o.optString("pin", "");
                out.add(e);
            }
        } catch (JSONException ignored) { }
        return out;
    }

    /** Tên đã lưu cho IP này, hoặc null nếu chưa có trong danh sách. */
    String existingName(String ip) {
        for (Entry e : list()) if (e.ip.equals(ip)) return e.name;
        return null;
    }

    /** Thêm máy mới, hoặc cập nhật (theo IP) rồi đưa lên đầu danh sách vì vừa dùng gần đây nhất. */
    void upsert(String name, String ip, String pin) {
        List<Entry> cur = list();
        for (Iterator<Entry> it = cur.iterator(); it.hasNext(); ) if (it.next().ip.equals(ip)) it.remove();
        Entry e = new Entry();
        e.name = (name == null || name.trim().isEmpty()) ? ip : name.trim();
        e.ip = ip;
        e.pin = pin == null ? "" : pin;
        cur.add(0, e);
        while (cur.size() > MAX) cur.remove(cur.size() - 1);
        save(cur);
    }

    void rename(String ip, String newName) {
        List<Entry> cur = list();
        for (Entry e : cur) if (e.ip.equals(ip)) e.name = newName;
        save(cur);
    }

    void remove(String ip) {
        List<Entry> cur = list();
        for (Iterator<Entry> it = cur.iterator(); it.hasNext(); ) if (it.next().ip.equals(ip)) it.remove();
        save(cur);
    }

    private void save(List<Entry> list) {
        JSONArray a = new JSONArray();
        try {
            for (Entry e : list) {
                JSONObject o = new JSONObject();
                o.put("name", e.name);
                o.put("ip", e.ip);
                o.put("pin", e.pin);
                a.put(o);
            }
        } catch (JSONException ignored) { }
        prefs.savedDevicesJson(a.toString());
    }
}
