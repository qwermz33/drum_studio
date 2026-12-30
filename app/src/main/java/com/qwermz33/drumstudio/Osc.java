package com.qwermz33.drumstudio;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** Minimal OSC encoding/decoding for the X32 read-only meter feed. */
final class Osc {
    private Osc() {}
    static final int PORT = 10023;
    static final String METERS = "/meters/1";
    static byte[] query(String address) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        string(out, address);
        return out.toByteArray(); // X32 accepts an address without type tags for queries.
    }
    static final String RTA="/meters/15",SOURCE="/-stat/rtasource";
    static byte[] meterRequest(){return meterRequest(METERS);}
    static byte[] meterRequest(String id) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        string(out, "/meters");
        string(out, ",s");
        string(out, id);
        return out.toByteArray();
    }
    static String channelAddress(int channel) {
        return String.format(java.util.Locale.US, "/ch/%02d/config/name", channel);
    }
    private static void string(ByteArrayOutputStream out, String value) {
        byte[] raw = value.getBytes(StandardCharsets.UTF_8);
        out.write(raw, 0, raw.length);
        out.write(0);
        while ((out.size() & 3) != 0) out.write(0);
    }
    static final class Message {
        final String address;
        final String value;
        final float[] levels, values, spectrum;
        Message(String address, String value, float[] levels) {
            this.address = address; this.value = value; this.values=METERS.equals(address)?levels:null;
            this.levels=values==null?null:Arrays.copyOf(values,32);
            this.spectrum=RTA.equals(address)?levels:null;
        }
    }
    private static String readString(ByteBuffer b) {
        int start = b.position();
        int end = start;
        while (end < b.limit() && b.get(end) != 0) end++;
        if (end == b.limit()) throw new IllegalArgumentException("Unterminated OSC string");
        int next = (end + 4) & ~3;
        if (next > b.limit()) throw new IllegalArgumentException("Missing OSC padding");
        byte[] raw = new byte[end - start];
        b.get(raw);
        b.position(next);
        return new String(raw, StandardCharsets.UTF_8);
    }
    static Message parse(byte[] packet, int length) {
        if (length <= 0 || length > packet.length) return null;
        try {
            ByteBuffer b = ByteBuffer.wrap(packet, 0, length).order(ByteOrder.BIG_ENDIAN);
            String address = readString(b);
            String type = readString(b);
            if((SOURCE.equals(address)||address.matches("/ch/[0-9]{2}/config/icon"))&&",i".equals(type)&&b.remaining()==4)
                return new Message(address,Integer.toString(b.getInt()),null);
            if ((METERS.equals(address)||RTA.equals(address)) && ",b".equals(type)) {
                if (b.remaining() < 8) return null;
                int bytes = b.getInt();
                if (bytes < 4 || bytes > b.remaining()) return null;
                int limit = b.position() + bytes;
                b.limit(limit);
                b.order(ByteOrder.LITTLE_ENDIAN);
                int count = b.getInt();
                if(RTA.equals(address)){
                    if((count!=50&&count!=100)||b.remaining()!=200)return null;
                    float[] spectrum=new float[100];
                    for(int i=0;i<100;i++)spectrum[i]=b.getShort()/256f;
                    return new Message(address,null,spectrum);
                }
                // /meters/1: 32 inputs, 32 gate and 32 dynamics reductions.
                if (count != 96 || b.remaining() != count * 4) return null;
                float[] levels = new float[96];
                for (int i = 0; i < 96; i++) {
                    float f = b.getFloat();
                    if (!Float.isFinite(f) || (i<32 && (f < 0 || f > 16))) return null;
                    levels[i] = f;
                }
                return new Message(address, null, levels);
            }
            if (",s".equals(type) && address.matches("/ch/[0-9]{2}/config/name"))
                return new Message(address, readString(b), null);
            return null;
        } catch (RuntimeException e) { return null; }
    }
    static float db(float amplitude) {
        return Math.max(-90f, (float)(20.0 * Math.log10(Math.max(0.0000316228, amplitude))));
    }
}
