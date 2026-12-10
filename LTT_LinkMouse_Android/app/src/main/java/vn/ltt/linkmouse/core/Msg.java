package vn.ltt.linkmouse.core;

public final class Msg {
    public String type, machine, ip, text, auth;
    public int x, y, code, width, height, monitorCount;
    public boolean down;
    public long stamp;
    /** Dữ liệu nhị phân (ảnh JPEG của khung SCREEN_FRAME); không đi qua JSON. */
    public byte[] data;

    public Msg() { }

    public Msg(String type) { this.type = type; }
}
