package com.qwermz33.drumstudio;
import java.util.*;

final class Notation {
    // 24 ticks per quarter divides evenly into 8, 6, 4 and 3.
    static final class Hit {
        final int instrument;
        final double tick;
        Hit(int instrument,double tick){this.instrument=instrument;this.tick=tick;}
    }
    static final class Note {
        final int tick,mask,span,base,tuplet;
        Note(int t,int m,int s,int b,int u){tick=t;mask=m;span=s;base=b;tuplet=u;}
        int beams(){return base<=3?3:base<=6?2:base<=12?1:0;}
    }
    static final class Row {
        final int bar;
        final List<Note> notes=new ArrayList<>();
        boolean last;
        Row(int b){bar=b;}
    }
    // Keep original timestamps for switching grids. An onset can carry several voices.
    private static List<Hit> stabilize(List<Hit> input,int len){
        List<Hit> sorted=new ArrayList<>(input);
        sorted.sort(Comparator.comparingDouble(h->h.tick));
        List<Hit> output=new ArrayList<>(input.size());
        double prev=Double.NEGATIVE_INFINITY;
        int run=0;
        for(int i=0;i<sorted.size();){
            double first=sorted.get(i).tick;
            int k=i,mask=0;
            while(k<sorted.size()&&sorted.get(k).tick-first<=2.25){
                int bit=1<<sorted.get(k).instrument;
                if((mask&bit)!=0)break;
                mask|=bit;k++;
            }
            double t=(first+sorted.get(k-1).tick)*.5;
            double next=k==sorted.size()?Double.POSITIVE_INFINITY:sorted.get(k).tick;
            double aligned=t;
            if(len%24==0){
                double beat=Math.round(t/24)*24;
                double before=t-prev,after=next-t;
                boolean isolated=before>=16&&after>=16;
                boolean repeating=before>=17&&before<=31;
                boolean continues=after>=17&&after<=31;
                double tolerance=run>=2&&repeating?8.5:4.5;
                if(isolated&&(repeating||continues)&&Math.abs(t-beat)<=tolerance){
                    aligned=beat;run=repeating?run+1:1;
                }else run=0;
            }
            for(int j=i;j<k;j++)output.add(new Hit(sorted.get(j).instrument,aligned));
            prev=t;i=k;
        }
        return output;
    }
    static int choose(List<Hit> hits,int q,int mode){
        if(mode!=0)return mode;
        Set<Double> starts=new TreeSet<>();
        for(Hit h:hits)starts.add(h.tick-q);
        int best=4;
        double min=Double.MAX_VALUE;
        for(int div:new int[]{4,8,3,6}){
            double step=24.0/div,cost=div==4?0:div==8?3.5:div==3?1.5:3;
            int occupied=0;
            for(double x:starts){
                int slot=(int)Math.round(x/step);
                if(slot<div)occupied|=1<<slot;
                double err=x-step*slot;
                cost+=err*err;
            }
            // Never infer a tuplet from an isolated chord or a few empty slots.
            int n=Integer.bitCount(occupied);
            if((div==3&&n<3)||(div==6&&n<5)||(div==8&&n<2))continue;
            if(cost<min){min=cost;best=div;}
        }
        return best;
    }
    static List<Row> build(List<Hit> hits,Meter m,int mode,int maxCells){
        int len=m.top*96/m.bottom;
        if(mode==0)hits=stabilize(hits,len);
        TreeMap<Integer,List<Hit>> chunks=new TreeMap<>();
        for(Hit h:hits){
            int bar=(int)(h.tick+1.49)/len*len;
            int q=bar+(int)(h.tick+1.49-bar)/24*24;
            chunks.computeIfAbsent(q,k->new ArrayList<>()).add(h);
        }
        TreeMap<Integer,Integer> notes=new TreeMap<>(),tuplets=new TreeMap<>();
        for(Map.Entry<Integer,List<Hit>> e:chunks.entrySet()){
            int q=e.getKey(),end=q-q%len+len;
            int div=q+24<=end?choose(e.getValue(),q,mode):8;
            int step=24/div;
            for(Hit h:e.getValue()){
                int pos=Math.min(end,q+Math.max(0,(int)Math.round((h.tick-q)/step))*step);
                notes.put(pos,notes.getOrDefault(pos,0)|(1<<h.instrument));
                if(pos<q+24&&(div==3||div==6))tuplets.put(q,div);
            }
        }
        List<Row> result=new ArrayList<>();
        int last=notes.isEmpty()?0:notes.lastKey()/len;
        for(int b=0;b<=last;b++){
            int t=b*len,end=t+len;
            Row row=new Row(b+1);result.add(row);
            while(t<end){
                int tuplet=tuplets.getOrDefault(t,0);
                List<Note> group=new ArrayList<>();
                if(tuplet!=0){
                    int step=24/tuplet;
                    for(int i=0;i<tuplet;i++,t+=step)
                        group.add(new Note(t-b*len,notes.getOrDefault(t,0),step,tuplet==3?12:6,tuplet));
                }else{
                    int beat=(t-b*len)/24;
                    do{
                        Integer next=notes.higherKey(t),trip=tuplets.higherKey(t);
                        int gap=Math.min(end,Math.min(next==null?end:next,trip==null?end:trip))-t;
                        int d=96;
                        while(d>gap||(t-b*len)%d!=0)d/=2;
                        group.add(new Note(t-b*len,notes.getOrDefault(t,0),d,d,0));
                        t+=d;
                    }while(t<end&&(t-b*len)/24==beat&&!tuplets.containsKey(t));
                }
                if(!row.notes.isEmpty()&&row.notes.size()+group.size()>maxCells){
                    row=new Row(b+1);result.add(row);
                }
                row.notes.addAll(group);
            }
            row.last=true;
        }
        return result;
    }
    static int beamEnd(List<Note> ns,int first){
        Note a=ns.get(first);
        if(a.mask==0||a.beams()==0)return first+1;
        int limit=a.tuplet!=0?a.tuplet:4, j=first+1;
        while(j<ns.size()&&j-first<limit){
            Note n=ns.get(j);
            if(n.mask==0||n.beams()==0||n.tuplet!=a.tuplet||n.tick/24!=a.tick/24)break;
            j++;
        }
        return j;
    }
}
