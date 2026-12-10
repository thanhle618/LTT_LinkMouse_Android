package vn.ltt.linkmouse.core;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.nio.charset.Charset;

/** Trả lời tín hiệu BEACON và tự thông báo định kỳ để điện thoại hiện trong danh sách thiết bị. */
public final class Discovery {
    private static final Charset UTF8 = Charset.forName("UTF-8");
    private final int port;
    private final String name;
    private final LinkServer.ScreenSize screen;
    private volatile boolean running;
    private DatagramSocket socket;

    public Discovery(int port, String name, LinkServer.ScreenSize screen) { this.port = port; this.name = name.replace("|", " "); this.screen = screen; }

    public void start() throws IOException {
        socket = new DatagramSocket(null);
        socket.setReuseAddress(true);
        socket.setBroadcast(true);
        socket.bind(new InetSocketAddress(port));
        running = true;
        Thread t = new Thread(new Runnable() { public void run() { loop(); } }, "ltt-discovery");
        t.setDaemon(true);
        t.start();
        Thread a = new Thread(new Runnable() { public void run() { announceLoop(); } }, "ltt-announce");
        a.setDaemon(true);
        a.start();
    }

    /** Địa chỉ quảng bá của từng mạng + địa chỉ .1 (thường là máy phát wifi) để máy tính thấy điện thoại dù không nhận được BEACON. */
    public static List<InetAddress> targets() {
        List<InetAddress> list = new ArrayList<InetAddress>();
        try {
            for (NetworkInterface nif : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!nif.isUp() || nif.isLoopback()) continue;
                for (InterfaceAddress ia : nif.getInterfaceAddresses()) {
                    if (!(ia.getAddress() instanceof java.net.Inet4Address)) continue;
                    if (ia.getBroadcast() != null && !list.contains(ia.getBroadcast())) list.add(ia.getBroadcast());
                    byte[] b = ia.getAddress().getAddress();
                    int prefix = ia.getNetworkPrefixLength();
                    if (prefix >= 8 && prefix <= 30) {
                        int ip = ((b[0] & 255) << 24) | ((b[1] & 255) << 16) | ((b[2] & 255) << 8) | (b[3] & 255);
                        int net = ip & (-1 << (32 - prefix));
                        int gw = net + 1;
                        if (gw != ip) {
                            InetAddress g = InetAddress.getByAddress(new byte[] { (byte) (gw >>> 24), (byte) (gw >>> 16), (byte) (gw >>> 8), (byte) gw });
                            if (!list.contains(g)) list.add(g);
                        }
                    }
                }
            }
        } catch (Exception ignored) { }
        return list;
    }

    private void announceLoop() {
        byte[] data = reply(name, screen.width(), screen.height()).getBytes(UTF8);
        while (running) {
            try {
                List<InetAddress> all = targets();
                try { all.add(InetAddress.getByName("255.255.255.255")); } catch (Exception ignored) { }
                for (InetAddress a : all) {
                    try { socket.send(new DatagramPacket(data, data.length, a, port)); } catch (IOException ignored) { }
                }
                Thread.sleep(1000);
            } catch (InterruptedException e) { return; }
        }
    }

    public void stop() {
        running = false;
        final DatagramSocket s = socket;
        if (s == null) return;
        // Báo "đã tắt" để các máy khác bỏ khỏi danh sách ngay, không phải chờ hết hạn.
        Thread t = new Thread(new Runnable() { public void run() {
            try {
                byte[] bye = ("LTTID4|BYE|" + name).getBytes(UTF8);
                List<InetAddress> all = targets();
                try { all.add(InetAddress.getByName("255.255.255.255")); } catch (Exception ignored) { }
                for (int i = 0; i < 3; i++) {
                    for (InetAddress a : all) { try { s.send(new DatagramPacket(bye, bye.length, a, port)); } catch (IOException ignored) { } }
                    try { Thread.sleep(40); } catch (InterruptedException e) { break; }
                }
            } finally { s.close(); }
        } }, "ltt-bye");
        t.setDaemon(true);
        t.start();
    }

    static String reply(String name, int w, int h) { return "LTTID4|PEER|" + name + "|" + w + "|" + h + "|1||ANDROID"; }

    private void loop() {
        byte[] buf = new byte[512];
        while (running) {
            try {
                DatagramPacket p = new DatagramPacket(buf, buf.length);
                socket.receive(p);
                String s = new String(p.getData(), 0, p.getLength(), UTF8);
                String[] parts = s.split("\\|");
                if (parts.length >= 2 && "LTTID4".equals(parts[0]) && "BEACON".equals(parts[1])) {
                    byte[] data = reply(name, screen.width(), screen.height()).getBytes(UTF8);
                    socket.send(new DatagramPacket(data, data.length, p.getAddress(), p.getPort()));
                }
            } catch (IOException e) {
                if (!running) break;
            }
        }
    }
}
