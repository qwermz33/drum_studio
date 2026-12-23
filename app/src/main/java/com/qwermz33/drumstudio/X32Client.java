package com.qwermz33.drumstudio;

import java.net.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Single UDP socket. Only the meter subscription and channel-name queries are sent. */
final class X32Client implements AutoCloseable {
    interface Listener {
        void onLevels(float[] levels, long timeMs);
        void onName(int channel, String name);
        void onStatus(String status);
    }
    private final String address;
    private final Listener listener;
    private final AtomicBoolean closed = new AtomicBoolean();
    private volatile DatagramSocket socket;
    X32Client(String address, Listener listener) { this.address = address; this.listener = listener; }
    void start() { new Thread(this::run, "X32-reader").start(); }
    private void run() {
        try {
            InetAddress ip = InetAddress.getByName(address);
            if (!(ip instanceof Inet4Address)) throw new IllegalArgumentException("Нужен IPv4-адрес");
            try (DatagramSocket s = new DatagramSocket()) {
                socket = s;
                if (closed.get()) return;
                s.connect(ip, Osc.PORT);
                s.setSoTimeout(200);
                long nextSubscribe = 0, nextName = 0, lastMeter = 0, lastWarn = 0, started = now();
                int nameChannel = 1;
                byte[] buffer = new byte[4096];
                DatagramPacket p = new DatagramPacket(buffer, buffer.length);
                while (!closed.get()) {
                    long t = now();
                    if (t >= nextSubscribe) {
                        send(s, Osc.meterRequest());
                        nextSubscribe = t + 4500;
                    }
                    if (nameChannel <= 32 && t >= nextName) {
                        send(s, Osc.query(Osc.channelAddress(nameChannel++)));
                        nextName = t + 60;
                    }
                    if (t - (lastMeter == 0 ? started : lastMeter) > 2500 && t - lastWarn > 2500) {
                        listener.onStatus("Нет данных X32 · проверь IP и Wi-Fi");
                        lastWarn = t;
                    }
                    try {
                        p.setLength(buffer.length);
                        s.receive(p);
                        Osc.Message msg = Osc.parse(buffer, p.getLength());
                        if (msg == null) continue;
                        if (msg.levels != null) {
                            long time = now();
                            if (lastMeter == 0 || time - lastMeter > 2500)
                                listener.onStatus("X32 подключён");
                            lastMeter = time;
                            listener.onLevels(msg.levels, time);
                        } else if (msg.value != null) {
                            int ch = Integer.parseInt(msg.address.substring(4, 6));
                            if (ch >= 1 && ch <= 32) listener.onName(ch, msg.value);
                        }
                    } catch (SocketTimeoutException ignored) {}
                }
            }
        } catch (Exception e) {
            if (!closed.get()) listener.onStatus("Ошибка подключения · " + e.getClass().getSimpleName());
        } finally { socket = null; }
    }
    private static long now() { return System.nanoTime()/1_000_000L; }
    private static void send(DatagramSocket socket, byte[] bytes) throws java.io.IOException {
        socket.send(new DatagramPacket(bytes, bytes.length));
    }
    @Override public void close() {
        closed.set(true);
        DatagramSocket s = socket;
        if (s != null) s.close();
    }
}
