package com.qwermz33.drumstudio;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
class StudioTest {
    static void check(boolean b,String message){if(!b)throw new AssertionError(message);}
    public static void main(String[] args) {
        byte[] expected=new byte[]{47,109,101,116,101,114,115,0,44,115,0,0,47,109,101,116,101,114,115,47,49,0,0,0};
        check(Arrays.equals(Osc.meterRequest(),expected),"meter subscription bytes");
        ByteBuffer b=ByteBuffer.allocate(16+4+4+96*4);
        b.put("/meters/1".getBytes(StandardCharsets.US_ASCII));b.position(12);
        b.put(new byte[]{44,98,0,0}).putInt(4+96*4);b.order(ByteOrder.LITTLE_ENDIAN).putInt(96);
        for(int i=0;i<96;i++)b.putFloat(i==0?.5f:i==31?.25f:0f);
        Osc.Message m=Osc.parse(b.array(),b.position());
        check(m!=null&&m.levels.length==32&&m.levels[0]==.5f&&m.levels[31]==.25f,"decode X32 blob");
        check(Osc.parse(b.array(),30)==null,"reject truncation");
        check(Math.abs(Osc.db(.1f)+20)<.01,"linear to dB");
        HitDetector h=new HitDetector();check(!h.accept(-70,-30,0),"baseline");
        check(h.accept(-12,-30,50),"first hit");
        check(!h.accept(-16,-30,100),"tail 1");
        check(!h.accept(-25,-30,150),"tail 2");
        check(h.accept(-10,-30,200),"re-attack");
        check(!h.accept(-60,-30,250),"release");
        check(h.accept(-10,-30,300),"new hit");
        h.reset();check(!h.accept(-10,-30,350),"no false hit at connection");
        System.out.println("OSC and detector tests passed");
    }
}
