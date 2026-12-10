package vn.ltt.linkmouse.core;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.Charset;
import java.util.List;

/** Tìm máy tính chạy LTT LinkMouse trong mạng: nghe BEACON/PEER và chủ động phát BEACON để máy tính trả lời. */
public final class PcFinder {
    public interface Listener { void onFound(String name, String ip, boolean phone); void onGone(String ip); }

    private static final Charset UTF8 = Charset.forName("UTF-8");
    private final int port;
    private final String name;
    private final Listener listener;
    private volatile boolean running;
    private DatagramSocket socket;

    public PcFinder(int port, String name, Listener listener) { this.port = port; this.name = name.replace("|", " "); this.listener = listener; }

    public void start() throws IOException {
        socket = new DatagramSocket(null);
        socket.setReuseAddress(true);
        socket.setBroadcast(true);
        socket.bind(new InetSocketAddress(port));
        running = true;
        Thread r = new Thread(new Runnable() { public void run() { receiveLoop(); } }, "ltt-pcfind-rx");
        r.setDaemon(true); r.start();
        Thread t = new Thread(new Runnable() { public void run() { beaconLoop(); } }, "ltt-pcfind-tx");
        t.setDaemon(true); t.start();
    }

    public void stop() { running = false; if (socket != null) socket.close(); }

    /** Trả về {tên, "1" nếu là điện thoại} hoặc null nếu không phải gói của LTT. */
    static String[] parse(String s) {
        String[] p = s.split("\\|");
        if (p.length < 3 || !"LTTID4".equals(p[0])) return null;
        if (!"BEACON".equals(p[1]) && !"PEER".equals(p[1])) return null;
        if (p[2].trim().isEmpty()) return null;
        boolean phone = p.length > 7 && "ANDROID".equalsIgnoreCase(p[7].trim());
        return new String[]{p[2].trim(), phone ? "1" : "0"};
    }

    static boolean isOwn(InetAddress a) {
        try {
            for (java.net.NetworkInterface ni : java.util.Collections.list(java.net.NetworkInterface.getNetworkInterfaces()))
                for (InetAddress x : java.util.Collections.list(ni.getInetAddresses())) if (x.equals(a)) return true;
        } catch (Exception ignored) { }
        return false;
    }

    private void receiveLoop() {
        byte[] buf = new byte[512];
        while (running) {
            try {
                DatagramPacket p = new DatagramPacket(buf, buf.length);
                socket.receive(p);
                String raw = new String(p.getData(), 0, p.getLength(), UTF8);
                if (raw.startsWith("LTTID4|BYE|")) { if (listener != null && !isOwn(p.getAddress())) listener.onGone(p.getAddress().getHostAddress()); continue; }
                String[] found = parse(raw);
                if (found != null && listener != null && !isOwn(p.getAddress())) listener.onFound(found[0], p.getAddress().getHostAddress(), "1".equals(found[1]));
            } catch (IOException e) {
                if (!running) break;
            }
        }
    }

    private void beaconLoop() {
        byte[] data = ("LTTID4|BEACON|" + name + "|1|1|1||ANDROID").getBytes(UTF8);
        while (running) {
            try {
                List<InetAddress> all = Discovery.targets();
                try { all.add(InetAddress.getByName("255.255.255.255")); } catch (Exception ignored) { }
                for (InetAddress a : all) {
                    try { socket.send(new DatagramPacket(data, data.length, a, port)); } catch (IOException ignored) { }
                }
                Thread.sleep(1000);
            } catch (InterruptedException e) { return; }
        }
    }
}
