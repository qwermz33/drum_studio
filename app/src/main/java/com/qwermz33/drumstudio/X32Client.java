package com.qwermz33.drumstudio;

import java.net.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Single UDP socket. Only the meter subscription and channel metadata queries are sent. */
final class X32Client implements AutoCloseable {
    interface Listener {
        void onFrame(Osc.Message packet,long timeMs);
        void onIcon(int channel,int icon);
        void onName(int channel, String name);
        void onStatus(String status);
    }
    private final String address;
    private final Listener listener;
    private final AtomicBoolean closed = new AtomicBoolean();
    private volatile DatagramSocket socket;
    volatile boolean diagnostics;
    volatile boolean reloadNames;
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
                long nextRta=0,nextSource=0;
                int[] received=new int[32];
                int retries=0;
                byte[] buffer = new byte[4096];
                DatagramPacket p = new DatagramPacket(buffer, buffer.length);
                while (!closed.get()) {
                    long t = now();
                    if (t >= nextSubscribe) {
                        send(s, Osc.meterRequest());
                        nextSubscribe = t + 4500;
                    }
                    if(diagnostics){
                        if(t>=nextRta){send(s,Osc.meterRequest(Osc.RTA));nextRta=t+4500;}
                        if(t>=nextSource){send(s,Osc.query(Osc.SOURCE));nextSource=t+1000;}
                    }else nextRta=nextSource=0;
                    if(reloadNames){reloadNames=false;nameChannel=1;retries=0;java.util.Arrays.fill(received,0);}
                    if(nameChannel>32&&t>=nextName+350&&retries<2){retries++;nameChannel=1;}
                    while(nameChannel<=32&&received[nameChannel-1]==3)nameChannel++;
                    if (nameChannel <= 32 && t >= nextName) {
                        String path=Osc.channelAddress(nameChannel);
                        int flags=received[nameChannel-1];
                        if((flags&1)==0)send(s,Osc.query(path));
                        if((flags&2)==0)send(s,Osc.query(path.replace("/name","/icon")));
                        nameChannel++;
                        nextName = t + 60;
                    }
                    if (t - (lastMeter == 0 ? started : lastMeter) > 2500 && t - lastWarn > 2500) {
                        listener.onStatus("Нет данных X32 · проверь IP и Wi-Fi");
                        lastWarn = t;
                    }
                    try {
                        p.setLength(buffer.length);
                        s.receive(p);
                        long time=now();
                        Osc.Message msg = Osc.parse(buffer, p.getLength());
                        if (msg == null) continue;
                        if (msg.levels != null) {

                            if (lastMeter == 0 || time - lastMeter > 2500)
                                listener.onStatus("X32 подключён");
                            lastMeter = time;
                            listener.onFrame(msg,time);
                        } else if(msg.spectrum!=null||Osc.SOURCE.equals(msg.address)){if(diagnostics)listener.onFrame(msg,time);}
                        else if (msg.value != null) {
                            int ch = Integer.parseInt(msg.address.substring(4, 6));
                            if (ch >= 1 && ch <= 32){
                                if(msg.address.endsWith("/icon")){
                                    received[ch-1]|=2;
                                    listener.onIcon(ch,Integer.parseInt(msg.value));
                                }else{
                                    received[ch-1]|=1;
                                    listener.onName(ch,msg.value);
                                }
                            }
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
