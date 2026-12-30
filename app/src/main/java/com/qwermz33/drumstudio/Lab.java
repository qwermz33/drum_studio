package com.qwermz33.drumstudio;

import java.util.Arrays;

/** Input levels in dB. Each row describes one isolated instrument. */
final class Lab {
    static final int N=6, SAMPLES=8;
    private final float[][] rows=new float[N][];
    private final float[][] samples=new float[N][SAMPLES];
    int target=-1, count;
    private long next;
    boolean ready(int i){return rows[i]!=null;}
    void forget(){Arrays.fill(rows,null);cancel();}
    void cancel(){target=-1;count=0;}
    void begin(int i){target=i;count=0;next=0;}
    boolean learn(float[] peak,int mask,long time){
        int i=target;
        if(i<0 || (mask&(1<<i))==0 || time<next || peak[i]<-65)return false;
        next=time+420;
        for(int j=0;j<N;j++)samples[j][count]=peak[j]-peak[i];
        if(++count<SAMPLES)return false;
        float[] row=new float[N];
        for(int j=0;j<N;j++){
            Arrays.sort(samples[j]);
            row[j]=(samples[j][3]+samples[j][4])/2;
        }
        rows[i]=row;
        cancel();
        return true;
    }
    String encode(int i){
        if(!ready(i))return "";
        StringBuilder s=new StringBuilder();
        for(float v:rows[i])s.append(v).append(',');
        return s.toString();
    }
    void restore(int i,String s){
        String[] parts=s.split(",");
        if(parts.length!=N)return;
        float[] row=new float[N];
        try{
            for(int j=0;j<N;j++){
                row[j]=Float.parseFloat(parts[j]);
                if(!Float.isFinite(row[j])||Math.abs(row[j])>120)return;
            }
            if(row[i]==0)rows[i]=row;
        }catch(NumberFormatException ignored){}
    }
    // A quieter candidate survives if its peak exceeds the expected leakage.
    int filter(int mask,float[] peak){
        int remain=mask,keep=0;
        while(remain!=0){
            int src=-1;
            for(int i=0;i<N;i++)if((remain&(1<<i))!=0&&(src<0||peak[i]>peak[src]))src=i;
            keep|=1<<src;remain&=~(1<<src);
            if(!ready(src))continue;
            for(int j=0;j<N;j++)if((remain&(1<<j))!=0){
                float leak=rows[src][j];
                if(leak<=-2 && peak[j]<=peak[src]+leak+1.6f)remain&=~(1<<j);
            }
        }
        return keep;
    }
}
