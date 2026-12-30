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
        Lab lab=new Lab();
        lab.begin(1);
        for(int i=0;i<8;i++){
            float[] levels={-50,-6-i,i==3?-8:-15-i,-45,-45,-45};
            check(lab.learn(levels,6,500L*i)==(i==7),"8 isolated hits");
            if(i<7)check(!lab.learn(levels,6,500L*i+100),"ignore tail");
        }
        float[] isolated={-60,-6,-15,-45,-45,-45};
        check(lab.filter(6,isolated)==2,"snare without hat");
        check(lab.filter(4,isolated)==4,"hat alone");
        check(lab.filter(6,new float[]{-60,-6,-12,-45,-45,-45})==6,"real simultaneous hat");
        Lab saved=new Lab();saved.restore(1,lab.encode(1));
        check(saved.filter(6,isolated)==2,"restore profile");
        saved.forget();check(saved.filter(6,isolated)==6,"mapping reset");
        for(int top=1;top<=16;top++)for(int bottom=1;bottom<=32;bottom*=2){
            Meter clock=new Meter(top,bottom,137,1234);
            check(clock.index(clock.record)==2*top,"record boundary");
            check(clock.audible(clock.index(clock.record))&&clock.audible(2*top-1),"two bars");
            check(clock.step(clock.record)==0&&clock.step(clock.record+Math.round(top*clock.beatMs))==clock.steps(),"notation");
        }
        Meter four=new Meter(4,4,100,0);
        for(int div:new int[]{1,2,4,8,16,32,12,24}){
            java.util.List<Notation.Hit> taps=new java.util.ArrayList<>();
            for(int i=0;i<div;i++)taps.add(new Notation.Hit(0,i*96.0/div));
            taps.add(new Notation.Hit(2,0));
            int sum=0,seen=0;
            for(Notation.Row row:Notation.build(taps,four,0,12)){
                check(row.notes.size()<=12,"line wrap");
                for(Notation.Note n:row.notes){
                    sum+=n.span;
                    check(n.span==96/div,"duration "+div);
                    if(n.mask!=0)seen++;
                    if(n.tick==0)check(n.mask==5,"chord");
                    if(div==12||div==24)check(n.tuplet==div/4,"tuplet");
                }
                if(div==8||div==16||div==32)check(Notation.beamEnd(row.notes,0)==Math.min(div/4,4),"beams");
            }
            check(sum==96&&seen==div,"complete measure");
        }
        check(Notation.build(java.util.Arrays.asList(new Notation.Hit(1,0),new Notation.Hit(2,96*9)),four,0,12).size()==10,"previous bars");
        Meter two=new Meter(2,4,100,0);
        java.util.List<Notation.Hit> groove=new java.util.ArrayList<>();
        double[] shifts={0,0.4,1,-1,3,4,6,6.5,7,5,4,3};
        for(int i=0;i<shifts.length;i++){
            double t=24*i+shifts[i];
            groove.add(new Notation.Hit(i%2,t));
            groove.add(new Notation.Hit(2,t+1));
        }
        java.util.List<Notation.Row> simple=Notation.build(groove,two,0,12);
        check(simple.size()==6,"2/4 bar count");
        for(Notation.Row row:simple){
            check(row.notes.size()==2,"no spurious rests");
            for(Notation.Note note:row.notes)
                check(note.base==24&&note.mask==(note.tick==0?5:6)&&note.tuplet==0,"stable 2/4 chords");
        }
        check(groove.get(12).tick==150,"original timing unchanged");
        for(int i=1;i<23;i++){
            java.util.List<Notation.Hit> chord=java.util.Arrays.asList(new Notation.Hit(0,i),new Notation.Hit(2,i));
            check(Notation.choose(chord,0,0)==4,"isolated chord cannot create tuplets");
        }
        java.util.List<Notation.Hit> sync=java.util.Arrays.asList(new Notation.Hit(2,12),new Notation.Hit(1,36));
        check(Notation.build(sync,two,0,12).get(0).notes.get(0).mask==0,"keep offbeat");
        check(Notation.build(groove,two,1,12).get(4).notes.size()==2,"quarter override");
        Meter slow=new Meter(4,4,60,0);
        for(int ms:new int[]{100,125,150,175,200}){
            java.util.List<Notation.Hit> eighths=new java.util.ArrayList<>();
            for(int i=0;i<24;i++){
                double t=i*12+(i%2==0?ms:-ms)*.024;
                eighths.add(new Notation.Hit(2,t));
                if(i%2==0)eighths.add(new Notation.Hit(i%4==0?0:1,t));
            }
            java.util.List<Notation.Row> take=Notation.build(eighths,slow,0,12,ms);
            check(take.size()==3,"three measures");
            for(Notation.Row row:take){
                check(row.notes.size()==8,"eight onsets");
                for(Notation.Note n:row.notes)check(n.base==12&&n.tuplet==0&&(n.mask&4)!=0,"regular eighths");
            }
            check(eighths.get(0).tick==ms*.024,"preserve raw hits");
        }
        java.util.List<Notation.Hit> late=java.util.Arrays.asList(new Notation.Hit(0,4.32));
        check(Notation.relaxed(late,slow,150).get(0).tick>4,"180ms outside 150");
        check(Notation.relaxed(late,slow,200).get(0).tick==0,"180ms inside 200");
        for(int div:new int[]{12,16,24,32}){
            java.util.List<Notation.Hit> fast=new java.util.ArrayList<>();
            for(int i=0;i<div;i++)fast.add(new Notation.Hit(1,i*96.0/div));
            int played=0;
            for(Notation.Row row:Notation.build(fast,slow,0,12,200))
                for(Notation.Note n:row.notes)if(n.mask!=0)played++;
            check(played==div,"retain rapid strokes "+div);
        }
        String[] channels=new String[32];
        channels[0]="Hi-het";channels[1]="Kick";channels[4]="Maliy";
        channels[6]="Tom Middle";channels[7]="Tom Small";channels[15]="Tom Big";
        int[] assigned=ChannelMap.propose(channels,new int[6],new boolean[6]);
        check(Arrays.equals(assigned,new int[]{1,4,0,7,6,15}),"X32 Rack channel names");
        channels[20]="HI HAT";
        check(ChannelMap.propose(channels,assigned,new boolean[6])[2]==-1,"ambiguous hat");
        boolean[] manual=new boolean[6];manual[2]=true;
        check(ChannelMap.propose(channels,assigned,manual)[2]==0,"manual override");
        int[] icons={10,2,4,9,6,7,8};
        String[] unknown=new String[7];
        Arrays.fill(unknown,"Mic");
        check(Arrays.equals(ChannelMap.propose(unknown,icons,new int[6],new boolean[6]),new int[]{1,2,3,4,5,6}),"icon fallback");
        unknown[0]="Hi-het";
        check(ChannelMap.propose(unknown,icons,new int[6],new boolean[6])[2]==0,"name before ride icon");
        ByteBuffer icon=ByteBuffer.allocate(64);
        icon.put(Osc.query("/ch/01/config/icon")).putInt(0x2c690000).putInt(9);
        check("9".equals(Osc.parse(icon.array(),icon.position()).value),"OSC icon");
        Lab bleed=new Lab();
        bleed.restore(1,"-14,0,0,-18,-20,-22,");
        check(bleed.filter(6,new float[]{-39,-25,-23,-43,-45,-47})==2,"near equal bleed");
        check(bleed.filter(6,new float[]{-39,-25,-21,-43,-45,-47})==6,"hat above calibrated spill");
        check(Notation.radius(60,12)==2.4&&Notation.radius(120,6)==1.5,"adaptive cap");
        java.util.List<Notation.Hit> mixed=new java.util.ArrayList<>();
        for(int t:new int[]{0,12,24,32,40,48,54,60,66,72,76,80,84,88,92})
            mixed.add(new Notation.Hit(1,t+0.2));
        int retained=0;
        for(Notation.Row row:Notation.automatic(mixed,slow,12))
            for(Notation.Note note:row.notes)if(note.mask!=0)retained++;
        check(retained==mixed.size(),"mixed subdivisions");
        ByteBuffer rt=ByteBuffer.allocate(224);
        rt.put(Osc.query(Osc.RTA));rt.put(new byte[]{44,98,0,0}).putInt(204);
        rt.order(ByteOrder.LITTLE_ENDIAN).putInt(50);
        for(int i=0;i<100;i++)rt.putShort((short)(-256*i));
        Osc.Message spectrum=Osc.parse(rt.array(),224);
        check(spectrum.spectrum[99]==-99&&spectrum.levels==null,"RTA decode");
        check(Osc.parse(rt.array(),223)==null,"reject truncated spectrum");
        Trace trace=new Trace(1000,assigned);
        trace.append(m,1000);trace.append(spectrum,1010);trace.append(m,1050);
        check(trace.meters==2&&trace.spectra==1&&trace.csv().contains("10,rta_db,quiet"),"capture CSV");
        check(trace.csv().contains("setup,2,5,1,8,7,16"),"channel order");
        System.out.println("OSC and detector tests passed");
    }
}
